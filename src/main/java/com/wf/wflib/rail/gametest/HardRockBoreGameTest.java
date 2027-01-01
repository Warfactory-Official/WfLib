package com.wf.wflib.rail.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.rail.align.AlignmentData;
import com.wf.wflib.rail.api.AlignPoint;
import com.wf.wflib.rail.api.Alignment;
import com.wf.wflib.rail.api.DesignClass;
import com.wf.wflib.rail.build.BoreTrain;
import com.wf.wflib.rail.excavate.CarvePlan;
import com.wf.wflib.rail.excavate.CarveVolume;
import com.wf.wflib.rail.excavate.LightingPolicy;
import com.wf.wflib.rail.excavate.LoadedChunkCarver;
import com.wf.wflib.rail.excavate.TunnelProfile;
import com.wf.wflib.world.api.Deeprock;

import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.UUID;

/** Deeprock where the {@code world} system registers it, else obsidian. */
@PrefixGameTestTemplate(false)
public class HardRockBoreGameTest {

    private static final int LENGTH = 24;
    private static final int UP = 40;

    private static Block rock() {
        return Deeprock.BLOCK.isBound() ? Deeprock.BLOCK.get() : Blocks.OBSIDIAN;
    }

    private static void fill(ServerLevel level, BoundingBox box, Block block) {
        BlockPos.betweenClosedStream(box).forEach(p -> level.setBlock(p, block.defaultBlockState(), Block.UPDATE_CLIENTS));
    }

    private static long count(ServerLevel level, BoundingBox box, Block block) {
        return BlockPos.betweenClosedStream(box).filter(p -> level.getBlockState(p).is(block)).count();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "rail_hard_rock", timeoutTicks = 600)
    public static void boreTrainCutsHardRock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = helper.absolutePos(BlockPos.ZERO).above(UP);
        BoundingBox solid = new BoundingBox(at.getX() - 4, at.getY() - 3, at.getZ() - 5,
                at.getX() + LENGTH + 4, at.getY() + 7, at.getZ() + 5);
        fill(level, solid, rock());
        Alignment route = new Alignment(UUID.randomUUID(), "hard rock", UUID.randomUUID(), null, DesignClass.MAIN, 0,
                List.of(new AlignPoint(at.getX(), at.getZ() + 0.5, 200.0),
                        new AlignPoint(at.getX() + LENGTH, at.getZ() + 0.5, 200.0)));
        AlignmentData.of(level).put(route);
        BoreTrain.Launch launch = BoreTrain.launch(level, route, TunnelProfile.box(3, 4, CarvePlan.DEFAULT_LINING, 0),
                CarvePlan.DEFAULT_LINING, at.getY(), false, 10.0, 0, null);
        helper.assertTrue(launch.train() != null, "bore train refused: " + launch.problem());
        BoreTrain train = launch.train();
        BoundingBox heading = new BoundingBox(at.getX() + 4, at.getY() + 1, at.getZ(),
                at.getX() + LENGTH - 4, at.getY() + 2, at.getZ());
        helper.succeedWhen(() -> {
            boolean working = train.tick(level);
            helper.assertTrue(train.halted() == null, "bore train stopped: " + train.halted());
            helper.assertTrue(!working, "still boring at " + train.face());
            long left = count(level, heading, rock());
            AlignmentData.of(level).remove(route.id());
            level.getEntitiesOfClass(AbstractMinecart.class, AABB.of(solid)).forEach(AbstractMinecart::discard);
            fill(level, solid, Blocks.AIR);
            helper.assertTrue(left == 0, left + " blocks of " + rock() + " left in the heading");
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "rail_hard_rock_carve")
    public static void excavationCarvesHardRock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = new ChunkPos(helper.absolutePos(BlockPos.ZERO));
        int y = helper.absolutePos(BlockPos.ZERO).getY() + UP;
        BoundingBox box = new BoundingBox(chunk.getMinBlockX() + 4, y, chunk.getMinBlockZ() + 4,
                chunk.getMinBlockX() + 8, y + 4, chunk.getMinBlockZ() + 8);
        fill(level, box, rock());
        LoadedChunkCarver carver = new LoadedChunkCarver(
                CarvePlan.open(CarveVolume.box(box), LightingPolicy.values()[0]), chunk, level);
        boolean done = carver.advance(level, 1000, false);
        long left = count(level, box, rock());
        fill(level, box, Blocks.AIR);
        helper.assertTrue(done && left == 0 && carver.broken() == 125,
                "done " + done + ", left " + left + ", broken " + carver.broken());
        helper.succeed();
    }
}
