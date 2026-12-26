package com.wf.wflib.drone.api;

import com.wf.wflib.recon.api.ReconOwners;
import com.wf.wflib.recon.api.TelemetryLink;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Loaded {@link DroneDispatcher}s per level. */
public final class DroneDispatchers {

    private static final Map<Level, Set<DroneDispatcher>> LOADED = new ConcurrentHashMap<>();

    private DroneDispatchers() {
    }

    public static void add(ServerLevel level, DroneDispatcher dispatcher) {
        LOADED.computeIfAbsent(level, k -> ConcurrentHashMap.newKeySet()).add(dispatcher);
    }

    public static void remove(Level level, DroneDispatcher dispatcher) {
        Set<DroneDispatcher> set = LOADED.get(level);
        if (set != null) {
            set.remove(dispatcher);
        }
    }

    @SubscribeEvent
    public static void onUnload(LevelEvent.Unload event) {
        LOADED.remove((Level) event.getLevel());
    }

    @Nullable
    static DroneDispatcher at(ServerLevel level, BlockPos pos) {
        for (DroneDispatcher d : LOADED.getOrDefault(level, Set.of())) {
            if (d.dispatchPos().equals(pos)) {
                return d;
            }
        }
        return null;
    }

    /** Nearest in the player's level that {@link #permits} them; null = none. */
    @Nullable
    public static DroneDispatcher nearest(ServerPlayer player) {
        Set<DroneDispatcher> set = LOADED.get(player.serverLevel());
        if (set == null) {
            return null;
        }
        UUID side = ReconOwners.owningEntity(player);
        DroneDispatcher best = null;
        double bestSq = Double.MAX_VALUE;
        for (DroneDispatcher d : set) {
            double sq = d.dispatchPos().distToCenterSqr(player.position());
            if (sq < bestSq && permits(side, d)) {
                best = d;
                bestSq = sq;
            }
        }
        return best;
    }

    /** Loaded in {@code level}, any side. */
    public static Set<DroneDispatcher> loaded(ServerLevel level) {
        return LOADED.getOrDefault(level, Set.of());
    }

    /** Unclaimed, same side or WarForge allies. */
    public static boolean permits(@Nullable UUID playerSide, DroneDispatcher dispatcher) {
        return permits(playerSide, dispatcher.side());
    }

    public static boolean permits(@Nullable UUID playerSide, @Nullable UUID own) {
        return own == null || own.equals(playerSide) || TelemetryLink.allied(playerSide, own);
    }
}
