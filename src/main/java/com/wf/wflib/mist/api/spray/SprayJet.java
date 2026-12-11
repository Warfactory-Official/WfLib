package com.wf.wflib.mist.api.spray;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Nozzle stream physics + hits of one fluid; per tick {@code v = v*drag - (0, gravity, 0)} after the move.
 *
 * @param speed     muzzle speed, blocks/tick
 * @param cloud     > 0 => each tick, entities within {@code cloud * intensity} are hit (gas); 0 = contact only
 * @param hit       null => the payload's {@code entities}/{@code blocks}
 */
public record SprayJet(float speed, float gravity, float airDrag, float waterDrag, int maxAge, double cloud,
                       @Nullable Hit hit) {

    /** Defaults = NTM chemthrower LIQUID / GAS. */
    public static final SprayJet LIQUID = new SprayJet(1F, 0.03F, 0.99F, 0.8F, 600, 0D, null);
    public static final SprayJet GAS = new SprayJet(1F, 0F, 0.95F, 1F, 60, 2.5D, null);

    /** Server-side. {@code intensity} = {@code 1 - age/maxAge}. */
    public interface Hit {
        /** Contact: the jet flies on. Cloud: once per tick per entity in reach. */
        void entity(ServerLevel level, SprayJetEntity jet, Entity target, double intensity);

        /** The jet is discarded after. */
        void block(ServerLevel level, SprayJetEntity jet, BlockHitResult hit);
    }

    public SprayJet withHit(Hit value) {
        return new SprayJet(speed, gravity, airDrag, waterDrag, maxAge, cloud, value);
    }
}
