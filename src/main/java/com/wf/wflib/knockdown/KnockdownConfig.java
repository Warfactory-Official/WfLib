package com.wf.wflib.knockdown;

import net.neoforged.neoforge.common.ModConfigSpec;

public final class KnockdownConfig {

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.DoubleValue FALL_BLOCKS;

    private KnockdownConfig() {
    }

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        FALL_BLOCKS = b.comment("Landing from a fall longer than this many blocks knocks a player down; 0 = never. Soft blocks (hay, slime) shorten the fall.")
                .defineInRange("fallBlocks", 10.0, 0.0, 1024.0);
        SPEC = b.build();
    }
}
