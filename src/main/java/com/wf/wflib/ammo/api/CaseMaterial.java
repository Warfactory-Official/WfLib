package com.wf.wflib.ammo.api;

/** Cartridge case look; {@code rgb} = model colour. */
public enum CaseMaterial {
    BRASS("brass", 0xC8A24A),
    STEEL("steel", 0x5F6B55),
    /** Brown lacquer (5.45x39, 7.62x39). */
    LACQUERED_STEEL("lacquered_steel", 0x6A5230),
    COPPER_WASHED_STEEL("copper_washed_steel", 0xA9693F),
    ALUMINIUM("aluminium", 0xB9BDC2),
    POLYMER("polymer", 0xB02020),
    COMBUSTIBLE("combustible", 0x9C8B6A),
    NONE("none", 0);

    public final String key;
    public final int rgb;

    CaseMaterial(String key, int rgb) {
        this.key = key;
        this.rgb = rgb;
    }

    public boolean steel() {
        return this == STEEL || this == LACQUERED_STEEL || this == COPPER_WASHED_STEEL;
    }

    public static CaseMaterial byKey(String key) {
        for (CaseMaterial m : values()) {
            if (m.key.equals(key)) {
                return m;
            }
        }
        throw new IllegalArgumentException("case material '" + key
                + "' not one of brass, steel, lacquered_steel, copper_washed_steel, aluminium, polymer,"
                + " combustible, none");
    }
}
