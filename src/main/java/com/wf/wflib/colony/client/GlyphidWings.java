package com.wf.wflib.colony.client;

import com.wf.gemrender.gltf.NodeHide;
import com.wf.gemrender.gltf.NodeRotation;
import com.wf.gemrender.gltf.NodeTable;
import com.wf.gemrender.gltf.PoseDriver;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.glyphid.GlyphidMotion;

import java.util.List;

/** Two wing pairs: folded over the abdomen on the ground, beating in the air. */
final class GlyphidWings {

    private static final String[] ROOTS = {"wing_l_fore", "wing_r_fore", "wing_l_hind", "wing_r_hind"};
    static final List<String> MESHES = List.of(meshes(0), meshes(1)).stream().flatMap(java.util.Arrays::stream).toList();

    /** Beats per second, whole; slow enough to read at 60 fps. */
    private static final int BEATS = 9;

    /** {@code open}: 0 folded .. 1 full beat. */
    private record Beat(int offset, int tip, float side, boolean hind, float open) implements PoseDriver {

        @Override
        public void apply(float time, float[] scratch) {
            float[] w = GlyphidMotion.wing(hind, open, time, new float[4]);
            NodeRotation.compose(scratch, offset, 0, 1, 0, side * w[0]);
            NodeRotation.compose(scratch, offset, 0, 0, 1, side * w[1]);
            NodeRotation.compose(scratch, offset, 1, 0, 0, w[2]);
            NodeRotation.compose(scratch, tip, 0, 0, 1, side * w[3]);
        }

        @Override
        public float cycleSeconds() {
            return open == 0 ? 0 : 1.0f;
        }
    }

    private GlyphidWings() {
    }

    /** Mesh nodes of one side's pair; 0 left, 1 right. */
    static String[] meshes(int side) {
        return new String[]{ROOTS[side] + "_mesh", ROOTS[side] + "_tip_mesh", ROOTS[side + 2] + "_mesh", ROOTS[side + 2] + "_tip_mesh"};
    }

    static PoseDriver[] beat(NodeTable table, float open) {
        PoseDriver[] out = new PoseDriver[ROOTS.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = new Beat(NodeRotation.offsetOf(table, GlyphidRig.slot(table, ROOTS[i])),
                    NodeRotation.offsetOf(table, GlyphidRig.slot(table, ROOTS[i] + "_tip")), i % 2 == 0 ? 1 : -1, i >= 2, open);
        }
        return out;
    }

    static PoseDriver[] hidden(NodeTable table) {
        return java.util.Arrays.stream(ROOTS).map(root -> NodeHide.of(table, GlyphidRig.slot(table, root)))
                .toArray(PoseDriver[]::new);
    }

    /** Beat position, turns 0..1. */
    static float phase(EntityGlyphid bug, float partial) {
        float turns = bug.cycle(20, partial) * BEATS;
        return turns - (int) turns;
    }
}
