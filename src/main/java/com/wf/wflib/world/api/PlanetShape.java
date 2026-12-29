package com.wf.wflib.world.api;

import net.minecraft.world.level.levelgen.DensityFunction;

import org.jetbrains.annotations.Nullable;

/**
 * A round world laid out as six flat faces in one level. Columns = level (x, z); directions = unit vectors from the
 * planet's middle, north pole {@code (1, 0, 0)}. Immutable, any thread; one instance per geometry.
 */
public interface PlanetShape {

    /** Blocks per face edge. */
    int faceSize();

    /** Blocks; the sphere has the area of the six faces. */
    double radius();

    /** Under the centre of a block column, {x, y, z}; shared array, do not write. Beyond every face: nearest face point. */
    double[] direction(int x, int z);

    /** Under any point of the level. */
    double[] direction(double x, double z);

    /** Level {x, z} of a direction. */
    double[] column(double[] direction);

    /**
     * Where a point past one edge of a face really is, up to half the gap between faces: {x, z} on the neighbour. A point
     * on a face: itself. Null past two edges (a cube corner) or nowhere.
     */
    double @Nullable [] real(double x, double z);

    /** On a face: neither a neighbour's stand-in past an edge nor void. */
    boolean onFace(int x, int z);

    /** Far enough from cube edges and corners for a structure to start. */
    boolean allowsStructure(int chunkX, int chunkZ);

    /** Smallest level rectangle holding all faces: {minX, minZ, maxX, maxZ}, max exclusive. */
    int[] bounds();

    /** Level {minX, minZ} of face 0..5; 0 = the one round the origin. */
    int[] faceOrigin(int face);

    /** The function as this planet's generator reads it: every noise and {@link PlanetFunction} on the sphere. */
    DensityFunction onSphere(DensityFunction function);

    /** Great-circle blocks between two directions; exact for close ones. */
    default double distance(double[] a, double[] b) {
        double x = a[0] - b[0], y = a[1] - b[1], z = a[2] - b[2];
        return 2.0 * radius() * Math.asin(Math.min(1.0, 0.5 * Math.sqrt(x * x + y * y + z * z)));
    }

    /** Great-circle blocks between two points of the level. */
    default double distance(double x1, double z1, double x2, double z2) {
        return distance(direction(x1, z1), direction(x2, z2));
    }

    /** 0 equator .. 1 poles. */
    static double latitude(double[] direction) {
        return Math.abs(Math.asin(Math.clamp(direction[0], -1.0, 1.0))) / (Math.PI / 2.0);
    }
}
