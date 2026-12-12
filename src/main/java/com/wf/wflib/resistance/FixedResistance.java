package com.wf.wflib.resistance;

/** Duck of {@code Block} and {@code Fluid}: fixed => location-sensitive hook and overridden getters bypassed. */
public interface FixedResistance {
    boolean wflib$fixed();

    float wflib$resistance();

    void wflib$fix(float resistance);
}
