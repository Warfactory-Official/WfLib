package com.wf.wflib.mist.api.spray;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Nozzle stream physics of one parcel; per tick {@code v = v*drag - (0, gravity, 0)} after the move. Contact radius
 * {@code max(0, radius + growth*age)}.
 *
 * @param speed   muzzle speed, blocks/tick
 * @param surface block contact
 * @param solid   first entity contact ends the parcel; else it flies on through
 * @param hit     null => the payload's {@code entities}/{@code blocks} + burning parcel fire; else all contact effects
 */
public record SprayJet(float speed, float gravity, float airDrag, float waterDrag, int maxAge, float radius,
                       float growth, Surface surface, boolean solid, @Nullable Hit hit) {

    public enum Surface {
        /** Block contact ends the parcel. */
        STOP,
        /** Velocity loses its normal component and part of the rest; the parcel runs along the surface. */
        SLIDE
    }

    /** NTM chemthrower LIQUID (contact inflate 0.3), spreading. */
    public static final SprayJet LIQUID = new SprayJet(1F, 0.03F, 0.99F, 0.8F, 600, 0.3F, 0.005F, Surface.STOP,
            false, null);
    /** NTM chemthrower GAS: reach {@code 2.5 * (1 - age/maxAge)}. */
    public static final SprayJet GAS = new SprayJet(1F, 0F, 0.95F, 1F, 60, 2.5F, -2.5F / 60, Surface.STOP, false,
            null);

    /** Server-side. Contact = per target at most once per stream per tick. */
    public interface Hit {
        void entity(ServerLevel level, SprayContact at, Entity target);

        /** {@link Surface#STOP} => the parcel ends after. */
        void block(ServerLevel level, SprayContact at, BlockHitResult hit);
    }

    public float radius(int age) {
        return Math.max(0F, radius + growth * age);
    }

    public SprayJet withHit(Hit value) {
        return new SprayJet(speed, gravity, airDrag, waterDrag, maxAge, radius, growth, surface, solid, value);
    }
}
