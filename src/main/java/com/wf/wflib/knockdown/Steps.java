package com.wf.wflib.knockdown;

/** Recovery steps of a shoved standing body: each foot goes where the {@link CartTable} can be stopped. World axes, blocks, ticks. */
public final class Steps {

    public interface Ground {
        /** Top a foot at {@code (x, z)} finds within a step of {@code y}; NaN none, infinite inside a wall. */
        double under(double x, double z, double y);
    }

    /** Body speed, m/s, per unit of load; below {@link Balance#FALL} every shove is recovered on open flat ground. */
    static final double SPEED = 1.4;
    /** Substeps before the first foot lifts / of one step / before the landing from which its spot is kept. */
    static final int REACTION = 4, SWING = 8, COMMIT = 2;
    private static final int SUBSTEPS = 2;
    /** Pressure point around the feet, arms and hips helping. */
    static final double SWAY = 0.17;
    /** Foot to foot; nearest the feet pass; sideways from the middle, at rest. */
    static final double STRIDE = 0.8, CLEAR = 0.1, STANCE = 0.111;
    /** Centre of mass further than this from the standing foot: the leg gives. */
    static final double LEG = 0.6;
    private static final double LIFT = 0.13, SETTLED = 0.06, GATHERED = 0.08, UPRIGHT = 0.08;
    private static final double LEAN = 0.35, LEAN_EASE = 0.3;
    private static final int LONGEST = 60;
    /** Step cut by this share at a time until the foot finds a floor. */
    private static final double SHORTER = 0.25;

    /** Right, left: x, z, floor. */
    private final double[][] foot = new double[2][3];
    private final double[] from = new double[3], to = new double[3], lean = new double[2], leanBefore = new double[2];
    private final double[][] drawn = new double[2][3], drawnBefore = new double[2][3];
    private final double[][] ref = new double[2][SUBSTEPS + 1 + CartTable.PREVIEW];
    private final CartTable body = new CartTable();
    private final double sideX, sideZ;
    private double originX, originZ, stepX, stepZ;
    private int swinging = -1, left = REACTION, last = -1, age, steps;
    private boolean recovering = true, lost, done;

    /** @param yaw body yaw, degrees */
    public Steps(double x, double y, double z, double yaw) {
        originX = x;
        originZ = z;
        double r = Math.toRadians(yaw);
        sideX = -Math.cos(r);
        sideZ = -Math.sin(r);
        for (int i = 0; i < 2; i++) {
            foot[i][0] = side(i) * STANCE * sideX;
            foot[i][1] = side(i) * STANCE * sideZ;
            foot[i][2] = y;
        }
        draw();
        draw();
    }

    private static int side(int foot) {
        return foot == 0 ? 1 : -1;
    }

    /** Unit direction x load. */
    public void shove(double x, double z) {
        body.v[0] += x * SPEED;
        body.v[1] += z * SPEED;
        recovering = true;
        done = false;
        age = 0;
    }

    /** @param carried motion of the whole body, feet included, this tick */
    public void tick(Ground ground, double carriedX, double carriedZ) {
        double x = body.x[0], z = body.x[1];
        if (lost) {
            body.x[0] += body.v[0] * SUBSTEPS * CartTable.DT;
            body.x[1] += body.v[1] * SUBSTEPS * CartTable.DT;
            settle(x, z, carriedX, carriedZ);
            return;
        }
        age++;
        if (swinging >= 0 && recovering && left > COMMIT) {
            aim(ground);
        }
        plan();
        double[] feet = new double[4];
        for (int i = 0; i < SUBSTEPS; i++) {
            int a = swinging < 0 ? 0 : 1 - swinging, b = swinging < 0 ? 1 : a;
            feet[0] = foot[a][0];
            feet[1] = foot[a][1];
            feet[2] = foot[b][0];
            feet[3] = foot[b][1];
            body.step(ref, i + 1, feet, SWAY);
            if (left > 0 && --left == 0) {
                land(ground);
            }
        }
        double nearest = Math.min(Math.hypot(body.x[0] - foot[0][0], body.x[1] - foot[0][1]),
                Math.hypot(body.x[0] - foot[1][0], body.x[1] - foot[1][1]));
        lost |= nearest > LEG;
        done |= age > LONGEST;
        settle(x, z, carriedX, carriedZ);
    }

