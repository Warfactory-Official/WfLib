package com.wf.wflib.mist.api;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** What a fluid does when it hangs in the air as mist. */
public interface MistEffect {

    /**
     * Applied each server tick to a living entity standing in the gas.
     *
     * @param intensity concentration, {@code 0..1}
     */
    void affect(ServerLevel level, LivingEntity target, double intensity);

    /**
     * Each server tick of a release, at where it was released. Default: nothing.
     *
     * @param age ticks since the release
     */
    default void areaTick(ServerLevel level, Vec3 center, float radius, int age) {
    }

    /**
     * RGB of the gas. Default {@code -1} means "use the fluid's own render colour".
     */
    default int color() {
        return -1;
    }
}
