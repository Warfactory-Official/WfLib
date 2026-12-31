package com.wf.wflib.core.api;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Quarter turn about y, then a shift: one stretch of ground laid into the coordinates of another. Heights stay. */
public record Turn(int xx, int xz, int zx, int zz, double tx, double tz) {

    public static final Turn NONE = new Turn(1, 0, 0, 1, 0.0, 0.0);

    public static Turn shift(double tx, double tz) {
        return new Turn(1, 0, 0, 1, tx, tz);
    }

    public boolean isNone() {
        return this == NONE || equals(NONE);
    }

    public double x(double x, double z) {
        return xx * x + xz * z + tx;
    }

    public double z(double x, double z) {
        return zx * x + zz * z + tz;
    }

    public Vec3 point(Vec3 p) {
        return isNone() ? p : new Vec3(x(p.x, p.z), p.y, z(p.x, p.z));
    }

    public double directionX(double x, double z) {
        return xx * x + xz * z;
    }

    public double directionZ(double x, double z) {
        return zx * x + zz * z;
    }

    public Vec3 direction(Vec3 d) {
        return isNone() ? d : new Vec3(directionX(d.x, d.z), d.y, directionZ(d.x, d.z));
    }

    public AABB box(AABB b) {
        return isNone() ? b : new AABB(x(b.minX, b.minZ), b.minY, z(b.minX, b.minZ), x(b.maxX, b.maxZ), b.maxY, z(b.maxX, b.maxZ));
    }

    /** Degrees to add to a yaw. */
    public float yaw() {
        return (float) Math.toDegrees(Math.atan2(zx, xx));
    }

    /** {@code radians}: a heading as {@code atan2(x, z)}. */
    public float heading(float radians) {
        return isNone() ? radians : (float) (radians + Math.atan2(xz, zz));
    }

    public Turn then(Turn next) {
        return new Turn(next.xx * xx + next.xz * zx, next.xx * xz + next.xz * zz,
                next.zx * xx + next.zz * zx, next.zx * xz + next.zz * zz,
                next.x(tx, tz), next.z(tx, tz));
    }

    public Turn inverse() {
        return new Turn(xx, zx, xz, zz, -(xx * tx + zx * tz), -(xz * tx + zz * tz));
    }
}
