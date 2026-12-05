package com.wf.wflib.recoil.api;

/** One drawn {@link RecoilRing} channel: weights through {@code kernel} x {@code gain}, clamped {@code +- max}. */
public record RecoilResponse(float gain, Kernel kernel, float max) {
    public sealed interface Kernel {
    }

    /** {@link RecoilRing#spring}. */
    public record Spring(float omega, float zeta) implements Kernel {
    }

    /** {@link RecoilRing#pulse}. */
    public record Pulse(float attack, float decay) implements Kernel {
    }

    public float at(RecoilRing ring, double now, int channel) {
        float v = switch (kernel) {
            case Spring s -> ring.spring(now, channel, s.omega(), s.zeta());
            case Pulse p -> ring.pulse(now, channel, p.attack(), p.decay());
        };
        return Math.clamp(gain * v, -max, max);
    }

    public RecoilResponse withGain(float gain, float max) {
        return new RecoilResponse(gain, kernel, max);
    }
}
