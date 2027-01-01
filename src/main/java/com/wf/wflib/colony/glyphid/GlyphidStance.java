package com.wf.wflib.colony.glyphid;

import com.wf.wflib.platform.world.Levels;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;

/** Which way a clinging bug's feet and nose point: legs to the surface. Stepped on both sides from the same inputs. */
public final class GlyphidStance {

    private static final Vec3[] SIDES = {Levels.vec(0, -1, 0), Levels.vec(1, 0, 0), Levels.vec(-1, 0, 0), Levels.vec(0, 0, 1), Levels.vec(0, 0, -1), Levels.vec(0, 1, 0)};
    private static final double REACH = 1.6;
    private static final double TURN = 0.3, LEVEL = 0.02;
    private static final double MOVING_SQ = 1.0E-4;
    /** Surface choice: against facing the motion, for the present one, for the floor. */
    private static final double HEAD_ON = 2.5, KEEP = 0.45, FLOOR = 0.15;

    private final Quaterniond now = new Quaterniond(), before = new Quaterniond();
    private Vec3 offset = Vec3.ZERO, offsetO = Vec3.ZERO;
    private Vec3 motion = Vec3.ZERO;
    private Vec3 surface = SIDES[0];
    private Vec3 nose = Levels.vec(0, 0, 1);
    private boolean tilted;

    /** Off level ground; false => plain yaw. */
    public boolean tilted() {
        return tilted;
    }

    public void step(Entity bug, boolean clinging, float yaw) {
        before.set(now);
        offsetO = offset;
        Quaterniond level = new Quaterniond().rotationY(Math.toRadians(-yaw));
        if (!clinging) {
            motion = Vec3.ZERO;
            surface = SIDES[0];
            if (!tilted) {
                now.set(level);
                before.set(level);
                return;
            }
            now.slerp(level, TURN);
            offset = offset.scale(1 - TURN);
            tilted = Math.abs(now.dot(level)) < 1 - LEVEL * LEVEL;
            return;
        }
        if (!tilted) {
            now.set(level);
            before.set(level);
            nose = Vec3.directionFromRotation(0, yaw);
            tilted = true;
        }
        Vec3 moved = Levels.vec(bug.getX() - bug.xo, bug.getY() - bug.yo, bug.getZ() - bug.zo);
        motion = motion.lerp(moved, 0.35);
        Vec3 heading = motion.lengthSqr() > MOVING_SQ ? motion.normalize() : Vec3.ZERO;
        AABB box = bug.getBoundingBox();
        Vec3 centre = box.getCenter();

        double best = Double.NEGATIVE_INFINITY;
        double distance = box.getYsize() / 2;
        Vec3 chosen = null;
        for (Vec3 side : SIDES) {
            double half = side.y != 0 ? box.getYsize() / 2 : box.getXsize() / 2;
            double gap = gap(bug.level(), box, side);
            if (gap > REACH) {
                continue;
            }
            double score = -gap - HEAD_ON * Math.abs(heading.dot(side)) + (side == surface ? KEEP : 0) + (side == SIDES[0] ? FLOOR : 0);
            if (score > best) {
                best = score;
                chosen = side;
                distance = half + gap;
            }
        }
        if (chosen != null) {
            surface = chosen;
        }
        Vec3 up = surface.scale(-1);
        if (heading != Vec3.ZERO) {
            Vec3 square = up.subtract(heading.scale(up.dot(heading)));
            if (square.lengthSqr() > 0.05) {
                up = square.normalize();
                nose = heading;
            }
        }
        Vec3 ahead = nose.subtract(up.scale(nose.dot(up)));
        if (ahead.lengthSqr() < 1.0E-3) {
            Vec3 old = vec(now.transform(new Vector3d(0, 1, 0)));
            ahead = old.subtract(up.scale(old.dot(up)));
        }
        ahead = ahead.normalize();
        nose = ahead;
        Vec3 side = up.cross(ahead);
        Quaterniond want = new Quaterniond().setFromNormalized(new Matrix3d(side.x, side.y, side.z, up.x, up.y, up.z, ahead.x, ahead.y, ahead.z));
        now.slerp(want, TURN);
        Vec3 feet = centre.add(surface.scale(distance));
        offset = offset.lerp(feet.subtract(bug.position()), TURN);
    }

    /** Distance the box can go towards {@code side}. */
    private static double gap(Level level, AABB box, Vec3 side) {
        AABB core = box.deflate(box.getXsize() * 0.3, box.getYsize() * 0.2, box.getZsize() * 0.3);
        double inset = side.y != 0 ? box.getYsize() * 0.2 : box.getXsize() * 0.3;
        for (double d = 0.1; d <= REACH + 0.1; d += 0.25) {
            if (!level.noBlockCollision(null, Levels.moved(core, side.scale(d + inset)))) {
                return Math.max(0, d - 0.1);
            }
        }
        return Double.MAX_VALUE;
    }

    private static Vec3 vec(Vector3d v) {
        return Levels.vec(v.x, v.y, v.z);
    }

    public Quaternionf rotation(float partial, Quaternionf out) {
        Quaterniond q = before.slerp(now, partial, new Quaterniond());
        return out.set((float) q.x, (float) q.y, (float) q.z, (float) q.w);
    }

    /** Body frame (+Z nose, +Y up) to world. */
    public Quaterniond rotation(Quaterniond out) {
        return out.set(now);
    }

    /** From the entity's position to the feet. */
    public Vec3 offset(float partial) {
        return offsetO.lerp(offset, partial);
    }
}
