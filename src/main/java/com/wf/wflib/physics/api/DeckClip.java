package com.wf.wflib.physics.api;

import com.wf.wflib.geom.api.Capsule;

/**
 * Rider-vs-deck arithmetic, primitives only. Rider = {@link Capsule} upright in the carrier frame (centre, radius r,
 * half height hy, crown k). Vertical: vanilla axis clip, incl. its rule that overlapping boxes do not block.
 * Horizontal: collide-and-slide; per-axis clip FORBIDDEN: round body on a box corner => slanted normal blocks both
 * axes (Nimitz bridge rail end: stuck). Axis-aligned boxes: closed form (box = vertical prism => widest overlapped
 * slice decides); oriented: GJK.
 */
public final class DeckClip {

    /** Matches vanilla's shape collision gap. */
    public static final double EPSILON = 1.0E-7;

    /**
     * How far inside a deck box a rider may be and still count as resting on it. Compensates for
     * frame coordinate noise from float quaternion conversions on large hulls. Downward movement
     * inside the skin clips to zero without lifting.
     */
    public static final double SKIN = 0.005;

    /** Below this on an axis, not worth a pass over the boxes. */
    private static final double MIN_MOVE = 1.0E-9;
    /** Slide passes: contact, tangent remainder, crease. */
    private static final int SLIDES = 3;
    /** Horizontal normal part below this: contact cannot stop horizontal motion. */
    private static final double FLAT_NORMAL = 1.0E-6;

    /** |w| of a frame rotation treated as none: AABB exact. */
    private static final float IDENTITY_W = 1 - 1e-6f;

    private static final ThreadLocal<Capsule> BODY = ThreadLocal.withInitial(Capsule::new);
    private static final ThreadLocal<Capsule.Box> PIECE = ThreadLocal.withInitial(Capsule.Box::new);
    private static final ThreadLocal<double[]> PUSH = ThreadLocal.withInitial(() -> new double[4]);
    private static final ThreadLocal<double[]> HIT = ThreadLocal.withInitial(() -> new double[3]);
    private static final ThreadLocal<double[]> SLID = ThreadLocal.withInitial(() -> new double[2]);

    private DeckClip() {}

    /**
     * Compacts into dest the deck boxes a moving rider could touch: swept bounds grown upward by lift,
     * accounting for grounded movement on tilted hulls. Six floats written per box, their
     * {@link DeckSnapshot#FRAME} floats into destFrames.
     */
    public static int narrow(float[] boxes, float[] frames, int count,
                             double cx, double cy, double cz,
                             double r, double hy,
                             double mx, double my, double mz,
                             double groundedX, double groundedZ,
                             double lift, float[] dest, float[] destFrames) {
        // Double, to match clip precision; SKIN accounts for clip reach.
        double reachMinX = Math.min(Math.min(mx, groundedX), 0);
        double reachMaxX = Math.max(Math.max(mx, groundedX), 0);
        double reachMinZ = Math.min(Math.min(mz, groundedZ), 0);
        double reachMaxZ = Math.max(Math.max(mz, groundedZ), 0);
        double minX = cx - r + reachMinX - SKIN;
        double maxX = cx + r + reachMaxX + SKIN;
        double minY = cy - hy + Math.min(my, 0) - SKIN;
        double maxY = cy + hy + Math.max(my, 0) + lift + SKIN;
        double minZ = cz - r + reachMinZ - SKIN;
        double maxZ = cz + r + reachMaxZ + SKIN;
        int found = 0;
        for (int i = 0; i < count; i++) {
            int o = i * 6;
            if (maxX > boxes[o] && minX < boxes[o + 3]
                    && maxY > boxes[o + 1] && minY < boxes[o + 4]
                    && maxZ > boxes[o + 2] && minZ < boxes[o + 5]) {
                System.arraycopy(boxes, o, dest, found * 6, 6);
                System.arraycopy(frames, i * DeckSnapshot.FRAME, destFrames, found * DeckSnapshot.FRAME, DeckSnapshot.FRAME);
                found++;
            }
        }
        return found;
    }

