package com.wf.wflib.damage.api;

import java.util.Locale;

/** What a kinetic round's penetrating core is made of; armour rows scale their {@code rating} per class. */
public enum Core {
    /** Lead or mild-steel: no hardened penetrator. */
    SOFT,
    /** Steel tip or penetrator in a lead-antimony body (M855, 7.62x39 PS, M80A1). */
    TIP,
    /** Hardened steel core (AP). */
    HARD,
    /** Tungsten carbide / tungsten alloy penetrator. */
    TUNGSTEN;

    public static Core parse(String name) {
        try {
            return valueOf(name.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("unknown core '" + name + "', expected soft|tip|hard|tungsten");
        }
    }
}
