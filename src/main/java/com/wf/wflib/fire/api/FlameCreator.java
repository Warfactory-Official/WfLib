package com.wf.wflib.fire.api;

import com.wf.wflib.particle.api.FireFlameOptions;
import com.wf.wflib.particle.api.WFParticles;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

public final class FlameCreator {

    private FlameCreator() {
    }

    public static void compose(Level level, double x, double y, double z, FireType type) {
        if (level instanceof ServerLevel server) {
            server.sendParticles(particleFor(type), x, y, z, 1, 0.0, 0.0, 0.0, 0.0);
        }
    }

    public static void composeClient(Level level, double x, double y, double z, FireType type) {
        if (level.isClientSide) {
            level.addParticle(particleFor(type), x, y, z, 0.0, 0.0, 0.0);
        }
    }

    private static ParticleOptions particleFor(FireType type) {
        FireType.Look look = type.look;
        return look.stock() ? WFParticles.FLAME.get() : new FireFlameOptions(look.tint(), look.glow());
    }
}
