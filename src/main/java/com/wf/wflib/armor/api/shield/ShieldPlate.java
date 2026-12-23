package com.wf.wflib.armor.api.shield;

import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Flat ballistic plate, metres; plate frame: x right, y up seen by the holder, origin at the centre.
 * @param mm       steel-eq of the body, as {@code BlockPen} capacity; @param windowMm same, viewport
 * @param windowX  viewport half width; @param windowLow / windowHigh its y range
 */
public record ShieldPlate(double width, double height, double mm, double windowMm, double windowX, double windowLow,
                          double windowHigh) {
    /** Grazing hits: path through the plate capped at {@code 1 / MIN_COS} of its thickness. */
    private static final double MIN_COS = 0.2;

    /** Orthonormal: {@code right x up = back}, {@code forward} away from the holder. */
    public record Frame(Vec3 centre, Vec3 right, Vec3 up, Vec3 forward) {
    }

    /** @param t fraction of the segment; @param cost mm steel-eq along the path */
    public record Hit(double t, Vec3 at, double cost) {
    }

    /** Either face; null = miss. */
    @Nullable
    public Hit clip(Frame f, Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double across = d.dot(f.forward);
        if (Math.abs(across) < 1.0e-9) {
            return null;
        }
        double t = f.centre.subtract(from).dot(f.forward) / across;
        if (t < 0.0 || t > 1.0) {
            return null;
        }
        Vec3 at = from.add(d.scale(t));
        Vec3 local = at.subtract(f.centre);
        double x = local.dot(f.right);
        double y = local.dot(f.up);
        if (Math.abs(x) > width / 2 || Math.abs(y) > height / 2) {
            return null;
        }
        boolean window = Math.abs(x) <= windowX && y >= windowLow && y <= windowHigh;
        return new Hit(t, at, (window ? windowMm : mm) / Math.max(MIN_COS, Math.abs(across) / d.length()));
    }
}
