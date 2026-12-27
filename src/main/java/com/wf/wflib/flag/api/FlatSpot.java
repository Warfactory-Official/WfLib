package com.wf.wflib.flag.api;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Largest flat room for a painted flag; {@code centre} on the surface's highest covered rise. */
public record FlatSpot(Vec3 centre, float width, float height) {
    /** Blocks: rise a flag covers, drop it bridges; higher fittings poke through. */
    private static final float FLAT = 0.03f;
    private static final float GROOVE = 0.05f;
    private static final float STUD_HEIGHT = 0.2f;
    /** Share of the area fittings may take. */
    private static final float STUDS = 0.15f;
    /** Probe spacing: wanted size / CELLS; {@link #SMALLEST} in cells. */
    private static final int CELLS = 8;
    private static final int SMALLEST = 2;

    /** Surface point on {@code from -> to}, or null: edge, gap or another part. */
    @FunctionalInterface
    public interface Surface {
        @Nullable
        Vec3 clip(Vec3 from, Vec3 to);
    }

    /** Rotation with +Z = {@code z} (unit), +Y nearest {@code y}. */
    public static Quaternionf basis(Vector3f y, Vector3f z) {
        Vector3f x = new Vector3f(y).cross(z).normalize();
        return new Quaternionf().setFromNormalized(new Matrix3f(x, new Vector3f(z).cross(x), z));
    }

    /** Contains {@code aimed}; moved off edges before it shrinks. */
    @Nullable
    public static FlatSpot find(Surface surface, Vec3 aimed, Quaternionf facing, float height, float aspect) {
        Vec3 out = new Vec3(facing.transform(new Vector3f(0, 0, 1)));
        Vec3 right = new Vec3(facing.transform(new Vector3f(1, 0, 0))).scale(height * aspect / CELLS);
        Vec3 top = new Vec3(facing.transform(new Vector3f(0, 1, 0))).scale(height / CELLS);
        int side = 2 * CELLS + 1;
        // Rise per grid point; +inf: a fitting pokes through; NaN: no surface.
        double[] rise = new double[side * side];
        for (int i = 0; i < side; i++) {
            for (int j = 0; j < side; j++) {
                Vec3 at = aimed.add(right.scale(i - CELLS)).add(top.scale(j - CELLS));
                Vec3 hit = surface.clip(at.add(out.scale(STUD_HEIGHT)), at.subtract(out.scale(GROOVE)));
                double r = hit == null ? Double.NaN : hit.subtract(at).dot(out);
                rise[i * side + j] = r > FLAT ? Double.POSITIVE_INFINITY : r;
            }
        }
        for (int cells = CELLS; cells >= SMALLEST; cells--) {
            Vec3 best = null;
            int nearest = Integer.MAX_VALUE;
            for (int i = CELLS - cells; i <= CELLS; i++) {
                for (int j = CELLS - cells; j <= CELLS; j++) {
                    int di = 2 * i + cells - 2 * CELLS;
                    int dj = 2 * j + cells - 2 * CELLS;
                    int off = di * di + dj * dj;
                    double bump = off < nearest ? bump(rise, side, i, j, cells) : Double.NaN;
                    if (!Double.isNaN(bump)) {
                        nearest = off;
                        best = aimed.add(right.scale(di / 2.0)).add(top.scale(dj / 2.0)).add(out.scale(bump));
                    }
                }
            }
            if (best != null) {
                float room = height * cells / CELLS;
                return new FlatSpot(best, room * aspect, room);
            }
        }
        return null;
    }

    private static double bump(double[] rise, int side, int i0, int j0, int cells) {
        double highest = 0;
        int studs = 0;
        for (int i = i0; i <= i0 + cells; i++) {
            for (int j = j0; j <= j0 + cells; j++) {
                double r = rise[i * side + j];
                if (Double.isNaN(r)) {
                    return Double.NaN;
                }
                if (Double.isInfinite(r)) {
                    studs++;
                } else {
                    highest = Math.max(highest, r);
                }
            }
        }
        return studs > STUDS * (cells + 1) * (cells + 1) ? Double.NaN : highest;
    }
}
