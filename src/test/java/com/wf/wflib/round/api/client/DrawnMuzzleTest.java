package com.wf.wflib.round.api.client;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DrawnMuzzleTest {
    @Test void correctionFadesWithoutMovingFlight() {
        var round = new ClientRounds.Round(1, null, 1, 1, Vec3.ZERO, new Vec3(0, 0, -1), 10);
        round.visualFrom(new Vec3(0.2, 0, 0));
        assertEquals(0.2, round.renderPosition(0).x, 1e-6);
        assertEquals(Vec3.ZERO, round.position());
        round.age = 1;
        assertEquals(0.1, round.renderPosition(0.5f).x, 1e-6);
        assertEquals(0, round.renderPosition(1).x, 1e-6);
        assertEquals(Vec3.ZERO, round.position());
    }

    @Test void ignoresStaleOrMissingMuzzles() {
        var round = new ClientRounds.Round(1, null, 1, 1, Vec3.ZERO, Vec3.ZERO, 10);
        round.visualFrom(new Vec3(2, 0, 0));
        round.visualFrom(null);
        assertEquals(Vec3.ZERO, round.renderPosition(0));
    }
}
