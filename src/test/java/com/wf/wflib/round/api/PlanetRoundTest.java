package com.wf.wflib.round.api;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreGround;
import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.warhead.api.Warheads;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetRoundTest {

    private static final int FACE = 40_000;
    private static final PlanetGeometry GEOMETRY = new PlanetGeometry(PlanetSettings.forFace(FACE));
    private static final SpaceCoreShape SHAPE = new SpaceCoreShape(GEOMETRY);
    private static final Ground GROUND = SpaceCoreGround.of(GEOMETRY);
    private static final int TICKS = 200;
    private static final KineticPreset SHELL = KineticPreset.builder(KineticPresets.rl("edge_shell"), null,
            Warheads.rl("inert")).speed(40.0).drag(0.01).gravity(0.05).life(300).build();

    /** {@code Rounds.step} in open air. */
    private static void fly(RoundBatch b) {
        for (double until = 0; until < 1; ) {
            b.cross(0);
            until = b.until(0);
            double share = until - b.done[0];
            b.x[0] += b.vx[0] * share;
            b.y[0] += b.vy[0] * share;
            b.z[0] += b.vz[0] * share;
            b.done[0] = until;
        }
        b.done[0] = 0;
        double decay = SHELL.decay(Math.sqrt(b.vx[0] * b.vx[0] + b.vy[0] * b.vy[0] + b.vz[0] * b.vz[0]));
        b.vx[0] *= decay;
        b.vy[0] = b.vy[0] * decay - SHELL.gravity();
        b.vz[0] *= decay;
    }

    @Test
    void aShellFallsWhereItWouldOnFlatGround() {
        double[][] edges = { { 500, 9_000, -40, 3 }, { FACE - 500, 9_000, 40, 3 }, { 9_000, 500, 3, -40 },
                { 9_000, FACE - 500, 3, 40 }, { FACE - 700, FACE - 500, 30, 25 } };
        double[] flat = new double[3 * TICKS];
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] e : edges) {
                Vec3 gun = new Vec3(o[0] + e[0], 70, o[1] + e[1]);
                RoundBatch b = new RoundBatch(GROUND);
                b.add(1, SHELL, gun.x, gun.y, gun.z, e[2], 6, e[3], -1, null, 1, 0, Rounds.NO_SEQ, 0);
                RoundArc.predict(SHELL, gun.x, gun.y, gun.z, e[2], 6, e[3], 300, Double.NEGATIVE_INFINITY, false,
                        TICKS, flat);
                boolean corner = e[0] > FACE / 2.0 && e[1] > FACE / 2.0;
                for (int t = 0; t < TICKS; t++) {
                    fly(b);
                    Vec3 at = new Vec3(b.x[0], b.y[0], b.z[0]);
                    Vec3 want = new Vec3(flat[3 * t], flat[3 * t + 1], flat[3 * t + 2]);
                    assertEquals(want.y, at.y, 1e-6);
                    if (!corner) {
                        assertEquals(0, want.distanceTo(GROUND.seen(gun, at)), 1e-5, "face " + face + " tick " + t);
                    }
                }
                assertTrue(SHAPE.onFace((int) Math.floor(b.x[0]), (int) Math.floor(b.z[0])));
            }
        }
    }

    @Test
    void aShellAcrossAnEdgeIsDrawnOnOneLine() {
        int[] o = SHAPE.faceOrigin(2);
        Vec3 player = new Vec3(o[0] + FACE - 100, 70, o[1] + 9_000);
        RoundBatch b = new RoundBatch(GROUND);
        b.add(1, SHELL, player.x, player.y, player.z, 40, 0, 0, -1, null, 1, 0, Rounds.NO_SEQ, 0);
        for (int t = 0; t < 10; t++) {
            fly(b);
        }
        RoundSpawn seen = new RoundSpawn(1, SHELL.id(), b.x[0], b.y[0], b.z[0], b.vx[0], b.vy[0], b.vz[0], 9, false,
                -1, Rounds.NO_SEQ, 0).seen(GROUND.view(player.x, player.z, b.x[0], b.z[0]));
        assertEquals(player.z, seen.z(), 1e-6);
        assertTrue(seen.x() > player.x + 300);
        assertTrue(seen.vx() > 30);
        assertEquals(0, seen.vz(), 1e-9);
    }
}