    /**
     * Clips movement against the deck: vertical first, then horizontal; step-up via lift and retry.
     * On downward block, horizontal falls back to grounded (gravity-excluded) intent.
     * @param wantX full local movement; {@code groundedX}/{@code groundedZ} are intent excluding gravity
     * @param out allowed movement as {x, y, z}
     * @return true when downward blocked
     */
    public static boolean sweep(float[] boxes, float[] frames, int count,
                                double cx, double cy, double cz,
                                double r, double hy, double k,
                                double wantX, double wantY, double wantZ,
                                double groundedX, double groundedZ,
                                double maxUpStep, boolean onGround,
                                double[] out) {
        out[0] = wantX;
        out[1] = wantY;
        out[2] = wantZ;
        if (count == 0 || !anyBoxNear(boxes, count, cx, cy, cz, r, hy, wantX, wantY, wantZ)) {
            return false;
        }

        double gotY = clipY(boxes, frames, count, cx, cy, cz, r, hy, k, wantY);
        boolean blockedDown = wantY < 0 && gotY > wantY;
        if (blockedDown) {
            wantX = groundedX;
            wantZ = groundedZ;
        }
        double[] slid = SLID.get();
        slide(boxes, frames, count, cx, cy + gotY, cz, r, hy, k, wantX, wantZ, slid);
        double gotX = slid[0];
        double gotZ = slid[1];

        boolean blockedSide = gotX != wantX || gotZ != wantZ;

        if (blockedSide && maxUpStep > 0 && (blockedDown || onGround)) {
            double baseY = cy + gotY;
            double lift = clipY(boxes, frames, count, cx, baseY, cz, r, hy, k, maxUpStep);
            if (lift > EPSILON) {
                double sy = baseY + lift;
                slide(boxes, frames, count, cx, sy, cz, r, hy, k, wantX, wantZ, slid);
                double stepX = slid[0];
                double stepZ = slid[1];
                double sx = cx + stepX;
                double sz = cz + stepZ;
                if (stepX * stepX + stepZ * stepZ > gotX * gotX + gotZ * gotZ) {
                    // Farther than the flat path: step-up wins, drop back onto it.
                    double drop = clipY(boxes, frames, count, sx, sy, sz, r, hy, k, -lift);
                    gotX = stepX;
                    gotZ = stepZ;
                    gotY += lift + drop;
                    blockedDown = blockedDown || drop > -lift;
                }
            }
        }

        out[0] = gotX;
        out[1] = gotY;
        out[2] = gotZ;
        return blockedDown;
    }

