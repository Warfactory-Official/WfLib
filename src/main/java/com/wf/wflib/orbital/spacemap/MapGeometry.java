package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.api.OrbitElements;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Where entries are, their ground tracks and contact windows, from the same elements the server flies. */
public final class MapGeometry {

    private MapGeometry() {
    }

    /** North-up flat map: world {@code (centreX, centreZ)} in the middle of the box, {@code bpp} blocks a unit. */
    public record Projection(double centreX, double centreZ, double bpp, float left, float top, float width,
                             float height) {

        public float screenX(double x) {
            return (float) (left + width / 2 + (x - centreX) / bpp);
        }

        public float screenY(double z) {
            return (float) (top + height / 2 + (z - centreZ) / bpp);
        }

        public double worldX(double sx) {
            return centreX + (sx - left - width / 2) * bpp;
        }

        public double worldZ(double sy) {
            return centreZ + (sy - top - height / 2) * bpp;
        }
    }

    /** New centre that keeps the world point under {@code (sx, sy)} still while the scale becomes {@code bpp}. */
    public static double[] zoomAt(Projection p, double sx, double sy, double bpp) {
        double x = p.worldX(sx);
        double z = p.worldZ(sy);
        return new double[]{x - (x - p.centreX) * bpp / p.bpp, z - (z - p.centreZ) * bpp / p.bpp};
    }

    public static OrbitElements elements(MapEntry.Orbit o) {
        return new OrbitElements(o.epoch(), o.altitude(), o.trackX(), o.trackZ(), o.heading(), o.phase(),
                o.period(), o.drift());
    }

    /** Sub-satellite point at a fractional tick. */
    public static Vec3 position(Ground ground, MapEntry.Orbit o, OrbitElements elements, long tick, float partial) {
        if (o.parked()) {
            return Levels.vec(o.parkX(), o.altitude(), o.parkZ());
        }
        Vec3 a = elements.at(ground, tick);
        Vec3 b = elements.at(ground, tick + 1);
        double limit = 2 * elements.groundSpeed();
        return ground.seen(a, b).distanceToSqr(a) <= limit * limit ? a.lerp(ground.seen(a, b), partial) : a;
    }

    /** Ground track of revolution {@code pass} as x, z runs; a jump (face edge) starts a new run. */
    public static List<double[]> track(Ground ground, OrbitElements elements, long pass, int samples) {
        double start = elements.epoch() + (pass - elements.phase()) * elements.periodTicks();
        double step = elements.periodTicks() / samples;
        double limit = 3 * OrbitElements.TRACK_LENGTH / samples;
        List<double[]> runs = new ArrayList<>();
        double[] run = new double[(samples + 1) * 2];
        int n = 0;
        for (int i = 0; i <= samples; i++) {
            long tick = i == 0 ? (long) Math.ceil(start)
                    : i == samples ? (long) Math.ceil(start + elements.periodTicks()) - 1
                    : Math.round(start + i * step);
            Vec3 at = elements.at(ground, tick);
            if (n > 0 && Math.hypot(at.x - run[n - 2], at.z - run[n - 1]) > limit) {
                runs.add(java.util.Arrays.copyOf(run, n));
                n = 0;
            }
            run[n++] = at.x;
            run[n++] = at.z;
        }
        runs.add(java.util.Arrays.copyOf(run, n));
        return runs;
    }

    /** {@code start}: ticks from now, 0 = in contact; {@code length}: -1 = beyond the horizon. */
    public record Window(int start, int length) {
    }

    /**
     * Next time a ground station is within {@code range} of the sub-satellite point. Geometry alone: jamming and
     * relays are the server's.
     *
     * @param stations x, z pairs
     */
    @Nullable
    public static Window contact(Ground ground, MapEntry.Orbit o, OrbitElements elements, double[] stations,
                                 double range, long now, int horizon, int step) {
        int start = -1;
        for (int t = 0; t <= horizon; t += step) {
            Vec3 at = o.parked() ? Levels.vec(o.parkX(), 0, o.parkZ()) : elements.at(ground, now + t);
            boolean in = false;
            for (int i = 0; i < stations.length && !in; i += 2) {
                in = ground.horizontalSq(at.x, at.z, stations[i], stations[i + 1]) <= range * range;
            }
            if (in && start < 0) {
                start = t;
            } else if (!in && start >= 0) {
                return new Window(start, t - start);
            }
            if (o.parked() && !in) {
                return null;
            }
        }
        return start < 0 ? null : new Window(start, -1);
    }
}
