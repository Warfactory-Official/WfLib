package com.wf.wflib.world.reveal;

import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code wflib/world.toml} (per world). */
public final class RevealConfig {
    static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue REVEAL;

    static {
        var b = new ModConfigSpec.Builder();
        REVEAL = b.comment("Every player's map (JourneyMap) starts fully revealed over the world's land zone.",
                        "The picture is a one-time snapshot of the generated terrain (no trees or buildings);",
                        "places a player visits are still mapped live on top of it.")
                .define("revealMap", true);
        SPEC = b.build();
    }

    private RevealConfig() {}

    public static void register(ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, SPEC, "wflib/world.toml");
    }

    static boolean revealMap() {
        return REVEAL.get();
    }
}
