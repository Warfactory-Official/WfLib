package com.wf.wflib.colony.client;

import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.NodeHide;
import com.wf.gemrender.gltf.NodeOscillate;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.PoseDriver;
import com.wf.wflib.colony.api.EntityGlyphid;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import com.wf.wflib.core.api.WFLib;

/** The glyphid's motion: procedural clips on {@code glyphid.glb}'s bones. */
public final class GlyphidRig {

    public static final ResourceLocation MESH =
            ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "models/entity/glyphid.glb");

    /** The walk clip, scrubbed by accumulated limb swing in radians. */
    public static final String WALK = "walk";
    /** The bite clip, scrubbed by the attack animation's 0-to-1 progress. */
    public static final String BITE = "bite";

    /** How far a leg lifts and swings, and how far the knee is bent, degrees. */
    private static final double STEP = 15.0;
    private static final double BEND = 60.0;
    /** How far an arm segment swings about its own joint, degrees. */
    private static final double ARM_SWING = 20.0;
    /** How far the forearm folds, degrees. */
    private static final double ARM_FOLD = 45.0;
    /** How far a mandible swings at full bite, and how far the head dips through one, degrees. */
    private static final double JAW_SNAP = 20.0;
    private static final double HEAD_TILT = 30.0;

    /** 1 unit = 1 walk cycle (whole strides); pose cache buckets fall across a cycle, not a second. */
    private static final float CYCLE = 1.0f;

    private static final float TAU = (float) (Math.PI * 2.0);

    /** The five plates an {@link EntityGlyphid#armor()} bit switches off, in bit order. */
    private static final int ARMOR_BITS = 5;

    private GlyphidRig() {
    }

    /** Procedural clips against {@code glyphid.glb}'s node table. @param armor by armour bits; [FULL_ARMOR] = null */
    public record Clips(GltfAnimation walk, GltfAnimation bite, GltfAnimation[] armor) {
    }

    public static Clips clips(NodeTable table) {
        int head = slot(table, "head");
        int[] legUpper = new int[6];
        int[] legLower = new int[6];
        for (int i = 0; i < 3; i++) {
            legUpper[i] = slot(table, "leg_l" + i + "_upper");
            legLower[i] = slot(table, "leg_l" + i + "_lower");
            legUpper[3 + i] = slot(table, "leg_r" + i + "_upper");
            legLower[3 + i] = slot(table, "leg_r" + i + "_lower");
        }
        GltfAnimation walk = walk(table, slot(table, "arm_l_upper"), slot(table, "arm_l_mid"), slot(table, "arm_l_lower"),
                slot(table, "arm_r_upper"), slot(table, "arm_r_mid"), slot(table, "arm_r_lower"), legUpper, legLower);
        GltfAnimation bite = bite(table, head, slot(table, "jaw_top"), slot(table, "jaw_left"), slot(table, "jaw_right"));
        GltfAnimation[] armor = armour(table, new int[]{slot(table, "armor_front"), slot(table, "armor_left"),
                slot(table, "armor_right"), slot(table, "arm_l_armor"), slot(table, "arm_r_armor")});
        return new Clips(walk, bite, armor);
    }

    static int slot(NodeTable table, String node) {
        int slot = table.slotOfName(node);
        if (slot < 0) {
            throw new IllegalStateException(MESH + " has no node '" + node + "'");
        }
        return slot;
    }

    /** 8 limbs, one clock, 8 phases: the phase offsets alone make six legs read as walking, not twitching. */
    private static GltfAnimation walk(NodeTable table, int leftUpper, int leftMid, int leftLower,
                                      int rightUpper, int rightMid, int rightLower,
                                      int[] legUpper, int[] legLower) {
        List<PoseDriver> drivers = new ArrayList<>();

        float lead = -0.25f;
        float trail = -0.5f;
        float follow = -0.375f;

        drivers.add(NodeOscillate.fixed(table, leftUpper, 0.0f, 1.0f, 0.0f, rad(10.0)));
        drivers.add(swing(table, leftUpper, 1.0f, 0.0f, 0.0f, 35.0, ARM_SWING, lead));
        float[] leftElbow = combine(ARM_SWING, 0.0f, -ARM_SWING, lead);
        drivers.add(NodeOscillate.about(table, leftMid, 1.0f, 0.0f, 0.0f, rad(-75.0), rad(leftElbow[0]),
                CYCLE, leftElbow[1]));
        drivers.add(swing(table, leftLower, 1.0f, 0.0f, 0.0f, 90.0, -ARM_FOLD, 0.0f));

        // Half a cycle out of step with the left.
        drivers.add(NodeOscillate.fixed(table, rightUpper, 0.0f, 1.0f, 0.0f, rad(-10.0)));
        drivers.add(swing(table, rightUpper, 1.0f, 0.0f, 0.0f, 35.0, ARM_SWING, trail));
        float[] rightElbow = combine(-ARM_SWING, trail, ARM_SWING, follow);
        drivers.add(NodeOscillate.about(table, rightMid, 1.0f, 0.0f, 0.0f, rad(-75.0), rad(rightElbow[0]),
                CYCLE, rightElbow[1]));
        drivers.add(swing(table, rightLower, 1.0f, 0.0f, 0.0f, 90.0, -ARM_FOLD, follow));

        for (int i = 0; i < 3; i++) {
            double flip = i == 1 ? -1.0 : 1.0;

            drivers.add(swing(table, legUpper[i], 0.0f, 1.0f, 0.0f, i * 30.0 - 15.0, 7.5 * flip, 0.0f));
            drivers.add(swing(table, legUpper[i], 0.0f, 0.0f, 1.0f, STEP, STEP * flip, lead));
            drivers.add(swing(table, legLower[i], 0.0f, 0.0f, 1.0f, -BEND, -STEP * flip, lead));

            drivers.add(swing(table, legUpper[3 + i], 0.0f, 1.0f, 0.0f, i * 30.0 - 45.0, 7.5 * flip, 0.0f));
            drivers.add(swing(table, legUpper[3 + i], 0.0f, 0.0f, 1.0f, -STEP, STEP * flip, lead));
            drivers.add(swing(table, legLower[3 + i], 0.0f, 0.0f, 1.0f, BEND, -STEP * flip, lead));
        }

        return GltfAnimation.procedural(WALK, CYCLE, drivers.toArray(new PoseDriver[0]));
    }

    /** Head dips through the swing; all three plates snap shut on the second half of it. */
    private static GltfAnimation bite(NodeTable table, int head, int jawTop, int jawLeft, int jawRight) {
        return GltfAnimation.procedural(BITE, 1.0f,
                // sin(pi*t) over the bite's one unit: up then down, peak mid-swing.
                NodeOscillate.about(table, head, 0.0f, 0.0f, 1.0f, 0.0f, rad(HEAD_TILT), 2.0f, 0.0f),
                GlyphidBite.about(table, jawTop, 1.0f, 0.0f, 0.0f, rad(-JAW_SNAP)),
                GlyphidBite.about(table, jawLeft, 0.0f, 1.0f, 0.0f, rad(JAW_SNAP)),
                GlyphidBite.about(table, jawLeft, 1.0f, 0.0f, 0.0f, rad(JAW_SNAP)),
                GlyphidBite.about(table, jawRight, 0.0f, 1.0f, 0.0f, rad(-JAW_SNAP)),
                GlyphidBite.about(table, jawRight, 1.0f, 0.0f, 0.0f, rad(JAW_SNAP)));
    }

    /** One clip per combination of plates still attached, indexed by {@link EntityGlyphid#armor()}'s bits. */
    private static GltfAnimation[] armour(NodeTable table, int[] plates) {
        GltfAnimation[] clips = new GltfAnimation[EntityGlyphid.FULL_ARMOR + 1];
        for (int bits = 0; bits < EntityGlyphid.FULL_ARMOR; bits++) {
            List<PoseDriver> drivers = new ArrayList<>(ARMOR_BITS);
            for (int bit = 0; bit < ARMOR_BITS; bit++) {
                if ((bits & (1 << bit)) == 0) {
                    drivers.add(NodeHide.of(table, plates[bit]));
                }
            }
            clips[bits] = GltfAnimation.procedural("armor" + bits, drivers.toArray(new PoseDriver[0]));
        }
        return clips;
    }

    /** Body transform -> mesh's own frame. */
    public static Matrix4f mount(Matrix4f matrix, float scale) {
        return matrix.translate(0.0f, -1.5078125f, 0.0f)
                .rotateX((float) Math.PI)
                .translate(0.0f, -1.5f, 0.0f)
                .scale(scale);
    }

    private static NodeOscillate swing(NodeTable table, int slot, float axisX, float axisY, float axisZ,
                                       double baseDegrees, double amplitudeDegrees, float phaseTurns) {
        return NodeOscillate.about(table, slot, axisX, axisY, axisZ, rad(baseDegrees),
                rad(amplitudeDegrees), CYCLE, phaseTurns);
    }

    /** {@code A sin(t+a) + B sin(t+b)} -> one (amplitude, phase) pair, degrees and turns. */
    private static float[] combine(double ampA, float turnsA, double ampB, float turnsB) {
        double sine = ampA * Math.cos(TAU * turnsA) + ampB * Math.cos(TAU * turnsB);
        double cosine = ampA * Math.sin(TAU * turnsA) + ampB * Math.sin(TAU * turnsB);
        return new float[] { (float) Math.hypot(sine, cosine), (float) (Math.atan2(cosine, sine) / TAU) };
    }

    private static float rad(double degrees) {
        return (float) Math.toRadians(degrees);
    }
}
