package com.wf.wflib.mist.api.spray;

import com.wf.wflib.core.api.WFRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

/** Named jets (both sides: clients replay the physics), for streams whose physics is not the fluid's. */
public final class SprayJets {

    private static final WFRegistry<SprayJet> JETS = WFRegistry.create("mist", "spray jets");

    private SprayJets() {
    }

    public static SprayJet register(ResourceLocation id, SprayJet jet) {
        return JETS.register(id, jet);
    }

    public static SprayJet require(ResourceLocation id) {
        return JETS.require(id);
    }

    /** {@code id}, else the fluid's: payload jet, else {@link SprayJet#GAS}/{@link SprayJet#LIQUID}. */
    public static SprayJet of(@Nullable ResourceLocation id, Fluid fluid) {
        return id != null ? JETS.require(id) : of(fluid);
    }

    public static SprayJet of(Fluid fluid) {
        SprayPayload payload = SprayPayloads.get(fluid);
        if (payload != null && payload.jet() != null) {
            return payload.jet();
        }
        return Sprays.isGas(fluid) ? SprayJet.GAS : SprayJet.LIQUID;
    }
}