    /**
     * Pushes the rider out of any deck geometry it is inside, shallowest first; vertical (away from the box
     * middle) wins ties.
     * @param mayDescend false: downward push replaced by the shallower horizontal one (terrain below)
     * @param out receives the correction as {x, y, z}
     * @return true when a correction was needed
     */
    public static boolean depenetrate(float[] boxes, float[] frames, int count,
                                      double cx, double cy, double cz,
                                      double r, double hy, double k,
                                      boolean mayDescend, int maxPasses, double[] out) {
        double[] scratchPush = PUSH.get();
        out[0] = 0;
        out[1] = 0;
        out[2] = 0;
        for (int pass = 0; pass < maxPasses; pass++) {
            int worst = -1;
            double worstDepth = 0;
            double pushX = 0;
            double pushY = 0;
            double pushZ = 0;
            double foot = cy - hy, top = cy + hy;
            for (int i = 0; i < count; i++) {
                int o = i * 6;
                if (top <= boxes[o + 1] || foot >= boxes[o + 4]
                        || cx + r <= boxes[o] || cx - r >= boxes[o + 3]
                        || cz + r <= boxes[o + 2] || cz - r >= boxes[o + 5]) {
                    continue;
                }
                if (oriented(frames, i)) {
                    double depth = pushOriented(frames, i, cx, cy, cz, r, hy, k, mayDescend, scratchPush);
                    if (depth <= SKIN || depth <= worstDepth) continue;
                    worst = i;
                    worstDepth = depth;
                    pushX = scratchPush[0];
                    pushY = scratchPush[1];
                    pushZ = scratchPush[2];
                    continue;
                }
                double reach = Capsule.radiusAt(cy, r, hy, k, Math.max(foot, boxes[o + 1]));
                double qx = Math.clamp(cx, boxes[o], boxes[o + 3]);
                double qz = Math.clamp(cz, boxes[o + 2], boxes[o + 5]);
                double dx = cx - qx, dz = cz - qz;
                double d2 = dx * dx + dz * dz;
                if (d2 >= reach * reach) continue;
                double d = Math.sqrt(d2);
                double up = boxes[o + 4] - foot;
                double down = Capsule.crownAt(cy, r, hy, k, d) - boxes[o + 1];
                // Horizontal: disc `reach` out of the rectangle; face exits use the chord across the other axis.
                double wx = Math.sqrt(reach * reach - dz * dz);
                double wz = Math.sqrt(reach * reach - dx * dx);
                double side = boxes[o + 3] - cx + wx;
                double sideX = 1, sideZ = 0;
                double minusX = cx + wx - boxes[o];
                if (minusX < side) { side = minusX; sideX = -1; }
                double plusZ = boxes[o + 5] - cz + wz;
                if (plusZ < side) { side = plusZ; sideX = 0; sideZ = 1; }
                double minusZ = cz + wz - boxes[o + 2];
                if (minusZ < side) { side = minusZ; sideX = 0; sideZ = -1; }
                if (dx != 0 && dz != 0 && reach - d < side) {
                    side = reach - d;
                    sideX = dx / d;
                    sideZ = dz / d;
                }
                // Resolve deepest overlap first; shallower ones often vanish after.
                double depth = Math.min(side, Math.min(up, down));
                // Don't correct within SKIN; clip tolerates riders there.
                if (depth <= SKIN || depth <= worstDepth) continue;
                worst = i;
                worstDepth = depth;
                boolean upward = cy >= (boxes[o + 1] + boxes[o + 4]) * 0.5;
                double vertical = upward ? up : mayDescend ? down : Double.POSITIVE_INFINITY;
                if (vertical <= side) {
                    pushX = 0;
                    pushY = upward ? vertical + EPSILON : -(vertical + EPSILON);
                    pushZ = 0;
                } else {
                    pushX = sideX * (side + EPSILON);
                    pushY = 0;
                    pushZ = sideZ * (side + EPSILON);
                }
            }
            if (worst < 0) {
                break;
            }
            cx += pushX;
            cy += pushY;
            cz += pushZ;
            out[0] += pushX;
            out[1] += pushY;
            out[2] += pushZ;
        }
        return out[0] != 0 || out[1] != 0 || out[2] != 0;
    }

    /** True when any deck box lies within the rider's swept bounds. Conservative gate. */
    public static boolean anyBoxNear(float[] boxes, int count,
                                     double cx, double cy, double cz,
                                     double r, double hy,
                                     double mx, double my, double mz) {
        double minX = cx - r + Math.min(mx, 0);
        double maxX = cx + r + Math.max(mx, 0);
        double minY = cy - hy + Math.min(my, 0);
        double maxY = cy + hy + Math.max(my, 0);
        double minZ = cz - r + Math.min(mz, 0);
        double maxZ = cz + r + Math.max(mz, 0);
        for (int i = 0; i < count; i++) {
            int o = i * 6;
            if (maxX > boxes[o] && minX < boxes[o + 3]
                    && maxY > boxes[o + 1] && minY < boxes[o + 4]
                    && maxZ > boxes[o + 2] && minZ < boxes[o + 5]) {
                return true;
            }
        }
        return false;
    }

