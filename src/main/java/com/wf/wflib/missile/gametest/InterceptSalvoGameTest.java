package com.wf.wflib.missile.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.missile.api.InterceptBattery;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.MissilePresets;
import com.wf.wflib.missile.api.WFEventType;
import com.wf.wflib.missile.api.WFTelemetry;
import com.wf.wflib.missile.api.WFTelemetryEvent;
import com.wf.wflib.missile.api.WFTelemetryService;
import com.wf.wflib.testkit.api.ForcedChunks;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;


@PrefixGameTestTemplate(false)
public class InterceptSalvoGameTest {

    private static final String TEMPLATE = "empty";
    private static final int LANE_Z = 1400;
    private static final int THREAT_REACH = 300;
    private static final int DEFENDER_REACH = 500;
    private static final int LANE_SPACING = 24;
    private static final int SALVO = 3;
    private static final int CHUNK_RADIUS = 2;
    private static final double ARRIVED = 12.0;

    private static final UUID ATTACKERS = UUID.fromString("00000000-0000-0000-0000-00000000a77a");
    private static final UUID DEFENDERS = UUID.fromString("00000000-0000-0000-0000-00000000de1e");

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 800)
    public static void capableInterceptorsAlwaysTakeEveryMissileOfTheSalvo(GameTestHelper helper) {
        salvo(helper, "cruise", "interceptor_supersonic", true);
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 800)
    public static void interceptorsTooSlowForTheSalvoNeverTakeAnyMissile(GameTestHelper helper) {
        salvo(helper, "hypersonic", "interceptor", false);
    }

    private static void salvo(GameTestHelper helper, String threatPreset, String defenderPreset,
                              boolean expectKills) {
        ServerLevel level = helper.getLevel();
        MissilePreset threat = MissilePresets.get(MissilePresets.rl(threatPreset));
        MissilePreset defender = MissilePresets.get(MissilePresets.rl(defenderPreset));
        helper.assertTrue(threat != null && defender != null, threatPreset + " / " + defenderPreset + " not live");

        BlockPos origin = helper.absolutePos(BlockPos.ZERO).offset(THREAT_REACH + 100, 0, LANE_Z);
        Vec3 from = Vec3.atBottomCenterOf(origin).add(-THREAT_REACH, 0.0, 0.0);
        Vec3 beyond = Vec3.atBottomCenterOf(origin).add(DEFENDER_REACH, 0.0, 0.0);
        List<ChunkPos> held = new ArrayList<>();
        for (ChunkPos c : ForcedChunks.along(from, beyond)) {
            for (int dz = -CHUNK_RADIUS; dz <= CHUNK_RADIUS; dz++) {
                held.add(new ChunkPos(c.x, c.z + dz));
            }
        }
        ForcedChunks.set(level, held, true);

        List<Flight> threats = new ArrayList<>();
        List<Flight> defenders = new ArrayList<>();
        long[] t0 = new long[1];

        helper.startSequence()
                .thenWaitUntil(ForcedChunks.ticking(level, held))
                .thenExecute(() -> {
                    t0[0] = level.getGameTime();
                    int ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, origin.getX(), origin.getZ());
                    for (int i = 0; i < SALVO; i++) {
                        double z = origin.getZ() + 0.5 + (i - (SALVO - 1) / 2.0) * LANE_SPACING;
                        Vec3 aim = new Vec3(origin.getX() + 0.5, ground, z);
                        MissileEntity m = threat.builder(level, aim).detonation(Warheads.rl("inert")).teamId(ATTACKERS)
                                .build();
                        m.moveTo(aim.x - THREAT_REACH, ground + 2.0, z, 0.0f, 0.0f);
                        threats.add(new Flight(m, aim, t0[0]));
                        level.addFreshEntity(m);
                    }
                    for (int i = 0; i < SALVO; i++) {
                        MissileEntity victim = threats.get(i).missile;
                        Vec3 at = new Vec3(beyond.x, ground + 2.0, victim.getZ());
                        MissileEntity m = defender.builder(level, at).detonation(Warheads.rl("inert"))
                                .teamId(DEFENDERS).interceptChance(1.0f).build();
                        InterceptBattery.arm(m, UUID.nameUUIDFromBytes(("salvo-defender-" + i).getBytes()),
                                DEFENDERS, victim);
                        m.moveTo(at.x, at.y, at.z, 0.0f, 0.0f);
                        defenders.add(new Flight(m, at, t0[0]));
                        level.addFreshEntity(m);
                    }
                })
                .thenWaitUntil(() -> {
                    threats.forEach(f -> f.watch(level));
                    defenders.forEach(f -> f.watch(level));
                    for (Flight f : threats) {
                        helper.assertTrue(f.ended(), "a missile is still flying: " + f.describe());
                    }
                })
                .thenExecute(() -> {
                    List<Long> intercepts = new ArrayList<>();
                    for (Flight d : defenders) {
                        for (WFTelemetryEvent e : d.telemetry.events()) {
                            if (e.type() == WFEventType.INTERCEPTED) {
                                intercepts.add(e.gameTime());
                            }
                        }
                    }
                    int taken = 0;
                    List<String> report = new ArrayList<>();
                    for (Flight f : threats) {
                        boolean killed = f.missile.damage().isDowned() || intercepts.contains(f.endTime());
                        boolean arrived = f.endPos() != null && f.endPos().distanceTo(f.aim) < ARRIVED;
                        if (killed) {
                            taken++;
                        }
                        report.add(String.format(Locale.ROOT, "[%s ended %s tick %d, %.0f from aim]",
                                killed ? "killed" : "leaked", f.endPos() == null ? "nowhere" : f.endPos().toString(),
                                f.endTime() - t0[0], f.endPos() == null ? -1.0 : f.endPos().distanceTo(f.aim)));
                        if (!killed && !arrived) {
                            report.add("(neither killed nor arrived)");
                        }
                    }
                    for (Flight f : threats) {
                        f.close();
                    }
                    for (Flight f : defenders) {
                        f.close();
                    }
                    ForcedChunks.set(level, held, false);
                    if (expectKills && taken != SALVO) {
                        helper.fail(threatPreset + " vs " + defenderPreset + ": " + taken + "/" + SALVO
                                + " intercepted " + report);
                    } else if (!expectKills && (taken != 0 || !intercepts.isEmpty())) {
                        helper.fail(threatPreset + " vs " + defenderPreset + ": " + taken + " intercepted, "
                                + intercepts.size() + " intercept events " + report);
                    } else if (!expectKills && report.stream().anyMatch(s -> s.contains("neither"))) {
                        helper.fail("missiles ended without arriving or being killed " + report);
                    } else {
                        helper.succeed();
                    }
                });
    }

    private static final class Flight {
        MissileEntity missile;
        final Vec3 aim;
        final WFTelemetry telemetry;
        final java.util.UUID id;

        Flight(MissileEntity missile, Vec3 aim, long t0) {
            this.missile = missile;
            this.aim = aim;
            this.id = missile.getUUID();
            this.telemetry = WFTelemetryService.open(id, t0);
            missile.attachTelemetry(telemetry);
        }

        void watch(ServerLevel level) {
            if (level.getEntity(id) instanceof MissileEntity m) {
                missile = m;
            }
        }

        WFTelemetryEvent endEvent() {
            WFTelemetryEvent e = telemetry.latest();
            return e != null && (e.type() == WFEventType.DETONATED || e.type() == WFEventType.INTERCEPTED) ? e : null;
        }

        boolean ended() {
            return missile.isDud() || endEvent() != null;
        }

        long endTime() {
            WFTelemetryEvent e = endEvent();
            return e == null ? -1L : e.gameTime();
        }

        Vec3 endPos() {
            WFTelemetryEvent e = endEvent();
            return e == null ? null : e.pos();
        }

        String describe() {
            return missile.position() + " " + missile.flight().getPhase();
        }

        void close() {
            missile.discard();
            WFTelemetryService.close(id);
        }
    }
}
