package com.wf.wflib.damage.api;

import java.util.Locale;

/** What a kinetic round's penetrating core is made of; armour rows scale their {@code rating} per class. */
public enum Core {
    /** Lead or mild-steel: no hardened penetrator. */
    SOFT(0.0f),
    /** Hollow / soft-nosed: opens in flesh, flattens on armour. */
    EXPANDING(0.0f, 1.35f),
    /** Steel tip or penetrator in a lead-antimony body (M855, 7.62x39 PS, M80A1). TODO pierceDr estimate. */
    TIP(0.05f),
    /** Hardened steel core (AP). pierceDr = NTM AP's. */
    HARD(0.15f),
    /** Tungsten carbide / tungsten alloy penetrator. pierceDr = NTM DU's. */
    TUNGSTEN(0.25f);

    private final float pierceDr;
    private final float fleshFactor;

    Core(float pierceDr) {
        this(pierceDr, 1.0f);
    }

    Core(float pierceDr, float fleshFactor) {
        this.pierceDr = pierceDr;
        this.fleshFactor = fleshFactor;
    }

    /** Pierce DR vs unrated armour when the hit states no pierce. */
    public float pierceDr() {
        return pierceDr;
    }

    /** Share of the hit's damage owed to expansion in flesh: armour meets {@code damage / fleshFactor}. Tuning guess. */
    public float fleshFactor() {
        return fleshFactor;
    }

    public static Core parse(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown core '" + name + "', expected soft|expanding|tip|hard|tungsten");
        }
    }
}
