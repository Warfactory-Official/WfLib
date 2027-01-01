package com.wf.wflib.mist.api;

import com.wf.wflib.core.api.HitRouter;
import net.minecraft.core.BlockPos;

import com.wf.wflib.platform.world.Levels;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Drives {@link MistEffect#areaTick} for live releases. */
public final class MistReleases {
    private record Release(MistEffect effect, Vec3 center, float radius, long start, long end) {
    }

    private static final Map<ServerLevel, ConcurrentLinkedQueue<Release>> LIVE = new WeakHashMap<>();

    private MistReleases() {
    }

    private static synchronized ConcurrentLinkedQueue<Release> of(ServerLevel level) {
        return LIVE.computeIfAbsent(level, key -> new ConcurrentLinkedQueue<>());
    }

    static void add(ServerLevel level, Fluid fluid, Vec3 center, float radius, int duration) {
        MistEffect effect = MistEffects.get(fluid);
        if (effect != null) {
            long now = Levels.time(level);
            of(level).add(new Release(effect, center, radius, now, now + duration));
        }
    }

    public static void tick(ServerLevel level) {
        long now = Levels.time(level);
        of(level).removeIf(release -> {
            if (now >= release.end) {
                return true;
            }
            HitRouter.lease(level, BlockPos.containing(release.center),
                    () -> release.effect.areaTick(level, release.center, release.radius, (int) (now - release.start)));
            return false;
        });
    }
}
