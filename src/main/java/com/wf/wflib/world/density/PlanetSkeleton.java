package com.wf.wflib.world.density;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.wf.wflib.platform.nbt.Codecs;
import com.wf.wflib.world.api.PlanetFunction;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.density.ContinentSkeleton.Continent;
import com.wf.wflib.world.density.ContinentSkeleton.Disc;

import net.minecraft.util.KeyDispatchDataCodec;
import net.minecraft.world.level.levelgen.DensityFunction;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * {@code wflib:planet_skeleton}: {@link ContinentSkeleton} on a planet. Discs = caps, centre as a level column, radius in
 * blocks along the ground. Warp = a 3D offset in blocks (one frame for all faces: a 2D one tears at cube edges). Off a
 * planet: open sea.
 */
public record PlanetSkeleton(List<Continent> continents, DensityFunction warpX, DensityFunction warpY,
        DensityFunction warpZ) implements PlanetFunction {

    public static final MapCodec<PlanetSkeleton> DATA_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Codecs.list(Continent.CODEC).fieldOf("continents").forGetter(PlanetSkeleton::continents),
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("warp_x").forGetter(PlanetSkeleton::warpX),
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("warp_y").forGetter(PlanetSkeleton::warpY),
            DensityFunction.HOLDER_HELPER_CODEC.fieldOf("warp_z").forGetter(PlanetSkeleton::warpZ))
            .apply(i, PlanetSkeleton::new));

    public static final KeyDispatchDataCodec<PlanetSkeleton> CODEC = KeyDispatchDataCodec.of(DATA_CODEC);

    @Override
    public DensityFunction on(PlanetShape planet) {
        return new Bound(this, planet, null);
    }

    @Override
    public double compute(FunctionContext ctx) {
        return maxValue();
    }

    @Override
    public void fillArray(double[] values, ContextProvider provider) {
        provider.fillAllDirectly(values, this);
    }

    @Override
    public DensityFunction mapAll(Visitor visitor) {
        return visitor.apply(new PlanetSkeleton(continents, warpX.mapAll(visitor), warpY.mapAll(visitor),
                warpZ.mapAll(visitor)));
    }

    @Override
    public double minValue() {
        return continents.stream().mapToDouble(Continent::lo).min().orElse(0.0);
    }

    @Override
    public double maxValue() {
        return continents.stream().mapToDouble(Continent::hi).min().orElse(0.0);
    }

    @Override
    public KeyDispatchDataCodec<? extends DensityFunction> codec() {
        return CODEC;
    }

    /** Cap centres as directions; radii as given. */
    private record Caps(double[] at, double[] r) {

        static Caps of(List<Disc> discs, PlanetShape planet) {
            double[] at = new double[discs.size() * 3], r = new double[discs.size()];
            for (int i = 0; i < r.length; i++) {
                double[] d = planet.direction(discs.get(i).x(), discs.get(i).z());
                System.arraycopy(d, 0, at, i * 3, 3);
                r[i] = discs.get(i).r();
            }
            return new Caps(at, r);
        }

        double sdf(int i, double x, double y, double z, double radius) {
            double dx = x - at[3 * i], dy = y - at[3 * i + 1], dz = z - at[3 * i + 2];
            return 2.0 * radius * Math.asin(Math.min(1.0, 0.5 * Math.sqrt(dx * dx + dy * dy + dz * dz))) - r[i];
        }

        /** Smallest distance to a rim, inside negative. */
        double nearest(double x, double y, double z, double radius) {
            double s = Double.POSITIVE_INFINITY;
            for (int i = 0; i < r.length; i++) {
                s = Math.min(s, sdf(i, x, y, z, radius));
            }
            return s;
        }
    }

    private record Placed(Caps solids, Caps bites, Caps bound, double scale, double cull, double far) {}

    /** Equality by content: the terrain graph inlines hundreds of copies that NoiseChunk's memo has to share. */
    private static final class Bound implements PlanetFunction {

        private final PlanetSkeleton of;
        private final PlanetShape planet;
        private final List<Placed> placed;
        private final int hash;

        Bound(PlanetSkeleton of, PlanetShape planet, @Nullable List<Placed> placed) {
            this.of = of;
            this.planet = planet;
            this.placed = placed != null ? placed : of.continents.stream().map(c -> new Placed(Caps.of(c.solids(), planet),
                    Caps.of(c.bites(), planet), Caps.of(List.of(c.bound()), planet), c.scale(), c.cull(), c.far()))
                    .toList();
            this.hash = of.hashCode();
        }

        @Override
        public DensityFunction on(PlanetShape shape) {
            return shape == planet ? this : new Bound(of, shape, null);
        }

        @Override
        public double compute(FunctionContext ctx) {
            double[] d = planet.direction(ctx.blockX(), ctx.blockZ());
            double radius = planet.radius();
            double x = d[0] + of.warpX.compute(ctx) / radius;
            double y = d[1] + of.warpY.compute(ctx) / radius;
            double z = d[2] + of.warpZ.compute(ctx) / radius;
            double n = 1.0 / Math.sqrt(x * x + y * y + z * z);
            x *= n;
            y *= n;
            z *= n;
            double out = Double.POSITIVE_INFINITY;
            for (Placed p : placed) {
                double u = p.far;
                if (p.bound.sdf(0, x, y, z, radius) < p.cull) {
                    double s = p.solids.nearest(x, y, z, radius);
                    if (p.bites.r.length > 0) {
                        s = Math.max(s, -p.bites.nearest(x, y, z, radius));
                    }
                    u = s * p.scale + 1.0;
                }
                out = Math.min(out, u);
            }
            return out;
        }

        @Override
        public void fillArray(double[] values, ContextProvider provider) {
            provider.fillAllDirectly(values, this);
        }

        @Override
        public DensityFunction mapAll(Visitor visitor) {
            return visitor.apply(new Bound(new PlanetSkeleton(of.continents, of.warpX.mapAll(visitor),
                    of.warpY.mapAll(visitor), of.warpZ.mapAll(visitor)), planet, placed));
        }

        @Override
        public double minValue() {
            return of.minValue();
        }

        @Override
        public double maxValue() {
            return of.maxValue();
        }

        @Override
        public KeyDispatchDataCodec<? extends DensityFunction> codec() {
            return PlanetSkeleton.CODEC;
        }

        @Override
        public boolean equals(Object o) {
            return o == this || o instanceof Bound b && b.hash == hash && b.planet == planet && b.of.equals(of);
        }

        @Override
        public int hashCode() {
            return hash;
        }
    }
}
