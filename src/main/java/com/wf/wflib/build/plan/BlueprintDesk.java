package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.PlayerBlueprints;
import com.wf.wflib.build.api.AreaScan;
import com.wf.wflib.build.api.BlueprintArea;
import com.wf.wflib.build.api.BlueprintSpot;
import com.wf.wflib.build.api.BlueprintRef;
import com.wf.wflib.build.api.BlueprintLibrary;
import com.wf.wflib.build.BuildSystem;
import com.wf.wflib.build.api.ConstructionPlan;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import com.wf.wflib.core.api.WFNetwork;
import net.minecraft.Util;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/** Server side of the blueprint screen. */
public final class BlueprintDesk {

    public static final int SHOWN = 18;
    /** Between two actions that read an area or a file, ticks. */
    private static final int PAUSE = 10;
    private static final int CELLS_PER_TICK = 200_000;
    /** One at a time: each may hold a whole building in memory. */
    private static CompletableFuture<?> work = CompletableFuture.completedFuture(null);
    private static final int FETCH_PAUSE = 40;
    private static final Map<UUID, Long> FETCHED = new HashMap<>();
    private static final Set<UUID> WAITING = new HashSet<>();

    private BlueprintDesk() {
    }

    public static void act(ServerPlayer player, BlueprintActionPacket packet) {
        ItemStack stack = player.getItemInHand(packet.hand());
        if (!stack.is(BuildSystem.BLUEPRINT_ITEM.get())) {
            return;
        }
        if (packet.op() == BlueprintActionPacket.Op.RESIZE) {
            resize(stack, packet.arg());
            return;
        }
        if (packet.op() == BlueprintActionPacket.Op.TURN || packet.op() == BlueprintActionPacket.Op.MOVE) {
            move(stack, packet);
            return;
        }
        if (packet.op() == BlueprintActionPacket.Op.FETCH) {
            fetch(player, stack);
            return;
        }
        if (waiting(player) || player.getCooldowns().isOnCooldown(stack.getItem())) {
            player.displayClientMessage(Component.translatable("wflib.blueprint.busy"), true);
            return;
        }
        player.getCooldowns().addCooldown(stack.getItem(), PAUSE);
        try {
            switch (packet.op()) {
                case SCAN -> {
                    BlueprintArea area = stack.get(BuildSystem.AREA);
                    if (area == null || stack.has(BuildSystem.BLUEPRINT)) {
                        throw new BlueprintException("no area selected");
                    }
                    Blueprint scan = AreaScan.of(player, area, packet.text());
                    write(player, packet.hand(), () -> scan);
                }
                case PASTE -> write(player, packet.hand(), () -> PlayerBlueprints.decode(packet.code(), BlueprintConfig.limits()));
                case COPY -> {
                    BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
                    if (ref != null) {
                        byte[] code = PlayerBlueprints.get(player.server).code(player.server, ref.hash());
                        show(player, packet.hand(), Component.translatable("wflib.blueprint.copied"), code);
                    }
                }
                case ERASE -> {
                    stack.remove(BuildSystem.BLUEPRINT);
                    stack.remove(BuildSystem.AREA);
                    stack.remove(BuildSystem.SPOT);
                    show(player, packet.hand(), Component.empty());
                }
                default -> throw new IllegalStateException();
            }
        } catch (BlueprintException e) {
            show(player, packet.hand(), Component.literal(e.getMessage()));
        }
    }

    private static void fetch(ServerPlayer player, ItemStack stack) {
        BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
        long now = player.server.getTickCount();
        Long last = FETCHED.get(player.getUUID());
        if (ref == null || last != null && now - last < FETCH_PAUSE) {
            return;
        }
        FETCHED.put(player.getUUID(), now);
        try {
            WFNetwork.sendToPlayer(player, new BlueprintCodePacket(ref.hash(), PlayerBlueprints.get(player.server).code(player.server, ref.hash())));
        } catch (BlueprintException e) {
            player.displayClientMessage(Component.literal(e.getMessage()), true);
        }
    }

