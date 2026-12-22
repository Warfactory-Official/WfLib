package com.wf.wflib.pda.api.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.view.api.HandClip;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Pull-out pose of the held PDA relative to its hold: fist path and wrist roll of the clip, authored tilt and settle. */
public final class PdaDraw {
    private static final ResourceLocation CLIP = Ids.of(WFLib.MODID, "pda/draw.json");
    /** Clip wrist roll over a box held by both hands. */
    private static final float ROLL_SHARE = 0.6f;
    /** Degrees about X at 0: screen leans away. */
    private static final float LEAN = -34;
    /** Overshoot past the hold: m, degrees. */
    private static final float OVER_RISE = 0.016f;
    private static final float OVER_LEAN = 5;
    private static final float OVER_FROM = 0.5f;
    /** Give under the power press: m, degrees. */
    private static final float PUSH_DROP = 0.005f;
    private static final float PUSH_TURN = 2;

    private static final Vector3f FIST = new Vector3f();
    private static final Vector3f HOLD = new Vector3f();
    private static final Vector3f OTHER = new Vector3f();
    private static final Quaternionf Q = new Quaternionf();
    private static HandClip clip;

    private PdaDraw() {
    }

    /**
     * {@code local} = T(hold + offset) R; model tilt and scale go on after.
     *
     * @param drawn 0 = away, 1 = held
     * @param push  {@link PdaPower#push()}
     */
    public static void pose(Matrix4f local, Vector3f hold, float drawn, float push) {
        if (clip == null) {
            clip = HandClip.load(Minecraft.getInstance().getResourceManager(), CLIP);
        }
        local.translation(hold);
        if (drawn < 1) {
            float rolled = fists(clip.duration * drawn, FIST);
            float held = fists(clip.duration, HOLD);
            float over = over(drawn);
            local.translateLocal(FIST.x - HOLD.x, FIST.y - HOLD.y + over * OVER_RISE, FIST.z - HOLD.z)
                    .rotateZ((rolled - held) * ROLL_SHARE)
                    .rotateX((float) Math.toRadians(lean(drawn) + over * OVER_LEAN));
        }
        if (push > 0) {
            local.translateLocal(0, -push * PUSH_DROP, 0).rotateZ((float) Math.toRadians(-push * PUSH_TURN))
                    .rotateX((float) Math.toRadians(-push * PUSH_TURN));
        }
    }

    /** Rise and fall-back between {@link #OVER_FROM} and the hold, 0 at both. */
    static float over(float drawn) {
        float s = Math.clamp((drawn - OVER_FROM) / (1 - OVER_FROM), 0, 1);
        return (float) (Math.sin(Math.PI * s) * (1 - s) * 1.6);
    }

    static float lean(float drawn) {
        float left = 1 - Math.min(1, drawn / 0.75f);
        return LEAN * left * left;
    }

    /** @return left-to-right fist line about Z, rad */
    private static float fists(float seconds, Vector3f mid) {
        clip.sample(clip.right, seconds, mid, Q);
        clip.sample(clip.left, seconds, OTHER, Q);
        float roll = (float) Math.atan2(mid.y - OTHER.y, mid.x - OTHER.x);
        mid.add(OTHER).mul(0.5f);
        return roll;
    }
}