    private void settle(double x, double z, double carriedX, double carriedZ) {
        originX += carriedX;
        originZ += carriedZ;
        stepX = body.x[0] - x + carriedX;
        stepZ = body.x[1] - z + carriedZ;
        System.arraycopy(lean, 0, leanBefore, 0, 2);
        for (int i = 0; i < 2; i++) {
            double tilt = Math.clamp((body.x[i] - body.pressure(i)) / CartTable.HEIGHT, -LEAN, LEAN);
            lean[i] += (tilt - lean[i]) * LEAN_EASE;
        }
        draw();
    }

    /** A foot down, or the first reaction over: another step, feet back together, or steady. */
    private void land(Ground ground) {
        if (swinging >= 0) {
            if (Double.isNaN(to[2])) {
                lost = true;
                to[2] = from[2];
            }
            System.arraycopy(to, 0, foot[swinging], 0, 3);
            last = swinging;
            swinging = -1;
            steps++;
        }
        if (lost) {
            return;
        }
        double cx = body.capture(0), cz = body.capture(1);
        recovering = off(cx, cz) > SWAY * 0.6;
        if (recovering) {
            lift(last < 0 ? first(cx, cz) : 1 - last);
            aim(ground);
            return;
        }
        double mx = (foot[0][0] + foot[1][0]) / 2, mz = (foot[0][1] + foot[1][1]) / 2;
        // The foot further from under the body closes up.
        int far = Math.hypot(foot[0][0] - cx, foot[0][1] - cz) > Math.hypot(foot[1][0] - cx, foot[1][1] - cz) ? 0 : 1;
        double nx = foot[1 - far][0] + 2 * side(far) * STANCE * sideX, nz = foot[1 - far][1] + 2 * side(far) * STANCE * sideZ;
        if (Math.hypot(nx - foot[far][0], nz - foot[far][1]) > GATHERED) {
            lift(far);
            put(ground, nx, nz);
        } else if (Math.hypot(cx - mx, cz - mz) < SETTLED && Math.hypot(body.x[0] - mx, body.x[1] - mz) < SETTLED
                && Math.hypot(lean[0], lean[1]) < UPRIGHT) {
            done = true;
        } else {
            left = SUBSTEPS;
        }
    }

    private void lift(int which) {
        swinging = which;
        left = SWING;
        System.arraycopy(foot[which], 0, from, 0, 3);
    }

    /** Sideways: the leg on that side. */
    private int first(double cx, double cz) {
        return cx * sideX + cz * sideZ >= 0 ? 0 : 1;
    }

    private double off(double x, double z) {
        double lx = foot[1][0] - foot[0][0], lz = foot[1][1] - foot[0][1], len = lx * lx + lz * lz;
        double t = len < 1.0e-9 ? 0 : Math.clamp(((x - foot[0][0]) * lx + (z - foot[0][1]) * lz) / len, 0.0, 1.0);
        return Math.hypot(x - foot[0][0] - lx * t, z - foot[0][1] - lz * t);
    }

    /** Swinging foot -> capture point at its landing, as far as the leg goes and without crossing the other. */
    private void aim(Ground ground) {
        double[] s = foot[1 - swinging];
        double cx = body.capture(0) - s[0], cz = body.capture(1) - s[1], off = Math.hypot(cx, cz);
        if (off > SWAY) {
            double k = (SWAY + (off - SWAY) * Math.exp(CartTable.OMEGA * CartTable.DT * left)) / off;
            cx *= k;
            cz *= k;
        }
        double across = side(swinging) * (cx * sideX + cz * sideZ);
        if (across < CLEAR) {
            double add = side(swinging) * (CLEAR - across);
            cx += add * sideX;
            cz += add * sideZ;
        }
        double length = Math.hypot(cx, cz), k = Math.min(1, STRIDE / length);
        put(ground, s[0] + cx * k, s[1] + cz * k);
    }

