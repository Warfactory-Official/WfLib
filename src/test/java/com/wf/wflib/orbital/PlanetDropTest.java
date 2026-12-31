package com.wf.wflib.orbital;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreGround;
import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.missile.api.SimMissile;
import com.wf.wflib.missile.api.SimMissileManager;
import com.wf.wflib.sim.api.SimTier;

import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetDropTest {

    private static final int FACE = 40_000;
    private static final PlanetGeometry GEOMETRY = new PlanetGeometry(PlanetSettings.forFace(FACE));
    private static final SpaceCoreShape SHAPE = new SpaceCoreShape(GEOMETRY);
    private static final Ground GROUND = SpaceCoreGround.of(GEOMETRY);

    @Test
    void aDropPassesItsAimFromEverySide() {
        double[][] aims = { { 20_000, 20_000 }, { 300, 9_000 }, { FACE - 300, 9_000 }, { 9_000, 300 },
                { 9_000, FACE - 300 }, { 250, 250 }, { FACE - 250, 700 }, { FACE - 900, FACE - 150 } };
        for (int face = 0; face < 6; face++) {
            int[] o = SHAPE.faceOrigin(face);
            for (double[] a : aims) {
                Vec3 aim = new Vec3(o[0] + a[0], OrbitalConfig.RELEASE_ALTITUDE, o[1] + a[1]);
                for (int turn = 0; turn < 360; turn += 15) {
                    SimMissile sm = new SimMissile();
                    sm.id = UUID.randomUUID();
                    OrbitalDrop.course(GROUND, sm, aim, Math.cos(Math.toRadians(turn)), Math.sin(Math.toRadians(turn)));
                    sm.simY = aim.y;
                    sm.speed = 8;
                    sm.fuel = 20_000;
                    SimTier<SimMissile> tier = new SimTier<>(SimMissileManager.KIND, null);
                    tier.ground(GROUND);
                    tier.passRecords().add(sm);
                    double nearest = Double.MAX_VALUE;
                    for (int t = 1; t < 400; t++) {
                        SimMissileManager.KIND.advance(tier, t);
                        nearest = Math.min(nearest, GROUND.distance(aim, sm.pos));
                    }
                    assertTrue(nearest <= OrbitalDrop.IMPACT_RANGE,
                            "face " + face + " aim " + a[0] + ", " + a[1] + " from " + turn + ": " + nearest);
                }
            }
        }
    }
}
