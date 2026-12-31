package com.wf.wflib.knockdown.gametest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import java.util.Map;
import java.util.LinkedHashMap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EquipmentSlot;
import com.wf.wflib.armor.api.ArmorContent;
import com.wf.wflib.armor.api.ArmorPreset;
import com.wf.wflib.armor.api.ArmorStacks;
import com.wf.ahf.geometry.Obb;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.ahf.stance.StanceRequest;
import com.wf.ahf.stance.AhfStance;
import com.wf.ahf.stance.Posture;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.knockdown.KnockdownServer;
import com.wf.wflib.knockdown.api.Knockdowns;
import com.wf.wflib.ragdoll.api.Ragdolls;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.KineticPreset;
import com.wf.wflib.round.api.KineticPresets;
import com.wf.wflib.round.api.Rounds;
import com.wf.wflib.soldier.api.SoldierSpec;
import com.wf.wflib.soldier.api.Soldiers;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

@PrefixGameTestTemplate(false)
public class KnockdownGameTest {

    private static final int Y = 250;
    private static final Vec3 PLATE_FIFTY = new Vec3(17.1, 0, 0), PLATE_RIFLE = new Vec3(8.0, 0, 0);

    private static ServerPlayer stand(ServerLevel level, BlockPos at, String name) {
        for (int x = -7; x <= 7; x++) {
            for (int z = -7; z <= 7; z++) {
                level.setBlockAndUpdate(at.offset(x, 0, z), Blocks.STONE.defaultBlockState());
            }
        }
        ServerPlayer p = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name));
        p.moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
        p.yBodyRot = p.yBodyRotO = 0;
        p.setDeltaMovement(Vec3.ZERO);
        p.setOnGround(true);
        p.getAbilities().invulnerable = false;
        return p;
    }

    private static GameTestSequence lane(GameTestHelper helper, BlockPos at) {
        List<ChunkPos> lane = List.of(new ChunkPos(at));
        ForcedChunks.set(helper.getLevel(), lane, true);
        return helper.startSequence().thenWaitUntil(ForcedChunks.ticking(helper.getLevel(), lane));
    }

    private static void chest(ServerPlayer p, Vec3 impulse) {
        BodyImpulses.hit(p, p.position().add(0, 1.3, 0), impulse);
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void aFiftyOnThePlateFloorsAndTheyStandUp(GameTestHelper helper) {
        BlockPos at = new BlockPos(1032, Y, 9544);
        ServerPlayer[] p = new ServerPlayer[1];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-fifty");
                    chest(p[0], PLATE_RIFLE);
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertFalse(KnockdownServer.down(p[0]), "a rifle round on the plate floored them");
                    chest(p[0], PLATE_FIFTY);
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertTrue(KnockdownServer.down(p[0]) && Ragdolls.speed(p[0]) >= 0, "not down");
                    helper.assertTrue(AhfStance.weaponsBlocked(p[0]), "still armed");
                })
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]), "still down"))
                .thenExecute(() -> {
                    helper.assertFalse(AhfStance.weaponsBlocked(p[0]), "weapons still blocked");
                    helper.assertTrue(AhfStance.posture(p[0]) == Posture.STAND, "got up " + AhfStance.posture(p[0]));
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void anUnconsciousBodyDoesNotGetUpWithTheKnockdown(GameTestHelper helper) {
        BlockPos at = new BlockPos(1064, Y, 9576);
        ServerPlayer[] p = new ServerPlayer[1];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-out");
                    BodyImpulses.blast(p[0], new Vec3(0.4, 0.1, 0));
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertTrue(KnockdownServer.down(p[0]), "the blast left them standing");
                    Ragdolls.set(p[0], true);
                    AhfStance.setDowned(p[0], true);
                })
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]), "knockdown never ends"))
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(Ragdolls.speed(p[0]) >= 0, "stood up unconscious");
                    helper.assertTrue(AhfStance.weaponsBlocked(p[0]), "armed while unconscious");
                    Ragdolls.set(p[0], false);
                    AhfStance.setDowned(p[0], false);
                })
                .thenSucceed();
    }

    /** 10 blocks: one landing, charged near its height. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void aTumbleOffALedgeIsChargedAsTheFall(GameTestHelper helper) {
        BlockPos at = new BlockPos(1096, Y, 9608);
        ServerPlayer[] p = new ServerPlayer[1];
        float[] sum = new float[1], worst = new float[1];
        Consumer<LivingFallEvent> read = e -> {
            if (e.getEntity() == p[0]) {
                sum[0] += e.getDistance();
                worst[0] = Math.max(worst[0], e.getDistance());
            }
        };
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-ledge");
                    p[0].setPos(p[0].getX(), at.getY() + 11, p[0].getZ());
                    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingFallEvent.class, read);
                    chest(p[0], PLATE_FIFTY.scale(1.5));
                })
                .thenExecuteAfter(3, () -> helper.assertTrue(KnockdownServer.down(p[0]), "not down"))
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]), "still down"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(read);
                    helper.assertTrue(worst[0] > 6 && worst[0] < 12, "charged " + worst[0] + " blocks");
                    helper.assertTrue(sum[0] < 13, "charged twice, " + sum[0] + " blocks");
                })
                .thenSucceed();
    }

    /** Vanilla charges the landing; the ragdoll that starts at falling speed must not charge it again. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void aLongFallFloorsAndIsChargedOnce(GameTestHelper helper) {
        BlockPos at = new BlockPos(1288, Y, 9800);
        ServerPlayer[] p = new ServerPlayer[1];
        float[] sum = new float[1];
        Consumer<LivingFallEvent> read = e -> {
            if (e.getEntity() == p[0]) {
                sum[0] += e.getDistance();
            }
        };
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-fall");
                    helper.getLevel().addFreshEntity(p[0]);
                    land(p[0], 9, 1);
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertFalse(KnockdownServer.down(p[0]), "9 blocks floored them");
                    land(p[0], 20, 0.2F);
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertFalse(KnockdownServer.down(p[0]), "20 blocks into hay floored them");
                    p[0].setPos(p[0].getX(), at.getY() + 4, p[0].getZ());
                })
                .thenExecuteAfter(5, () -> {
                    p[0].setPos(p[0].getX(), at.getY() + 1, p[0].getZ());
                    NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, LivingFallEvent.class, read);
                    land(p[0], 12, 1);
                })
                .thenExecuteAfter(2, () -> helper.assertTrue(KnockdownServer.down(p[0]) && Ragdolls.speed(p[0]) > 3,
                        "12 blocks: down " + KnockdownServer.down(p[0]) + ", " + Ragdolls.speed(p[0]) + " m/s"))
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]) || Ragdolls.active(p[0]), "still down"))
                .thenExecute(() -> {
                    NeoForge.EVENT_BUS.unregister(read);
                    p[0].discard();
                    helper.assertTrue(sum[0] == 12, "charged " + sum[0] + " blocks");
                })
                .thenSucceed();
    }

    private static void land(ServerPlayer p, float blocks, float multiplier) {
        p.causeFallDamage(blocks, multiplier, p.damageSources().fall());
    }

    private static final int[] FIFTY_SPEEDS = {250, 400, 600, 880};

    /** Live rounds. Bare: both pass through. Steel plate: rifle ball at the muzzle leaves them standing, a .50 it stops floors. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void aFiredRoundKnocksOnlyWhatStopsIt(GameTestHelper helper) {
        BlockPos at = new BlockPos(1128, Y, 9640);
        ServerPlayer[] p = new ServerPlayer[1];
        Map<String, Double> read = new LinkedHashMap<>();
        GameTestSequence seq = lane(helper, at).thenExecute(() -> {
            p[0] = stand(helper.getLevel(), at, "knock-shot");
            helper.getLevel().addFreshEntity(p[0]);
            shoot(p[0], read, "bare 5.56", "wflib:5.56x45/ball", 0, false);
        }).thenExecuteAfter(4, () -> shoot(p[0], read, "bare slug", "wflib:12ga/slug", 0, false))
                .thenExecuteAfter(4, () -> shoot(p[0], read, "plate 7.62", "wflib:7.62x51/ball", 0, true));
        for (int speed : FIFTY_SPEEDS) {
            seq = seq.thenExecuteAfter(4, () -> {
            }).thenWaitUntil(() -> helper.assertFalse(Ragdolls.active(p[0]), "still down"))
                    .thenExecute(() -> {
                        AhfStance.request(p[0], StanceRequest.STAND);
                        p[0].moveTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, 0, 0);
                        p[0].setOnGround(true);
                    })
                    // Rising body holds the plate elsewhere.
                    .thenExecuteAfter(40, () -> shoot(p[0], read, "plate .50 @" + speed, "wflib:12.7x99/ball", speed, true));
        }
        seq.thenExecuteAfter(4, () -> {
            LogUtils.getLogger().info("knock-shot {}", read);
            p[0].discard();
            helper.assertTrue(read.size() == 3 + FIFTY_SPEEDS.length, "a round posted nothing: " + read);
            helper.assertTrue(read.get("bare 5.56") < 0.1 && read.get("bare slug") > 0.1 && read.get("bare slug") < 0.6
                    && read.get("plate 7.62") < 0.6 && read.get("plate .50 @250") < 1.0
                    && read.get("plate .50 @400") >= 1.0 && read.get("plate .50 @600") >= 1.0, read.toString());
        }).thenSucceed();
    }

    /** @param speed m/s, 0 = muzzle */
    private static void shoot(ServerPlayer p, Map<String, Double> read, String label, String preset, double speed, boolean plate) {
        ItemStack carrier = ItemStack.EMPTY;
        if (plate) {
            carrier = ArmorContent.item(ArmorPreset.rl("plate_carrier")).getDefaultInstance();
            ArmorStacks.setInserts(carrier, List.of(ArmorContent.item(ArmorPreset.rl("test_steel_plate")).getDefaultInstance()));
        }
        p.getInventory().armor.set(EquipmentSlot.CHEST.getIndex(), carrier);
        p.setHealth(p.getMaxHealth());
        KnockdownServer.watch(p, (ratio, load) -> read.put(label, ratio));
        KineticPreset round = KineticPresets.get(Ids.parse(preset));
        Rounds.launch((ServerLevel) p.level(), round, p.position().add(0, 1.3, 3),
                new Vec3(0, 0, -(speed == 0 ? round.muzzleSpeed() : speed / 20)), null, null);
    }

    /** Knocked onto the back, looking on ahead: gets up over the hips, floored again half way, ends on the feet. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void gettingUpKeepsTheViewAndCanBeKnockedDownAgain(GameTestHelper helper) {
        BlockPos at = new BlockPos(1192, Y, 9704);
        ServerPlayer[] p = new ServerPlayer[1];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-rise");
                    helper.getLevel().addFreshEntity(p[0]);
                    chest(p[0], new Vec3(0, 0, -PLATE_FIFTY.x));
                })
                .thenWaitUntil(() -> helper.assertTrue(Ragdolls.getUpLeft(p[0]) > 0, "never gets up"))
                .thenExecuteAfter(15, () -> {
                    helper.assertTrue(Ragdolls.getUpLeft(p[0]) > 0 && KnockdownServer.down(p[0]), "up at once");
                    helper.assertTrue(AhfStance.weaponsBlocked(p[0]), "armed half way up");
                    BodyImpulses.ram(p[0], p[0].position().add(0, 0.5, 0), new Vec3(2.5, 0, 0));
                })
                .thenExecuteAfter(2, () -> helper.assertTrue(Ragdolls.getUpLeft(p[0]) < 0 && Ragdolls.speed(p[0]) > 0.5,
                        "a hit half way up left them rising, " + Ragdolls.speed(p[0])))
                .thenWaitUntil(() -> {
                    int left = Ragdolls.getUpLeft(p[0]);
                    helper.assertTrue(left > 0 && left < Ragdolls.STANCE_LEAD - 2, "not rising yet");
                })
                .thenExecute(() -> helper.assertTrue(AhfStance.posture(p[0]) == Posture.STAND,
                        "kneels again after the release: " + AhfStance.posture(p[0])))
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]) || Ragdolls.active(p[0]), "still down"))
                .thenExecuteAfter(5, () -> {
                    helper.assertTrue(AhfStance.posture(p[0]) == Posture.STAND, "got up " + AhfStance.posture(p[0]));
                    helper.assertTrue(Math.abs(p[0].getY() - at.getY() - 1) < 0.1, "stands at " + p[0].getY());
                    p[0].discard();
                })
                .thenSucceed();
    }

    /** Into prone: ends where AHF draws prone. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void gettingUpIntoProneEndsInTheAhfPose(GameTestHelper helper) {
        BlockPos at = new BlockPos(1224, Y, 9736);
        ServerPlayer[] p = new ServerPlayer[1];
        double[][] last = new double[1][];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-prone");
                    helper.getLevel().addFreshEntity(p[0]);
                    Ragdolls.set(p[0], Ragdolls.Reason.KNOCKDOWN, true);
                })
                .thenExecuteAfter(40, () -> helper.assertTrue(Ragdolls.getUp(p[0], false), "refused"))
                .thenWaitUntil(() -> helper.assertTrue(Ragdolls.getUpLeft(p[0]) == 0, "not prone yet"))
                .thenExecute(() -> {
                    last[0] = Ragdolls.state(p[0]);
                    Ragdolls.set(p[0], Ragdolls.Reason.KNOCKDOWN, false);
                    AhfStance.request(p[0], StanceRequest.STAND.withPosture(Posture.PRONE));
                })
                .thenWaitUntil(() -> helper.assertFalse(Ragdolls.active(p[0]), "still blending"))
                .thenExecuteAfter(20, () -> Ragdolls.set(p[0], true))
                .thenWaitUntil(() -> helper.assertTrue(Ragdolls.state(p[0]) != null, "no pose"))
                .thenExecute(() -> {
                    double[] prone = Ragdolls.state(p[0]);
                    for (int i = 0; i < 33; i++) {
                        if (i / 3 >= Skeleton.LEFT_ARM && i / 3 <= Skeleton.RIGHT_FOREARM || i / 3 == Skeleton.HEAD) {
                            // A FakePlayer never ticks into AHF's arm + head pose.
                            continue;
                        }
                        double off = Math.abs(prone[i] - last[0][i]);
                        helper.assertTrue(off < 0.12, "body " + i / 3 + " jumps " + off + " into prone");
                    }
                    Ragdolls.set(p[0], false);
                    p[0].discard();
                })
                .thenSucceed();
    }

    /** No keys out of prone: released in a crawl space they stay low, and stand once the roof is gone. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void underALowRoofTheyStandOnceThereIsRoom(GameTestHelper helper) {
        BlockPos at = new BlockPos(1256, Y, 9768);
        ServerPlayer[] p = new ServerPlayer[1];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-roof");
                    helper.getLevel().addFreshEntity(p[0]);
                    chest(p[0], PLATE_FIFTY);
                })
                .thenExecuteAfter(18, () -> roof(helper.getLevel(), at, Blocks.STONE))
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]) || Ragdolls.active(p[0]), "still down"))
                .thenExecuteAfter(10, () -> {
                    helper.assertTrue(AhfStance.posture(p[0]) == Posture.PRONE, "in the roof " + AhfStance.posture(p[0]));
                    roof(helper.getLevel(), at, Blocks.AIR);
                })
                .thenWaitUntil(() -> helper.assertTrue(AhfStance.posture(p[0]) == Posture.STAND, "stuck prone"))
                .thenExecute(() -> p[0].discard())
                .thenSucceed();
    }

    private static void roof(ServerLevel level, BlockPos at, Block block) {
        for (int x = -7; x <= 7; x++) {
            for (int z = -7; z <= 7; z++) {
                level.setBlockAndUpdate(at.offset(x, 2, z), block.defaultBlockState());
            }
        }
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 500)
    public static void aSlowNudgeLeavesThemStandingAFasterOneDoesNot(GameTestHelper helper) {
        BlockPos at = new BlockPos(1160, Y, 9672);
        ServerPlayer[] p = new ServerPlayer[1];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, "knock-ram");
                    BodyImpulses.ram(p[0], p[0].position().add(0, 0.8, 0), new Vec3(1, 0, 0));
                })
                .thenExecuteAfter(3, () -> {
                    helper.assertFalse(KnockdownServer.down(p[0]), "1 m/s floored them");
                    BodyImpulses.ram(p[0], p[0].position().add(0, 0.8, 0), new Vec3(2.5, 0, 0));
                })
                .thenExecuteAfter(3, () -> helper.assertTrue(KnockdownServer.down(p[0]), "2.5 m/s left them standing"))
                .thenWaitUntil(() -> helper.assertFalse(KnockdownServer.down(p[0]), "still down"))
                .thenSucceed();
    }

    /** Load 0.8. */
    private static final Vec3 STAGGER = new Vec3(13.0, 0, 0);

    /** {@code scene} built round the floor block {@code at}, one stagger towards +x, then {@code then}. */
    private static void stagger(GameTestHelper helper, BlockPos at, String name, Consumer<ServerLevel> scene, Consumer<ServerPlayer> then) {
        ServerPlayer[] p = new ServerPlayer[1];
        lane(helper, at)
                .thenExecute(() -> {
                    p[0] = stand(helper.getLevel(), at, name);
                    scene.accept(helper.getLevel());
                    chest(p[0], STAGGER);
                })
                .thenExecuteAfter(2, () -> helper.assertTrue(Knockdowns.staggering(p[0]), "no stagger"))
                .thenExecuteAfter(30, () -> then.accept(p[0]))
                .thenExecute(() -> Ragdolls.set(p[0], Ragdolls.Reason.KNOCKDOWN, false))
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 200)
    public static void aStaggerStepsAndStaysUp(GameTestHelper helper) {
        BlockPos at = new BlockPos(1320, Y, 9832);
        stagger(helper, at, "stagger-flat", level -> {
        }, p -> {
            double way = p.getX() - at.getX() - 0.5;
            helper.assertFalse(KnockdownServer.down(p) || Knockdowns.staggering(p), "still at it");
            helper.assertTrue(way > 0.3 && way < 1, "went " + way);
            helper.assertTrue(Math.abs(p.getZ() - at.getZ() - 0.5) < 0.15, "veered " + p.getZ());
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 200)
    public static void aStaggerOffALedgeFalls(GameTestHelper helper) {
        BlockPos at = new BlockPos(1352, Y, 9864);
        stagger(helper, at, "stagger-ledge", level -> {
            for (int x = 1; x <= 7; x++) {
                for (int z = -7; z <= 7; z++) {
                    level.setBlockAndUpdate(at.offset(x, 0, z), Blocks.AIR.defaultBlockState());
                }
            }
        }, p -> helper.assertTrue(KnockdownServer.down(p), "stands on air at " + p.position()));
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 200)
    public static void aWallCatchesAStagger(GameTestHelper helper) {
        BlockPos at = new BlockPos(1384, Y, 9896);
        stagger(helper, at, "stagger-wall", level -> wall(level, at, 3), p -> {
            helper.assertFalse(KnockdownServer.down(p) || Knockdowns.staggering(p), "fell against the wall");
            helper.assertTrue(p.getX() < at.getX() + 0.71, "in the wall");
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 200)
    public static void aLowBlockTripsAStagger(GameTestHelper helper) {
        BlockPos at = new BlockPos(1416, Y, 9928);
        stagger(helper, at, "stagger-trip", level -> wall(level, at, 1),
                p -> helper.assertTrue(KnockdownServer.down(p), "stands at " + p.position()));
    }

    private static void wall(ServerLevel level, BlockPos at, int height) {
        for (int y = 1; y <= height; y++) {
            for (int z = -2; z <= 2; z++) {
                level.setBlockAndUpdate(at.offset(1, y, z), Blocks.STONE.defaultBlockState());
            }
        }
    }

    /** Hitboxes: the standing foot stays on its spot while the body moves over it. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 200)
    public static void hitboxesTakeTheSteps(GameTestHelper helper) {
        BlockPos at = new BlockPos(1448, Y, 9960);
        ServerPlayer[] p = new ServerPlayer[1];
        Vec3[] feet = new Vec3[4];
        GameTestSequence seq = lane(helper, at).thenExecute(() -> {
            p[0] = stand(helper.getLevel(), at, "stagger-boxes");
            chest(p[0], STAGGER);
        }).thenExecuteAfter(4, () -> {
            feet[0] = sole(p[0], HumanoidRig.LocalRig.Slot.RIGHT_SHIN);
            feet[1] = sole(p[0], HumanoidRig.LocalRig.Slot.LEFT_SHIN);
        });
        seq.thenExecuteAfter(2, () -> {
            feet[2] = sole(p[0], HumanoidRig.LocalRig.Slot.RIGHT_SHIN);
            feet[3] = sole(p[0], HumanoidRig.LocalRig.Slot.LEFT_SHIN);
            double right = feet[2].distanceTo(feet[0]), left = feet[3].distanceTo(feet[1]);
            helper.assertTrue(Math.min(right, left) < 0.05 && Math.max(right, left) > 0.1, "feet moved " + right + ", " + left);
        }).thenSucceed();
    }

    /** A soldier's own legs stop pushing while it catches itself. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "wflib_knockdown", timeoutTicks = 200)
    public static void aSoldierStaggersToo(GameTestHelper helper) {
        BlockPos at = new BlockPos(1480, Y, 9992);
        ServerPlayer[] p = new ServerPlayer[1];
        double[] from = new double[1];
        lane(helper, at)
                .thenExecute(() -> {
                    stand(helper.getLevel(), at, "stagger-floor");
                    p[0] = Soldiers.spawn(helper.getLevel(), Vec3.atBottomCenterOf(at.above()), 0,
                            new SoldierSpec("stagger", "Stagger", false, null, List.of(), Map.of(), 0), null);
                })
                .thenExecuteAfter(20, () -> {
                    from[0] = p[0].getX();
                    chest(p[0], STAGGER);
                })
                .thenExecuteAfter(2, () -> helper.assertTrue(Knockdowns.staggering(p[0]), "no stagger"))
                .thenExecuteAfter(30, () -> {
                    double way = p[0].getX() - from[0];
                    boolean down = KnockdownServer.down(p[0]);
                    Soldiers.remove(p[0]);
                    helper.assertTrue(!down && way > 0.3 && way < 1, "went " + way + ", down " + down);
                })
                .thenSucceed();
    }

    private static Vec3 sole(ServerPlayer p, HumanoidRig.LocalRig.Slot shin) {
        Obb o = shin.get(HumanoidRig.compute(p));
        Vec3 c = o.center(), down = o.axisY().scale(o.axisY().y > 0 ? -o.half().y : o.half().y).add(c);
        double yaw = Math.toRadians(p.yBodyRot), fx = -Math.sin(yaw), fz = Math.cos(yaw);
        return p.position().add(-down.x * fz + down.z * fx, down.y, down.x * fx + down.z * fz);
    }
}
