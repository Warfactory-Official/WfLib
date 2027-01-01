package com.wf.wflib.tree.api;

import java.util.Locale;

/** Woods WFLib adds; {@link #id()} prefixes every block and item id. */
public enum WFWood {
    PINE(0x5E7F4E),
    LARCH(0x86A24B),
    BEECH,
    MAPLE,
    HORNBEAM,
    POPLAR,
    WILLOW;

    private static final int BIOME = -1;

    private final int tint;

    WFWood() {
        this(BIOME);
    }

    WFWood(int tint) {
        this.tint = tint;
    }

    public String id() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Fixed leaf colour; false => biome foliage colour. */
    public boolean fixedTint() {
        return tint != BIOME;
    }

    /** RGB, only if {@link #fixedTint()}. */
    public int tint() {
        return tint;
    }
}
