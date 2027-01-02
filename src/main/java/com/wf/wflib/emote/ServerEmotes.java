package com.wf.wflib.emote;

import com.mojang.logging.LogUtils;
import com.wf.ahf.stance.AhfStance;
import com.wf.ahf.stance.Posture;
import com.wf.wflib.packs.api.PackException;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Predicate;

/** The server's packs are the only ones: clients get them on join and after a reload. Server thread. */
public final class ServerEmotes {
    private static final Logger LOGGER = LogUtils.getLogger();
    /** Ticks between two starts a client may ask for. */
    private static final int COOLDOWN = 10;
    /** Blocks from where it began: pushed, teleported. */
    private static final double MAX_DRIFT = 0.6;

    private record Playing(ServerPlayer player, ResourceLocation id, Vec3 at, long since) {
    }

    private static Map<ResourceLocation, Emote> emotes = Map.of();
    private static final Map<UUID, Playing> PLAYING = new HashMap<>();
    private static final Map<UUID, Long> ASKED = new HashMap<>();
    private static final Map<UUID, Queue<Emote>> PENDING = new HashMap<>();
    private static long ticks;

    private ServerEmotes() {
    }

    /** Broken packs => the ones before stay. */
    static void load(PackHost host) {
        try {
            host.rescan();
            emotes = read(host, BuiltInRegistries.ITEM::containsKey);
        } catch (PackException e) {
            LOGGER.error("Emotes not loaded", e);
        }
    }

    static Map<ResourceLocation, Emote> read(PackHost host, Predicate<ResourceLocation> items) {
        Map<ResourceLocation, Emote> found = new TreeMap<>();
        List<String> problems = new ArrayList<>();
        host.defs("emote").forEach((id, def) -> {
            Path glb = def.pack().root().resolve(host.spec().manifestKey()).resolve(id.getNamespace()).resolve("emote")
                    .resolve(id.getPath() + ".glb");
            try {
                found.put(id, Emote.read(id, def.json(), Files.readAllBytes(glb), items));
            } catch (Exception e) {
                problems.add(def.pack().id() + ": " + id + ": " + e);
            }
        });
        if (!problems.isEmpty()) {
            throw host.failure(problems);
        }
        return found;
    }

    static void clear() {
        EmotePlayback.SERVER.clear();
        PLAYING.clear();
        ASKED.clear();
        PENDING.clear();
    }

    static void sync(ServerPlayer player) {
        // Flashback's recorded players have no channels.
        if (player.connection.hasChannel(EmotePackets.Reset.TYPE)) {
            PacketDistributor.sendToPlayer(player, new EmotePackets.Reset());
            PENDING.put(player.getUUID(), new ArrayDeque<>(emotes.values()));
        }
    }

    static void ask(ServerPlayer player, ResourceLocation id) {
        Long before = ASKED.get(player.getUUID());
        if (before == null || ticks - before >= COOLDOWN) {
            ASKED.put(player.getUUID(), ticks);
            play(player, id);
        }
    }

    public static boolean play(ServerPlayer player, ResourceLocation id) {
        Emote emote = emotes.get(id);
        if (emote == null || !free(player)) {
            return false;
        }
        EmotePlayback.SERVER.play(player.getId(), emote, 0);
        PLAYING.put(player.getUUID(), new Playing(player, id, player.position(), ticks));
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new EmotePackets.State(player.getId(), Optional.of(id), 0));
        return true;
    }

    public static void stop(ServerPlayer player) {
        if (PLAYING.remove(player.getUUID()) != null) {
            end(player);
        }
    }

    private static void end(ServerPlayer player) {
        EmotePlayback.SERVER.stop(player.getId());
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(player, new EmotePackets.State(player.getId(), Optional.empty(), 0));
    }

    public static @Nullable ResourceLocation playing(ServerPlayer player) {
        Playing playing = PLAYING.get(player.getUUID());
        return playing == null ? null : playing.id;
    }

    static void track(ServerPlayer viewer, Entity seen) {
        if (seen instanceof ServerPlayer player && PLAYING.get(player.getUUID()) instanceof Playing playing) {
            PacketDistributor.sendToPlayer(viewer, new EmotePackets.State(player.getId(), Optional.of(playing.id),
                    Math.max((int) (ticks - playing.since), 1)));
        }
    }

    static void forget(ServerPlayer player) {
        EmotePlayback.SERVER.drop(player.getId());
        PLAYING.remove(player.getUUID());
        ASKED.remove(player.getUUID());
        PENDING.remove(player.getUUID());
    }

    /** Standing on the ground with nothing else owning the body. */
    private static boolean free(ServerPlayer p) {
        return p.isAlive() && !p.isSpectator() && p.onGround() && !p.isPassenger() && !p.isCrouching() && !p.isInWater()
                && p.hurtTime == 0 && p.getPose() == Pose.STANDING && AhfStance.posture(p) == Posture.STAND && !Ragdolls.active(p);
    }

    static void tick(MinecraftServer server) {
        ticks++;
        EmotePlayback.SERVER.tick();
        PLAYING.values().removeIf(playing -> {
            ServerPlayer p = playing.player;
            boolean stays = free(p) && p.position().distanceToSqr(playing.at) < MAX_DRIFT * MAX_DRIFT
                    && !EmotePlayback.SERVER.finished(p.getId());
            if (!stays) {
                end(p);
            }
            return !stays;
        });
        PENDING.entrySet().removeIf(entry -> {
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            Emote next = player == null ? null : entry.getValue().poll();
            if (next != null) {
                PacketDistributor.sendToPlayer(player, new EmotePackets.Offer(next.id(), next.name(), next.icon(),
                        next.fadeIn(), next.fadeOut(), next.locked(), next.glb()));
            }
            return next == null;
        });
    }
}
