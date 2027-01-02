package com.wf.wflib.nameplate;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config, synced: the server decides what its players see. */
public final class NameplateConfig {
    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue RANGE;
    public static final ModConfigSpec.BooleanValue AIM;

    private NameplateConfig() {
    }

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Names over players who are not in the viewer's WarForge faction. Names of the own faction always show.");
        RANGE = b.comment("Blocks from the viewer's eyes; 0 = never.").defineInRange("range", 4.0, 0.0, 64.0);
        AIM = b.comment("Only while the crosshair is on the player, with no block in between.").define("aim", true);
        SPEC = b.build();
    }
}
