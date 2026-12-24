package com.wf.wflib.colony.client;

import com.wf.gemrender.gltf.GltfAnimation;
import com.wf.gemrender.gltf.NodeHide;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.PoseDriver;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Ragdoll body = whole {@code glyphid.glb} at rest with every other mesh node hidden; body meshes = {@link Kind#keep}. Left legs / arms drawn from
 * {@code leg_l0} / {@code arm_l} (rest = unposed, identical for all three legs).
 */
final class GlyphidPieces {

    enum Kind {
        THORAX("body_thorax", "armor_front"),
        MANDIBLES("jaw_top_mesh", "jaw_left_mesh", "jaw_right_mesh"),
        WAIST("body_waist"),
        ABDOMEN("body_abdomen", "armor_left", "armor_right"),
        LEG_UPPER_L("leg_l0_upper_mesh"),
        LEG_UPPER_R("leg_r0_upper_mesh"),
        LEG_LOWER_L("leg_l0_lower_mesh"),
        LEG_LOWER_R("leg_r0_lower_mesh"),
        ARM_UPPER_L("arm_l_upper_mesh"),
        ARM_UPPER_R("arm_r_upper_mesh"),
        ARM_MID_L("arm_l_mid_mesh"),
        ARM_MID_R("arm_r_mid_mesh"),
        ARM_LOWER_L("arm_l_lower_mesh", "arm_l_armor"),
        ARM_LOWER_R("arm_r_lower_mesh", "arm_r_armor"),
        WING_L(GlyphidWings.meshes(0)),
        WING_R(GlyphidWings.meshes(1));

        static final Kind[] VALUES = values();

        final Set<String> keep;

        Kind(String... keep) {
            this.keep = Set.of(keep);
        }
    }

    private static final List<String> MESH_NODES = meshNodes();
    private static final Kind[] BY_BODY = new Kind[GlyphidSkeleton.BODIES];

    static {
        BY_BODY[GlyphidSkeleton.THORAX] = Kind.THORAX;
        BY_BODY[GlyphidSkeleton.WAIST] = Kind.WAIST;
        BY_BODY[GlyphidSkeleton.ABDOMEN] = Kind.ABDOMEN;
        for (int i = 0; i < 6; i++) {
            BY_BODY[GlyphidSkeleton.LEG_UPPER + i] = i < 3 ? Kind.LEG_UPPER_L : Kind.LEG_UPPER_R;
            BY_BODY[GlyphidSkeleton.LEG_LOWER + i] = i < 3 ? Kind.LEG_LOWER_L : Kind.LEG_LOWER_R;
        }
        BY_BODY[GlyphidSkeleton.ARM_UPPER] = Kind.ARM_UPPER_L;
        BY_BODY[GlyphidSkeleton.ARM_UPPER + 1] = Kind.ARM_UPPER_R;
        BY_BODY[GlyphidSkeleton.ARM_MID] = Kind.ARM_MID_L;
        BY_BODY[GlyphidSkeleton.ARM_MID + 1] = Kind.ARM_MID_R;
        BY_BODY[GlyphidSkeleton.ARM_LOWER] = Kind.ARM_LOWER_L;
        BY_BODY[GlyphidSkeleton.ARM_LOWER + 1] = Kind.ARM_LOWER_R;
        BY_BODY[GlyphidSkeleton.MANDIBLES] = Kind.MANDIBLES;
        BY_BODY[GlyphidSkeleton.WING] = Kind.WING_L;
        BY_BODY[GlyphidSkeleton.WING + 1] = Kind.WING_R;
    }

    private GlyphidPieces() {
    }

    static Kind of(int body) {
        return BY_BODY[body];
    }

    /** Hides the meshes of {@link GlyphidAnatomy.Part} bits {@code lost}; null when none. */
    @Nullable
    static GltfAnimation lost(NodeTable table, int lost) {
        if (lost == 0) {
            return null;
        }
        List<PoseDriver> drivers = new ArrayList<>();
        for (int b : GlyphidSkeleton.indices(GlyphidSkeleton.ALL)) {
            if ((lost & GlyphidAnatomy.partOf(b).bit()) != 0) {
                for (String node : live(b)) {
                    drivers.add(NodeHide.of(table, GlyphidRig.slot(table, node)));
                }
            }
        }
        return GltfAnimation.procedural("lost_" + lost, drivers.toArray(new PoseDriver[0]));
    }

    /** Body {@code b}'s meshes on the live rig: legs own theirs, not {@code leg_l0} / {@code leg_r0}. */
    private static Set<String> live(int b) {
        int leg = b >= GlyphidSkeleton.LEG_LOWER && b < GlyphidSkeleton.LEG_LOWER + 6 ? b - GlyphidSkeleton.LEG_LOWER
                : b >= GlyphidSkeleton.LEG_UPPER && b < GlyphidSkeleton.LEG_UPPER + 6 ? b - GlyphidSkeleton.LEG_UPPER : -1;
        if (leg < 0) {
            return BY_BODY[b].keep;
        }
        return Set.of("leg_" + (leg < 3 ? "l" : "r") + leg % 3 + (b >= GlyphidSkeleton.LEG_LOWER ? "_lower" : "_upper") + "_mesh");
    }

    /** Show-only clip per {@link Kind}, by ordinal. */
    static GltfAnimation[] clips(NodeTable table) {
        GltfAnimation[] clips = new GltfAnimation[Kind.VALUES.length];
        for (Kind kind : Kind.VALUES) {
            List<PoseDriver> drivers = new ArrayList<>();
            for (String node : MESH_NODES) {
                if (!kind.keep.contains(node)) {
                    drivers.add(NodeHide.of(table, GlyphidRig.slot(table, node)));
                }
            }
            clips[kind.ordinal()] = GltfAnimation.procedural("piece_" + kind.name(), drivers.toArray(new PoseDriver[0]));
        }
        return clips;
    }

    private static List<String> meshNodes() {
        List<String> out = new ArrayList<>(List.of("body_thorax", "body_waist", "body_abdomen", "armor_front", "armor_left",
                "armor_right", "jaw_top_mesh", "jaw_left_mesh", "jaw_right_mesh"));
        for (String s : new String[]{"l", "r"}) {
            out.addAll(List.of("arm_" + s + "_upper_mesh", "arm_" + s + "_mid_mesh", "arm_" + s + "_lower_mesh", "arm_" + s + "_armor"));
            for (int i = 0; i < 3; i++) {
                out.add("leg_" + s + i + "_upper_mesh");
                out.add("leg_" + s + i + "_lower_mesh");
            }
        }
        out.addAll(GlyphidWings.MESHES);
        return List.copyOf(out);
    }
}
