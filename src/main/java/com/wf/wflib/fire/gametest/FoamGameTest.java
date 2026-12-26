package com.wf.wflib.fire.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fire.FireSystem;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.mist.api.WFFluids;
import com.wf.wflib.mist.api.spray.SprayStream;
import com.wf.wflib.mist.api.spray.Sprays;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public class FoamGameTest {

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "foam", timeoutTicks = 200)
    public static void foamPutsOutThermiteAndFlamesAndSettles(GameTestHelper helper) {
        BlockPos ground = new BlockPos(1, 1, 1);
        for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-2, 0, -2), ground.offset(2, 0, 2))) {
            helper.setBlock(pos, Blocks.NETHERRACK);
        }
        helper.setBlock(ground.above(), Blocks.FIRE);
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(ground.above()));
        FireLingeringEntity fire = FireLingeringEntity.spawn(helper.getLevel(), at.x, at.y, at.z, 1, 1, 4000, FireType.THERMITE);
        Mob pig = helper.spawnWithNoFreeWill(EntityType.PIG, ground.offset(-2, 1, 0));
        helper.onEachTick(() -> {
            if (helper.getTick() > 10 && helper.getTick() < 50) {
                Sprays.jet(helper.getLevel(), new SprayStream(pig, 0, null, false, null), WFFluids.FOAM.get(), at.add(0, 2, 0),
                        new Vec3(0, -1, 0), 24, 9);
            }
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(fire.isRemoved(), "thermite still burns");
            int layers = 0;
            for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-3, 0, -3), ground.offset(3, 2, 3))) {
                helper.assertTrue(!helper.getBlockState(pos).is(Blocks.FIRE), "flames left at " + pos);
                layers += helper.getBlockState(pos).is(FireSystem.FOAM.get()) ? 1 : 0;
            }
            for (BlockPos pos : BlockPos.betweenClosed(ground.offset(-5, 0, -5), ground.offset(5, 3, 5))) {
                if (helper.getBlockState(pos).is(FireSystem.FOAM.get()) || helper.getBlockState(pos).is(Blocks.NETHERRACK)) {
                    helper.setBlock(pos, Blocks.AIR);
                }
            }
            pig.discard();
            helper.assertTrue(layers >= 3, "foam on " + layers + " blocks");
            helper.succeed();
        });
    }
}
