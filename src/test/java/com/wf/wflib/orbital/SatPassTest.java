package com.wf.wflib.orbital;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.SatSpec;
import com.wf.wflib.orbital.api.Satellite;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SatPassTest {

    private static final long NET = 7L;
    private static final double EPS = 1.0E-9;

    private static Satellite parked(long id, SatSpec spec, double x, double z) {
        Satellite sat = new Satellite(id, spec, OrbitElements.leo(0L, x, z, 0.0));
        assertTrue(sat.park(x, z));
        return sat;
    }

    private static SatPass pass(long at) {
        SatPass pass = new SatPass(at, true);
        pass.stations.add(new SatPass.Station(NET, 0.0, 0.0));
        return pass;
    }

    @Test
    void contactNeedsAnOwnStationInRangeAndNoForeignJammer() {
        double range = OrbitalConfig.contactRangeFor(OrbitalConfig.LEO_ALTITUDE);
        SatSpec spec = SatSpec.of(SatPayloads.INERT).netId(NET);
        Satellite near = parked(1, spec, range, 0.0);
        Satellite far = parked(2, spec, -range - 1.0, 0.0);
        Satellite foreign = parked(3, spec.netId(NET + 1), 0.0, 0.0);
        Satellite jammed = parked(4, spec, 0.0, 100.0);

        pass(20L).run(Ground.FLAT, List.of(near, far, foreign));
        assertTrue(near.inContact());
        assertEquals(0, near.contactHops());
        assertFalse(far.inContact());
        assertFalse(foreign.inContact());

        SatPass pass = pass(40L);
        pass.jammers.add(new SatPass.Jammer(NET + 1, 0.0, 100.0));
        pass.run(Ground.FLAT, List.of(jammed));
        assertTrue(jammed.jammed());
        assertFalse(jammed.inContact());
    }

    @Test
    void aRelayInDirectContactCarriesOneHop() {
        double reach = OrbitalConfig.relayReachFor(OrbitalConfig.LEO_ALTITUDE);
        Satellite relay = parked(1, SatSpec.of(SatPayloads.RELAY).netId(NET), 2000.0, 0.0);
        Satellite in = parked(2, SatSpec.of(SatPayloads.INERT).netId(NET), 2000.0 + reach, 0.0);
        Satellite out = parked(3, SatSpec.of(SatPayloads.INERT).netId(NET), 2001.0 + reach, 0.0);
        pass(20L).run(Ground.FLAT, List.of(in, out, relay));
        assertTrue(in.inContact());
        assertEquals(1, in.contactHops());
        assertFalse(out.inContact());
    }

    @Test
    void chargeDrainAndParkingFuelPerSlowTick() {
        SatSpec spec = SatSpec.of(SatPayloads.INERT).netId(NET).battery(100.0, 0.2);
        Satellite day = parked(1, spec, 0.0, 0.0);
        day.drain(50.0);
        double fuel = day.fuel();
        SatPass pass = pass(20L);
        pass.day = true;
        pass.run(Ground.FLAT, List.of(day));
        assertEquals(50.0 + (0.2 - OrbitalConfig.IDLE_POWER_PER_TICK) * OrbitalConfig.SLOW_TICK, day.power(), EPS);
        assertEquals(fuel - OrbitalConfig.PARK_FUEL_PER_TICK * OrbitalConfig.SLOW_TICK, day.fuel(), EPS);

        Satellite dry = parked(2, SatSpec.of(SatPayloads.INERT).netId(NET)
                .fuel(OrbitalConfig.MANOEUVRE_FUEL + 0.1), 0.0, 0.0);
        pass(40L).run(Ground.FLAT, List.of(dry));
        assertFalse(dry.parked());
        assertEquals("station lost: dry tank", dry.reply());
        assertEquals(0.1, dry.fuel(), EPS);
        assertEquals(dry.powerCapacity() - OrbitalConfig.IDLE_POWER_PER_TICK * OrbitalConfig.SLOW_TICK,
                dry.power(), EPS);
    }

    @Test
    void anotherNetworksStationSightsTheBird() {
        Satellite sat = parked(1, SatSpec.of(SatPayloads.INERT).netId(NET), OrbitalConfig.SURVEILLANCE_RANGE, 0.0);
        SatPass pass = pass(20L);
        pass.stations.add(new SatPass.Station(NET + 1, 0.0, 0.0));
        pass.observers.add(NET);
        pass.observers.add(NET + 1);
        pass.run(Ground.FLAT, List.of(sat));
        assertEquals(List.of(new SatPass.Sighting(NET + 1, sat)), pass.sightings);
    }

    @Test
    void aWreckStaysOnItsOrbitAndTakesNothing() {
        Satellite sat = parked(1, SatSpec.of(SatPayloads.RELAY).netId(NET).pointDefence(2).magazine(2), 10.0, 20.0);
        sat.damage(100L, Satellite.MAX_HEALTH - 1.0f);
        assertTrue(sat.alive() && sat.parked());
        sat.damage(100L, 5.0f);
        assertFalse(sat.alive());
        assertEquals(0.0f, sat.health());
        assertFalse(sat.parked());
        assertTrue(sat.position(Ground.FLAT, 100L).distanceTo(new Vec3(10.0, OrbitalConfig.LEO_ALTITUDE, 20.0)) < 1.0E-6);
        double fuel = sat.fuel();
        double power = sat.power();
        assertFalse(sat.spendFuel(1.0) || sat.spendPower(1.0) || sat.park(0.0, 0.0) || sat.engage()
                || sat.spendRound() || sat.manoeuvre(100L, 0.0, 0.0, 0.0) || sat.emitting());
        SatPass pass = pass(100L);
        pass.day = true;
        pass.run(Ground.FLAT, List.of(sat));
        assertFalse(sat.inContact());
        assertEquals(fuel, sat.fuel());
        assertEquals(power, sat.power());
        Satellite back = Satellite.load(sat.save());
        assertFalse(back.alive());
    }

    @Test
    void aBodyIsWantedWithinRangeOfAWatcherWithItsVelocity() {
        Satellite sat = new Satellite(1, SatSpec.of(SatPayloads.INERT), OrbitElements.leo(0L, 0.0, 0.0, 0.0));
        Vec3 at = sat.position(Ground.FLAT, 30L);
        SatPass pass = new SatPass(30L, false);
        pass.watchers.add(at.add(0.0, -SatPass.NEAR, 0.0));
        pass.run(Ground.FLAT, List.of(sat));
        assertEquals(1, pass.near.size());
        assertEquals(sat.elements().groundSpeed(), pass.near.get(0).velocity().x, 1.0E-6);

        SatPass out = new SatPass(30L, false);
        out.watchers.add(at.add(0.0, -SatPass.NEAR - 0.01, 0.0));
        out.run(Ground.FLAT, List.of(sat));
        assertTrue(out.near.isEmpty());
    }
}