    /** True when the rider overlaps any deck box. */
    public static boolean overlapsAny(float[] boxes, float[] frames, int count,
                                      double cx, double cy, double cz,
                                      double r, double hy, double k) {
        double foot = cy - hy, top = cy + hy;
        for (int i = 0; i < count; i++) {
            int o = i * 6;
            if (top <= boxes[o + 1] || foot >= boxes[o + 4]
                    || cx + r <= boxes[o] || cx - r >= boxes[o + 3]
                    || cz + r <= boxes[o + 2] || cz - r >= boxes[o + 5]) {
                continue;
            }
            if (oriented(frames, i)) {
                if (BODY.get().set(cx, cy, cz, r, hy, k).overlaps(piece(frames, i))) {
                    return true;
                }
                continue;
            }
            double reach = Capsule.radiusAt(cy, r, hy, k, Math.max(foot, boxes[o + 1]));
            if (horizontal2(boxes, o, cx, cz) < reach * reach) {
                return true;
            }
        }
        return false;
    }

    public static double clipY(float[] boxes, float[] frames, int count, double cx, double cy, double cz,
                               double r, double hy, double k, double move) {
        if (Math.abs(move) < MIN_MOVE) {
            return move;
        }
        double foot = cy - hy;
        for (int i = 0; i < count; i++) {
            int o = i * 6;
            if (cx + r <= boxes[o] || cx - r >= boxes[o + 3] || cz + r <= boxes[o + 2] || cz - r >= boxes[o + 5]) {
                continue;
            }
            if (oriented(frames, i)) {
                move = clipOriented(frames, i, cx, cy, cz, r, hy, k, 0, move, 0);
                continue;
            }
            double d2 = horizontal2(boxes, o, cx, cz);
            if (d2 >= r * r) {
                continue;
            }
            if (move > 0) {
                double crown = Capsule.crownAt(cy, r, hy, k, Math.sqrt(d2));
                if (crown <= boxes[o + 1] + SKIN) {
                    double gap = boxes[o + 1] - crown - EPSILON;
                    if (gap < move) move = Math.max(gap, 0);
                }
            } else if (foot >= boxes[o + 4] - SKIN) {
                double gap = boxes[o + 4] - foot + EPSILON;
                if (gap > move) move = Math.min(gap, 0);
            }
        }
        return move;
    }

    /**
     * Horizontal collide-and-slide: advance to the earliest contact (EPSILON short), project the remainder onto its
     * tangent, {@link #SLIDES} passes.
     * @param out allowed movement {x, z}
     */
    public static void slide(float[] boxes, float[] frames, int count, double cx, double cy, double cz,
                             double r, double hy, double k, double mx, double mz, double[] out) {
        double[] hit = HIT.get();
        double gotX = 0, gotZ = 0;
        for (int pass = 0; pass < SLIDES; pass++) {
            double length = Math.sqrt(mx * mx + mz * mz);
            if (length < MIN_MOVE) {
                break;
            }
            double t = contact(boxes, frames, count, cx + gotX, cy, cz + gotZ, r, hy, k, mx, mz, hit);
            if (t >= 1) {
                gotX += mx;
                gotZ += mz;
                break;
            }
            double advance = Math.max(t - EPSILON / length, 0);
            gotX += mx * advance;
            gotZ += mz * advance;
            double restX = mx * (1 - t), restZ = mz * (1 - t);
            double into = restX * hit[1] + restZ * hit[2];
            if (into < 0) {
                restX -= hit[1] * into;
                restZ -= hit[2] * into;
            }
            mx = restX;
            mz = restZ;
        }
        out[0] = gotX;
        out[1] = gotZ;
    }

