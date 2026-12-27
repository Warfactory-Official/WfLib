package com.wf.wflib.flag.client;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class FlagClientConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue WARFORGE_CLOTH;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        WARFORGE_CLOTH = b.comment("Draw the flags on WarForge's claim and FOB poles with this mod's moving cloth.",
                "Off: WarForge's own flags.").define("warforgeCloth", true);
        SPEC = b.build();
    }

    private FlagClientConfig() {
    }

    public static boolean warforgeCloth() {
        return SPEC.isLoaded() && WARFORGE_CLOTH.get();
    }
}
