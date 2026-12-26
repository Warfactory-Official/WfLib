package com.wf.wflib.fire;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code wflib/fire.toml}: immutable snapshot, rebuilt on every load. */
public final class FireConfig {
    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.BooleanValue MELT_BLOCKS;
    private static final ModConfigSpec.DoubleValue MELT_TIME_SCALE;

    public record Snapshot(boolean meltBlocks, float meltTimeScale) {
    }

    private static volatile Snapshot snapshot = new Snapshot(true, 1.0f);

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Fire.").push("fire");
        MELT_BLOCKS = b
                .comment("Fire hotter than a metal block's melting point turns it into molten metal, which runs and",
                        "sets as slag. Claims are respected.")
                .define("meltBlocks", true);
        MELT_TIME_SCALE = b
                .comment("x the time every block withstands the heat.")
                .defineInRange("meltTimeScale", 1.0, 0.01, 1000.0);
        b.pop();
        SPEC = b.build();
    }

    private FireConfig() {
    }

    public static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC && !(event instanceof ModConfigEvent.Unloading)) {
            snapshot = new Snapshot(MELT_BLOCKS.get(), MELT_TIME_SCALE.get().floatValue());
        }
    }

    public static Snapshot snapshot() {
        return snapshot;
    }
}
