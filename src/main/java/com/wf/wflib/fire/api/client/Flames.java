package com.wf.wflib.fire.api.client;

import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.client.InstancedFlameEffect;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Flames of a {@link FireType} from any moving source. Client thread. */
public final class Flames {
    private Flames() {
    }

    public interface Source {
        /** false => no new flames; the effect ends with its last one. */
        boolean alive();

        /** Once a tick, at most the {@code perTick} given to {@link #spawn}. */
        void emit(Sink sink);
    }

    @FunctionalInterface
    public interface Sink {
        /** Velocity b/s, life s, size blocks. */
        void flame(double x, double y, double z, double vx, double vy, double vz, float life, float size);
    }

    /** @return false = no instancing here, nothing spawned */
    public static boolean spawn(Level level, FireType type, Vec3 origin, int perTick, Source source) {
        if (!FlywheelEffectManager.isAvailable(level)) {
            return false;
        }
        FlywheelEffectManager.spawn(new InstancedFlameEffect(level, type, origin, perTick, source));
        return true;
    }
}
