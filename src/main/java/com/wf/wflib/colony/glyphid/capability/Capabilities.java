package com.wf.wflib.colony.glyphid.capability;

import com.wf.wflib.colony.api.capability.GlyphidCapabilities;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.platform.ids.Ids;

/** WFLib's built-in capabilities. */
public final class Capabilities {

    public static final DigCapability DIG = GlyphidCapabilities.register(new DigCapability());
    public static final LeapCapability LEAP = GlyphidCapabilities.register(new LeapCapability());
    public static final SlamCapability SLAM = GlyphidCapabilities.register(new SlamCapability());
    public static final BreathCapability BREATH = GlyphidCapabilities.register(new BreathCapability());
    public static final DeathMistCapability DEATH_MIST = GlyphidCapabilities.register(new DeathMistCapability());
    public static final BombardCapability BOMBARD = GlyphidCapabilities.register(new BombardCapability());
    public static final DetonateCapability DETONATE = GlyphidCapabilities.register(new DetonateCapability());
    public static final BroodCapability BROOD = GlyphidCapabilities.register(new BroodCapability());
    public static final FoundNestCapability FOUND_NEST = GlyphidCapabilities.register(new FoundNestCapability());
    public static final VenomCapability VENOM = GlyphidCapabilities.register(new VenomCapability());

    private Capabilities() {
    }

    /** Class load = registration. */
    public static void init() {
    }

    static ResourceLocation id(String path) {
        return Ids.of(WFLib.MODID, path);
    }
}
