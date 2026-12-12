package com.wf.wflib.mist.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.mist.api.WFFluids;
import com.wf.wflib.mist.api.spray.SprayContact;
import com.wf.wflib.mist.api.spray.SprayJet;
import com.wf.wflib.mist.api.spray.SprayJets;
import com.wf.wflib.mist.api.spray.SprayStream;
import com.wf.wflib.mist.api.spray.Sprays;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Spray parcels: dose ledger, surface slide, burning contact, ignition in flight, stream crossings, payload contact. */
@PrefixGameTestTemplate(false)
public class SprayGameTest {

    private static final String TEMPLATE = "empty";
    /** Past ClusterSlopeGameTest (7400), short of ForcedChunksGameTest (9000). */
    private static final int LANE_ORIGIN = 8200;
    private static final int LANE_STEP = 48;
    private static final int FLOOR = 6;
    private static final int WALL = 5;

    private static final ResourceLocation COUNT = ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "test_spray_count");
    private static final ResourceLocation SLIDE = ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "test_spray_slide");

    /** {@code (owner id, game time, target id or block pos)}. */
    private record Contact(int owner, long tick, long what) {
    }

    private static final List<Contact> ENTITY = new CopyOnWriteArrayList<>();
    private static final List<Contact> BLOCK = new CopyOnWriteArrayList<>();

    private static final SprayJet.Hit RECORD = new SprayJet.Hit() {
        @Override
        public void entity(ServerLevel level, SprayContact at, Entity target) {
            ENTITY.add(new Contact(at.owner().getId(), level.getGameTime(), target.getId()));
        }

        @Override
        public void block(ServerLevel level, SprayContact at, BlockHitResult hit) {
            BLOCK.add(new Contact(at.owner().getId(), level.getGameTime(), hit.getBlockPos().asLong()));
        }
    };

    public static void register() {
        SprayJets.register(COUNT, new SprayJet(0.5F, 0F, 1F, 1F, 20, 0.5F, 0F, SprayJet.Surface.STOP, false,
                RECORD));
        SprayJets.register(SLIDE, new SprayJet(0.6F, 0.05F, 1F, 1F, 60, 0.1F, 0F, SprayJet.Surface.SLIDE, false,
                RECORD));
    }

    /** Six overlapping parcels a tick through one target: one contact per tick. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void aStreamDosesEachTargetOncePerTick(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 0);
        Entity[] owner = new Entity[1];
        Entity[] target = new Entity[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> {
                    floor(level, base);
                    owner[0] = mob(level, EntityType.PIG, base.offset(-4, 0, 0));
                    target[0] = mob(level, EntityType.COW, base);
                })
                .thenExecuteFor(4, () -> Sprays.jet(level, new SprayStream(owner[0], 0, COUNT, false, null),
                        Fluids.WATER, owner[0].position().add(0, 0.5, 0), new Vec3(1, 0, 0), 3F, 6))
                .thenExecuteAfter(20, () -> {
                    List<Contact> mine = ENTITY.stream().filter(c -> c.owner == owner[0].getId()).toList();
                    long ticks = mine.stream().mapToLong(Contact::tick).distinct().count();
                    helper.assertTrue(ticks >= 3, "contacts on " + ticks + " ticks: " + mine);
                    helper.assertTrue(mine.size() == ticks, mine.size() + " contacts over " + ticks + " ticks");
                    owner[0].discard();
                    target[0].discard();
                    helper.succeed();
                });
    }

    /** A falling SLIDE parcel touches the floor, then runs on: several floor blocks contacted. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void aSlidingParcelRunsAlongTheFloor(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 1);
        Entity[] owner = new Entity[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> {
                    floor(level, base);
                    owner[0] = mob(level, EntityType.PIG, base.offset(-6, 3, 0));
                    Sprays.jet(level, new SprayStream(owner[0], 0, SLIDE, false, null), Fluids.WATER,
                            Vec3.atCenterOf(base.offset(-6, 2, 0)), new Vec3(1, -0.4, 0), 0F, 1);
                })
                .thenWaitUntil(() -> {
                    long blocks = BLOCK.stream().filter(c -> c.owner == owner[0].getId()).mapToLong(Contact::what)
                            .distinct().count();
                    helper.assertTrue(blocks >= 3, "floor blocks contacted: " + blocks);
                })
                .thenExecute(() -> {
                    owner[0].discard();
                    helper.succeed();
                });
    }

    /** Lit kerosene onto stone: fire on the floor. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void aLitStreamSetsTheFloorAlight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 2);
        Entity[] owner = new Entity[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> {
                    floor(level, base);
                    owner[0] = mob(level, EntityType.PIG, base.offset(-6, 0, 0));
                    Sprays.jet(level, new SprayStream(owner[0], 0, null, true, null), WFFluids.KEROSENE.get(),
                            Vec3.atCenterOf(base.above(3)), new Vec3(0, -1, 0), 0F, 1);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(base).is(Blocks.FIRE),
                        "no fire at the impact: " + level.getBlockState(base)))
                .thenExecute(() -> {
                    owner[0].discard();
                    helper.succeed();
                });
    }

    /** Unlit kerosene passes through a fire block, catches, and lights the wall it reaches. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void aFlammableParcelCatchesInFlight(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 3);
        BlockPos wall = base.east(4);
        Entity[] owner = new Entity[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> {
                    floor(level, base);
                    for (int dy = 0; dy < 3; dy++) {
                        level.setBlockAndUpdate(wall.above(dy), Blocks.STONE.defaultBlockState());
                    }
                    level.setBlockAndUpdate(base, Blocks.FIRE.defaultBlockState());
                    owner[0] = mob(level, EntityType.PIG, base.offset(-6, 0, 0));
                    Sprays.jet(level, new SprayStream(owner[0], 0, null, false, null), WFFluids.KEROSENE.get(),
                            new Vec3(base.getX() - 3.5, base.getY() + 0.9, base.getZ() + 0.5), new Vec3(1, 0, 0), 0F,
                            1);
                })
                .thenWaitUntil(() -> helper.assertTrue(level.getBlockState(wall.west()).is(Blocks.FIRE),
                        "no fire at the wall: " + level.getBlockState(wall.west())))
                .thenExecute(() -> {
                    owner[0].discard();
                    helper.succeed();
                });
    }

    /** Water crossing lit kerosene mid-air: the kerosene flies on unlit, no fire at the planks it reaches. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void waterDousesACrossingFlame(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 5);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> crossing(level, base, true, Fluids.WATER))
                .thenIdle(30)
                .thenExecute(() -> {
                    BlockPos lit = fire(level, base.east(WALL));
                    helper.assertTrue(lit == null, "doused kerosene lit the wall at " + lit);
                    helper.succeed();
                });
    }

    /** Lit kerosene crossing unlit kerosene mid-air: the unlit one catches and lights the planks it reaches. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void aFlameLightsACrossingFuelStream(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 6);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> crossing(level, base, false, WFFluids.KEROSENE.get()))
                .thenWaitUntil(() -> helper.assertTrue(fire(level, base.east(WALL)) != null, "no fire at the wall"))
                .thenExecute(helper::succeed);
    }

    /**
     * Kerosene from x-2 east (lit = {@code eastLit}) and {@code west} from x+4 west (lit = {@code !eastLit}), same
     * height and speed: they meet at x+1 on tick 3. Oak plank wall at x+{@link #WALL}.
     */
    private static void crossing(ServerLevel level, BlockPos base, boolean eastLit, Fluid west) {
        floor(level, base);
        BlockPos wall = base.east(WALL);
        for (int dy = 0; dy < 4; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                level.setBlockAndUpdate(wall.offset(0, dy, dz), Blocks.OAK_PLANKS.defaultBlockState());
            }
        }
        Entity owner = mob(level, EntityType.PIG, base.offset(-6, 0, 0));
        double y = base.getY() + 1.5, z = base.getZ() + 0.5;
        Sprays.jet(level, new SprayStream(owner, 0, null, eastLit, null), WFFluids.KEROSENE.get(),
                new Vec3(base.getX() - 2, y, z), new Vec3(1, 0, 0), 0F, 1);
        Sprays.jet(level, new SprayStream(owner, 1, null, !eastLit, null), west,
                new Vec3(base.getX() + 4, y, z), new Vec3(-1, 0, 0), 0F, 1);
    }

    /** Fire block in the 3x4 face in front of {@code wall}; null none. */
    @Nullable
    private static BlockPos fire(ServerLevel level, BlockPos wall) {
        for (int dy = 0; dy < 4; dy++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos at = wall.offset(-1, dy, dz);
                if (level.getBlockState(at).is(Blocks.FIRE)) {
                    return at;
                }
            }
        }
        return null;
    }

    /** Water payload on contact: a burning cow is put out. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void waterPutsOutABurningMob(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos base = lane(helper, 4);
        Entity[] owner = new Entity[1];
        Entity[] cow = new Entity[1];
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(base), "lane loading"))
                .thenExecute(() -> {
                    floor(level, base);
                    owner[0] = mob(level, EntityType.PIG, base.offset(-4, 0, 0));
                    cow[0] = mob(level, EntityType.COW, base);
                    cow[0].setRemainingFireTicks(400);
                    Sprays.jet(level, new SprayStream(owner[0], 0, null, false, null), Fluids.WATER,
                            owner[0].position().add(0, 0.5, 0), new Vec3(1, 0, 0), 0F, 1);
                })
                .thenWaitUntil(() -> helper.assertFalse(cow[0].isOnFire(), "cow still burning"))
                .thenExecute(() -> {
                    owner[0].discard();
                    cow[0].discard();
                    helper.succeed();
                });
    }

    private static BlockPos lane(GameTestHelper helper, int k) {
        BlockPos base = helper.absolutePos(BlockPos.ZERO).offset(0, 20, LANE_ORIGIN + k * LANE_STEP);
        int cx = SectionPos.blockToSectionCoord(base.getX());
        int cz = SectionPos.blockToSectionCoord(base.getZ());
        for (int ox = -1; ox <= 1; ox++) {
            for (int oz = -1; oz <= 1; oz++) {
                ForcedChunks.set(helper.getLevel(), cx + ox, cz + oz, true);
            }
        }
        return base;
    }

    /** Stone under {@code base}, {@code FLOOR} around; air above. */
    private static void floor(ServerLevel level, BlockPos base) {
        for (int dx = -FLOOR - 2; dx <= FLOOR; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                level.setBlockAndUpdate(base.offset(dx, -1, dz), Blocks.STONE.defaultBlockState());
                for (int dy = 0; dy < 5; dy++) {
                    level.setBlockAndUpdate(base.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    private static Entity mob(ServerLevel level, EntityType<? extends Mob> type, BlockPos at) {
        Mob mob = type.create(level);
        mob.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0F, 0F);
        mob.setNoAi(true);
        level.addFreshEntity(mob);
        return mob;
    }
}
