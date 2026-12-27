package com.wf.wflib.build.gametest;

import com.mojang.serialization.JsonOps;
import com.wf.wflib.build.api.BlueprintLibrary;
import com.wf.wflib.build.BuildSystem;
import com.wf.wflib.build.api.ConstructionPlan;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;
import com.wf.wflib.build.api.WorkPlan;
import com.wf.wflib.build.plan.BlueprintActionPacket;
import com.wf.wflib.build.plan.BlueprintActionPacket.Op;
import com.wf.wflib.build.api.BlueprintArea;
import com.wf.wflib.build.plan.BlueprintCode;
import com.wf.wflib.build.plan.BlueprintConfig;
import com.wf.wflib.build.plan.BlueprintDesk;
import com.wf.wflib.build.api.BlueprintRef;
import com.wf.wflib.build.api.BlueprintSpot;
import com.wf.wflib.build.api.PlayerBlueprints;
import com.wf.wflib.build.api.PlayerBlueprints.Packed;
import com.wf.wflib.core.api.WFLib;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@GameTestHolder(WFLib.MODID)
@PrefixGameTestTemplate(false)
public class BlueprintGameTest {

    private static FakePlayer player(GameTestHelper helper, BlockPos at) {
        FakePlayer player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "Draughtsman"));
        player.setPos(at.getCenter());
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BuildSystem.BLUEPRINT_ITEM.get()));
        return player;
    }

    private static void act(FakePlayer player, Op op, int arg, String text, byte[] code) {
        player.getCooldowns().removeCooldown(BuildSystem.BLUEPRINT_ITEM.get());
        BlueprintDesk.act(player, new BlueprintActionPacket(InteractionHand.MAIN_HAND, op, arg, text, code));
    }

    private static BlueprintRef written(FakePlayer player) {
        return player.getMainHandItem().get(BuildSystem.BLUEPRINT);
    }

    private static Blueprint row(String name, BlockState... states) {
        BlockState[] palette = new BlockState[states.length + 1];
        palette[0] = Blocks.AIR.defaultBlockState();
        System.arraycopy(states, 0, palette, 1, states.length);
        int[] cells = new int[states.length];
        Arrays.setAll(cells, i -> i + 1);
        return new Blueprint(name, new Vec3i(states.length, 1, 1), List.of(palette), cells, 0, 0);
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void anAreaBecomesACodeAndBack(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        BlockPos from = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true);
        helper.getLevel().setBlock(from, stairs, Block.UPDATE_ALL);
        helper.getLevel().setBlock(from.offset(1, 0, 0), Blocks.GRANITE.defaultBlockState(), Block.UPDATE_ALL);
        helper.getLevel().setBlock(from.offset(2, 0, 0), Blocks.DIAMOND_ORE.defaultBlockState(), Block.UPDATE_ALL);
        helper.getLevel().setBlock(from.offset(2, 2, 1), Blocks.CHEST.defaultBlockState(), Block.UPDATE_ALL);

        FakePlayer author = player(helper, from);
        FakePlayer reader = player(helper, from);
        author.getMainHandItem().set(BuildSystem.AREA,
                new BlueprintArea(helper.getLevel().dimension(), from.offset(1, 2, 1), from, true));
        // East face out by one, taking in the ore and the chest.
        act(author, Op.RESIZE, 11, "", new byte[0]);
        act(author, Op.SCAN, 0, "\u00a7cShed", new byte[0]);
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(written(author) != null, "nothing saved"))
                .thenExecute(() -> {
                    BlueprintRef ref = written(author);
                    helper.assertTrue(ref.name().equals("cShed") && ref.size().equals(new Vec3i(3, 3, 2)), "scan gave " + ref);
                    Blueprint shed = loaded(server, ref);
                    helper.assertTrue(shed.at(0, 0, 0).equals(stairs.setValue(BlockStateProperties.WATERLOGGED, false)), "water came along: " + shed.at(0, 0, 0));
                    helper.assertTrue(shed.at(2, 0, 0).is(Blocks.GRANITE), "ore shows: " + shed.at(2, 0, 0));
                    helper.assertTrue(shed.at(2, 2, 1).is(Blocks.CHEST) && shed.blocks() == 4, shed.blocks() + " blocks");
                    act(reader, Op.PASTE, 0, "", code(server, ref));
                })
                .thenWaitUntil(() -> helper.assertTrue(written(reader) != null, "nothing pasted"))
                .thenExecute(() -> {
                    helper.assertTrue(written(author).equals(written(reader)), "pasted " + written(reader) + " not " + written(author));
                    act(reader, Op.ERASE, 0, "", new byte[0]);
                    helper.assertTrue(written(reader) == null, "not erased");
                    act(reader, Op.PASTE, 0, "", new byte[]{1, 2, 3});
                })
                .thenExecuteAfter(20, () -> helper.assertTrue(written(reader) == null, "took a broken code"))
                .thenSucceed();
    }

    private static Blueprint loaded(MinecraftServer server, BlueprintRef ref) {
        try {
            return BlueprintLibrary.load(server, ref.key());
        } catch (BlueprintException e) {
            throw new GameTestAssertException(e.getMessage());
        }
    }

    private static byte[] code(MinecraftServer server, BlueprintRef ref) {
        try {
            return BlueprintCode.fromText(BlueprintCode.toText(PlayerBlueprints.get(server).code(server, ref.hash())), BlueprintConfig.limits());
        } catch (BlueprintException e) {
            throw new GameTestAssertException(e.getMessage());
        }
    }

    /** Far past the old 64: packed, sent, stored, and its bill read back. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", timeoutTicks = 400)
    public static void aCityFitsInABlueprint(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        int[] cells = new int[256 * 200 * 256];
        java.util.Random random = new java.util.Random(helper.getLevel().getGameTime());
        for (int at = 0; at < cells.length; ) {
            int end = Math.min(cells.length, at + 1 + random.nextInt(200));
            Arrays.fill(cells, at, end, random.nextInt(3));
            at = end;
        }
        Blueprint city = new Blueprint("City", new Vec3i(256, 200, 256), List.of(Blocks.AIR.defaultBlockState(),
                Blocks.STONE.defaultBlockState(), Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE)), cells, 0, 0);
        FakePlayer reader = player(helper, helper.absolutePos(new BlockPos(1, 2, 1)));
        try {
            act(reader, Op.PASTE, 0, "", PlayerBlueprints.encode(city));
        } catch (BlueprintException e) {
            helper.fail(e.getMessage());
        }
        helper.succeedWhen(() -> {
            helper.assertTrue(written(reader) != null, "not stored");
            helper.assertTrue(written(reader).blocks() == city.blocks(), "lost blocks");
            Map<Item, Integer> bill = ConstructionPlan.bill(loaded(server, written(reader)));
            helper.assertTrue(bill.equals(ConstructionPlan.bill(city)) && bill.get(Items.STONE) + bill.get(Items.STONE_SLAB) / 2 == city.blocks(), "bill " + bill);
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void areasOutOfReachAreNotRead(GameTestHelper helper) {
        BlockPos here = helper.absolutePos(new BlockPos(1, 2, 1));
        helper.getLevel().setBlock(here, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        FakePlayer player = player(helper, here);
        int far = 29_000_000;
        for (BlueprintArea area : List.of(
                new BlueprintArea(helper.getLevel().dimension(), here, here, false),
                new BlueprintArea(helper.getLevel().dimension(), here, here.offset(BlueprintConfig.limits().side(), 0, 0), true),
                new BlueprintArea(helper.getLevel().dimension(), new BlockPos(-far, 0, -far), new BlockPos(far, 0, far), true),
                new BlueprintArea(helper.getLevel().dimension(), here.offset(400, 0, 0), here.offset(400, 0, 0), true),
                new BlueprintArea(net.minecraft.world.level.Level.END, here, here, true))) {
            player.getMainHandItem().set(BuildSystem.AREA, area);
            act(player, Op.SCAN, 0, "", new byte[0]);
            helper.assertTrue(written(player) == null && !BlueprintDesk.waiting(player), "read " + area);
        }
        for (int arg : new int[]{-1, 24, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            act(player, Op.RESIZE, arg, "", new byte[0]);
        }
        helper.succeed();
    }

    /** One item, one item's worth: a code or a scan must not turn a slab into two or a bucket's fill into nothing. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void nothingIsBuiltForLessThanItIsWorth(GameTestHelper helper) {
        Blueprint blueprint = row("t",
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 8),
                Blocks.CANDLE.defaultBlockState().setValue(BlockStateProperties.CANDLES, 4),
                Blocks.LAVA_CAULDRON.defaultBlockState(),
                Blocks.RESPAWN_ANCHOR.defaultBlockState().setValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES, 4),
                Blocks.BEEHIVE.defaultBlockState().setValue(BlockStateProperties.LEVEL_HONEY, 5),
                Blocks.COMPOSTER.defaultBlockState().setValue(BlockStateProperties.LEVEL_COMPOSTER, 8),
                Blocks.WHEAT.defaultBlockState().setValue(BlockStateProperties.AGE_7, 7),
                Blocks.OAK_LEAVES.defaultBlockState(),
                Blocks.GLOW_LICHEN.defaultBlockState().setValue(BlockStateProperties.UP, true).setValue(BlockStateProperties.NORTH, true));
        List<BlockState> palette = blueprint.palette();
        helper.assertTrue(palette.get(4).is(Blocks.CAULDRON), "lava for a cauldron");
        helper.assertTrue(palette.get(5).getValue(BlockStateProperties.RESPAWN_ANCHOR_CHARGES) == 0, "charged anchor");
        helper.assertTrue(palette.get(6).getValue(BlockStateProperties.LEVEL_HONEY) == 0, "honey");
        helper.assertTrue(palette.get(7).getValue(BlockStateProperties.LEVEL_COMPOSTER) == 0, "bone meal");
        helper.assertTrue(palette.get(8).getValue(BlockStateProperties.AGE_7) == 0, "grown wheat");
        helper.assertTrue(palette.get(9).getValue(LeavesBlock.PERSISTENT), "leaves that rot");
        WorkPlan plan = ConstructionPlan.of(blueprint, BlockPos.ZERO);
        helper.assertTrue(plan.bill().equals(ConstructionPlan.bill(blueprint)), "two bills");
        Map.of(Items.STONE_SLAB, 2, Items.SNOW, 8, Items.CANDLE, 4, Items.CAULDRON, 1, Items.GLOW_LICHEN, 2).forEach((item, count) ->
                helper.assertTrue(count.equals(plan.bill().get(item)), item + " x " + plan.bill().get(item) + " not " + count));
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void itemsCannotNameOtherFiles(GameTestHelper helper) {
        for (String hash : List.of("", "../../../level.dat", "a".repeat(63), "A".repeat(64), "a".repeat(63) + "/", "a".repeat(64) + "\n")) {
            helper.assertTrue(BlueprintRef.CODEC.parse(JsonOps.INSTANCE, com.google.gson.JsonParser.parseString(
                    "{\"name\":\"\",\"size\":[1,1,1],\"blocks\":1,\"hash\":" + new com.google.gson.JsonPrimitive(hash) + "}")).isError(), "read " + hash);
            try {
                new BlueprintRef(hash, "", new Vec3i(1, 1, 1), 1);
                helper.fail("took " + hash);
            } catch (IllegalArgumentException expected) {
                // refused
            }
            try {
                BlueprintLibrary.load(helper.getLevel().getServer(), PlayerBlueprints.MARK + hash);
                helper.fail("loaded " + hash);
            } catch (BlueprintException expected) {
                // refused
            }
        }
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void aPlayersOldestBlueprintsMakeRoom(GameTestHelper helper) throws BlueprintException {
        MinecraftServer server = helper.getLevel().getServer();
        PlayerBlueprints store = PlayerBlueprints.get(server);
        UUID owner = UUID.randomUUID();
        BlueprintRef shared = store.add(server, owner, Packed.of(row(owner + "s", Blocks.STONE.defaultBlockState())));
        store.add(server, UUID.randomUUID(), Packed.of(BlueprintLibrary.load(server, shared.key())));
        BlueprintRef second = store.add(server, owner, Packed.of(row("2" + owner, Blocks.STONE.defaultBlockState())));
        for (int i = 0; i < BlueprintConfig.perPlayer(); i++) {
            store.add(server, owner, Packed.of(row(i + "-" + owner, Blocks.STONE.defaultBlockState())));
        }
        java.nio.file.Path folder = BlueprintLibrary.directory(server).resolve("players");
        helper.assertTrue(Files.exists(folder.resolve(shared.hash())), "someone else's copy went");
        helper.assertTrue(!Files.exists(folder.resolve(second.hash())), "the oldest stayed");
        BlueprintLibrary.load(server, shared.key());
        helper.succeed();
    }

    /** Against vanilla's own structure placement. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void aTurnedBuildingMatchesVanilla(GameTestHelper helper) {
        Vec3i size = new Vec3i(5, 3, 2);
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        List<BlockState> palette = List.of(Blocks.AIR.defaultBlockState(), stairs, Blocks.STONE.defaultBlockState(),
                Blocks.OAK_LOG.defaultBlockState().setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        int[] cells = new int[30];
        Arrays.setAll(cells, i -> i * 7 % 4);
        Blueprint plain = new Blueprint("t", size, palette, cells, 0, 0);
        for (Rotation turn : Rotation.values()) {
            Blueprint turned = plain.turned(turn);
            BlockPos far = StructureTemplate.transform(new BlockPos(4, 0, 1), Mirror.NONE, turn, BlockPos.ZERO);
            BlockPos corner = new BlockPos(Math.min(0, far.getX()), 0, Math.min(0, far.getZ()));
            helper.assertTrue(turned.size().equals(Blueprint.turned(size, turn)), turn + " size " + turned.size());
            for (BlockPos at : BlockPos.betweenClosed(0, 0, 0, 4, 2, 1)) {
                BlockPos to = StructureTemplate.transform(at, Mirror.NONE, turn, BlockPos.ZERO).subtract(corner);
                BlockState want = plain.at(at.getX(), at.getY(), at.getZ()).rotate(turn);
                helper.assertTrue(turned.at(to.getX(), to.getY(), to.getZ()).equals(want), turn + " " + at + ": " + turned.at(to.getX(), to.getY(), to.getZ()));
            }
        }
        BlueprintSpot start = BlueprintSpot.before(helper.getLevel().dimension(), new BlockPos(-3, 5, 9), Direction.NORTH, size, Rotation.NONE);
        helper.assertTrue(start.corner().equals(new BlockPos(-5, 5, 8)), "stands at " + start.corner());
        BlueprintSpot spot = start;
        for (int i = 0; i < 4; i++) {
            spot = spot.turned(size);
        }
        helper.assertTrue(spot.equals(start), "four turns end at " + spot);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void aWrittenBlueprintIsPlacedTurnedAndMoved(GameTestHelper helper) throws BlueprintException {
        BlockPos here = helper.absolutePos(new BlockPos(1, 2, 1));
        MinecraftServer server = helper.getLevel().getServer();
        FakePlayer player = player(helper, here);
        act(player, Op.TURN, 0, "", new byte[0]);
        act(player, Op.FETCH, 0, "", new byte[0]);
        player.getMainHandItem().set(BuildSystem.BLUEPRINT, PlayerBlueprints.get(server).add(server, player.getUUID(),
                Packed.of(row("r", Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState(), Blocks.STONE.defaultBlockState()))));
        act(player, Op.MOVE, 1, "", new byte[0]);
        helper.assertTrue(player.getMainHandItem().get(BuildSystem.SPOT) == null, "moved a building that stands nowhere");
        BlueprintSpot spot = new BlueprintSpot(helper.getLevel().dimension(), here, Rotation.NONE);
        player.getMainHandItem().set(BuildSystem.SPOT, spot);
        act(player, Op.TURN, 0, "", new byte[0]);
        act(player, Op.MOVE, Direction.UP.ordinal() * 2 + 1 + BlueprintActionPacket.BIG, "", new byte[0]);
        for (int arg : new int[]{-1, 24, Integer.MAX_VALUE, Integer.MIN_VALUE}) {
            act(player, Op.MOVE, arg, "", new byte[0]);
        }
        BlueprintSpot now = player.getMainHandItem().get(BuildSystem.SPOT);
        helper.assertTrue(now.equals(new BlueprintSpot(spot.level(), here.offset(1, 10, -1), Rotation.CLOCKWISE_90)), "stands at " + now);
        player.getMainHandItem().set(BuildSystem.SPOT, new BlueprintSpot(spot.level(), new BlockPos(29_999_995, 0, 0), Rotation.NONE));
        act(player, Op.MOVE, Direction.EAST.ordinal() * 2 + 1 + BlueprintActionPacket.BIG, "", new byte[0]);
        helper.assertTrue(player.getMainHandItem().get(BuildSystem.SPOT).corner().getX() == 29_999_995, "left the world");
        act(player, Op.ERASE, 0, "", new byte[0]);
        helper.assertTrue(player.getMainHandItem().get(BuildSystem.SPOT) == null, "erased but still placed");
        helper.succeed();
    }
}
