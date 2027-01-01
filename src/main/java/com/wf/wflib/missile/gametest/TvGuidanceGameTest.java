package com.wf.wflib.missile.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.cam.api.CameraNet;
import com.wf.wflib.cam.api.CameraSpec;
import com.wf.wflib.missile.api.FlightStages;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.MissilePresets;
import com.wf.wflib.missile.api.MissileSeeker;
import com.wf.wflib.missile.api.TvGuidance;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.testkit.api.ForcedChunks;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;
import java.util.UUID;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.pda.api.PdaContent;
import net.minecraft.world.item.ItemStack;
import com.wf.wflib.platform.ids.Ids;

/** TV rounds: operator's gimbal = line of sight flown; let go => seeker lock; only the launcher, only in range. */
@PrefixGameTestTemplate(false)
public class TvGuidanceGameTest {

    private static final String TEMPLATE = "empty";
    /** Past the spin-out lanes (2000). */
    private static final int LANE_ORIGIN = 2600;
    private static final int LANE_SPACING = 160;
    private static final double ALTITUDE = 20.0;
    private static final double SPEED = 2.0;
    /** Yaw 0 = +Z; the round launches along +X. */
    private static final float NORTH_OFF_AXIS = 0.0f;

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void theOperatorsGimbalIsTheLineOfSightFlown(GameTestHelper helper) {
        Lane lane = new Lane(helper, 0);
        FakePlayer operator = operator(lane, 1);
        MissileEntity missile = lane.launch(operator.getUUID());
        take(operator, missile, NORTH_OFF_AXIS, 0.0f);
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    Vec3 heading = missile.getDeltaMovement().normalize();
                    boolean operated = missile.seeker().operated();
                    lane.close(missile);
                    if (!operated) {
                        helper.fail("the launcher's operator is on the stick and the round is not operated");
                    } else if (heading.z < 0.97) {
                        helper.fail(String.format(Locale.ROOT,
                                "ordered +Z off a +X launch; after 25 ticks heading is %.2f %.2f %.2f",
                                heading.x, heading.y, heading.z));
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 120)
    public static void ordersGivenBeforeAnEdgeStillSteerPastIt(GameTestHelper helper) {
        Lane lane = new Lane(helper, 5);
        FakePlayer operator = operator(lane, 7);
        MissileEntity missile = lane.launch(operator.getUUID());
        Turn turn = new Turn(0, -1, 1, 0, 0.0, 0.0);
        Vec3[] heading = new Vec3[3];
        take(operator, missile, NORTH_OFF_AXIS, 0.0f);
        helper.startSequence()
                .thenIdle(25)
                .thenExecute(() -> {
                    missile.setDeltaMovement(turn.direction(missile.getDeltaMovement()));
                    missile.setYRot(missile.getYRot() + turn.yaw());
                    missile.crossed(turn);
                })
                .thenIdle(10)
                .thenExecute(() -> {
                    heading[0] = missile.getDeltaMovement().normalize();
                    take(operator, missile, NORTH_OFF_AXIS + turn.yaw(), 0.0f);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    heading[1] = missile.getDeltaMovement().normalize();
                    take(operator, missile, NORTH_OFF_AXIS, 0.0f);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    heading[2] = missile.getDeltaMovement().normalize();
                    lane.close(missile);
                    if (heading[0].x > -0.97 || heading[1].x > -0.97 || heading[2].z < 0.97) {
                        helper.fail("old order past the edge " + heading[0] + ", the same order turned " + heading[1]
                                + ", a new one back to +Z " + heading[2]);
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 400)
    public static void lettingGoLocksTheBlockUnderTheCrosshair(GameTestHelper helper) {
        Lane lane = new Lane(helper, 1);
        FakePlayer operator = operator(lane, 2);
        MissileEntity missile = lane.launch(operator.getUUID());
        int wallZ = lane.origin.getZ() + 60;
        for (int x = -8; x <= 80; x++) {
            for (int y = -6; y <= 6; y++) {
                lane.level.setBlockAndUpdate(new BlockPos(lane.origin.getX() + x, (int) lane.y() + y, wallZ),
                        Blocks.STONE.defaultBlockState());
            }
        }
        take(operator, missile, NORTH_OFF_AXIS, 0.0f);
        helper.startSequence()
                .thenIdle(20)
                .thenWaitUntil(() -> helper.assertTrue(missile.seeker().operated(), "not operated"))
                .thenExecute(() -> CameraNet.unsubscribe(operator))
                .thenWaitUntil(() -> helper.assertTrue(!missile.seeker().operated(), "still operated"))
                .thenIdle(1)
                .thenExecute(() -> {
                    boolean operated = missile.seeker().operated();
                    Vec3 target = missile.flight().getTarget();
                    lane.close(missile);
                    if (operated) {
                        helper.fail("the operator let go and the round is still operated");
                    } else if (Math.abs(target.z - wallZ) > 0.01) {
                        helper.fail(String.format(Locale.ROOT, "seeker locked %.2f %.2f %.2f, not the wall face at z=%d",
                                target.x, target.y, target.z, wallZ));
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 400)
    public static void lettingGoOnAnEntityHomesOnIt(GameTestHelper helper) {
        Lane lane = new Lane(helper, 2);
        FakePlayer operator = operator(lane, 3);
        MissileEntity missile = lane.launch(operator.getUUID());
        ArmorStand stand = new ArmorStand(EntityType.ARMOR_STAND, lane.level);
        stand.setNoGravity(true);
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    // Dead ahead of the round, wherever it has got to.
                    stand.moveTo(missile.getX() + 40.0, missile.getY() - 1.0, missile.getZ());
                    lane.level.addFreshEntity(stand);
                    take(operator, missile, -90.0f, 0.0f);
                })
                .thenIdle(3)
                .thenWaitUntil(() -> helper.assertTrue(missile.seeker().operated(), "not operated"))
                .thenExecute(() -> CameraNet.unsubscribe(operator))
                .thenWaitUntil(() -> helper.assertTrue(!missile.seeker().operated(), "still operated"))
                .thenIdle(1)
                .thenExecute(() -> {
                    UUID designated = missile.seeker().getDesignatedTargetId();
                    lane.close(missile);
                    stand.discard();
                    if (!stand.getUUID().equals(designated)) {
                        helper.fail("let go with an armour stand in the sight line; designated " + designated);
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void onlyTheLauncherMayFlyIt(GameTestHelper helper) {
        Lane lane = new Lane(helper, 3);
        FakePlayer launcher = operator(lane, 4);
        FakePlayer stranger = operator(lane, 5);
        MissileEntity missile = lane.launch(launcher.getUUID());
        boolean entitled = TvGuidance.entitled(lane.level, stranger, missile.getId());
        int offered = TvGuidance.connect(stranger);
        take(stranger, missile, NORTH_OFF_AXIS, 0.0f);
        helper.startSequence()
                .thenIdle(15)
                .thenExecute(() -> {
                    Vec3 heading = missile.getDeltaMovement().normalize();
                    boolean operated = missile.seeker().operated();
                    int own = TvGuidance.connect(launcher);
                    lane.close(missile);
                    if (entitled || offered != 0) {
                        helper.fail("a stranger is entitled (" + entitled + ") or offered round " + offered);
                    } else if (operated || heading.x < 0.97) {
                        helper.fail(String.format(Locale.ROOT, "a stranger steered it: operated %s, heading x %.2f",
                                operated, heading.x));
                    } else if (own != missile.getId()) {
                        helper.fail("its own launcher is offered round " + own + ", not " + missile.getId());
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void pastDatalinkRangeTheRoundFliesItsLock(GameTestHelper helper) {
        Lane lane = new Lane(helper, 4);
        FakePlayer operator = operator(lane, 6);
        MissileEntity missile = lane.launch(operator.getUUID());
        take(operator, missile, NORTH_OFF_AXIS, 0.0f);
        double range = CameraSpec.TV_SEEKER.downlinkRange();
        helper.startSequence()
                .thenIdle(5)
                .thenExecute(() -> operator.moveTo(missile.getX() - range, missile.getY(), missile.getZ()))
                .thenIdle(2)
                .thenWaitUntil(() -> helper.assertTrue(!missile.seeker().operated(), "still operated"))
                .thenExecute(() -> {
                    boolean operated = missile.seeker().operated();
                    Vec3 los = missile.flight().getTarget().subtract(missile.position());
                    lane.close(missile);
                    if (operated) {
                        helper.fail("operator " + range + " blocks out and still flying the round");
                    } else if (los.normalize().z < 0.5) {
                        helper.fail(String.format(Locale.ROOT,
                                "out of range the round should fly the last sight line (+Z); target is off %.2f %.2f %.2f",
                                los.x, los.y, los.z));
                    }
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 20)
    public static void theTvPresetCarriesItsSeeker(GameTestHelper helper) {
        MissilePreset preset = MissilePresets.get(MissilePresets.rl("tv"));
        if (preset == null || preset.seeker() == null) {
            helper.fail("wflib:tv is missing or has no seeker");
            return;
        }
        MissileEntity missile = preset.build(helper.getLevel(), Vec3.ZERO);
        if (missile.seeker().spec() != CameraSpec.TV_SEEKER
                || !FlightStages.rl("direct").equals(missile.flight().getAttackStageId())) {
            helper.fail("wflib:tv builds seeker " + missile.seeker().spec() + ", attack stage " + missile.flight().getAttackStageId());
            return;
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aLockRayLoadsNoChunk(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Vec3 from = helper.absoluteVec(new Vec3(1.5, ALTITUDE, 1.5)).add(0, 0, -6000);
        Vec3 to = from.add(MissileSeeker.LOCK_RANGE, 0, MissileSeeker.LOCK_RANGE * 0.37);
        helper.assertTrue(level.getChunkSource().getChunkNow(SectionPos.posToSectionCoord(to.x),
                SectionPos.posToSectionCoord(to.z)) == null, "far end already loaded");
        int before = level.getChunkSource().getLoadedChunksCount();
        HitResult hit = Rounds.clipLoaded(level, from, to);
        helper.assertTrue(level.getChunkSource().getLoadedChunksCount() == before, "the ray loaded a chunk");
        helper.assertTrue(hit.getType() == HitResult.Type.MISS && hit.getLocation().equals(to), "stopped at " + hit.getLocation());
        helper.succeed();
    }

    /** Subscribe + aim, as the operator's client would. */
    private static void take(FakePlayer player, MissileEntity missile, float yaw, float pitch) {
        CameraNet.subscribe(player, missile.getId());
        CameraNet.aim(player, missile.getId(), yaw, pitch, 1.0f, 0);
    }

    private static FakePlayer operator(Lane lane, int n) {
        FakePlayer player = FakePlayerFactory.get(lane.level,
                new GameProfile(new UUID(0x7654_0000L, n), "tv_operator_" + n));
        player.moveTo(lane.origin.getX() - 4.5, lane.y(), lane.origin.getZ() + 0.5);
        player.getInventory().add(new ItemStack(PdaContent.PDA.get()));
        return player;
    }

    private static final class Lane {
        private final ServerLevel level;
        private final BlockPos origin;

        Lane(GameTestHelper helper, int index) {
            this.level = helper.getLevel();
            this.origin = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_ORIGIN + index * LANE_SPACING);
            force(true);
        }

        double y() {
            return this.origin.getY() + ALTITUDE;
        }

        MissileEntity launch(UUID launcher) {
            MissilePreset preset = MissilePreset.builder(Ids.of(WFLib.MODID, "test_tv"),
                            MissileModels.rl("atgm"), Warheads.rl("inert"))
                    .cruiseSpeed(SPEED).turnRate(0.12).accel(0.25, 0.25)
                    .ascentStage(FlightStages.rl("air_launch")).attackStage(FlightStages.rl("direct"))
                    .fuel(MissileEntity.FuelType.SOLID, 400)
                    .seeker(CameraSpec.TV_SEEKER)
                    .build();
            MissileEntity missile = preset.build(this.level,
                    new Vec3(this.origin.getX() + 400.5, y(), this.origin.getZ() + 0.5));
            missile.setControlId(launcher);
            missile.moveTo(this.origin.getX() + 0.5, y(), this.origin.getZ() + 0.5, -90.0f, 0.0f);
            missile.setDeltaMovement(new Vec3(SPEED, 0.0, 0.0));
            this.level.addFreshEntity(missile);
            return missile;
        }

        void close(MissileEntity missile) {
            missile.kill();
            force(false);
        }

        private void force(boolean forced) {
            int cx = SectionPos.blockToSectionCoord(this.origin.getX());
            int cz = SectionPos.blockToSectionCoord(this.origin.getZ());
            for (int ox = -1; ox <= 5; ox++) {
                for (int oz = -1; oz <= 5; oz++) {
                    ForcedChunks.set(this.level, cx + ox, cz + oz, forced);
                }
            }
        }
    }
}
