package com.wf.wflib.recon.track;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreGround;
import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.ContactClass;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.Plot;
import com.wf.wflib.recon.api.ReconTerrain;
import com.wf.wflib.recon.api.Signature;
import com.wf.wflib.recon.api.TargetSnapshot;
import com.wf.wflib.recon.api.Track;
import com.wf.wflib.recon.fuse.CrossFix;
import com.wf.wflib.recon.snapshot.GroundTile;

import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetRadarTest {

    private static final int FACE = 40_000;
    private static final PlanetGeometry GEOMETRY = new PlanetGeometry(PlanetSettings.forFace(FACE));
    private static final SpaceCoreShape SHAPE = new SpaceCoreShape(GEOMETRY);
    private static final Ground GROUND = SpaceCoreGround.of(GEOMETRY);

    private static Plot plot(Ground ground, Vec3 radar, Vec3 seen, double cross, long time) {
        Vec3 way = seen.subtract(radar).normalize();
        Plot p = Plot.single(Band.RADAR, seen.x, seen.y, seen.z, way.x, way.z, cross, 2.0, 40.0,
                ContactClass.MISSILE, false, 0, time);
        return p.turned(ground.leaving(radar.x, radar.z, seen.x, seen.z));
    }

    /** Same flight on flat ground and over each edge: one track, same speed, same place. */
    @Test
    void aTrackCrossesAnEdgeUnbroken() {
        double[][] edges = { { 500, 9_000, -1, 0.2 }, { FACE - 500, 9_000, 1, 0.2 }, { 9_000, 500, 0.2, -1 },
                { 9_000, FACE - 500, 0.2, 1 } };
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : edges) {
                Vec3 radar = new Vec3(o[0] + e[0], 70, o[1] + e[1]);
                Tracker flat = new Tracker();
                Tracker planet = new Tracker();
                for (int t = 0; t <= 400; t += 20) {
                    Vec3 seen = radar.add(e[2] * 5 * t, 80, e[3] * 5 * t);
                    flat.update(Ground.FLAT, List.of(plot(Ground.FLAT, radar, seen, 4, t)), t);
                    planet.update(GROUND, List.of(plot(GROUND, radar, seen, 4, t)), t);
                }
                assertEquals(1, planet.size());
                Track want = flat.publish(400).tracks().get(0);
                Track track = planet.publish(400).tracks().get(0);
                Track got = track.seenFrom(GROUND, radar.x, radar.z);
                assertTrue(track.x() != got.x() || track.z() != got.z(), "never crossed");
                assertEquals(want.x(), got.x(), 1e-6);
                assertEquals(want.z(), got.z(), 1e-6);
                assertEquals(want.vx(), got.vx(), 1e-9);
                assertEquals(want.vz(), got.vz(), 1e-9);
                assertEquals(want.quality(), got.quality());
            }
        }
    }

    /** Two radars on different faces, one target on the edge between them. */
    @Test
    void twoFacesFixOneTarget() {
        int[] o = SHAPE.faceOrigin(1);
        Vec3 a = new Vec3(o[0] + 800, 70, o[1] + 9_000);
        Vec3 bSeen = a.add(-1_500, 0, 900);
        Vec3 target = a.add(-799, 60, 40);
        for (double off : new double[] { 0, 3, -3 }) {
            Vec3 b = GROUND.real(a, bSeen);
            Turn toB = GROUND.view(b.x, b.z, a.x, a.z);
            Plot fromA = plot(GROUND, a, target.add(off, 0, 0), 30, 0);
            Plot fromB = plot(GROUND, b, toB.point(target.add(-off, 0, 0)), 30, 0);
            Plot flat = CrossFix.fuse(Ground.FLAT, List.of(plot(Ground.FLAT, a, target.add(off, 0, 0), 30, 0),
                    plot(Ground.FLAT, bSeen, target.add(-off, 0, 0), 30, 0))).get(0);
            List<Plot> fused = CrossFix.fuse(GROUND, List.of(fromA, fromB));
            assertEquals(1, fused.size());
            Vec3 got = GROUND.seen(a, new Vec3(fused.get(0).x(), fused.get(0).y(), fused.get(0).z()));
            assertTrue(got.distanceTo(new Vec3(flat.x(), flat.y(), flat.z())) < 1e-4);
            assertEquals(flat.crossError(), fused.get(0).crossError(), 1e-6);
        }
    }

    private static boolean jammed(Interference.Area area, Vec3 at, long source) {
        TargetSnapshot target = TargetSnapshot.of(source, ContactClass.MISSILE, at.x, at.y, at.z, 0, 0, 0,
                new Signature(1, 0, 0, 0, 0), 0L, false);
        return Interference.apply(GROUND, List.of(area), target) != target;
    }

    /** Cone held over each edge: what stands in it is jammed, what stands beside or behind is not. */
    @Test
    void aJammingConeReachesOverAnEdge() {
        double[][] edges = { { 100, 9_000, -1, 0 }, { FACE - 100, 9_000, 1, 0 }, { 9_000, 100, 0, -1 },
                { 9_000, FACE - 100, 0, 1 } };
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : edges) {
                Vec3 at = new Vec3(o[0] + e[0], 70, o[1] + e[1]);
                Vec3 aim = new Vec3(e[2], 0, e[3]);
                Vec3 side = new Vec3(-e[3], 0, e[2]);
                Interference.Area beam = new Interference.Area(Band.RADAR, Interference.Scope.TARGET, at, 600, 0.1f,
                        1, 0, aim, Math.cos(Math.toRadians(15)), 7L);
                Vec3 ahead = GROUND.real(at, at.add(aim.scale(400)));
                assertTrue(ahead.distanceTo(at) > 600, "never crossed");
                assertTrue(jammed(beam, ahead, 1L));
                assertFalse(jammed(beam, ahead, 7L), "hidden by its own jamming");
                assertFalse(jammed(beam, GROUND.real(at, at.add(aim.scale(400)).add(side.scale(200))), 1L));
                assertFalse(jammed(beam, GROUND.real(at, at.add(aim.scale(700))), 1L));
                assertFalse(jammed(beam, at.subtract(aim.scale(50)), 1L));
            }
        }
    }

    private static short height(int cellX, int cellZ) {
        return (short) ((cellX * 31 + cellZ * 17) % 251);
    }

    /** What a sensor asks for straight on past each edge is the ground of the face that lies there. */
    @Test
    void aSensorReadsTheGroundOverAnEdge() {
        double[][] edges = { { 500, 9_000, -1, 0 }, { FACE - 500, 9_000, 1, 0 }, { 9_000, 500, 0, -1 },
                { 9_000, FACE - 500, 0, 1 }, { 9_000, 9_000, 1, 0 } };
        Map<Long, GroundTile> tiles = new HashMap<>();
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : edges) {
                Vec3 eye = new Vec3(o[0] + e[0] + 0.5, 70, o[1] + e[1] + 0.5);
                ReconTerrain terrain = ReconTerrain.around(GROUND, eye.x, eye.z, 4096, (x, z) -> tiles.computeIfAbsent(
                        ChunkPos.asLong(x, z), k -> new GroundTile()), -1_000);
                for (int far = 100; far <= 4_000; far += 130) {
                    Vec3 seen = eye.add(e[2] * far, 0, e[3] * far);
                    Vec3 real = GROUND.real(eye, seen);
                    int cellX = (int) Math.floor(real.x) >> 3;
                    int cellZ = (int) Math.floor(real.z) >> 3;
                    tiles.computeIfAbsent(ChunkPos.asLong(cellX >> GroundTile.SHIFT, cellZ >> GroundTile.SHIFT),
                            k -> new GroundTile()).set(GroundTile.index(cellX, cellZ), height(cellX, cellZ),
                            height(cellX, cellZ), ReconTerrain.MAT_ROCK, (byte) 1);
                    assertEquals(height(cellX, cellZ), terrain.heightAt(seen.x, seen.z), "face " + face + " at " + far);
                    assertEquals(ReconTerrain.MAT_ROCK, terrain.materialAt(seen.x, seen.z));
                }
            }
        }
    }
}
