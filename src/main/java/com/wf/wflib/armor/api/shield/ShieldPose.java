package com.wf.wflib.armor.api.shield;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Where a held shield is, from its holder's feet; {@code side} -1 = left arm, +1 = right. The drawn shield uses the same numbers. */
public final class ShieldPose {
    /** Raised: plate top above the eye, ahead of the body, off centre so the other hand shoots past the edge. */
    public static final double TOP = 0.16, AHEAD = 0.48, ASIDE = 0.12;
    /** Raised: tilts with the look about this far below the eye. */
    public static final double PIVOT = 0.2;
    public static final float MAX_TILT = 35.0F;
    /** Lowered: beside the hip, face outward. */
    public static final double HIP_ASIDE = 0.42, HIP_UP = 0.80 / 1.62, HIP_AHEAD = 0.06;

    /** Grip bar behind the plate, model frame of {@link #body} ({@code riot_shield.json} [8, 7.3, 9.3] / 16 - 0.5). */
    public static final Vector3fc GRIP = new Vector3f(0, -0.04F, 0.08F);
    /** {@code PlayerRenderer.scale}, its crouch offset. */
    private static final float PLAYER_SCALE = 0.9375F, CROUCH_DROP = 0.125F;

    private ShieldPose() {
    }

    public static ShieldPlate.Frame raised(Vec3 feet, double eye, float yaw, float pitch, double height, int side) {
        double tilt = Math.toRadians(Math.clamp(pitch, -MAX_TILT, MAX_TILT));
        Vec3 ahead = ahead(yaw);
        Vec3 right = right(ahead);
        Vec3 forward = ahead.scale(Math.cos(tilt)).add(0, -Math.sin(tilt), 0);
        Vec3 up = ahead.scale(Math.sin(tilt)).add(0, Math.cos(tilt), 0);
        Vec3 centre = feet.add(0, eye - PIVOT, 0).add(forward.scale(AHEAD))
                .add(up.scale(TOP + PIVOT - height / 2)).add(right.scale(side * ASIDE));
        double low = centre.y - up.y * height / 2 - feet.y;
        return new ShieldPlate.Frame(low < 0 ? centre.add(0, -low, 0) : centre, right, up, forward);
    }

    public static ShieldPlate.Frame lowered(Vec3 feet, double eye, float bodyYaw, int side) {
        Vec3 ahead = ahead(bodyYaw);
        Vec3 out = right(ahead).scale(side);
        return new ShieldPlate.Frame(feet.add(out.scale(HIP_ASIDE)).add(ahead.scale(HIP_AHEAD)).add(0, eye * HIP_UP, 0),
                ahead.scale(-side), new Vec3(0, 1, 0), out);
    }

    /**
     * Shield model (+x right, +y up, -z away from the holder) -> {@code e}'s body model space (blocks, y down).
     * {@code headYaw} off the body, {@code up} 0 lowered .. 1 raised.
     */
    public static Matrix4f body(LivingEntity e, ShieldItem item, float headYaw, float headPitch, float up, Matrix4f out) {
        int side = Shields.side(e);
        // Yaw 180 = -z ahead, +x right.
        ShieldPlate.Frame low = lowered(Vec3.ZERO, e.getEyeHeight(), 180, side);
        ShieldPlate.Frame high = raised(Vec3.ZERO, e.getEyeHeight(), 180 + headYaw, headPitch, item.plate().height(), side);
        Vector3f centre = low.centre().toVector3f().lerp(high.centre().toVector3f(), up);
        out.scaling(-1, -1, 1).translate(0, -1.501F, 0);
        if (e instanceof Player) {
            out.scale(1 / PLAYER_SCALE).translate(0, e.isCrouching() ? CROUCH_DROP : 0, 0);
        }
        return out.translate(centre).rotate(turn(low).slerp(turn(high), up));
    }

    private static Quaternionf turn(ShieldPlate.Frame f) {
        return new Matrix3f(f.right().toVector3f(), f.up().toVector3f(), f.forward().toVector3f().negate())
                .getNormalizedRotation(new Quaternionf());
    }

    private static Vec3 ahead(float yaw) {
        double r = Math.toRadians(yaw);
        return new Vec3(-Math.sin(r), 0, Math.cos(r));
    }

    private static Vec3 right(Vec3 ahead) {
        return new Vec3(-ahead.z, 0, ahead.x);
    }
}
