package com.wf.wflib.drone.api;

import com.golem.spacecore.planet.world.PlanetGeometry;
import com.golem.spacecore.planet.world.PlanetSettings;

import com.wf.wflib.compat.spacecore.SpaceCoreGround;
import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.drone.ai.DroneStateHandlers;
import com.wf.wflib.drone.ai.coord.LeaderFollower;
import com.wf.wflib.drone.ai.coord.VirtualStructure;
import com.wf.wflib.drone.exchange.Obfuscation;
import com.wf.wflib.geom.api.flight.Airframe;
import com.wf.wflib.geom.api.flight.FlightAttitude;
import com.wf.wflib.work.api.WorkAssignment;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlanetDroneTest {

    private static final int FACE = 40_000;
    private static final PlanetGeometry GEOMETRY = new PlanetGeometry(PlanetSettings.forFace(FACE));
    private static final SpaceCoreShape SHAPE = new SpaceCoreShape(GEOMETRY);
    private static final Ground GROUND = SpaceCoreGround.of(GEOMETRY);
    private static final double[][] EDGES = { { 150, 9_000, -1, 0.2 }, { FACE - 150, 9_000, 1, 0.2 },
            { 9_000, 150, 0.2, -1 }, { 9_000, FACE - 150, 0.2, 1 } };
    /** Ticks between a snapshot and its plan. */
    private static final int LATE = 3;
    /** Blocks a quarter turn alone moves the 800 tick flight on flat ground: {@code Mth.atan2} is not symmetric. */
    private static final double TURN_DRIFT = 0.02;

    @BeforeAll
    static void register() {
        if (DroneStateHandlers.get(DroneState.TRANSIT) == null) {
            DroneStateHandlers.define();
        }
        for (CoordinationModel model : new CoordinationModel[] { VirtualStructure.INSTANCE, LeaderFollower.INSTANCE }) {
            if (CoordinationModels.REGISTRY.get(CoordinationModels.rl(model.id())) == null) {
                CoordinationModels.REGISTRY.register(CoordinationModels.rl(model.id()), model);
            }
        }
        if (!Formations.REGISTRY.containsKey(Formations.DEFAULT)) {
            Formations.REGISTRY.register(Formations.DEFAULT, Formations.VEE);
        }
    }

    /** What a carrier does with a plan, without a level. */
    private static final class Body {

        final int index;
        Vec3 pos;
        Vec3 velocity = Vec3.ZERO;
        float yaw;
        FlightAttitude attitude = FlightAttitude.LEVEL;
        DroneState state = DroneState.TRANSIT;
        int stateTicks;
        boolean payload = true;
        final Vec3 destination;
        final Vec3 exfil;
        final List<Vec3> drops = new ArrayList<>();
        int crossings;

        Body(Ground ground, int index, Vec3 lead, Vec3 offset, Vec3 destination, float yaw) {
            this.index = index;
            this.pos = ground.real(lead, lead.add(offset));
            this.destination = ground.real(lead, destination);
            this.exfil = lead;
            this.yaw = ground.view(pos.x, pos.z, lead.x, lead.z).heading(yaw);
        }

        DroneSnapshot snapshot(long now) {
            return new DroneSnapshot(new UUID(7, index), false, pos, velocity, yaw, attitude, Airframe.AMAZOG,
                    DroneNav.NONE, state, stateTicks, destination, null, DroneProgram.EMPTY, exfil, false, payload, false,
                    true, List.of(), 1e9, 1e9, PowerProfile.DEFAULT, DroneFlight.DEFAULT_CRUISE_SPEED,
                    DroneFlight.DEFAULT_CRUISE_ALTITUDE, DroneFlight.DEFAULT_CLIMB_RATE, DroneFlight.DEFAULT_RELEASE_SPEED,
                    70, 70, 7L, index == 0, 4, null, now, index);
        }

        void fly(Ground ground, DronePlan late) {
            Vec3 step = velocity;
            if (late != null) {
                DronePlan plan = late.at(ground, pos);
                for (DroneAction action : plan.actions()) {
                    if (action instanceof DroneAction.DropPayload drop && payload) {
                        drops.add(drop.aim());
                        payload = false;
                    }
                }
                if (plan.nextState() != null && plan.nextState() != state) {
                    state = plan.nextState();
                    stateTicks = 0;
                }
                yaw = plan.yaw();
                attitude = plan.attitude();
                step = plan.velocity();
            }
            Vec3 to = pos.add(step);
            Turn turn = ground.leaving(pos.x, pos.z, to.x, to.z);
            crossings += turn.isNone() ? 0 : 1;
            pos = turn.point(to);
            velocity = turn.direction(step);
            yaw = turn.heading(yaw);
            attitude = attitude.turned(turn);
            stateTicks++;
        }
    }

    private static List<Body> mission(Ground ground, ResourceLocation model, Vec3 lead, double wayX, double wayZ, int ticks) {
        double length = Math.hypot(wayX, wayZ);
        Vec3 way = new Vec3(wayX / length, 0, wayZ / length);
        Vec3 side = new Vec3(way.z, 0, -way.x);
        Vec3 destination = lead.add(way.scale(420)).add(0, 70 - lead.y, 0);
        List<Body> squad = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            squad.add(new Body(ground, i, lead, way.scale(-9 * i).add(side.scale(i % 2 == 0 ? 11 * i : -11 * i)), destination,
                    (float) Math.atan2(way.x, way.z)));
        }
        SquadFlight.Held anchor = null;
        Deque<SquadPlan> pending = new ArrayDeque<>();
        for (int t = 0; t < ticks; t++) {
            long now = t;
            SquadPlan plan = SquadFlight.of(ground, 7L, Formations.DEFAULT, 14, model, anchor,
                    squad.stream().map(b -> b.snapshot(now)).toList()).plan();
            anchor = plan.anchor() == null ? null : SquadFlight.Held.of(plan);
            pending.add(plan);
            SquadPlan due = pending.size() > LATE ? pending.poll() : null;
            for (int i = 0; i < squad.size(); i++) {
                squad.get(i).fly(ground, due == null ? null : due.plans().get(i));
            }
        }
        return squad;
    }

    /** Same strike on flat ground and over each edge: same flight, same formation, same aim points. */
    @Test
    void aSquadCrossesEveryEdgeInFormation() {
        for (ResourceLocation model : List.of(CoordinationModels.DEFAULT, CoordinationModels.LEGACY)) {
            for (int face = 0; face < 6; face++) {
                int[] o = SHAPE.faceOrigin(face);
                for (double[] e : EDGES) {
                    Vec3 lead = new Vec3(o[0] + e[0], 110, o[1] + e[1]);
                    // On the way, over the edge, and past the release.
                    for (int ticks : new int[] { 210, 420, 800 }) {
                        double drift = ticks == 800 ? TURN_DRIFT : 1e-3;
                        List<Body> flat = mission(Ground.FLAT, model, lead, e[2], e[3], ticks);
                        List<Body> planet = mission(GROUND, model, lead, e[2], e[3], ticks);
                        for (int i = 0; i < flat.size(); i++) {
                            Body want = flat.get(i);
                            Body got = planet.get(i);
                            Turn back = GROUND.view(lead.x, lead.z, got.pos.x, got.pos.z);
                            assertTrue(back.point(got.pos).distanceTo(want.pos) < drift,
                                    () -> want.pos + " / " + back.point(got.pos));
                            assertTrue(back.direction(got.velocity).distanceTo(want.velocity) < drift / 10);
                            double yaw = back.heading(got.yaw) - want.yaw;
                            assertEquals(0, Math.sin(yaw / 2), 1e-3);
                            assertEquals(want.state, got.state);
                            assertEquals(want.drops.size(), got.drops.size());
                            for (int d = 0; d < want.drops.size(); d++) {
                                assertTrue(GROUND.seen(lead, got.drops.get(d)).distanceTo(want.drops.get(d)) < drift);
                            }
                            if (ticks == 800) {
                                assertTrue(got.crossings > 0, "never crossed");
                                assertEquals(1, got.drops.size(), "drops");
                            }
                        }
                    }
                }
            }
        }
    }

    /** A block over the edge is worked at its own position, corners included. */
    @Test
    void workFindsItsBlock() {
        Random random = new Random(5);
        for (int i = 0; i < 20_000; i++) {
            int[] o = SHAPE.faceOrigin(random.nextInt(6));
            boolean corner = i % 4 == 0;
            Vec3 pos = new Vec3(o[0] + random.nextDouble() * 60, 80, o[1] + (corner ? random.nextDouble() * 60
                    : 5_000 + random.nextDouble() * 20_000));
            Vec3 far = GROUND.travel(pos.x, pos.y, pos.z, random.nextGaussian() * 60, random.nextGaussian() * 60);
            BlockPos block = BlockPos.containing(far);
            WorkAssignment work = new WorkAssignment(new UUID(0, 1), Formations.DEFAULT, 0, block, 0, null, true)
                    .mapped(p -> GROUND.seen(pos, p));
            DroneAction back = new DroneAction.FinishWork(work.order()).mapped(p -> GROUND.real(pos, p));
            assertEquals(new DroneAction.FinishWork(block), back, () -> pos + " -> " + block);
        }
    }

    @Test
    void stagingLegsLandOnGround() {
        Random random = new Random(6);
        for (int i = 0; i < 2_000; i++) {
            int[] o = SHAPE.faceOrigin(random.nextInt(6));
            Vec3 pad = new Vec3(o[0] + random.nextInt(FACE), 70, o[1] + random.nextInt(FACE));
            Vec3 target = GROUND.travel(pad.x, 70, pad.z, random.nextGaussian() * 900, random.nextGaussian() * 900);
            List<Vec3> points = new ArrayList<>(Obfuscation.approachLegs(GROUND, random, pad, target));
            points.addAll(Obfuscation.egressLegs(GROUND, random, target, pad));
            points.add(Obfuscation.rendezvous(GROUND, random, pad, target));
            for (Vec3 p : points) {
                assertTrue(SHAPE.onFace((int) Math.floor(p.x), (int) Math.floor(p.z)), p::toString);
                assertTrue(GROUND.distance(target, p) < 6_000);
            }
        }
    }
}
