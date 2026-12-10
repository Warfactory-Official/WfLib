package com.wf.wflib.hazard.api;

import com.wf.wflib.respiration.api.AirThreats;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public enum HazardClass {
    GAS_LUNG("hazard.gasChlorine", AirThreats.GAS),
    GAS_MONOXIDE("hazard.gasMonoxide", AirThreats.GAS),
    GAS_INERT("hazard.gasInert", AirThreats.GAS),
    PARTICLE_COARSE("hazard.particleCoarse", AirThreats.PARTICLE),
    PARTICLE_FINE("hazard.particleFine", AirThreats.PARTICLE),
    BACTERIA("hazard.bacteria", AirThreats.PARTICLE),
    GAS_BLISTERING("hazard.corrosive", AirThreats.BATTLE_GAS),
    SAND("hazard.sand", AirThreats.PARTICLE),
    LIGHT("hazard.light", null);

    public final String lang;
    /** Mask filter rating that counts; null = filters do not apply. */
    @Nullable
    public final ResourceLocation threat;

    HazardClass(String lang, @Nullable ResourceLocation threat) {
        this.lang = lang;
        this.threat = threat;
    }
}
