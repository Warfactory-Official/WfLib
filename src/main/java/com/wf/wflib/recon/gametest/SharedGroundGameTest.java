package com.wf.wflib.recon.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.ReconGrid;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconTerrain;
import com.wf.wflib.recon.api.SensorSpec;
import com.wf.wflib.recon.snapshot.GroundMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

@PrefixGameTestTemplate(false)
public class SharedGroundGameTest {
    private static final String TEMPLATE = "empty";
    private static final int UP = 330;

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 1500)
    public static void aViewTakenEarlierShowsAWallBuiltLater(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos foot = helper.absolutePos(new BlockPos(1, 1, 1));
        int x = foot.getX();
        int z = foot.getZ();
        ReconTerrain view = GroundMap.view(level, x - 900, z);
        int top = level.getMaxBuildHeight() - 1;
        BlockPos wall = new BlockPos(x, top, z);
        helper.startSequence().thenWaitUntil(() -> helper.assertValueEqual(view.heightAt(x, z), ground(level, x, z), "ground"))
                .thenExecute(() -> {
                    helper.assertTrue(view.lineOfSight(x - 40, top - 4, z, x + 40, top - 4, z, 1), "blocked by nothing");
                    level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
                    level.setBlockAndUpdate(wall.below(), Blocks.STONE.defaultBlockState());
                })
                .thenWaitUntil(() -> helper.assertFalse(view.lineOfSight(x - 40, top - 4, z, x + 40, top - 4, z, 1),
                        "sees through the wall"))
                .thenExecute(() -> {
                    ReconTerrain other = GroundMap.view(level, x + 2500, z - 2500);
                    helper.assertValueEqual(other.heightAt(x, z), top, "height in another view");
                    helper.assertValueEqual(other.materialAt(x, z), ReconTerrain.MAT_ROCK, "material in another view");
                    level.removeBlock(wall, false);
                    level.removeBlock(wall.below(), false);
                })
                .thenSucceed();
    }

    /** Top block of the cell, as the map keeps it. */
    private static int ground(ServerLevel level, int x, int z) {
        int highest = Integer.MIN_VALUE;
        for (int i = 0; i < ReconTerrain.CELL * ReconTerrain.CELL; i++) {
            highest = Math.max(highest, level.getHeight(Heightmap.Types.WORLD_SURFACE,
                    (x & -ReconTerrain.CELL) + i % ReconTerrain.CELL, (z & -ReconTerrain.CELL) + i / ReconTerrain.CELL) - 1);
        }
        return highest;
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 200)
    public static void strongHeatShowsBeyondTheBaseRange(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long net = ReconNet.netId(new UUID(0x9DA3_0000L, 1));
        long far = ReconNet.netId(new UUID(0x9DA3_0000L, 2));
        BlockPos at = helper.absolutePos(new BlockPos(1, UP, 1));
        BlockPos away = at.offset(-60, 0, 0);
        Object heat = new Object();
        Interference.put(level, heat, new Interference.Area(Band.THERMAL, Interference.Scope.SENSOR,
                Vec3.atCenterOf(at).add(130, 2, 0), 0.0, 1.0f, level.getGameTime() + 200, 2.25f));
        helper.onEachTick(() -> {
            ReconNet.registerNode(level, at, net, 64, 0, true, "test");
            ReconNet.registerNode(level, away, far, 64, 0, true, "test");
            ReconNet.registerSensor(level, at, SensorSpec.thermalImager(net, 100));
            ReconNet.registerSensor(level, away, SensorSpec.thermalImager(far, 100));
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(ReconNet.picture(level, net).tracks().stream()
                        .anyMatch(t -> Math.abs(t.predictedX(level.getGameTime()) - at.getX() - 130) < 10), "not seen"))
                .thenExecute(() -> helper.assertFalse(ReconNet.picture(level, far).tracks().stream()
                        .anyMatch(t -> Math.abs(t.predictedX(level.getGameTime()) - at.getX() - 130) < 10), "seen from 190"))
                .thenSucceed();
    }

    /** A hill cuts a link with nobody near it; a forest and a lone tower do not. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 1500)
    public static void aHillCutsALinkOverUnloadedGround(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos first = chunk(Math.floorDiv(helper.absolutePos(BlockPos.ZERO).getX() + 4000, 16), Math.floorDiv(helper.absolutePos(BlockPos.ZERO).getZ(), 16));
        int y = helper.absolutePos(new BlockPos(0, UP, 0)).getY();
        ChunkPos[] lanes = {first, chunk(first.x, first.z + 4), chunk(first.x, first.z + 8)};
        for (int i = 0; i < 16 * 16; i++) {
            level.setBlock(lanes[0].getBlockAt(i % 16, y, i / 16), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.setBlock(lanes[1].getBlockAt(i % 16, y, i / 16), Blocks.OAK_LEAVES.defaultBlockState()
                    .setValue(LeavesBlock.PERSISTENT, true), Block.UPDATE_CLIENTS);
        }
        level.setBlock(lanes[2].getBlockAt(8, y, 8), Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        helper.onEachTick(() -> {
            for (int i = 0; i < 3; i++) {
                link(level, lanes[i].getBlockAt(8, y - 5, 8), 10 + i);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(lanes(level, lanes, y).equals("false true true unloaded"), lanes(level, lanes, y)))
                .thenIdle(ReconGrid.RELINK_INTERVAL + 20)
                .thenExecute(() -> helper.assertValueEqual(lanes(level, lanes, y), "false true true unloaded", "hill, forest, tower"))
                .thenSucceed();
    }

    private static String lanes(ServerLevel level, ChunkPos[] lanes, int y) {
        StringBuilder out = new StringBuilder();
        boolean loaded = false;
        for (int i = 0; i < 3; i++) {
            out.append(linked(level, lanes[i].getBlockAt(8, y - 5, 8), 10 + i)).append(' ');
            loaded |= level.getChunkSource().getChunkNow(lanes[i].x, lanes[i].z) != null;
        }
        return out.append(loaded ? "loaded" : "unloaded").toString();
    }

    /** Ground saved before any network stood in the dimension is read from disk. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 1500)
    public static void savedGroundNobodySampledCutsALink(GameTestHelper helper) {
        ServerLevel nether = helper.getLevel().getServer().getLevel(Level.NETHER);
        ChunkPos pos = chunk(190, 190);
        BlockPos middle = pos.getBlockAt(8, 60, 8);
        nether.getChunk(pos.x, pos.z);
        boolean[] seen = new boolean[2];
        helper.onEachTick(() -> {
            if (seen[0]) {
                link(nether, middle, 20);
                seen[1] |= linked(nether, middle, 20);
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(nether.getChunkSource().getChunkNow(pos.x, pos.z) == null, "still loaded"))
                .thenExecute(() -> seen[0] = true)
                .thenWaitUntil(() -> helper.assertTrue(seen[1] && !linked(nether, middle, 20), "linked before " + seen[1]))
                .thenExecute(() -> helper.assertTrue(nether.getChunkSource().getChunkNow(pos.x, pos.z) == null, "loaded again"))
                .thenSucceed();
    }

    private static ChunkPos chunk(int x, int z) {
        return Levels.chunk(Levels.chunkKey(x, z));
    }

    private static void link(ServerLevel level, BlockPos middle, int side) {
        long net = ReconNet.netId(new UUID(0x9DA3_0000L, side));
        ReconNet.registerNode(level, middle.west(40), net, 100, 0, true, "test");
        ReconNet.registerNode(level, middle.east(40), net, 100, 0, false, "test");
    }

    private static boolean linked(ServerLevel level, BlockPos middle, int side) {
        ReconGrid grid = ReconNet.grid(level, ReconNet.netId(new UUID(0x9DA3_0000L, side)));
        return grid != null && grid.hopsAt(middle.east(40)) == 1;
    }
}
