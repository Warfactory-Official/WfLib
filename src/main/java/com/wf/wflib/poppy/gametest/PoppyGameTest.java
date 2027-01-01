package com.wf.wflib.poppy.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public class PoppyGameTest {

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void ripePoppyDropsPodsAndSeeds(GameTestHelper helper) {
        BlockPos soil = new BlockPos(1, 1, 1);
        BlockPos pos = soil.above();
        CropBlock crop = (CropBlock) BuiltInRegistries.BLOCK.get(Ids.of(WFLib.MODID, "opium_poppy"));
        helper.setBlock(soil, Blocks.FARMLAND);
        helper.setBlock(pos, crop.getStateForAge(crop.getMaxAge()));
        helper.getLevel().destroyBlock(helper.absolutePos(pos), true);
        helper.assertItemEntityPresent(item("poppy_pod"), pos, 2.0);
        helper.assertItemEntityPresent(item("opium_poppy_seeds"), pos, 2.0);
        helper.succeed();
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.get(Ids.of(WFLib.MODID, path));
    }
}
