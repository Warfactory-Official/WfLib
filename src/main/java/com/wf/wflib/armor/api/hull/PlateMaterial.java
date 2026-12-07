package com.wf.wflib.armor.api.hull;

import com.wf.wflib.armor.api.CoreFactors;

/**
 * Per-mm armour value of a plate material vs one mm of RHA. {@code ce}: shaped charges; {@code hesh}: transmission
 * fraction of a squash-head blast; {@code spall}: spall cone/count scale; {@code brittle}: wears per plate and
 * records chips ({@link PlateWear}), not per hull region. {@code cores}: kinetic cost multiplier per round
 * {@link com.wf.wflib.damage.api.Core}.
 */
public record PlateMaterial(String id, float ke, float ce, float hesh, float spall, boolean brittle,
                            CoreFactors cores) {

    public PlateMaterial(String id, float ke, float ce, float hesh, float spall) {
        this(id, ke, ce, hesh, spall, false);
    }

    public PlateMaterial(String id, float ke, float ce, float hesh, float spall, boolean brittle) {
        this(id, ke, ce, hesh, spall, brittle, CoreFactors.NONE);
    }

    public PlateMaterial {
        if (cores == null) {
            throw new IllegalArgumentException("plate material " + id + ": cores");
        }
        if (id == null || id.isEmpty()) {
            throw new IllegalArgumentException("plate material needs an id");
        }
        if (!(ke >= 0) || !(ce >= 0) || !(hesh >= 0) || !(spall >= 0)) {
            throw new IllegalArgumentException("plate material " + id + ": negative or NaN factor");
        }
    }
}