    private void put(Ground ground, double x, double z) {
        double[] s = foot[1 - swinging];
        for (double k = 1; k > 0; k -= SHORTER) {
            to[0] = s[0] + (x - s[0]) * k;
            to[1] = s[1] + (z - s[1]) * k;
            to[2] = ground.under(originX + to[0], originZ + to[1], s[2]);
            if (Double.isFinite(to[2])) {
                return;
            }
        }
        to[2] = Double.NaN;
    }

    /** Pressure points to come: standing foot, the landing one, then between the feet. */
    private void plan() {
        double[] now = swinging < 0 ? null : foot[1 - swinging];
        for (int i = 0; i < 2; i++) {
            double side = i == 0 ? sideX : sideZ;
            double middle = (foot[0][i] + foot[1][i]) / 2;
            double rest = now == null ? middle : to[i] - side(swinging) * STANCE * side;
            for (int n = 0; n < ref[i].length; n++) {
                ref[i][n] = now == null ? middle : n < left ? now[i] : recovering && n < left + SWING ? to[i] : rest;
            }
        }
    }

    private void draw() {
        for (int i = 0; i < 2; i++) {
            System.arraycopy(drawn[i], 0, drawnBefore[i], 0, 3);
            System.arraycopy(foot[i], 0, drawn[i], 0, 3);
            drawn[i][0] += originX;
            drawn[i][1] += originZ;
        }
        if (swinging >= 0) {
            double t = 1 - left / (double) SWING, s = t * t * (3 - 2 * t);
            double floor = Double.isNaN(to[2]) ? from[2] : to[2];
            double[] d = drawn[swinging];
            d[0] = originX + from[0] + (to[0] - from[0]) * s;
            d[1] = originZ + from[1] + (to[1] - from[1]) * s;
            d[2] = from[2] + (floor - from[2]) * s + LIFT * Math.sin(Math.PI * t);
        }
    }

    /** Where the body really is; what stopped it on an axis holds it. */
    public void at(boolean onX, boolean onZ, double x, double z) {
        if (onX) {
            body.stop(0);
        }
        if (onZ) {
            body.stop(1);
        }
        body.x[0] = x - originX;
        body.x[1] = z - originZ;
    }

    /** Caught on something below the hips. */
    void trip() {
        lost = true;
    }

    /** Foot 0 right, 1 left at render time: x, height, z. */
    public void foot(int which, float pt, double[] out, int at) {
        double[] a = drawnBefore[which], b = drawn[which];
        out[at] = a[0] + (b[0] - a[0]) * pt;
        out[at + 1] = a[2] + (b[2] - a[2]) * pt;
        out[at + 2] = a[1] + (b[1] - a[1]) * pt;
    }

    /** Horizontal tilt, rad, along {@code axis} (0 x, 1 z). */
    public double lean(int axis, float pt) {
        return leanBefore[axis] + (lean[axis] - leanBefore[axis]) * pt;
    }

    /** Body motion of the last tick. */
    public double stepX() {
        return stepX;
    }

    public double stepZ() {
        return stepZ;
    }

    public double x() {
        return originX + body.x[0];
    }

    public double z() {
        return originZ + body.x[1];
    }

    /** Body velocity, m/s. */
    public double speed(int axis) {
        return body.v[axis];
    }

    /** Under the standing foot. */
    public double floor() {
        return swinging < 0 ? Math.max(foot[0][2], foot[1][2]) : foot[1 - swinging][2];
    }

    /** No foot can catch the body any more. */
    public boolean lost() {
        return lost;
    }

    /** Steady, feet together. */
    public boolean done() {
        return done;
    }

    int steps() {
        return steps;
    }

    int age() {
        return age;
    }
}
