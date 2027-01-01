package com.wf.wflib.orbital.gametest;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.drone.DroneSystem;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.explosion.api.EntityProcessorCross;
import com.wf.wflib.explosion.api.PlayerProcessorStandard;
import com.wf.wflib.orbital.OrbitalConfig;
import com.wf.wflib.orbital.OrbitalData;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.orbital.SimSatellites;
import com.wf.wflib.orbital.api.DeorbitReason;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.OrbitalContent;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatBody;
import com.wf.wflib.orbital.api.SatCondition;
import com.wf.wflib.orbital.api.SatId;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.SatSpec;
import com.wf.wflib.orbital.api.SatelliteEntity;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.radiation.gametest.NeutronActivationGameTest;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.sim.api.SimTier;
import com.wf.wflib.sim.api.SimWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Satellite bodies. Each test parks its bird far above its own arena, clear of other tests' watchers. */
@PrefixGameTestTemplate(false)
public class SatelliteGameTest {

    private static final String TEMPLATE = "empty";
    private static final String BATCH = "satellite";
    private static final ResourceLocation BODY = Ids.of(WFLib.MODID, "satellite_gametest");

    /** Reports what it was told to; state = what it restored. */
    private static final class StatedBody extends SatelliteEntity {
        private CompoundTag state = new CompoundTag();
        private float health = 1.0f;
        private SatCondition condition = SatCondition.INTACT;

        private StatedBody(ServerLevel level) {
            super(OrbitalContent.SATELLITE.get(), level);
        }

        @Override
        public void restore(CompoundTag saved) {
            this.state = saved;
        }

        @Override
        public Report report() {
            return new Report(this.state, this.health, this.condition);
        }
    }

    public static void register() {
        SatBody.PROVIDERS.register(BODY, 0, (level, body) -> body.equals(BODY) ? new StatedBody(level) : null);
    }

    /** Record parked over the arena at height {@code y}. */
    private static SatId bird(GameTestHelper helper, double y, long netId) {
        return bird(helper, y, SatSpec.of(SatPayloads.INERT).netId(netId));
    }

    private static SatId bird(GameTestHelper helper, double y, SatSpec spec) {
        ServerLevel level = helper.getLevel();
        Vec3 over = helper.absoluteVec(new Vec3(0.5, 0.0, 0.5));
        OrbitElements elements = new OrbitElements(level.getGameTime(), y, over.x, over.z, 0.0, 0.5, 2400.0, 0.0);
        SatId id = OrbitalNet.orbit(level, spec, elements).id();
        if (!OrbitalNet.park(level, id, over.x, over.z)) {
            helper.fail("could not park");
        }
        return id;
    }

    private static Satellite record(GameTestHelper helper, SatId id) {
        return OrbitalData.get(helper.getLevel()).byId(id);
    }

    private static List<SatelliteEntity> bodies(GameTestHelper helper, SatId id) {
        Vec3 at = record(helper, id).position(Ground.of(helper.getLevel()), helper.getLevel().getGameTime());
        return helper.getLevel().getEntitiesOfClass(SatelliteEntity.class, new AABB(at, at).inflate(16.0),
                body -> body.satId().equals(id));
    }

    private static SatelliteEntity body(GameTestHelper helper, SatId id) {
        List<SatelliteEntity> found = bodies(helper, id);
        helper.assertTrue(found.size() == 1, "bodies: " + found.size());
        return found.get(0);
    }

    private static ServerPlayer watcher(GameTestHelper helper, SatId id, double away) {
        ServerPlayer player = NeutronActivationGameTest.mockServerPlayer(helper);
        move(helper, player, id, away);
        return player;
    }

    private static void move(GameTestHelper helper, ServerPlayer player, SatId id, double away) {
        Vec3 at = record(helper, id).position(Ground.of(helper.getLevel()), helper.getLevel().getGameTime());
        player.moveTo(at.x + away, at.y, at.z);
    }

