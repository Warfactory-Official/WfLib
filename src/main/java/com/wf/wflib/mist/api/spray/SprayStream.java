package com.wf.wflib.mist.api.spray;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/**
 * One nozzle of {@code owner}: the dose ledger's key ({@code owner id, nozzle}). Owner + owner's root vehicle never hit.
 *
 * @param jet   {@link SprayJets} id; null => {@link SprayJets#of} the fluid
 * @param lit   parcels leave burning (pilot flame)
 * @param extra runs after the jet's / payload's contact; server only
 */
public record SprayStream(Entity owner, int nozzle, @Nullable ResourceLocation jet, boolean lit,
                          @Nullable SprayJet.Hit extra) {

    public static SprayStream of(Entity owner) {
        return new SprayStream(owner, 0, null, false, null);
    }

    public long key() {
        return (long) owner.getId() << 8 | nozzle & 0xFF;
    }
}