    /**
     * Earliest horizontal contact of the rider moving (mx, mz). Start inside by <= SKIN and closing => contact at 0;
     * deeper => passes.
     * @param hit {t, nx, nz}: unit horizontal normal, box -> rider
     * @return contact fraction of the move, 1 = free
     */
    static double contact(float[] boxes, float[] frames, int count, double cx, double cy, double cz,
                          double r, double hy, double k, double mx, double mz, double[] hit) {
        hit[0] = 1;
        double foot = cy - hy, top = cy + hy;
        double minX = cx - r + Math.min(mx, 0) - SKIN, maxX = cx + r + Math.max(mx, 0) + SKIN;
        double minZ = cz - r + Math.min(mz, 0) - SKIN, maxZ = cz + r + Math.max(mz, 0) + SKIN;
        for (int i = 0; i < count; i++) {
            int o = i * 6;
            if (top <= boxes[o + 1] || foot >= boxes[o + 4]
                    || maxX <= boxes[o] || minX >= boxes[o + 3] || maxZ <= boxes[o + 2] || minZ >= boxes[o + 5]) {
                continue;
            }
            if (oriented(frames, i)) {
                contactOriented(frames, i, cx, cy, cz, r, hy, k, mx, mz, hit);
                continue;
            }
            double reach = Capsule.radiusAt(cy, r, hy, k, Math.max(foot, boxes[o + 1]));
            contactRect(boxes[o], boxes[o + 2], boxes[o + 3], boxes[o + 5], reach, cx, cz, mx, mz, hit);
        }
        return hit[0];
    }

    /** Disc (radius reach) vs rectangle: union of two slabs grown by reach and four corner circles. */
    private static void contactRect(double x0, double z0, double x1, double z1, double reach,
                                    double cx, double cz, double mx, double mz, double[] hit) {
        double dx = cx - Math.clamp(cx, x0, x1), dz = cz - Math.clamp(cz, z0, z1);
        double d2 = dx * dx + dz * dz;
        if (d2 < reach * reach) {
            double d = Math.sqrt(d2);
            if (d == 0 || reach - d > SKIN || dx * mx + dz * mz >= 0) {
                return;
            }
            take(0, dx / d, dz / d, hit);
            return;
        }
        slab(x0 - reach, z0, x1 + reach, z1, cx, cz, mx, mz, hit);
        slab(x0, z0 - reach, x1, z1 + reach, cx, cz, mx, mz, hit);
        corner(x0, z0, reach, cx, cz, mx, mz, hit);
        corner(x1, z0, reach, cx, cz, mx, mz, hit);
        corner(x0, z1, reach, cx, cz, mx, mz, hit);
        corner(x1, z1, reach, cx, cz, mx, mz, hit);
    }

    /** Ray (from outside) into rectangle; entry before hit[0] taken. */
    private static void slab(double x0, double z0, double x1, double z1, double cx, double cz,
                             double mx, double mz, double[] hit) {
        double enter = 0, exit = 1;
        double nx = 0, nz = 0;
        if (mx == 0) {
            if (cx <= x0 || cx >= x1) return;
        } else {
            double a = (x0 - cx) / mx, b = (x1 - cx) / mx;
            double near = Math.min(a, b), far = Math.max(a, b);
            if (near > enter) {
                enter = near;
                nx = mx > 0 ? -1 : 1;
                nz = 0;
            }
            exit = Math.min(exit, far);
        }
        if (mz == 0) {
            if (cz <= z0 || cz >= z1) return;
        } else {
            double a = (z0 - cz) / mz, b = (z1 - cz) / mz;
            double near = Math.min(a, b), far = Math.max(a, b);
            if (near > enter) {
                enter = near;
                nx = 0;
                nz = mz > 0 ? -1 : 1;
            }
            exit = Math.min(exit, far);
        }
        if (enter < exit && (nx != 0 || nz != 0)) {
            take(enter, nx, nz, hit);
        }
    }

    private static void corner(double px, double pz, double reach, double cx, double cz,
                               double mx, double mz, double[] hit) {
        double fx = cx - px, fz = cz - pz;
        double a = mx * mx + mz * mz, b = fx * mx + fz * mz, c = fx * fx + fz * fz - reach * reach;
        if (b >= 0 || c < 0) {
            return;
        }
        double disc = b * b - a * c;
        if (disc < 0) {
            return;
        }
        double t = (-b - Math.sqrt(disc)) / a;
        if (t <= 1) {
            take(t, (fx + t * mx) / reach, (fz + t * mz) / reach, hit);
        }
    }

