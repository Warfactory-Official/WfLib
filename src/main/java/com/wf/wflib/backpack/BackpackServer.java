package com.wf.wflib.backpack;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.wf.wflib.backpack.api.BackpackItem;
import com.wf.wflib.backpack.api.BackpackMenu;
import com.wf.wflib.backpack.api.Backpacks;
import com.wf.wflib.backpack.api.WornGear;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.InteractionResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.function.Consumer;

/** Server behaviour around worn gear: wear/lock toggles, open, drops, tracking sync, {@code /wflib <gear>}. */
final class BackpackServer {
    private BackpackServer() {
    }

    /** Key tap: held gear -> its slot; slot taken or a worn piece refuses it => refused. */
    static void wearHeld(ServerPlayer player) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof BackpackItem item)) {
            player.displayClientMessage(Component.translatable("wflib.gear.none_held"), true);
            return;
        }
        WornGear gear = item.gear();
        if (!gear.worn(player).isEmpty()) {
            player.displayClientMessage(Component.translatable("wflib." + gear.key + ".already"), true);
            return;
        }
        if (fits(player, gear, held, player)) {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            gear.setWorn(player, held);
        }
    }

    /** {@code tell} told which piece refuses. */
    private static boolean fits(LivingEntity wearer, WornGear gear, ItemStack incoming, ServerPlayer tell) {
        ItemStack clash = gear.clash(wearer, incoming);
        if (clash.isEmpty()) {
            return true;
        }
        tell.displayClientMessage(Component.translatable("wflib.gear.clash", incoming.getHoverName(),
                clash.getHoverName()), true);
        return false;
    }

    /** Wheel pick: worn -> inventory (full => refused). */
    static void remove(ServerPlayer player, WornGear gear) {
        ItemStack worn = gear.worn(player);
        if (worn.isEmpty()) {
            return;
        }
        if (!player.getInventory().add(worn.copy())) {
            player.displayClientMessage(Component.translatable("wflib." + gear.key + ".no_room"), true);
            return;
        }
        gear.setWorn(player, ItemStack.EMPTY);
    }

    /** Op command: worn -> inventory, else held gear of this kind -> worn. */
    static void toggleWorn(ServerPlayer player, WornGear gear) {
        if (!gear.worn(player).isEmpty()) {
            remove(player, gear);
        } else if (gear.fits(player.getMainHandItem())) {
            wearHeld(player);
        }
    }

    static void toggleLock(ServerPlayer player, WornGear gear) {
        ItemStack worn = gear.source(player);
        if (!worn.isEmpty()) {
            worn.set(Backpacks.LOCKED.get(), !Backpacks.locked(worn));
            gear.sync(player);
        }
    }

    /** Op: {@code /wflib <gear> wear|lock <players>} = the key / lock button for them. */
    static void onCommands(RegisterCommandsEvent e) {
        for (WornGear gear : WornGear.values()) {
            e.getDispatcher().register(Commands.literal("wflib").then(Commands.literal(gear.key)
                    .requires(s -> s.hasPermission(2))
                    .then(Commands.literal("wear").then(Commands.argument("players", EntityArgument.players())
                            .executes(c -> each(c, p -> toggleWorn(p, gear)))))
                    .then(Commands.literal("lock").then(Commands.argument("players", EntityArgument.players())
                            .executes(c -> each(c, p -> toggleLock(p, gear)))))));
        }
    }

    static void syncAll(Player player) {
        for (WornGear gear : WornGear.values()) {
            gear.sync(player);
        }
    }

    private static int each(CommandContext<CommandSourceStack> c, Consumer<ServerPlayer> action)
            throws CommandSyntaxException {
        var players = EntityArgument.getPlayers(c, "players");
        players.forEach(action);
        return players.size();
    }

    static void onStartTracking(PlayerEvent.StartTracking e) {
        if ((e.getTarget() instanceof ServerPlayer || e.getTarget() instanceof ArmorStand)
                && e.getTarget() instanceof LivingEntity target && e.getEntity() instanceof ServerPlayer viewer) {
            for (WornGear gear : WornGear.values()) {
                CustomPacketPayload p = new BackpackPackets.Worn(target.getId(), gear, Backpacks.shown(gear.worn(target)));
                PacketDistributor.sendToPlayer(viewer, p);
            }
        }
    }

    /** Player (unless keepInventory) or armour stand: worn gear dropped. */
    static void onDrops(LivingDropsEvent e) {
        LivingEntity wearer = e.getEntity();
        if (!(wearer instanceof ServerPlayer || wearer instanceof ArmorStand)
                || wearer instanceof ServerPlayer && wearer.level().getGameRules().getBoolean(GameRules.RULE_KEEPINVENTORY)) {
            return;
        }
        for (WornGear gear : WornGear.values()) {
            ItemStack worn = gear.worn(wearer);
            if (!worn.isEmpty()) {
                e.getDrops().add(new ItemEntity(wearer.level(), wearer.getX(), wearer.getEyeY() - 0.3, wearer.getZ(),
                        worn.copy()));
                wearer.setData(gear.worn, ItemStack.EMPTY);
            }
        }
    }

    /**
     * Armour stand, server: held gear -> stand (slot empty); empty hand -> worn gear back, outermost first (mask, carrier,
     * backpack) before vanilla's equipment slots.
     */
    static void onStandInteract(PlayerInteractEvent.EntityInteractSpecific e) {
        if (!(e.getTarget() instanceof ArmorStand stand) || e.getLevel().isClientSide || stand.isMarker()
                || e.getEntity().isSpectator()) {
            return;
        }
        ItemStack held = e.getItemStack();
        for (WornGear gear : new WornGear[]{WornGear.MASK, WornGear.CARRIER, WornGear.BACKPACK}) {
            ItemStack worn = gear.worn(stand);
            boolean offered = gear.fits(held) && worn.isEmpty();
            boolean put = offered && e.getEntity() instanceof ServerPlayer sp && fits(stand, gear, held, sp);
            if (offered && !put) {
                e.setCancellationResult(InteractionResult.FAIL);
                e.setCanceled(true);
                return;
            }
            boolean take = held.isEmpty() && !worn.isEmpty() && e.getHand() == InteractionHand.MAIN_HAND;
            if (put || take) {
                if (put) {
                    gear.setWorn(stand, held.copyWithCount(1));
                    held.consume(1, e.getEntity());
                } else {
                    e.getEntity().setItemInHand(e.getHand(), worn);
                    gear.setWorn(stand, ItemStack.EMPTY);
                }
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
                return;
            }
        }
    }

    /** Probe action: {@code viewer} opens {@code target}'s worn {@code gear}. */
    static boolean open(ServerPlayer viewer, Entity target, WornGear gear) {
        if (!(target instanceof ServerPlayer owner) || owner == viewer
                || owner.distanceTo(viewer) > Backpacks.VIEW_RANGE) {
            return false;
        }
        ItemStack worn = gear.source(owner);
        if (gear.container(owner).slots() == 0) {
            return false;
        }
        if (Backpacks.locked(worn)) {
            viewer.displayClientMessage(Component.translatable("wflib." + gear.key + ".locked"), true);
            return false;
        }
        int slots = gear.container(owner).slots();
        viewer.openMenu(new SimpleMenuProvider((id, inv, p) -> new BackpackMenu(id, inv, owner, gear, worn, slots),
                Component.translatable("wflib.backpack.of", owner.getDisplayName(), worn.getHoverName())), buf -> {
            buf.writeVarInt(owner.getId());
            buf.writeVarInt(gear.ordinal());
            buf.writeVarInt(slots);
        });
        return true;
    }
}
