package com.wf.wflib.core.api;

import java.util.ArrayList;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.function.Function;

/**
 * How the ground of a level joins up. Positions are always stored as the level has them; a distance, a bearing or a
 * line between two of them goes through {@link #seen} first. Immutable, any thread.
 */
public interface Ground {

    /** Every level without a planet: all of it is the plain arithmetic. */
    Ground FLAT = new Ground() {
        @Override
        public Turn view(double fromX, double fromZ, double x, double z) {
            return Turn.NONE;
        }

        @Override
        public Turn leaving(double fromX, double fromZ, double x, double z) {
            return Turn.NONE;
        }

        @Override
        public double edge(double fromX, double fromZ, double x, double z) {
            return 1.0;
        }

        @Override
        public Vec3 travel(double fromX, double y, double fromZ, double dx, double dz) {
            return new Vec3(fromX + dx, y, fromZ + dz);
        }

        @Override
        public List<AABB> areas(AABB box) {
            return List.of(box);
        }

        @Override
        public List<Turn> within(double x, double z, double reach) {
            return List.of(Turn.NONE);
        }
    };

    static Ground of(Level level) {
        return Grounds.of(level);
    }

    /** Lays the ground round level (x, z) into the coordinates of someone at (fromX, fromZ), the short way round. */
    Turn view(double fromX, double fromZ, double x, double z);

    /**
     * For a point given in the coordinates of someone at (fromX, fromZ), who may have counted straight on past an edge:
     * the turn to its place in the level.
     */
    Turn leaving(double fromX, double fromZ, double x, double z);

    /** Fraction of the straight line at which it runs over an edge; 1: it stays. */
    double edge(double fromX, double fromZ, double x, double z);

    /** Level position after (dx, dz) blocks along a great circle. */
    Vec3 travel(double fromX, double y, double fromZ, double dx, double dz);

    /** Where in the level the ground under {@code box} is, the box being in the coordinates of its own centre. */
    List<AABB> areas(AABB box);

    /**
     * Into the coordinates of each face with ground within {@code reach}, its own first: something that spreads from
     * (x, z) acts on every one of them from where it is seen there.
     */
    List<Turn> within(double x, double z, double reach);

    /** One face's stretch of a line, in level positions. */
    record Leg(Vec3 from, Vec3 to) {
    }

    /** The straight line to {@code to}, given in the coordinates of {@code from}, as the level has it. */
    default List<Leg> legs(Vec3 from, Vec3 to) {
        if (edge(from.x, from.z, to.x, to.z) >= 1.0) {
            return List.of(new Leg(from, to));
        }
        List<Leg> out = new ArrayList<>(2);
        Vec3 a = from;
        Vec3 b = to;
        for (int hop = 0; hop < 4; hop++) {
            double edge = edge(a.x, a.z, b.x, b.z);
            if (edge >= 1.0) {
                break;
            }
            Vec3 over = a.lerp(b, Math.min(1.0, edge + 1.0E-3 / b.subtract(a).horizontalDistance()));
            out.add(new Leg(a, over));
            Turn t = leaving(a.x, a.z, over.x, over.z);
            a = t.point(over);
            b = t.point(b);
        }
        out.add(new Leg(a, b));
        return out;
    }

    default boolean flat() {
        return this == FLAT;
    }

    /** {@code to} in the coordinates of {@code from}: subtract, measure and aim with this. */
    default Vec3 seen(Vec3 from, Vec3 to) {
        return view(from.x, from.z, to.x, to.z).point(to);
    }

    /** Inverse of {@link #seen}. */
    default Vec3 real(Vec3 from, Vec3 p) {
        return leaving(from.x, from.z, p.x, p.z).point(p);
    }

    default double distanceSq(Vec3 a, Vec3 b) {
        return a.distanceToSqr(seen(a, b));
    }

    default double distance(Vec3 a, Vec3 b) {
        return Math.sqrt(distanceSq(a, b));
    }

    /** Heights ignored. */
    default double horizontalSq(double x1, double z1, double x2, double z2) {
        Turn t = view(x1, z1, x2, z2);
        double dx = t.x(x2, z2) - x1;
        double dz = t.z(x2, z2) - z1;
        return dx * dx + dz * dz;
    }

    /** By the mod that brings planets. @return the one replaced */
    static Function<Level, Ground> install(Function<Level, Ground> grounds) {
        Function<Level, Ground> was = Grounds.provider;
        Grounds.provider = grounds;
        return was;
    }
}
