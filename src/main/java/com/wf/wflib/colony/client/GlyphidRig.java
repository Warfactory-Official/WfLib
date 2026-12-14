package com.wf.wflib.colony.client;

import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.NodeHide;
import com.wf.gemrender.gltf.NodeOscillate;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.PoseDriver;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.glyphid.GlyphidMotion;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** The glyphid's motion: procedural clips on {@code glyphid.glb}'s bones. */
public final class GlyphidRig {

    public static final ResourceLocation MESH =
            Ids.of(WFLib.MODID, "models/entity/glyphid.glb");

    /** The walk clip, scrubbed by accumulated limb swing in radians. */
    public static final String WALK = "walk";
    /** The bite clip, scrubbed by the attack animation's 0-to-1 progress. */
    public static final String BITE = "bite";

    /** How far a mandible swings at full bite, degrees. */
    private static final double JAW_SNAP = 20.0;

    /** The five plates an {@link EntityGlyphid#armor()} bit switches off, in bit order. */
    private static final int ARMOR_BITS = 5;

    private GlyphidRig() {
    }

    /** Procedural clips against {@code glyphid.glb}'s node table. @param armor by armour bits; [FULL_ARMOR] = null */
    public record Clips(GltfAnimation walk, GltfAnimation bite, GltfAnimation[] armor) {
    }

    public static Clips clips(NodeTable table) {
        GltfAnimation walk = GltfAnimation.procedural(WALK, GlyphidMotion.CYCLE, drivers(table, GlyphidMotion.WALK));
        List<PoseDriver> bite = new ArrayList<>(List.of(drivers(table, GlyphidMotion.BITE)));
        int jawLeft = slot(table, "jaw_left"), jawRight = slot(table, "jaw_right");
        bite.add(GlyphidBite.about(table, slot(table, "jaw_top"), 1.0f, 0.0f, 0.0f, rad(-JAW_SNAP)));
        bite.add(GlyphidBite.about(table, jawLeft, 0.0f, 1.0f, 0.0f, rad(JAW_SNAP)));
        bite.add(GlyphidBite.about(table, jawLeft, 1.0f, 0.0f, 0.0f, rad(JAW_SNAP)));
        bite.add(GlyphidBite.about(table, jawRight, 0.0f, 1.0f, 0.0f, rad(-JAW_SNAP)));
        bite.add(GlyphidBite.about(table, jawRight, 1.0f, 0.0f, 0.0f, rad(JAW_SNAP)));
        GltfAnimation[] armor = armour(table, new int[]{slot(table, "armor_front"), slot(table, "armor_left"),
                slot(table, "armor_right"), slot(table, "arm_l_armor"), slot(table, "arm_r_armor")});
        return new Clips(walk, GltfAnimation.procedural(BITE, 1.0f, bite.toArray(new PoseDriver[0])), armor);
    }

    private static PoseDriver[] drivers(NodeTable table, List<GlyphidMotion.Osc> table0) {
        PoseDriver[] out = new PoseDriver[table0.size()];
        for (int i = 0; i < out.length; i++) {
            GlyphidMotion.Osc o = table0.get(i);
            out[i] = NodeOscillate.about(table, slot(table, GlyphidSkeleton.PARTS[o.body()].node()), o.ax(), o.ay(), o.az(),
                    rad(o.baseDeg()), rad(o.ampDeg()), o.period(), o.phase());
        }
        return out;
    }

    static int slot(NodeTable table, String node) {
        int slot = table.slotOfName(node);
        if (slot < 0) {
            throw new IllegalStateException(MESH + " has no node '" + node + "'");
        }
        return slot;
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

    private static float rad(double degrees) {
        return (float) Math.toRadians(degrees);
    }
}