    private static void move(ItemStack stack, BlueprintActionPacket packet) {
        BlueprintRef ref = stack.get(BuildSystem.BLUEPRINT);
        BlueprintSpot spot = stack.get(BuildSystem.SPOT);
        int arg = packet.arg();
        if (ref == null || spot == null || arg < 0 || arg >= 2 * BlueprintActionPacket.BIG) {
            return;
        }
        BlueprintSpot next = packet.op() == BlueprintActionPacket.Op.TURN ? spot.turned(ref.size())
                : spot.moved(Direction.values()[arg % BlueprintActionPacket.BIG / 2], blocks(arg));
        if (Level.isInSpawnableBounds(next.corner())) {
            stack.set(BuildSystem.SPOT, next);
        }
    }

    private static int blocks(int arg) {
        int step = arg >= BlueprintActionPacket.BIG ? BlueprintActionPacket.BIG_STEP : 1;
        return arg % 2 == 1 ? step : -step;
    }

    private static void resize(ItemStack stack, int arg) {
        BlueprintArea area = stack.get(BuildSystem.AREA);
        if (area == null || !area.closed() || arg < 0 || arg >= 2 * BlueprintActionPacket.BIG) {
            return;
        }
        BlueprintArea moved = area.moved(Direction.values()[arg % BlueprintActionPacket.BIG / 2], blocks(arg));
        if (moved != null) {
            stack.set(BuildSystem.AREA, moved);
        }
    }

    @FunctionalInterface
    private interface Source {
        Blueprint get() throws BlueprintException;
    }

    private static void write(ServerPlayer player, InteractionHand hand, Source source) {
        WAITING.add(player.getUUID());
        show(player, hand, Component.translatable("wflib.blueprint.working"));
        work = work.handle((done, failed) -> null).thenApplyAsync(ignored -> {
            try {
                return PlayerBlueprints.Packed.of(source.get());
            } catch (BlueprintException e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor()).handleAsync((packed, failed) -> {
            WAITING.remove(player.getUUID());
            if (failed != null) {
                Throwable why = failed instanceof CompletionException ? failed.getCause() : failed;
                if (!(why instanceof BlueprintException)) {
                    throw new CompletionException(why);
                }
                show(player, hand, Component.literal(why.getMessage()));
            } else {
                finish(player, hand, packed);
            }
            return null;
        }, player.server);
    }

    private static void finish(ServerPlayer player, InteractionHand hand, PlayerBlueprints.Packed packed) {
        ItemStack stack = player.getItemInHand(hand);
        player.getCooldowns().addCooldown(BuildSystem.BLUEPRINT_ITEM.get(), PAUSE + packed.blueprint().volume() / CELLS_PER_TICK);
        if (player.hasDisconnected() || !stack.is(BuildSystem.BLUEPRINT_ITEM.get()) || stack.has(BuildSystem.BLUEPRINT)) {
            return;
        }
        int unknown = packed.blueprint().unresolved();
        try {
            stack.set(BuildSystem.BLUEPRINT, PlayerBlueprints.get(player.server).add(player.server, player.getUUID(), packed));
            stack.remove(BuildSystem.AREA);
            show(player, hand, unknown == 0 ? Component.translatable("wflib.blueprint.saved")
                    : Component.translatable("wflib.blueprint.unknown", unknown));
        } catch (BlueprintException e) {
            show(player, hand, Component.literal(e.getMessage()));
        }
    }

    public static boolean waiting(ServerPlayer player) {
        return WAITING.contains(player.getUUID());
    }

    /** Singleplayer: the next world starts in the same JVM. */
    public static void clear() {
        WAITING.clear();
        FETCHED.clear();
        work = CompletableFuture.completedFuture(null);
    }

    static void show(ServerPlayer player, InteractionHand hand, Component message) {
        show(player, hand, message, new byte[0]);
    }

    private static void show(ServerPlayer player, InteractionHand hand, Component message, byte[] code) {
        Map<Item, Integer> bill = Map.of();
        BlueprintRef ref = player.getItemInHand(hand).get(BuildSystem.BLUEPRINT);
        if (ref != null) {
            try {
                bill = ConstructionPlan.bill(BlueprintLibrary.load(player.server, ref.key()));
            } catch (BlueprintException e) {
                message = Component.literal(e.getMessage());
            }
        }
        List<BlueprintViewPacket.Material> shown = bill.entrySet().stream()
                .sorted(Map.Entry.<Item, Integer>comparingByValue().reversed()).limit(SHOWN)
                .map(e -> new BlueprintViewPacket.Material(e.getKey(), e.getValue())).toList();
        WFNetwork.sendToPlayer(player, new BlueprintViewPacket(hand, message, shown, bill.size(), code));
    }
}
