package com.wf.wflib.colony.client;

import com.wf.gemrender.gltf.AnimationDrive;
import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.NodeHide;
import com.wf.gemrender.gltf.NodeRotation;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.PoseDriver;
import com.wf.gemrender.vendor.mcgltf.animation.GltfAnimationCreator;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidMotion;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** {@link GlyphidMotion} and the wings as clips on {@code glyphid.glb}'s bones; one per loaded model. */
public final class GlyphidRig {

    public static final ResourceLocation MESH =
            Ids.of(WFLib.MODID, "models/entity/glyphid.glb");

    /** Pose layers, in composition order. */
    static final int GAIT = 0, IDLE = 1, BITE = 2, FLINCH = 3, WINGS = FLINCH + GlyphidAnatomy.PARTS, ARMOR = WINGS + 1,
            LOST = ARMOR + 1, LAYERS = LOST + 1;

    /** How far a mandible swings at full bite, degrees. */
    private static final double JAW_SNAP = 20.0;
    /** The five plates an {@link EntityGlyphid#armor()} bit switches off, in bit order. */
    private static final int ARMOR_BITS = 5;
    /** Steps of a full stride / turn / tuck / crouch; {@link #FAR} times coarser from pose LOD 1. */
    private static final int STEPS = 16, FAR = 4;
    private static final int IDLE_STEPS = 8;
    /** Flinch clip time = value + this. */
    private static final float FLINCH_ZERO = 0.5f;

    /** Pose scratch offsets of each body's rotation; -1 = moves with the root. */
    private final int[] rotation = new int[GlyphidSkeleton.BODIES];
    private final int rootRotation, rootTranslation;
    private final GltfAnimation bite;
    private final GltfAnimation[] idle = new GltfAnimation[IDLE_STEPS + 1], flinch = new GltfAnimation[GlyphidAnatomy.PARTS],
            armor, wings = new GltfAnimation[STEPS + 1];
    final GltfAnimation noWings;
    private final ConcurrentHashMap<Integer, GltfAnimation> gaits = new ConcurrentHashMap<>();

    /** One {@link GlyphidMotion} layer; {@code time} is its argument. Rig identity => value equality. */
    private record Layer(GlyphidRig rig, Motion motion, float cycleSeconds) implements PoseDriver {

        @Override
        public void apply(float time, float[] scratch) {
            motion.write(rig.new Writer(scratch), time);
        }
    }

    private interface Motion {
        void write(GlyphidMotion.Joints out, double time);
    }

    private final class Writer implements GlyphidMotion.Joints {

        private final float[] scratch;

        private Writer(float[] scratch) {
            this.scratch = scratch;
        }

        @Override
        public void rotate(int body, float ax, float ay, float az, double radians) {
            NodeRotation.compose(scratch, rotation[body], ax, ay, az, (float) radians);
        }

        @Override
        public void root(Vector3d t, Quaterniond q) {
            scratch[rootTranslation] = (float) t.x;
            scratch[rootTranslation + 1] = (float) t.y;
            scratch[rootTranslation + 2] = (float) t.z;
            scratch[rootRotation] = (float) q.x;
            scratch[rootRotation + 1] = (float) q.y;
            scratch[rootRotation + 2] = (float) q.z;
            scratch[rootRotation + 3] = (float) q.w;
        }
    }

    GlyphidRig(NodeTable table) {
        int root = slot(table, "body");
        rootRotation = NodeRotation.offsetOf(table, root);
        rootTranslation = table.offsetFor(root, GltfAnimationCreator.TRANSLATION_PATH);
        for (int i = 0; i < rotation.length; i++) {
            int slot = slot(table, GlyphidSkeleton.PARTS[i].node());
            rotation[i] = slot == root ? -1 : NodeRotation.offsetOf(table, slot);
        }

        for (int i = 1; i <= IDLE_STEPS; i++) {
            double weight = i / (double) IDLE_STEPS;
            idle[i] = clip("idle" + i, GlyphidMotion.IDLE_SECONDS, (out, t) -> GlyphidMotion.idle(out, t, weight));
        }
        for (GlyphidAnatomy.Part part : GlyphidAnatomy.Part.VALUES) {
            if (part != GlyphidAnatomy.Part.CENTER) {
                flinch[part.ordinal()] = clip("flinch_" + part, 0.0f, (out, t) -> GlyphidMotion.flinch(out, part, t - FLINCH_ZERO));
            }
        }

        int jawLeft = slot(table, "jaw_left"), jawRight = slot(table, "jaw_right");
        bite = GltfAnimation.procedural("bite", 1.0f, new Layer(this, GlyphidMotion::bite, 1.0f),
                GlyphidBite.about(table, slot(table, "jaw_top"), 1.0f, 0.0f, 0.0f, rad(-JAW_SNAP)),
                GlyphidBite.about(table, jawLeft, 0.0f, 1.0f, 0.0f, rad(JAW_SNAP)),
                GlyphidBite.about(table, jawLeft, 1.0f, 0.0f, 0.0f, rad(JAW_SNAP)),
                GlyphidBite.about(table, jawRight, 0.0f, 1.0f, 0.0f, rad(-JAW_SNAP)),
                GlyphidBite.about(table, jawRight, 1.0f, 0.0f, 0.0f, rad(JAW_SNAP)));

        armor = armour(table, new int[]{slot(table, "armor_front"), slot(table, "armor_left"),
                slot(table, "armor_right"), slot(table, "arm_l_armor"), slot(table, "arm_r_armor")});

        for (int i = 0; i <= STEPS; i++) {
            wings[i] = GltfAnimation.procedural("wings" + i, GlyphidWings.beat(table, i / (float) STEPS));
        }
        noWings = GltfAnimation.procedural("no_wings", GlyphidWings.hidden(table));
    }

