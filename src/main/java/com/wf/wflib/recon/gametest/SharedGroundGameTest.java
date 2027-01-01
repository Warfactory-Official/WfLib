package com.wf.wflib.recon.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconTerrain;
import com.wf.wflib.recon.api.SensorSpec;
import com.wf.wflib.recon.snapshot.GroundMap;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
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
}
