package com.wf.wflib.missile.api;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreGround;
import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.missile.CollisionPredictor;
import com.wf.wflib.sim.api.SimTier;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetMissileTest {

    private static final int FACE = 40_000;
    private static final PlanetGeometry GEOMETRY = new PlanetGeometry(PlanetSettings.forFace(FACE));
    private static final SpaceCoreShape SHAPE = new SpaceCoreShape(GEOMETRY);
    private static final Ground GROUND = SpaceCoreGround.of(GEOMETRY);
    /** Start on the face, then the way flown: over each edge in turn. */
    private static final double[][] EDGES = { { 900, 9_000, -3_000, 400 }, { FACE - 900, 9_000, 3_000, 400 },
            { 9_000, 900, 400, -3_000 }, { 9_000, FACE - 900, 400, 3_000 } };

    private static SimMissile record(Vec3 pos, Vec3 target, double speed) {
        SimMissile sm = new SimMissile();
        sm.id = UUID.randomUUID();
        sm.pos = pos;
        sm.target = target;
        sm.simY = pos.y;
        sm.speed = speed;
        sm.fuel = 1_000_000;
        return sm;
    }

    private static SimTier<SimMissile> tier(Ground ground, SimMissile... records) {
        SimTier<SimMissile> tier = new SimTier<>(SimMissileManager.KIND, null);
        tier.ground(ground);
        tier.passRecords().addAll(List.of(records));
        return tier;
    }

    @Test
    void aRecordFliesStraightOverEveryEdge() {
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : EDGES) {
                Vec3 from = new Vec3(o[0] + e[0], 200, o[1] + e[1]);
                Vec3 way = new Vec3(e[2], 0, e[3]);
                Vec3 target = GROUND.real(from, from.add(way));
                SimMissile sm = record(from, target, 4);
                SimMissile wing = record(from.add(20, 0, 7), target, 4);
                wing.join(GROUND, sm);
                SimTier<SimMissile> tier = tier(GROUND, sm);
                int ticks = (int) Math.floor(way.length() / 4);
                for (int t = 1; t <= ticks; t++) {
                    SimMissileManager.KIND.advance(tier, t);
                    Vec3 flat = from.add(way.scale(4 * t / way.length()));
                    assertEquals(0, GROUND.real(from, flat).distanceTo(sm.pos), 1e-4, "face " + face + " tick " + t);
                    assertEquals(4, sm.pos.distanceTo(sm.prevPos), 1e-6, "step seen from where it is");
                }
                Vec3 slot = GROUND.real(sm.pos, sm.pos.add(wing.formationOffset));
                assertEquals(0, GROUND.real(from, from.add(way.scale(4.0 * ticks / way.length())).add(20, 0, 7))
                        .distanceTo(slot), 1e-4, "wingman's slot, face " + face);
            }
        }
    }

    @Test
    void aRecordSurvivesASaveOnTheFarSide() {
        int[] o = SHAPE.faceOrigin(0);
        double[] e = EDGES[1];
        Vec3 from = new Vec3(o[0] + e[0], 200, o[1] + e[1]);
        SimMissile sm = record(from, GROUND.real(from, from.add(e[2], 0, e[3])), 4);
        SimTier<SimMissile> tier = tier(GROUND, sm);
        for (int t = 1; t <= 400; t++) {
            SimMissileManager.KIND.advance(tier, t);
        }
        assertEquals(sm.save(), SimMissile.load(sm.save()).save());
    }

    @Test
    void aMeetingOverAnEdgeIsTheOneOnFlatGround() {
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : EDGES) {
                Vec3 at = new Vec3(o[0] + e[0], 200, o[1] + e[1]);
                Vec3 way = new Vec3(e[2], 0, e[3]).normalize();
                Vec3 far = at.add(way.scale(1_500));
                Vec3 beyond = at.add(way.scale(-200));
                SimMissile hunter = record(at, at, 6);
                SimMissile prey = record(GROUND.real(at, far), GROUND.real(at, beyond), 3);
                CollisionPredictor.Result there = CollisionPredictor.predict(GROUND, hunter, prey);
                CollisionPredictor.Result flat = CollisionPredictor.predict(Ground.FLAT, record(at, at, 6),
                        record(far, beyond, 3));
                assertNotNull(flat, "premise");
                assertNotNull(there, "face " + face);
                assertEquals(flat.ticks(), there.ticks());
                assertEquals(0, flat.point().distanceTo(there.point()), 1e-4);
            }
        }
    }

    @Test
    void aLineIsWholeOverEdgesAndCorners() {
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : new double[][] { EDGES[0], EDGES[1], EDGES[2], EDGES[3],
                    { FACE - 300, FACE - 500, 700, 200 }, { 300, 500, -200, -900 }, { 500, FACE - 300, -900, 100 } }) {
                Vec3 from = new Vec3(o[0] + e[0], 90, o[1] + e[1]);
                Vec3 target = GROUND.real(from, from.add(e[2], 40, e[3]));
                Vec3 to = GROUND.seen(from, target);
                List<Ground.Leg> legs = GROUND.legs(from, to);
                double length = 0;
                for (Ground.Leg leg : legs) {
                    length += leg.from().distanceTo(leg.to());
                    Vec3 mid = leg.from().lerp(leg.to(), 0.5);
                    assertTrue(SHAPE.onFace((int) Math.floor(mid.x), (int) Math.floor(mid.z)), "leg on the ground");
                }
                assertTrue(legs.size() > 1, "premise");
                assertEquals(from.distanceTo(to), length, 1e-6);
                assertEquals(0, target.distanceTo(legs.getLast().to()), 1e-6, "face " + face);
            }
        }
        Vec3 a = new Vec3(1, 2, 3);
        assertEquals(List.of(new Ground.Leg(a, a.add(5, 5, 5))), Ground.FLAT.legs(a, a.add(5, 5, 5)));
    }
}