    private static void take(double t, double nx, double nz, double[] hit) {
        if (t < hit[0]) {
            hit[0] = Math.max(t, 0);
            hit[1] = nx;
            hit[2] = nz;
        }
    }

    private static void contactOriented(float[] frames, int i, double cx, double cy, double cz,
                                        double r, double hy, double k, double mx, double mz, double[] hit) {
        Capsule body = BODY.get().set(cx, cy, cz, r, hy, k);
        Capsule.Box box = piece(frames, i);
        double t;
        if (body.overlaps(box)) {
            double length = Math.sqrt(mx * mx + mz * mz);
            body.set(cx - mx / length * SKIN, cy, cz - mz / length * SKIN, r, hy, k);
            if (body.separation(box) < Capsule.TOUCH) {
                return;
            }
            t = 0;
        } else {
            t = body.entry(box, mx, 0, mz);
            if (t >= 1) {
                return;
            }
        }
        double[] n = body.normal();
        double horizontal = Math.sqrt(n[0] * n[0] + n[2] * n[2]);
        if (horizontal < FLAT_NORMAL || n[0] * mx + n[2] * mz >= 0) {
            return;
        }
        take(t, n[0] / horizontal, n[2] / horizontal, hit);
    }

    /** Squared horizontal distance from (cx, cz) to box o's footprint. */
    private static double horizontal2(float[] boxes, int o, double cx, double cz) {
        double dx = cx - Math.clamp(cx, boxes[o], boxes[o + 3]);
        double dz = cz - Math.clamp(cz, boxes[o + 2], boxes[o + 5]);
        return dx * dx + dz * dz;
    }

    private static boolean oriented(float[] frames, int i) {
        return Math.abs(frames[i * DeckSnapshot.FRAME + 9]) < IDENTITY_W;
    }

    private static Capsule.Box piece(float[] frames, int i) {
        int f = i * DeckSnapshot.FRAME;
        return PIECE.get().set(frames[f], frames[f + 1], frames[f + 2], frames[f + 3], frames[f + 4], frames[f + 5],
                frames[f + 6], frames[f + 7], frames[f + 8], frames[f + 9]);
    }

    /**
     * Axis clip rules (contact => stop EPSILON short; start inside by <= SKIN => stop; deeper => pass) against
     * frame i's oriented box. Exactly one of mx/my/mz non-zero.
     * @return allowed move on that axis
     */
    private static double clipOriented(float[] frames, int i,
                                       double cx, double cy, double cz,
                                       double r, double hy, double k,
                                       double mx, double my, double mz) {
        double move = mx + my + mz;
        Capsule body = BODY.get().set(cx, cy, cz, r, hy, k);
        Capsule.Box box = piece(frames, i);
        if (body.overlaps(box)) {
            double back = -Math.copySign(SKIN, move);
            body.set(cx + (mx != 0 ? back : 0), cy + (my != 0 ? back : 0), cz + (mz != 0 ? back : 0), r, hy, k);
            return body.overlaps(box) ? move : 0;
        }
        double enter = body.entry(box, mx, my, mz);
        if (enter >= 1) {
            return move;
        }
        return Math.copySign(Math.max(enter * Math.abs(move) - EPSILON, 0), move);
    }

    /**
     * Shallowest push of the rider out of frame i's oriented box ({@link Capsule#push}).
     * @return push length; 0 when apart or penetration within SKIN; push into out
     */
    private static double pushOriented(float[] frames, int i,
                                       double cx, double cy, double cz,
                                       double r, double hy, double k,
                                       boolean mayDescend, double[] out) {
        Capsule body = BODY.get().set(cx, cy, cz, r, hy, k);
        Capsule.Box box = piece(frames, i);
        if (!body.overlaps(box)) {
            return 0;
        }
        double best = body.push(box, mayDescend, EPSILON, out);
        // SKIN gated on the true penetration: a permitted axis' cost alone fired at float-noise contact.
        return best == Double.POSITIVE_INFINITY || out[3] <= SKIN ? 0 : best;
    }

}
