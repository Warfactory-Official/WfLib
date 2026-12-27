package com.wf.wflib.carry.client;

import com.wf.wflib.carry.api.client.CarryLook;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Load placement + fist goals: {@link #body} in player model space (+Y down, -Z ahead), {@link #view} in view space. */
final class CarryHold {
    /** Middle of the fists from the middle of the arm pivots, model blocks. */
    private static final Vector3fc WAIST = new Vector3f(0, 0.45F, -0.32F);
    /** Middle of the fists from the eye, m. */
    private static final Vector3fc VIEW = new Vector3f(0, -0.34F, -0.62F);
    /** Front end up, rad. */
    private static final float TILT = 0.1F;
    private static final float LIFT_S = 0.45F;
    /** Unlifted: this much lower, front end further down. */
    private static final float LIFT_DROP = 0.35F, LIFT_TILT = -0.45F;
    /** Per walk cycle: dip, m; seesaw, rad. */
    private static final float DIP = 0.025F, SEESAW = 0.035F;
    /** rad per rad/s of turning; limit. */
    private static final float LAG = 0.03F, LAG_MAX = 0.12F;

    final Matrix4f load = new Matrix4f();
    /** 0 right, 1 left. */
    final Vector3f[] fist = {new Vector3f(), new Vector3f()};

    /** @param lift 0 just picked up .. 1 held @param walk vanilla limb swing position @param pace limb swing amount @param turn yaw rate, rad/s */
    void body(CarryLook.Load l, Vector3fc pivots, float lift, float walk, float pace, float turn) {
        place(l, load.translation(pivots).translate(WAIST).scale(-1, -1, 1), lift, walk, pace, turn);
    }

    void view(CarryLook.Load l, float lift, float walk, float pace, float turn) {
        place(l, load.translation(VIEW), lift, walk, pace, turn);
    }

    /** {@code load} on entry: +Y up, -Z ahead, +X carrier's right. */
    private void place(CarryLook.Load l, Matrix4f load, float lift, float walk, float pace, float turn) {
        float up = eased(lift), step = walk * 0.6662F, p = Math.min(pace, 1);
        load.translate(0, -LIFT_DROP * (1 - up) - DIP * p * (float) Math.abs(Math.sin(step)), 0)
                .rotateY(Math.clamp(turn * LAG, -LAG_MAX, LAG_MAX))
                .rotateZ(-Mth.lerp(up, LIFT_TILT, TILT) + SEESAW * p * (float) Math.sin(step))
                .rotateY(-Mth.HALF_PI)
                .translate(-(l.front().x() + l.rear().x()) / 2, -(l.front().y() + l.rear().y()) / 2,
                        -(l.front().z() + l.rear().z()) / 2);
        load.transformPosition(l.rear(), fist[0]);
        load.transformPosition(l.front(), fist[1]);
    }

    static float lift(float seconds) {
        return Math.min(1, seconds / LIFT_S);
    }

    private static float eased(float t) {
        return t * t * (3 - 2 * t);
    }
}
