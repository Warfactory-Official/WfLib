package com.wf.wflib.world;

import com.wf.wflib.map.api.client.MapShape;
import com.wf.wflib.map.api.client.MapPoint;
import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreGround;
import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetGroundTest {

    private static final int FACE = 40_000;
    private static final PlanetGeometry GEOMETRY = new PlanetGeometry(PlanetSettings.forFace(FACE));
    private static final SpaceCoreShape SHAPE = new SpaceCoreShape(GEOMETRY);
    private static final Ground GROUND = SpaceCoreGround.of(GEOMETRY);

    private static Vec3 onFace(int face, double a, double b) {
        int[] o = SHAPE.faceOrigin(face);
        return new Vec3(o[0] + a, 70, o[1] + b);
    }

    private static boolean ground(Vec3 p) {
        return SHAPE.onFace((int) Math.floor(p.x), (int) Math.floor(p.z));
    }

    @Test
    void oneFaceIsPlainArithmetic() {
        Vec3 a = onFace(2, 100, 200), b = onFace(2, 39_000, 12_345);
        assertSame(Turn.NONE, GROUND.view(a.x, a.z, b.x, b.z));
        assertEquals(a.distanceTo(b), GROUND.distance(a, b), 1e-9);
    }

    @Test
    void whatSpreadsReachesEveryFaceWithinReach() {
        for (int face = 0; face < 6; face++) {
            assertEquals(List.of(Turn.NONE), GROUND.within(onFace(face, 9_000, 9_000).x, onFace(face, 9_000, 9_000).z, 400));
            Vec3 at = onFace(face, 12, FACE - 20);
            List<Turn> turns = GROUND.within(at.x, at.z, 60);
            assertEquals(3, turns.size(), "face " + face);
            assertSame(Turn.NONE, turns.getFirst());
            for (Vec3 straight : List.of(at.add(-40, 0, -5), at.add(5, 0, 45))) {
                Vec3 real = GROUND.real(at, straight);
                double nearest = turns.stream().mapToDouble(t -> t.point(at).distanceTo(real)).min().orElseThrow();
                assertEquals(at.distanceTo(straight), nearest, 1e-6, "face " + face);
            }
        }
    }

    @Test
    void aMapPathIsCutAtTheEdge() {
        for (int face = 0; face < 6; face++) {
            Vec3 a = onFace(face, 9_000, FACE - 900);
            Vec3 b = onFace(face, 9_000, FACE - 300);
            Vec3 c = GROUND.real(b, b.add(40, 0, 700));
            List<List<MapPoint>> pieces = MapShape.pieces(GROUND,
                    List.of(new MapPoint(a.x, a.z), new MapPoint(b.x, b.z), new MapPoint(c.x, c.z)));
            assertEquals(List.of(3, 2), pieces.stream().map(List::size).toList(), "face " + face);
            double length = 0;
            for (List<MapPoint> piece : pieces) {
                for (int i = 1; i < piece.size(); i++) {
                    length += Math.hypot(piece.get(i).x() - piece.get(i - 1).x(), piece.get(i).z() - piece.get(i - 1).z());
                }
            }
            assertEquals(600 + Math.hypot(40, 700), length, 0.01, "face " + face);
            assertEquals(new MapPoint(c.x, c.z), pieces.getLast().getLast());
        }
    }

    @Test
    void straightOverEveryEdgeAndBack() {
        double[][] edges = { { 5, 9_000, -1, 0 }, { FACE - 5, 9_000, 1, 0 }, { 9_000, 5, 0, -1 },
                { 9_000, FACE - 5, 0, 1 } };
        for (int face = 0; face < 6; face++) {
            for (double[] e : edges) {
                Vec3 from = onFace(face, e[0], e[1]);
                for (double run : new double[] { 10, 600, 5_000 }) {
                    Vec3 straight = from.add(e[2] * run, 0, e[3] * run);
                    Vec3 real = GROUND.real(from, straight);
                    assertTrue(ground(real), "face " + face + " run " + run);
                    assertTrue(GROUND.seen(from, real).distanceTo(straight) < 1e-6);
                    assertEquals(run, GROUND.distance(from, real), 1e-6);
                    assertEquals(run, GROUND.distance(real, from), 1e-6);
                }
                Vec3 near = GROUND.real(from, from.add(e[2] * 10, 0, e[3] * 10));
                assertEquals(10, SHAPE.distance(from.x, from.z, near.x, near.z), 1.5);
            }
        }
    }

    @Test
    void turnsInvertAndCompose() {
        Vec3 from = onFace(1, FACE - 5, 9_000);
        Turn t = GROUND.leaving(from.x, from.z, from.x + 50, from.z);
        Vec3 p = new Vec3(12.5, 3, -7.25);
        assertTrue(t.inverse().point(t.point(p)).distanceTo(p) < 1e-6);
        assertTrue(t.then(t.inverse()).point(p).distanceTo(p) < 1e-6);
        Vec3 ahead = Vec3.directionFromRotation(0, 30);
        assertTrue(Vec3.directionFromRotation(0, 30 + t.yaw()).distanceTo(t.direction(ahead)) < 1e-4);
    }

    @Test
    void pastACornerIsStillGround() {
        Random random = new Random(1);
        for (int face = 0; face < 6; face++) {
            for (int i = 0; i < 200; i++) {
                Vec3 from = onFace(face, random.nextInt(FACE), random.nextInt(FACE));
                Vec3 to = from.add(random.nextGaussian() * 15_000, 0, random.nextGaussian() * 15_000);
                assertTrue(ground(GROUND.real(from, to)));
            }
        }
    }

    @Test
    void travelFollowsTheGreatCircleWithoutJumps() {
        Random random = new Random(2);
        for (int i = 0; i < 60; i++) {
            Vec3 from = onFace(random.nextInt(6), 1 + random.nextInt(FACE - 2), 1 + random.nextInt(FACE - 2));
            double turn = random.nextDouble() * 2 * Math.PI, ux = Math.cos(turn), uz = Math.sin(turn);
            Vec3 last = from;
            for (int run = 250; run <= 30_000; run += 250) {
                Vec3 at = GROUND.travel(from.x, 70, from.z, ux * run, uz * run);
                assertTrue(ground(at));
                assertEquals(run, SHAPE.distance(from.x, from.z, at.x, at.z), 1.0);
                assertEquals(250, SHAPE.distance(last.x, last.z, at.x, at.z), 1.0);
                last = at;
            }
        }
    }

    @Test
    void theFarFaceHasABearingAndADistance() {
        Vec3 from = onFace(0, 11_000, 12_000);
        Vec3 far = onFace(5, 9_000, 21_000);
        Vec3 seen = GROUND.seen(from, far);
        assertEquals(SHAPE.distance(from.x, from.z, far.x, far.z), from.distanceTo(seen), 1.0);
        Vec3 way = seen.subtract(from);
        Vec3 there = GROUND.travel(from.x, 70, from.z, way.x, way.z);
        assertTrue(there.distanceTo(far) < 25, there + " != " + far);
    }

    @Test
    void aBoxOverAnEdgeCoversBothSides() {
        Random random = new Random(3);
        for (int face = 0; face < 6; face++) {
            for (double[] at : new double[][] { { 100, 9_000 }, { FACE - 100, 9_000 }, { 9_000, 100 }, { 9_000, FACE - 100 },
                    { 300, 200 } }) {
                Vec3 from = onFace(face, at[0], at[1]);
                List<AABB> areas = GROUND.areas(new AABB(from, from).inflate(1_000));
                for (int i = 0; i < 200; i++) {
                    Vec3 p = from.add(random.nextDouble(1_998) - 999, 0, random.nextDouble(1_998) - 999);
                    Vec3 real = GROUND.real(from, p);
                    boolean corner = at[0] == 300 && p.x - from.x < -300 && p.z - from.z < -200;
                    assertTrue(corner || areas.stream().anyMatch(b -> b.contains(real)), from + " -> " + p);
                }
            }
        }
    }
}
