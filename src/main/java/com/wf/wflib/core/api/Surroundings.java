package com.wf.wflib.core.api;

import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.function.Function;

/** Gravity, air and height at a place, on a planet, in space or in a level that is neither. Both sides, any thread. */
public interface Surroundings {

    Vec3 UP = new Vec3(0, 1, 0);

    static Surroundings of(Level level) {
        return Flat.provider.apply(level);
    }

    static void install(Function<Level, Surroundings> provider) {
        Flat.provider = provider;
    }

    /** Share of Earth's gravity a vehicle weighs by; on a planet the same at every height, or dropped stages would never land. */
    double gravity(Vec3 at);

    /** Share of the air at Earth's sea level. */
    double air(Vec3 at);

    /** As a y of the ground below. */
    double height(Vec3 at);

    /** Away from the ground, length 1. */
    Vec3 up(Vec3 at);

    /** Between planets: no ground in this level. */
    boolean space();

    record Flat(int seaLevel) implements Surroundings {

        /** Blocks the air takes to thin by e. */
        private static final double AIR_SCALE = 300;
        private static volatile Function<Level, Surroundings> provider = Flat::of;

        public static Surroundings of(Level level) {
            return new Flat(level.getSeaLevel());
        }

        @Override
        public double gravity(Vec3 at) {
            return 1;
        }

        @Override
        public double air(Vec3 at) {
            return Math.clamp(Math.exp((seaLevel - at.y) / AIR_SCALE), 0, 1);
        }

        @Override
        public double height(Vec3 at) {
            return at.y;
        }

        @Override
        public Vec3 up(Vec3 at) {
            return UP;
        }

        @Override
        public boolean space() {
            return false;
        }
    }
}