    private static void done(GameTestHelper helper, SatId id, ServerPlayer player) {
        OrbitalNet.deorbit(helper.getLevel(), id, DeorbitReason.REMOVED);
        NeutronActivationGameTest.remove(player);
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 100)
    public static void aBodyAppearsNearAPlayerAndLeavesWithThem(GameTestHelper helper) {
        SatId id = bird(helper, 3000.0, 0L);
        ServerPlayer player = watcher(helper, id, 400.0);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body with nobody within 256");
                    move(helper, player, id, 200.0);
                })
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    SatelliteEntity body = body(helper, id);
                    helper.assertTrue(!body.saveAsPassenger(new CompoundTag()),
                            "body would be saved with its chunk");
                    move(helper, player, id, 400.0);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body outlived its watcher");
                    done(helper, id, player);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 100)
    public static void damageStaysInTheRecordWhileTheBodyIsGone(GameTestHelper helper) {
        SatId id = bird(helper, 3600.0, 0L);
        ServerPlayer player = watcher(helper, id, 100.0);
        helper.startSequence()
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    body(helper, id).hurt(helper.getLevel().damageSources().generic(), 15.0f);
                    move(helper, player, id, 1000.0);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body outlived its watcher");
                    move(helper, player, id, 100.0);
                })
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    body(helper, id);
                    float health = record(helper, id).health();
                    helper.assertTrue(health == Satellite.MAX_HEALTH - 15.0f, "health " + health);
                    done(helper, id, player);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 120)
    public static void aKilledBirdIsAWreckOutOfContact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long net = ReconNet.netId(new UUID(0x9DA0_0000L, 91));
        BlockPos hub = helper.absolutePos(new BlockPos(0, 1, 0));
        ReconNet.registerNode(level, hub, net, 64, 2, true, "hub");
        SatId id = bird(helper, 400.0, net);
        ServerPlayer player = watcher(helper, id, 100.0);
        helper.onEachTick(() -> ReconNet.registerNode(level, hub, net, 64, 2, true, "hub"));
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    helper.assertTrue(record(helper, id).inContact(), "no contact with a hub under it");
                    body(helper, id).hurt(level.damageSources().generic(), 1000.0f);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    Satellite sat = record(helper, id);
                    helper.assertTrue(!sat.alive() && !sat.inContact() && !sat.parked(), "not a wreck");
                    helper.assertTrue(OrbitalNet.view(level, id).orElseThrow().lost(), "view not lost");
                    String reply = OrbitalNet.command(level, id, "unpark");
                    helper.assertTrue(reply.equals("err: satellite lost"), reply);
                    ReconNet.unregisterNode(level, hub, net);
                    done(helper, id, player);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 100)
    public static void aReloadedRecordHasOneBody(GameTestHelper helper) {
        SatId id = bird(helper, 4200.0, 0L);
        ServerPlayer player = watcher(helper, id, 100.0);
        SimTier<Satellite> tier = SimWorld.get(helper.getLevel()).tier(SimSatellites.KIND);
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> {
                    Satellite old = record(helper, id);
                    old.damage(helper.getLevel().getGameTime(), 7.0f);
                    Satellite loaded = SimSatellites.KIND.load(SimSatellites.KIND.save(old));
                    tier.remove(old);
                    tier.add(loaded);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    body(helper, id);
                    helper.assertTrue(record(helper, id).health() == Satellite.MAX_HEALTH - 7.0f, "health lost");
                    done(helper, id, player);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 120)
    public static void aProvidedBodyKeepsItsStateInTheRecord(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SatId id = bird(helper, 6000.0, SatSpec.of(SatPayloads.RECON_RADAR).body(BODY));
        ServerPlayer player = watcher(helper, id, 100.0);
        SatCondition hurt = new SatCondition(0.5f, false, false, List.of("left panel", "dish"));
        helper.startSequence()
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    StatedBody body = (StatedBody) body(helper, id);
                    body.state.putInt("n", 7);
                    body.health = 0.75f;
                    body.condition = hurt;
                    move(helper, player, id, 1000.0);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    Satellite sat = record(helper, id);
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body outlived its watcher");
                    helper.assertTrue(sat.health() == 0.75f * Satellite.MAX_HEALTH, "health " + sat.health());
                    Satellite loaded = SimSatellites.KIND.load(SimSatellites.KIND.save(sat));
                    helper.assertTrue(BODY.equals(loaded.bodyId()) && loaded.bodyState().getInt("n") == 7
                            && loaded.condition().equals(hurt), "lost in save: " + loaded.bodyState() + loaded.condition());
                    String reply = OrbitalNet.command(level, id, "status");
                    helper.assertTrue(reply.endsWith("lost: left panel, dish"), reply);
                    String verb = OrbitalNet.verbs(level, id).stream()
                            .filter(v -> sat.payload().verbs().contains(v) && v.arity() == 0)
                            .findFirst().orElseThrow().name();
                    reply = OrbitalNet.command(level, id, verb);
                    helper.assertTrue(reply.equals("err: instrument destroyed"), verb + ": " + reply);
                    move(helper, player, id, 100.0);
                })
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    helper.assertTrue(((StatedBody) body(helper, id)).state.getInt("n") == 7, "state not restored");
                    done(helper, id, player);
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 100)
    public static void aRoundAndABlastHurtIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SatId id = bird(helper, 4800.0, 0L);
        ServerPlayer player = watcher(helper, id, 100.0);
        float[] after = new float[1];
        helper.startSequence()
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(() -> {
                    Vec3 centre = body(helper, id).getBoundingBox().getCenter();
                    Rounds.launch(level, KineticPresets.get(KineticPresets.rl("test_bullet")),
                            centre.add(0.0, 0.0, -12.0), new Vec3(0.0, 0.0, 4.0), null, null);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    after[0] = record(helper, id).health();
                    helper.assertTrue(after[0] < Satellite.MAX_HEALTH, "round did no damage");
                    Vec3 centre = body(helper, id).getBoundingBox().getCenter();
                    ExplosionAEF blast = new ExplosionAEF(level, centre.x, centre.y, centre.z - 4.0, 4.0f);
                    blast.setEntityProcessor(new EntityProcessorCross());
                    blast.setPlayerProcessor(new PlayerProcessorStandard());
                    blast.explode();
                })
                .thenIdle(2)
                .thenExecute(() -> {
                    float health = record(helper, id).health();
                    helper.assertTrue(health < after[0], "blast did no damage: " + health);
                    done(helper, id, player);
                })
                .thenSucceed();
    }

    /** A tagged entity (drone) is a watcher without any player. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 60)
    public static void aDroneBringsTheBodyUp(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SatId id = bird(helper, 5400.0, 0L);
        Entity drone = DroneSystem.DRONE.get().create(level);
        Vec3 at = record(helper, id).position(Ground.of(level), level.getGameTime());
        drone.moveTo(at.x, at.y + 50.0, at.z);
        level.addFreshEntity(drone);
        helper.startSequence()
                .thenWaitUntil(() -> body(helper, id))
                .thenExecute(drone::discard)
                .thenIdle(3)
                .thenExecute(() -> {
                    helper.assertTrue(bodies(helper, id).isEmpty(), "body outlived the drone");
                    OrbitalNet.deorbit(level, id, DeorbitReason.REMOVED);
                })
                .thenSucceed();
    }

    /** Radar sweeps run only on a pass computed for the tick its payloads see. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = BATCH, timeoutTicks = 150)
    public static void aReconBirdSweepsOnItsCadence(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long net = ReconNet.netId(new UUID(0x9DA0_0000L, 92));
        BlockPos hub = helper.absolutePos(new BlockPos(0, 1, 0));
        ReconNet.registerNode(level, hub, net, 64, 2, true, "hub");
        Vec3 over = helper.absoluteVec(new Vec3(0.5, 0.0, 0.5));
        SatId id = OrbitalNet.orbit(level, SatSpec.of(SatPayloads.RECON_RADAR).netId(net).battery(1000.0, 0.0),
                new OrbitElements(level.getGameTime(), 500.0, over.x, over.z, 0.0, 0.5, 2400.0, 0.0)).id();
        OrbitalNet.park(level, id, over.x, over.z);
        helper.onEachTick(() -> ReconNet.registerNode(level, hub, net, 64, 2, true, "hub"));
        helper.runAtTickTime(100, () -> {
            double power = record(helper, id).power();
            ReconNet.unregisterNode(level, hub, net);
            OrbitalNet.deorbit(level, id, DeorbitReason.REMOVED);
            helper.assertTrue(power < 1000.0 - OrbitalConfig.RECON_SWEEP_POWER, "no sweep, power " + power);
            helper.succeed();
        });
    }
}
