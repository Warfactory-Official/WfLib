package com.wf.wflib.colony;

import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy.Part;
import com.wf.wflib.colony.glyphid.GlyphidBodyPlan;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlyphidAnatomyTest {

    private static final double MAX = 100;
    private static final GlyphidBodyPlan PLAN = GlyphidPackTest.plan("standard");

    private static GlyphidAnatomy anatomy() {
        return new GlyphidAnatomy(PLAN);
    }

    @Test
    void sharesSumToOne() {
        double sum = 0;
        for (Part p : Part.VALUES) {
            sum += p.isWing() ? 0 : PLAN.share(p);
        }
        assertEquals(1.0, sum, 1e-9);
        assertEquals(MAX, anatomy().health(MAX), 1e-3);
    }

    @Test
    void legHitLosesOnlyTheLeg() {
        GlyphidAnatomy a = anatomy();
        int drained = a.damage(GlyphidAnatomy.at(Part.LEG_L1), 50, MAX);
        assertEquals(Part.LEG_L1.bit(), drained);
        assertFalse(a.has(Part.LEG_L1));
        assertEquals(MAX * (1 - PLAN.share(Part.LEG_L1)), a.health(MAX), 1e-3);
        assertFalse(a.dead());
    }

    @Test
    void wingsArePoolsOfTheirOwn() {
        GlyphidAnatomy a = anatomy();
        assertEquals(Part.WING_L.bit(), a.damage(GlyphidAnatomy.at(Part.WING_L), MAX * PLAN.share(Part.WING_L), MAX));
        assertEquals(MAX, a.health(MAX), 1e-3);
        assertEquals(0, a.bleed());

        // A blast hurts the body the same with or without wings.
        GlyphidAnatomy bare = anatomy(), winged = anatomy();
        double[] w = PLAN.spread();
        bare.damage(w, 20, MAX);
        w[Part.WING_R.ordinal()] = PLAN.share(Part.WING_R);
        assertEquals(Part.WING_R.bit(), winged.damage(w, 20, MAX) | Part.WING_R.bit());
        assertEquals(bare.health(MAX), winged.health(MAX), 1e-3);
        assertTrue(winged.left(Part.WING_R) < 1);
    }

    @Test
    void centreDrainedIsDeath() {
        GlyphidAnatomy a = anatomy();
        a.damage(GlyphidAnatomy.at(Part.CENTER), MAX * PLAN.share(Part.CENTER) - 1, MAX);
        assertFalse(a.dead());
        int drained = a.damage(GlyphidAnatomy.at(Part.CENTER), 1, MAX);
        assertEquals(Part.CENTER.bit(), drained);
        assertTrue(a.dead());
        assertEquals(0, a.destroyed() & Part.CENTER.bit());
    }

    @Test
    void spreadExcessReachesCentre() {
        GlyphidAnatomy a = anatomy();
        a.damage(PLAN.spread(), MAX, MAX);
        assertTrue(a.dead());
        GlyphidAnatomy b = anatomy();
        b.damage(PLAN.spread(), MAX * 0.5, MAX);
        assertEquals(MAX * 0.5, b.health(MAX), 1e-3);
        assertEquals(0, b.destroyed());
    }

    @Test
    void severedBackBleedsOut() {
        GlyphidAnatomy a = anatomy();
        a.damage(GlyphidAnatomy.at(Part.BACK), MAX, MAX);
        assertFalse(a.has(Part.BACK));
        assertFalse(a.dead());
        int seconds = 0;
        while (!a.drain(a.bleed())) {
            seconds++;
        }
        assertEquals(29, seconds);
    }

    @Test
    void healSkipsSeveredParts() {
        GlyphidAnatomy a = anatomy();
        a.damage(GlyphidAnatomy.at(Part.ARM_L), MAX, MAX);
        a.damage(GlyphidAnatomy.at(Part.CENTER), 10, MAX);
        a.heal(1000, MAX);
        assertEquals(MAX * (1 - PLAN.share(Part.ARM_L)), a.health(MAX), 1e-3);
    }

    @Test
    void platesAddToTheirPartOnly() {
        double[] bare = PLAN.dtdr(Part.CENTER, 2, 0.1, 0);
        double[] plated = PLAN.dtdr(Part.CENTER, 2, 0.1, GlyphidAnatomy.PLATE_FRONT | GlyphidAnatomy.PLATE_LEFT);
        assertEquals(2.0, bare[0], 1e-9);
        assertEquals(5.0, plated[0], 1e-9);
        assertEquals(0.25, plated[1], 1e-9);
        assertEquals(0.0, PLAN.dtdr(Part.MANDIBLES, 2, 0.1, 31)[0], 1e-9);
    }

    @Test
    void boxesFindTheStruckPart() {
        List<OBB> boxes = new ArrayList<>();
        GlyphidAnatomy.boxes(boxes, 0, 0, 0, 0, 0, 1.0);
        assertEquals(GlyphidSkeleton.BODIES, boxes.size());
        // Yaw 0: mesh +z = world +z (forward). Jaws ahead of the thorax.
        assertEquals(Part.MANDIBLES, GlyphidAnatomy.clip(boxes, 0, new Vec3(0, 0.5, 3), new Vec3(0, 0.5, -3)));
        assertEquals(Part.BACK, GlyphidAnatomy.clip(boxes, 0, new Vec3(0, 0.5, -3), new Vec3(0, 0.5, 3)));
        assertEquals(Part.CENTER, GlyphidAnatomy.clip(boxes, 0, new Vec3(0, 3, 0), new Vec3(0, -3, 0)));
        assertEquals(Part.CENTER, GlyphidAnatomy.clip(boxes, Part.MANDIBLES.bit(), new Vec3(0, 0.5, 3), new Vec3(0, 0.5, -3)));
    }

    @Test
    void pieceSkeletonKeepsItsJoint() {
        Skeleton leg = GlyphidSkeleton.of(1.0, Part.LEG_R2.bodies);
        assertEquals(2, leg.bodies);
        assertEquals(1, leg.joints.length);
        assertEquals(0, leg.joints[0].a);
        assertEquals(1, leg.joints[0].b);
        Skeleton noBack = GlyphidSkeleton.of(1.0, GlyphidSkeleton.ALL & ~Part.BACK.bodies);
        assertEquals(GlyphidSkeleton.BODIES - 1, noBack.bodies);
        assertEquals(GlyphidSkeleton.JOINTS - 1, noBack.joints.length);
        assertEquals(GlyphidSkeleton.THORAX, noBack.root);
    }
}
