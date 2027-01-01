package com.wf.wflib.colony.gametest;

import com.mojang.authlib.GameProfile;
import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.colony.ColonyData;
import com.wf.wflib.colony.EggWatch;
import com.wf.wflib.colony.GlyphidClutchBlock;
import com.wf.wflib.colony.GlyphidNest;
import com.wf.wflib.colony.GlyphidSpawnerBlockEntity;
import com.wf.wflib.colony.Warband;
import com.wf.wflib.colony.WarbandMaterialiser;
import com.wf.wflib.colony.api.Colonies;
import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.ColonyNestEvent;
import com.wf.wflib.colony.api.ColonySpawnEvent;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidEggs;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.nest.NestPlan;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Actors;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.platform.event.Events;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/** Nests stand high above their arena, clear of the neighbours. */
@PrefixGameTestTemplate(false)
public class ColonyGameTest {
    private static final String TEMPLATE = "empty";
    private static final BlockPos HEIGHT = new BlockPos(1, 90, 1);
    private static final int WALK_TICKS = 1600;
    private static final int REACH = NestPlan.MAX_RADIUS + 4;

    private static ResourceLocation id(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    private static Colony found(GameTestHelper helper, String profile, int tier) {
        ServerLevel level = helper.getLevel();
        ColonyData.get(level).setEvolution(0.0F);
        BlockPos ground = helper.absolutePos(HEIGHT);
        load(level, ground, false);
        Colony colony = Colonies.found(level, ground, id(profile), tier);
        helper.assertTrue(colony.built, "not built");
        return colony;
    }

    private static void load(ServerLevel level, BlockPos centre, boolean force) {
        for (int x = centre.getX() - REACH >> 4; x <= centre.getX() + REACH >> 4; x++) {
            for (int z = centre.getZ() - REACH >> 4; z <= centre.getZ() + REACH >> 4; z++) {
                level.getChunk(x, z);
                if (force) {
                    level.setChunkForced(x, z, true);
                }
            }
        }
    }

    private static BlockPos hatch(Colony colony, NestPlan.Site site) {
        return new BlockPos(colony.x + site.hatch().x(), GlyphidNest.baseY(colony) + site.hatch().y(), colony.z + site.hatch().z());
    }

    private static NestPlan.Site queen(Colony colony) {
        return GlyphidNest.standing(colony).sites().stream().filter(site -> site.room() == NestPlan.Room.QUEEN).findFirst().orElseThrow();
    }

    private static List<EntityGlyphid> bugs(ServerLevel level, Colony colony) {
        return level.getEntitiesOfClass(EntityGlyphid.class, new AABB(colony.pos()).inflate(48, 80, 48),
                bug -> bug.homeX == colony.x && bug.homeZ == colony.z);
    }

    private static void raze(ServerLevel level, Colony colony) {
        bugs(level, colony).forEach(EntityGlyphid::discard);
        ColonyData data = ColonyData.get(level);
        new ArrayList<>(data.warbands()).stream().filter(w -> w.origin.equals(colony.id)).forEach(data::remove);
        data.remove(colony);
        NestPlan plan = GlyphidNest.standing(colony);
        BlockPos base = new BlockPos(colony.x, GlyphidNest.baseY(colony), colony.z);
        plan.changes(null, (x, y, z, flesh) -> {
            level.setBlock(base.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            for (int leg = 0; y == 1 && leg > -13; leg--) {
                level.setBlock(base.offset(x, leg, z), Blocks.AIR.defaultBlockState(), 2);
            }
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aNewTierZeroNestHatchesAMix(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = found(helper, "brawlers", 0);
        BlockPos chamber = hatch(colony, queen(colony)).below();
        helper.assertTrue(level.getBlockEntity(chamber) instanceof GlyphidSpawnerBlockEntity, "no chamber built");
        GlyphidSpawnerBlockEntity spawner = (GlyphidSpawnerBlockEntity) level.getBlockEntity(chamber);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 80; i++) {
            helper.assertTrue(spawner.defend(level, chamber, colony), "no defender placed");
            helper.assertTrue(colony.garrison == 1, "garrison " + colony.garrison);
            seen.addAll(colony.garrisonCastes.keySet().stream().map(ResourceLocation::getPath).toList());
            bugs(level, colony).forEach(EntityGlyphid::discard);
            colony.garrison = 0;
            colony.garrisonCastes = Map.of();
        }
        raze(level, colony);
        helper.assertTrue(seen.contains("brawler") && seen.contains("grunt"), "hatched only " + seen);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aWarbandFollowsItsProfile(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = found(helper, "acid", 1);
        Set<String> seen = new HashSet<>();
        Consumer<ColonySpawnEvent> watch = event -> {
            if (event.colony() == colony) {
                seen.add(event.caste().id().getPath());
            }
        };
        Runnable stopWatch = Events.listen(ColonySpawnEvent.class, watch);
        BlockPos at = helper.absolutePos(new BlockPos(1, 1, 1));
        Warband warband = new Warband(UUID.randomUUID(), colony.id, at.getX(), at.getZ(), at.getX() + 200, at.getZ(), 40, 1);
        warband.profile = id("acid");
        ColonyData.get(level).add(warband);
        WarbandMaterialiser.materialise(level, ColonyData.get(level), warband, 40);
        stopWatch.run();
        raze(level, colony);
        Set<String> acid = Set.of("grunt", "scout", "bombardier", "brawler");
        helper.assertTrue(acid.containsAll(seen) && seen.contains("bombardier"), "warband fielded " + seen);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void saveAndReloadKeepsTheProfile(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = found(helper, "skirmishers", 0);
        CompoundTag saved = ColonyData.get(level).save(new CompoundTag(), level.registryAccess());
        Colony loaded = ColonyData.load(saved).byId(colony.id);
        raze(level, colony);
        helper.assertTrue(loaded != null && id("skirmishers").equals(loaded.profile), "reloaded " + loaded);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void theSpawnEventCancelsAndReplaces(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = found(helper, "swarm", 0);
        Consumer<ColonySpawnEvent> cancel = event -> {
            if (event.colony() == colony) {
                event.cancel();
            }
        };
        Runnable stopCancel = Events.listen(ColonySpawnEvent.class, cancel);
        List<EntityGlyphid> none = Colonies.spawn(level, colony, colony.pos().above(4), List.of(id("grunt")), true);
        Warband warband = new Warband(UUID.randomUUID(), colony.id, colony.x, colony.z, colony.x + 200, colony.z, 3, 0);
        ColonyData.get(level).add(warband);
        int placed = WarbandMaterialiser.materialise(level, ColonyData.get(level), warband, 3);
        stopCancel.run();
        boolean dropped = warband.count == 0 && !ColonyData.get(level).warbands().contains(warband);

        Consumer<ColonySpawnEvent> swap = event -> {
            if (event.colony() == colony) {
                event.setCaste(GlyphidCastes.get(id("behemoth")));
            }
        };
        Runnable stopSwap = Events.listen(ColonySpawnEvent.class, swap);
        List<EntityGlyphid> swapped = Colonies.spawn(level, colony, colony.pos().above(4), List.of(id("grunt")), true);
        stopSwap.run();
        int garrison = colony.garrison;
        Map<ResourceLocation, Integer> castes = colony.garrisonCastes;
        raze(level, colony);
        helper.assertTrue(none.isEmpty() && placed == 0 && dropped, "cancel ignored: " + none.size() + " / " + placed);
        helper.assertTrue(swapped.size() == 1 && swapped.get(0).caste().id().equals(id("behemoth")), "caste not replaced");
        helper.assertTrue(garrison == 1 && castes.equals(Map.of(id("behemoth"), 1)), "garrison " + garrison + " " + castes);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aGrowingNestKeepsItsRooms(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<ColonyNestEvent> offered = new ArrayList<>();
        BlockPos ground = helper.absolutePos(HEIGHT);
        Runnable stopWatch = Events.listen(ColonyNestEvent.class, event -> {
            if (event.colony().x == ground.getX() && event.colony().z == ground.getZ()) {
                offered.add(event);
                event.place(event.sites(ColonyNestEvent.Kind.QUEEN_FLOOR).get(0), Blocks.GLOWSTONE);
            }
        });
        Colony colony = found(helper, "acid", 2);
        while (colony.canBud()) {
            colony.buds++;
            GlyphidNest.build(level, colony);
        }
        stopWatch.run();
        int chambers = 0;
        boolean spawners = true, eggs = true, clear = true;
        for (ColonyNestEvent event : offered) {
            for (BlockPos pos : event.sites(ColonyNestEvent.Kind.SPAWNER)) {
                chambers++;
                spawners &= level.getBlockEntity(pos) instanceof GlyphidSpawnerBlockEntity;
            }
            List<BlockPos> floor = event.sites(ColonyNestEvent.Kind.QUEEN_FLOOR);
            eggs &= level.getBlockState(floor.get(0)).is(Blocks.GLOWSTONE);
            clear &= floor.stream().skip(1).allMatch(pos -> level.getBlockState(pos).isAir() && !level.getBlockState(pos.below()).isAir());
        }
        Colony loaded = ColonyData.load(ColonyData.get(level).save(new CompoundTag(), level.registryAccess())).byId(colony.id);
        boolean same = GlyphidNest.standing(loaded).equals(GlyphidNest.standing(colony));
        int counted = colony.spawners;
        raze(level, colony);
        helper.assertTrue(offered.size() == 4 && chambers == 5 && counted == 5, offered.size() + " parts, " + chambers + " / " + counted);
        helper.assertTrue(spawners, "a chamber was dug away");
        helper.assertTrue(eggs, "an egg was dug away");
        helper.assertTrue(clear, "floor spot blocked");
        helper.assertTrue(same, "reloaded nest differs");
        helper.succeed();
    }

    private static BlockPos clutch(GameTestHelper helper, Colony colony, boolean royal) {
        for (BlockPos pos : BlockPos.betweenClosed(colony.pos().offset(-REACH, -60, -REACH), colony.pos().offset(REACH, 20, REACH))) {
            BlockState state = helper.getLevel().getBlockState(pos);
            if (state.is(ColonyContent.GLYPHID_CLUTCH.get()) && state.getValue(GlyphidClutchBlock.ROYAL) == royal) {
                return pos.immutable();
            }
        }
        helper.assertTrue(false, "no clutch, royal " + royal);
        return colony.pos();
    }

    private static int count(ServerPlayer player, boolean royal) {
        return player.getInventory().items.stream().filter(s -> GlyphidEggs.is(s) && GlyphidEggs.royal(s) == royal).mapToInt(ItemStack::getCount).sum();
    }

    private static void use(ServerLevel level, BlockPos pos, ServerPlayer player) {
        level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(pos.getCenter(), Direction.UP, pos, false));
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void robbingANestAngersIt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        Colony colony = found(helper, "swarm", 0);
        ServerPlayer thief = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "thief"));
        BlockPos plain = clutch(helper, colony, false), royal = clutch(helper, colony, true);
        EntityGlyphid guard = Colonies.spawn(level, colony, plain, List.of(id("grunt")), true).get(0);
        int eggs = level.getBlockState(plain).getValue(GlyphidClutchBlock.EGGS);
        for (int i = 0; i < 5; i++) {
            use(level, plain, thief);
        }
        int taken = count(thief, false);
        double grudge = colony.aggression;
        boolean hunted = guard.getTarget() == thief;
        use(level, royal, thief);
        boolean relays = level.getBlockState(plain).isRandomlyTicking(), queenGone = !level.getBlockState(royal).isRandomlyTicking();
        int queens = count(thief, true);
        double after = colony.aggression;
        RandomSource random = RandomSource.create(1);
        for (int i = 0; i < 200 && level.getBlockState(plain).isRandomlyTicking(); i++) {
            level.getBlockState(plain).randomTick(level, plain, random);
        }
        int laid = level.getBlockState(plain).getValue(GlyphidClutchBlock.EGGS);
        raze(level, colony);
        helper.assertTrue(taken == eggs && queens == 1, "took " + taken + " of " + eggs + ", royal " + queens);
        helper.assertTrue(grudge > 0 && after >= ColonyConfig.strikeThreshold() && hunted, "grudge " + grudge + " / " + after + ", hunted " + hunted);
        helper.assertTrue(relays && queenGone && laid == GlyphidClutchBlock.FULL, "laid again: " + laid);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aWarmEggHatchesOnItsCarrier(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ServerPlayer player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "carrier"));
        BlockPos at = helper.absolutePos(new BlockPos(1, 2, 1));
        player.setPos(at.getCenter());
        long now = Levels.time(level);
        ItemStack cold = GlyphidEggs.cold(id("scout"), false);
        helper.assertTrue(GlyphidEggs.left(cold, now + 1_000_000) == GlyphidEggs.lifeTicks(), "a cold egg aged");
        ItemStack due = GlyphidEggs.warm(id("scout"), false, now - 2L * GlyphidEggs.lifeTicks());
        due.setCount(2);
        ItemStack fresh = GlyphidEggs.warm(id("grunt"), false, now);
        ItemStack saved = fresh.copy();
        GlyphidEggs.chill(saved, now);
        GlyphidEggs.warm(saved, now);
        player.getInventory().setItem(0, due);
        player.getInventory().setItem(1, fresh);
        player.getInventory().setItem(2, cold);
        SimpleContainer chest = new SimpleContainer(27);
        chest.setItem(0, GlyphidEggs.warm(id("brawler"), false, now - 2L * GlyphidEggs.lifeTicks()));
        chest.setItem(1, GlyphidEggs.cold(id("brawler"), false));
        player.containerMenu = ChestMenu.threeRows(1, player.getInventory(), chest);
        EggWatch.check(level, player);
        player.containerMenu = player.inventoryMenu;
        List<EntityGlyphid> hatched = level.getEntitiesOfClass(EntityGlyphid.class, new AABB(at).inflate(8), bug -> !bug.hasHome);
        List<String> castes = hatched.stream().map(bug -> bug.caste().id().getPath()).sorted().toList();
        hatched.forEach(EntityGlyphid::discard);
        boolean left = player.getInventory().getItem(0).isEmpty() && GlyphidEggs.is(player.getInventory().getItem(1));
        boolean warmed = !GlyphidEggs.isCold(player.getInventory().getItem(2));
        helper.assertTrue(castes.equals(List.of("brawler", "scout", "scout")), "hatched " + castes);
        helper.assertTrue(left && warmed, "inventory: hatched eggs gone " + left + ", cold egg warmed " + warmed);
        helper.assertTrue(chest.getItem(0).isEmpty() && GlyphidEggs.isCold(chest.getItem(1)), "chest");
        helper.assertTrue(Math.abs(GlyphidEggs.left(saved, now) - GlyphidEggs.left(fresh, now)) <= 1200, "chilling changed the clock");
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = "nest_spiral", timeoutTicks = WALK_TICKS)
    public static void bugsWalkASpiralNest(GameTestHelper helper) {
        walk(helper, "swarm");
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = "nest_bulbs", timeoutTicks = WALK_TICKS)
    public static void bugsWalkABulbNest(GameTestHelper helper) {
        walk(helper, "acid");
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = "nest_tower", timeoutTicks = WALK_TICKS)
    public static void bugsWalkATowerNest(GameTestHelper helper) {
        walk(helper, "brawlers");
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = "nest_crystal", timeoutTicks = WALK_TICKS)
    public static void bugsWalkACrystalNest(GameTestHelper helper) {
        walk(helper, "siege");
    }

    /** From every room out, and from the surface to prey in the queen's room. */
    private static void walk(GameTestHelper helper, String profile) {
        ServerLevel level = helper.getLevel();
        BlockPos ground = helper.absolutePos(HEIGHT);
        load(level, ground, true);
        for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-REACH, -1, -REACH), ground.offset(REACH, -1, REACH))) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        }
        ColonyData.get(level).setEvolution(0.0F);
        Colony colony = Colonies.found(level, ground, id(profile), 2);
        while (colony.canBud()) {
            colony.buds++;
        }
        GlyphidNest.build(level, colony);
        colony.population = 0;
        NestPlan plan = GlyphidNest.standing(colony);
        List<EntityGlyphid> leaving = new ArrayList<>();
        EntityGlyphid[] hunter = new EntityGlyphid[1];
        Mob[] prey = new Mob[1];
        helper.runAfterDelay(20, () -> {
            String[] castes = {"grunt", "behemoth", "nuclear", "brawler", "scout"};
            for (int i = 0; i < plan.sites().size(); i++) {
                EntityGlyphid bug = bug(level, colony, castes[i], hatch(colony, plan.sites().get(i)));
                bug.taskX = colony.x + 25;
                bug.taskY = colony.y;
                bug.taskZ = colony.z + 25;
                bug.setCurrentTask(GlyphidTasks.TASK_FOLLOW, null);
                leaving.add(bug);
            }
        });
        Set<EntityGlyphid> out = new HashSet<>();
        long start = Levels.time(level);
        long[] took = {0, 0};
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (leaving.isEmpty() || done[0]) {
                return;
            }
            long now = Levels.time(level) - start;
            if (hunter[0] == null && (out.size() == leaving.size() || now == WALK_TICKS / 2)) {
                leaving.forEach(EntityGlyphid::discard);
                // Solitary: no squad orders.
                hunter[0] = bug(level, colony, "scout", ground.offset(23, 0, -23));
                prey[0] = Actors.create(EntityType.COW, level);
                prey[0].setNoAi(true);
                place(prey[0], hatch(colony, queen(colony)).offset(1, 0, 1));
                level.addFreshEntity(prey[0]);
            }
            for (EntityGlyphid bug : hunter[0] == null ? leaving : List.<EntityGlyphid>of()) {
                BlockPos at = bug.blockPosition();
                bug.setTarget(null);
                if ((bug.getRemovalReason() == Entity.RemovalReason.DISCARDED || !plan.dug(at.getX() - colony.x, at.getY() - GlyphidNest.baseY(colony), at.getZ() - colony.z)
                        && at.getY() >= colony.y) && out.add(bug)) {
                    took[0] = Levels.time(level) - start;
                }
            }
            if (took[1] == 0 && hunter[0] != null) {
                hunter[0].setTarget(prey[0]);
                if (prey[0].getHealth() < prey[0].getMaxHealth()) {
                    took[1] = Levels.time(level) - start;
                }
            }
            if (Levels.time(level) - start == WALK_TICKS - 20 || out.size() == leaving.size() && took[1] != 0) {
                StringBuilder where = new StringBuilder(profile + ": out " + out.size() + "/" + leaving.size() + " in " + took[0] + ", prey bitten at " + took[1]);
                for (EntityGlyphid bug : leaving) {
                    where.append("; ").append(bug.caste().id().getPath()).append(' ').append(at(colony, bug))
                            .append(out.contains(bug) ? " out" : " IN").append(bug.isAlive() ? "" : " DEAD");
                }
                where.append("; hunter ").append(at(colony, hunter[0])).append(hunter[0].isAlive() ? "" : " DEAD");
                prey[0].discard();
                raze(level, colony);
                for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-REACH, -1, -REACH), ground.offset(REACH, -1, REACH))) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
                for (int x = ground.getX() - REACH >> 4; x <= ground.getX() + REACH >> 4; x++) {
                    for (int z = ground.getZ() - REACH >> 4; z <= ground.getZ() + REACH >> 4; z++) {
                        level.setChunkForced(x, z, false);
                    }
                }
                helper.assertTrue(out.size() == leaving.size() && took[1] != 0, where.toString());
                helper.succeed();
                done[0] = true;
            }
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, batch = "overhang", timeoutTicks = 700)
    public static void bugsWalkUnderAnOverhang(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos ground = helper.absolutePos(HEIGHT);
        load(level, ground, true);
        for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-14, -1, -14), ground.offset(14, 9, 14))) {
            int off = Math.max(Math.abs(pos.getX() - ground.getX()), Math.abs(pos.getZ() - ground.getZ()));
            int y = pos.getY() - ground.getY();
            if (y < 0 || off <= (y == 8 ? 5 : y < 8 ? 2 : -1)) {
                level.setBlock(pos, Blocks.BEDROCK.defaultBlockState(), 2);
            }
        }
        Mob prey = Actors.create(EntityType.COW, level);
        prey.setNoAi(true);
        prey.setInvulnerable(true);
        place(prey, ground.above(9));
        level.addFreshEntity(prey);
        List<EntityGlyphid> bugs = new ArrayList<>();
        for (String caste : List.of("scout", "behemoth")) {
            EntityGlyphid bug = ColonyContent.newGlyphid(level);
            bug.setCaste(GlyphidCastes.get(id(caste)));
            place(bug, ground.offset(bugs.isEmpty() ? 11 : -11, 0, 0));
            level.addFreshEntity(bug);
            bugs.add(bug);
        }
        double[] lowest = {1, 1};
        long[] up = new long[2];
        long start = Levels.time(level);
        helper.onEachTick(() -> {
            long now = Levels.time(level) - start;
            for (int i = 0; i < 2; i++) {
                EntityGlyphid bug = bugs.get(i);
                bug.setTarget(prey);
                double upright = bug.stance().rotation(new Quaterniond()).transform(new Vector3d(0, 1, 0)).y;
                lowest[i] = Math.min(lowest[i], upright);
                if (up[i] == 0 && bug.onGround() && bug.getY() >= ground.getY() + 9) {
                    up[i] = now;
                }
            }
            if (up[0] != 0 && up[1] != 0 || now == 680) {
                bugs.forEach(EntityGlyphid::discard);
                prey.discard();
                for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-14, -1, -14), ground.offset(14, 9, 14))) {
                    level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
                }
                helper.assertTrue(up[0] != 0 && up[1] != 0 && lowest[0] < -0.8 && lowest[1] < -0.8,
                        "up at " + up[0] + ", " + up[1] + "; lowest " + lowest[0] + ", " + lowest[1]);
                helper.succeed();
            }
        });
    }

    private static String at(Colony colony, EntityGlyphid bug) {
        return bug.getBlockX() - colony.x + " " + (bug.getBlockY() - GlyphidNest.baseY(colony)) + " " + (bug.getBlockZ() - colony.z);
    }

    private static void place(Entity entity, BlockPos pos) {
        Actors.place(entity, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F);
    }

    private static EntityGlyphid bug(ServerLevel level, Colony colony, String caste, BlockPos pos) {
        List<EntityGlyphid> bugs = Colonies.spawn(level, colony, pos, List.of(id(caste)), true);
        if (bugs.isEmpty()) {
            throw new IllegalStateException(caste + " does not fit at " + pos);
        }
        return bugs.get(0);
    }
}
