package com.wf.wflib.emote;

import com.wf.ahf.pose.PoseClip;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.ahf.stance.StancePose;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3d;
import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * One emote of a player over time, {@code under} the one it replaced. Immutable; times in ticks of the owner's clock.
 *
 * @param leave when the body starts turning back to the player's facing, +inf: not yet
 * @param turn  ticks that turn takes
 * @param stop  when the weight starts falling, +inf: not yet
 * @param sides per bone, axis of the rotation from {@code under} to this halfway in: the way round taken past 180 degrees
 */
record EmoteRun(PoseClip clip, double start, int fadeIn, int fadeOut, double leave, double turn, double stop,
                @Nullable EmoteRun under, Vector3d @Nullable [] sides) {
    private static final double NEVER = Double.POSITIVE_INFINITY;
    /** Ticks for half a turn. */
    private static final double HALF_TURN = 10;
    /** Share of the turn done before the blend begins: limbs lerped across a large angle pass through the body. */
    private static final double TURN_LEAD = 0.6;
    /** Ticks the clip still moves while leaving: a limb passing 180 degrees from its target mid-blend flips sides. */
    private static final double RUN_OUT = 1;
    private static final int CH = PoseClip.CHANNELS;

    static EmoteRun begin(PoseClip clip, double now, int fadeIn, int fadeOut, @Nullable EmoteRun before) {
        if (before == null || before.over(now)) {
            return new EmoteRun(clip, now, fadeIn, fadeOut, NEVER, 0, NEVER, null, null);
        }
        EmoteRun left = before.leaving(now);
        double start = now + (left.leave == now ? left.turn * TURN_LEAD : 0), half = start + fadeIn / 2.0;
        double[][] from = new double[PoseClip.BONES.length][CH], to = new double[PoseClip.BONES.length][CH];
        left.pose(half, 0, 0, from);
        new EmoteRun(clip, start, fadeIn, fadeOut, NEVER, 0, NEVER, null, null).sample(half, 0, 0, to);
        Vector3d[] sides = new Vector3d[PoseClip.LEFT_LEG + 1];
        for (int b = PoseClip.HEAD; b <= PoseClip.LEFT_LEG; b++) {
            Quaterniond q = between(from[b], to[b]);
            sides[b] = new Vector3d(q.x, q.y, q.z);
        }
        return new EmoteRun(clip, start, fadeIn, fadeOut, NEVER, 0, NEVER, left, sides);
    }

    EmoteRun stopped(double now) {
        if (stop < NEVER) {
            return this;
        }
        EmoteRun left = leaving(now);
        EmoteRun below = under == null || raw(now) >= 1 ? null : under.stopped(now);
        return new EmoteRun(clip, start, fadeIn, fadeOut, left.leave, left.turn, now + left.turn * TURN_LEAD, below, below == null ? null : sides);
    }

    private EmoteRun leaving(double now) {
        if (leave < NEVER) {
            return this;
        }
        EmoteRun below = raw(now) >= 1 ? null : under;
        return new EmoteRun(clip, start, fadeIn, fadeOut, now, HALF_TURN * bodyAngle(now) / Math.PI, stop, below,
                below == null ? null : sides);
    }

    boolean stopping() {
        return stop < NEVER;
    }

    boolean over(double now) {
        return now >= stop + fadeOut && (under == null || under.over(now));
    }

    /** A one-shot has played. */
    boolean finished(double now) {
        return !clip.looped && now - start >= clip.endTick;
    }

    private double raw(double now) {
        return now <= start ? 0 : PoseClip.fadeIn(now - start, fadeIn);
    }

    private double own(double now) {
        return now <= stop ? raw(now) : raw(stop) * (1 - PoseClip.fadeIn(now - stop, fadeOut));
    }

    double weight(double now) {
        return under == null ? own(now) : 1 - (1 - own(now)) * (1 - under.weight(now));
    }

    /** {@link #weight} and the pose it applies to: {@code AhfHooks.RigPose} bones. */
    double pose(double now, double headYaw, double headPitch, double[][] out) {
        double weight = weight(now);
        if (weight <= 0) {
            return 0;
        }
        double mine = own(now) / weight;
        if (mine > 0) {
            sample(now, headYaw, headPitch, out);
        }
        if (mine < 1) {
            double[][] below = new double[out.length][CH];
            under.pose(now, headYaw, headPitch, below);
            mix(below, out, mine, sides);
        }
        if (weight < 1) {
            // AHF blends over the standing body with the same lerp + slerp.
            double[][] drawn = new double[out.length][];
            for (int b = 0; b < out.length; b++) {
                drawn[b] = out[b].clone();
            }
            double lift = mix(standing(out.length), drawn, weight, null) / weight;
            for (int b = PoseClip.HEAD; b <= PoseClip.LEFT_LEG; b++) {
                out[b][1] += lift;
            }
        }
        return weight;
    }

    private double clipTime(double now) {
        double played = now <= leave ? now : leave + RUN_OUT * (1 - Math.exp((leave - now) / RUN_OUT));
        double t = Math.max(played - start, 0);
        if (!clip.looped) {
            return Math.min(t, clip.endTick);
        }
        int end = clip.endTick + 1;
        return t < end ? t : clip.returnTick + (t - clip.returnTick) % (end - clip.returnTick);
    }

    private void sample(double now, double headYaw, double headPitch, double[][] out) {
        double t = clipTime(now);
        double[][] v = new double[PoseClip.BONES.length][CH];
        for (int b = 0; b < v.length; b++) {
            for (int ch = 0; ch < CH; ch++) {
                v[b][ch] = PoseClip.base(b, ch);
            }
            clip.applyAt(b, t, v[b]);
        }
        if (!clip.animates(PoseClip.HEAD)) {
            v[PoseClip.HEAD][3] = headPitch;
            v[PoseClip.HEAD][4] = headYaw;
        }
        double[] body = v[PoseClip.BODY], torso = v[PoseClip.TORSO];
        if (body[PoseClip.BEND] != 0) {
            addBend(torso, body);
        }
        PoseClip.socket(v, false);
        Matrix4d whole = clip.animates(PoseClip.BODY) ? whole(body, turning(body, now)) : null;
        for (int b = PoseClip.HEAD; b <= PoseClip.LEFT_LEG; b++) {
            if (whole != null) {
                place(whole, v[b]);
            }
            System.arraycopy(v[b], 0, out[b], 0, CH);
        }
    }

    private static void addBend(double[] to, double[] add) {
        double x = Math.cos(to[PoseClip.BEND_AXIS]) * to[PoseClip.BEND] + Math.cos(add[PoseClip.BEND_AXIS]) * add[PoseClip.BEND];
        double z = Math.sin(to[PoseClip.BEND_AXIS]) * to[PoseClip.BEND] + Math.sin(add[PoseClip.BEND_AXIS]) * add[PoseClip.BEND];
        to[PoseClip.BEND_AXIS] = Math.atan2(z, x);
        to[PoseClip.BEND] = Math.hypot(x, z);
    }

    /** Share of the whole-body transform left. */
    private double turned(double now) {
        return now <= leave ? 1 : turn == 0 ? 0 : 1 - StancePose.smooth(Math.min((now - leave) / turn, 1));
    }

    private double bodyAngle(double now) {
        return bodyAt(now).angle();
    }

    private Quaterniond bodyAt(double now) {
        double[] v = new double[CH];
        clip.applyAt(PoseClip.BODY, clipTime(now), v);
        return rotation(v);
    }

    private static Quaterniond rotation(double[] v) {
        Quaterniond q = new Quaterniond().rotationZYX(v[5], v[4], v[3]);
        return q.w < 0 ? q.mul(-1) : q;
    }

    /** Body rotation left; back the way round it was on when leaving, though the run out may pass 180 degrees. */
    private Turn turning(double[] body, double now) {
        double share = turned(now);
        Quaterniond q = rotation(body);
        if (share < 1 && q.dot(bodyAt(leave)) < 0) {
            q.mul(-1);
        }
        double sin = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        return new Turn(share, sin < 1e-9 ? new Quaterniond()
                : new Quaterniond().rotationAxis(2 * Math.atan2(sin, q.w) * share, q.x / sin, q.y / sin, q.z / sin));
    }

    private record Turn(double share, Quaterniond rotation) {
    }

    /** The {@code body} channels as AHF's renderer applies them (y up, blocks, about the hips), in part space (px). */
    private static Matrix4d whole(double[] v, Turn left) {
        Matrix4d parts = new Matrix4d().scale(-0.9375, -0.9375, 0.9375).translate(0, -1.501, 0).scale(1 / 16.0);
        return new Matrix4d(parts).invert()
                .translate(v[0] * left.share, v[1] * left.share + StancePose.PIVOT_Y, v[2] * left.share)
                .rotate(left.rotation)
                .translate(0, -StancePose.PIVOT_Y, 0).mul(parts);
    }

    private static void place(Matrix4d whole, double[] v) {
        Vector3d p = whole.transformPosition(new Vector3d(v[0], v[1], v[2]));
        v[0] = p.x;
        v[1] = p.y;
        v[2] = p.z;
        Matrix3d turned = whole.get3x3(new Matrix3d()).rotate(new Quaterniond().rotationZYX(v[5], v[4], v[3]));
        System.arraycopy(HumanoidRig.zyx(turned), 0, v, 3, 3);
    }

    private static double[][] standing(int bones) {
        double[][] v = new double[bones][CH];
        for (int b = 0; b < bones; b++) {
            for (int ch = 0; ch < 3; ch++) {
                v[b][ch] = PoseClip.base(b, ch);
            }
        }
        return v;
    }

    /** {@code to} = {@code from} towards {@code to}, soles kept between theirs; returns the shift that took, px. */
    private static double mix(double[][] from, double[][] to, double t, Vector3d @Nullable [] sides) {
        double floor = sole(from) * (1 - t) + sole(to) * t;
        for (int b = PoseClip.HEAD; b <= PoseClip.LEFT_LEG; b++) {
            mix(from[b], to[b], t, sides == null ? null : sides[b]);
        }
        double shift = floor - sole(to);
        for (int b = PoseClip.HEAD; b <= PoseClip.LEFT_LEG; b++) {
            to[b][1] += shift;
        }
        return shift;
    }

    /** Lowest corner of both feet, part space (y down). */
    private static double sole(double[][] pose) {
        double low = Double.NEGATIVE_INFINITY;
        for (int b = PoseClip.RIGHT_LEG; b <= PoseClip.LEFT_LEG; b++) {
            double[] v = pose[b];
            Quaterniond leg = new Quaterniond().rotationZYX(v[5], v[4], v[3]);
            Quaterniond knee = new Quaterniond().rotationAxis(v[PoseClip.BEND], Math.cos(v[PoseClip.BEND_AXIS]), 0,
                    Math.sin(v[PoseClip.BEND_AXIS]));
            for (int x = -2; x <= 2; x += 4) {
                for (int z = -2; z <= 2; z += 4) {
                    Vector3d p = leg.transform(knee.transform(new Vector3d(x, 6, z)).add(0, 6, 0));
                    low = Math.max(low, v[1] + p.y);
                }
            }
        }
        return low;
    }

    /** Shortest rotation taking {@code from} to {@code to}. */
    private static Quaterniond between(double[] from, double[] to) {
        Quaterniond q = new Quaterniond().rotationZYX(from[5], from[4], from[3]).conjugate()
                .mul(new Quaterniond().rotationZYX(to[5], to[4], to[3]));
        return q.w < 0 ? q.mul(-1) : q;
    }

    private static void mix(double[] from, double[] to, double t, @Nullable Vector3d side) {
        for (int ch = 0; ch < 3; ch++) {
            to[ch] = from[ch] + (to[ch] - from[ch]) * t;
        }
        Quaterniond q = between(from, to);
        // Beyond 90 degrees: the way round chosen at the start, so passing 180 does not flip it.
        if (side != null && q.w < Math.sqrt(0.5) && q.x * side.x + q.y * side.y + q.z * side.z < 0) {
            q.mul(-1);
        }
        double sin = Math.sqrt(q.x * q.x + q.y * q.y + q.z * q.z);
        Quaterniond turned = new Quaterniond().rotationZYX(from[5], from[4], from[3]);
        if (sin > 1e-9) {
            turned.rotateAxis(2 * Math.atan2(sin, q.w) * t, q.x / sin, q.y / sin, q.z / sin);
        }
        System.arraycopy(HumanoidRig.zyx(new Matrix3d().set(turned)), 0, to, 3, 3);
        double[] below = {0, 0, 0, 0, 0, 0, from[PoseClip.BEND_AXIS], from[PoseClip.BEND] * (1 - t)};
        to[PoseClip.BEND] *= t;
        addBend(to, below);
    }
}
