package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.api.OrbitElements;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MapGeometryTest {

    private static MapEntry.Orbit orbit(OrbitElements e) {
        return new MapEntry.Orbit(false, 0, 0, e.epoch(), e.altitude(), e.trackX(), e.trackZ(), e.heading(),
                e.phase(), e.periodTicks(), e.driftPerPass(), 0);
    }

    @Test
    void projectionRoundTripsAndZoomKeepsThePointUnderThePointer() {
        MapGeometry.Projection p = new MapGeometry.Projection(100, -50, 4, 10, 20, 200, 100);
        assertEquals(110, p.screenX(100), 1e-4);
        assertEquals(70, p.screenY(-50), 1e-4);
        assertEquals(500, p.worldX(p.screenX(500)), 1e-3);
        assertEquals(-900, p.worldZ(p.screenY(-900)), 1e-3);

        double[] centre = MapGeometry.zoomAt(p, 60, 40, 1.5);
        MapGeometry.Projection zoomed = new MapGeometry.Projection(centre[0], centre[1], 1.5, 10, 20, 200, 100);
        assertEquals(p.worldX(60), zoomed.worldX(60), 1e-6);
        assertEquals(p.worldZ(40), zoomed.worldZ(40), 1e-6);
    }

    @Test
    void positionInterpolatesBetweenTicksAndParkedStays() {
        OrbitElements e = OrbitElements.leo(1000, 0, 0, 0);
        Vec3 half = MapGeometry.position(Ground.FLAT, orbit(e), e, 1000, 0.5f);
        assertEquals(e.groundSpeed() / 2, half.x, 1e-6);

        MapEntry.Orbit parked = new MapEntry.Orbit(true, 7, 9, 0, 1500, 0, 0, 0, 0.5, 2400, 1200, 0);
        assertEquals(new Vec3(7, 1500, 9), MapGeometry.position(Ground.FLAT, parked, e, 5000, 0.3f));
    }

    @Test
    void positionDoesNotInterpolateAcrossTheEndOfATrack() {
        OrbitElements e = OrbitElements.leo(0, 0, 0, 0);
        long last = 1199;
        Vec3 at = MapGeometry.position(Ground.FLAT, orbit(e), e, last, 0.5f);
        assertEquals(e.at(Ground.FLAT, last), at);
    }

    @Test
    void trackIsOneRunAlongTheHeadingAndTheNextPassIsDriftedAside() {
        OrbitElements e = OrbitElements.leo(0, 0, 0, 0);
        List<double[]> now = MapGeometry.track(Ground.FLAT, e, 0, 64);
        List<double[]> next = MapGeometry.track(Ground.FLAT, e, 1, 64);
        assertEquals(1, now.size());
        double[] run = now.getFirst();
        assertEquals(-OrbitElements.TRACK_LENGTH / 2, run[0], e.groundSpeed());
        assertEquals(OrbitElements.TRACK_LENGTH / 2, run[run.length - 2], e.groundSpeed() + 1e-6);
        for (int i = 1; i < run.length; i += 2) {
            assertEquals(0, run[i], 1e-6);
            assertEquals(e.driftPerPass(), next.getFirst()[i], 1e-6);
        }
    }

    @Test
    void contactWindowIsWhenTheStationIsInRange() {
        OrbitElements e = OrbitElements.leo(0, 0, 0, 0);
        double[] station = {0, 0};
        MapGeometry.Window window = MapGeometry.contact(Ground.FLAT, orbit(e), e, station, 3000, 0, 4800, 1);
        assertNotNull(window);
        // 10 blocks/tick from x = 0: in range until x = 3000.
        assertEquals(0, window.start());
        assertEquals(301, window.length(), 1);

        MapGeometry.Window later = MapGeometry.contact(Ground.FLAT, orbit(e), e, station, 3000, 400, 4800, 1);
        assertNotNull(later);
        assertTrue(later.start() > 0);
        Vec3 at = e.at(Ground.FLAT, 400 + later.start());
        assertTrue(Math.hypot(at.x, at.z) <= 3000);
    }

    @Test
    void noWindowWithoutAStationInReach() {
        OrbitElements e = OrbitElements.leo(0, 0, 0, 0);
        assertNull(MapGeometry.contact(Ground.FLAT, orbit(e), e, new double[0], 3000, 0, 4800, 10));
        MapEntry.Orbit parked = new MapEntry.Orbit(true, 9000, 0, 0, 1500, 0, 0, 0, 0.5, 2400, 1200, 0);
        assertNull(MapGeometry.contact(Ground.FLAT, parked, e, new double[]{0, 0}, 3000, 0, 4800, 10));
    }
}