    /** Whole-body clips by name, for the model gallery. */
    public Map<String, AnimationDrive> previews(NodeTable table) {
        Layer stand = new Layer(this, (out, t) -> GlyphidMotion.locomotion(out, 0, 0, 0, 0, 0), 0),
                walk = new Layer(this, (out, t) -> GlyphidMotion.locomotion(out, t, 1, 0, 0, 0), 1.0f),
                tuck = new Layer(this, (out, t) -> GlyphidMotion.locomotion(out, 0, 0, 0, 1, 0), 0);
        Map<String, AnimationDrive> out = new LinkedHashMap<>();
        out.put("stand", AnimationDrive.cyclic(idle[IDLE_STEPS].with(stand).with(noWings.drivers().toArray(new PoseDriver[0])), 1.0f));
        out.put("walk", AnimationDrive.cyclic(noWings.with(walk), 1.0f));
        out.put("bite", AnimationDrive.ranged(bite.with(stand).with(noWings.drivers().toArray(new PoseDriver[0])), 0.0f, 1.0f));
        out.put("fly", AnimationDrive.cyclic(wings[STEPS].with(tuck), 1.0f));
        return out;
    }

    private GltfAnimation clip(String name, float seconds, Motion motion) {
        return GltfAnimation.procedural(name, seconds, new Layer(this, motion, seconds));
    }

    /** Clips and times of {@code bug}'s motion, layers {@link #GAIT}..{@link #ARMOR}. */
    void pose(EntityGlyphid bug, float partial, int lod, GltfAnimation[] clips, float[] times) {
        var a = bug.animator();
        float crouch = 0;
        for (GlyphidAnatomy.Part part : GlyphidAnatomy.Part.VALUES) {
            float x = a.flinching() ? a.flinch(part, partial) : 0;
            int i = FLINCH + part.ordinal();
            if (part == GlyphidAnatomy.Part.CENTER) {
                crouch = x;
            }
            clips[i] = x == 0 ? null : flinch[part.ordinal()];
            times[i] = clips[i] == null ? 0 : x + FLINCH_ZERO;
        }
        float fly = a.fly(partial);
        gait(clips, times, a.gait(partial), a.stride(partial), a.turn(partial), fly, crouch, lod);

        clips[IDLE] = lod > 0 ? null : idle[Math.round(bug.idleWeight(partial) * IDLE_STEPS)];
        times[IDLE] = clips[IDLE] == null ? 0 : bug.idleTime(partial);

        float swing = bug.getAttackAnim(partial);
        clips[BITE] = swing > 0 ? bite : null;
        times[BITE] = swing;

        // Lost wings (all of a wingless bug's) are hidden by LOST.
        boolean winged = (bug.lost() & GlyphidAnatomy.WINGS) != GlyphidAnatomy.WINGS;
        clips[WINGS] = winged ? wings[Math.round(fly * STEPS)] : null;
        times[WINGS] = winged && fly > 0 ? GlyphidWings.phase(bug, partial) : 0;
        clips[ARMOR] = armor(bug.armor());
        times[ARMOR] = 0;
    }

    /** Layer {@link #GAIT}; a standing bug's time is pinned, so a crowd at rest is one pose. */
    void gait(GltfAnimation[] clips, float[] times, float gait, float stride, float turn, float fly, float crouch, int lod) {
        int s = step(stride, lod), t = step(turn, lod), f = step(fly, lod), c = step(crouch, lod);
        // Each in -STEPS..STEPS.
        int key = s + 32 | t + 32 << 6 | f + 32 << 12 | c + 32 << 18;
        GltfAnimation clip = gaits.get(key);
        if (clip == null) {
            clip = gaits.computeIfAbsent(key, k -> clip("gait" + k, 1.0f, (out, time) -> GlyphidMotion.locomotion(out, time,
                    s / (double) STEPS, t / (double) STEPS, f / (double) STEPS, c / (double) STEPS)));
        }
        clips[GAIT] = clip;
        times[GAIT] = s == 0 && t == 0 || f == STEPS ? 0 : (float) GlyphidMotion.phase(gait);
    }

    private static int step(float value, int lod) {
        int by = lod > 0 ? FAR : 1;
        return Math.round(value * STEPS / by) * by;
    }

    /** @return null: all plates attached, no layer. */
    @Nullable
    GltfAnimation armor(byte bits) {
        return armor[bits & EntityGlyphid.FULL_ARMOR];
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
