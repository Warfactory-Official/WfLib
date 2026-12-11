package com.wf.wflib.colony;

import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidMotion;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import com.wf.wflib.geom.api.OBB;
import org.joml.Matrix4d;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphidMotionTest {

    @Test
    void baseAnglesAreTheSkeletonRest() {
        Matrix4d[] base = GlyphidMotion.base(new Matrix4d[GlyphidSkeleton.BODIES]);
        for (int i = 0; i < GlyphidSkeleton.BODIES; i++) {
            assertTrue(base[i].equals(GlyphidSkeleton.PARTS[i].rest(), 1e-9), "body " + i + "\n" + base[i] + "\n"
                    + GlyphidSkeleton.PARTS[i].rest());
        }
    }

    @Test
    void walkMovesLegBoxesNotTorso() {
        List<OBB> a = new ArrayList<>(), b = new ArrayList<>();
        GlyphidAnatomy.boxes(a, 0, 0, 0, 0, 0, 1.0, GlyphidMotion.pose(0.0, 0, new Matrix4d[GlyphidSkeleton.BODIES]));
        GlyphidAnatomy.boxes(b, 0, 0, 0, 0, 0, 1.0, GlyphidMotion.pose(0.5, 0, new Matrix4d[GlyphidSkeleton.BODIES]));
        assertTrue(a.get(GlyphidSkeleton.THORAX).centerVec().distanceTo(b.get(GlyphidSkeleton.THORAX).centerVec()) < 1e-6);
        int lower = GlyphidSkeleton.LEG_LOWER;
        assertTrue(a.get(lower).centerVec().distanceTo(b.get(lower).centerVec()) > 0.05);
        int arm = GlyphidSkeleton.ARM_LOWER;
        assertTrue(a.get(arm).centerVec().distanceTo(b.get(arm).centerVec()) > 0.05);
    }

    /** Head node turns about mesh +z through the jaw box centre: box rolls in place. */
    @Test
    void biteTurnsTheJaws() {
        List<OBB> a = new ArrayList<>(), b = new ArrayList<>();
        GlyphidAnatomy.boxes(a, 0, 0, 0, 0, 0, 1.0, GlyphidMotion.pose(0, 0, new Matrix4d[GlyphidSkeleton.BODIES]));
        GlyphidAnatomy.boxes(b, 0, 0, 0, 0, 0, 1.0, GlyphidMotion.pose(0, 0.5, new Matrix4d[GlyphidSkeleton.BODIES]));
        int m = GlyphidSkeleton.MANDIBLES;
        assertTrue(new org.joml.Quaternionf(a.get(m).rotation()).difference(b.get(m).rotation()).angle() > Math.toRadians(20));
    }
}
