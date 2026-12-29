package com.wf.wflib.world.client.editor;

import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.client.PlanetGlobe;

/**
 * A layer's multiplier as light on the globe, from its least on the planet (0) to its most (1): the same everywhere =>
 * nothing lit. The range is looked up with the first question, off the render thread.
 */
final class LayerGlow implements PlanetGlobe.Amount {

    /** About 700 blocks apart on a planet of 40,000 a face. */
    private static final int SAMPLES = 20_000;

    private final PlanetShape planet;
    private final PlanetGlobe.Amount layer;
    private volatile double[] range;

    LayerGlow(PlanetShape planet, PlanetGlobe.Amount layer) {
        this.planet = planet;
        this.layer = layer;
    }

    @Override
    public double at(int x, int z) {
        double[] r = range();
        double v = layer.at(x, z);
        // Something too small for the samples lies outside of the range.
        return v <= r[0] ? 0 : v >= r[1] ? 1 : (v - r[0]) / (r[1] - r[0]);
    }

    private double[] range() {
        if (range == null) {
            synchronized (this) {
                if (range == null) {
                    range = look();
                }
            }
        }
        return range;
    }

    /** Places spread evenly over the ball. */
    private double[] look() {
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY, turn = Math.PI * (3 - Math.sqrt(5));
        for (int i = 0; i < SAMPLES; i++) {
            double y = 1 - (2 * i + 1.0) / SAMPLES, r = Math.sqrt(1 - y * y);
            double[] at = planet.column(new double[] { Math.cos(i * turn) * r, y, Math.sin(i * turn) * r });
            double v = layer.at((int) Math.floor(at[0]), (int) Math.floor(at[1]));
            lo = Math.min(lo, v);
            hi = Math.max(hi, v);
        }
        return new double[] { lo, hi };
    }
}
