package com.wf.wflib.respiration.api;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.platform.ids.Ids;

/** Built-in inhaled threat ids; any other id is a mod / pack threat, rated by filters the same way. */
public final class AirThreats {
    /** Smoke, dust, asbestos, coal. */
    public static final ResourceLocation PARTICLE = rl("particle");
    /** Irritant / industrial gases: tear gas, chlorine, monoxide. */
    public static final ResourceLocation GAS = rl("gas");
    /** Choking / blister warfare agents: phosgene, mustard. */
    public static final ResourceLocation BATTLE_GAS = rl("battle_gas");
    public static final ResourceLocation NERVE = rl("nerve");
    /** Inhaled share of the radiation dose ({@code RadiationConfig#inhaledShare}). */
    public static final ResourceLocation RADIATION = rl("radiation");

    private AirThreats() {
    }

    private static ResourceLocation rl(String path) {
        return Ids.of(WFLib.MODID, path);
    }
}
