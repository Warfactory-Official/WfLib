package com.wf.wflib.tree.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.tree.TreeBlocks;
import com.wf.wflib.tree.api.WFWood;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public class TreeGameTest {

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void logsBurnByDensity(GameTestHelper helper) {
        expect(helper, TreeBlocks.of(WFWood.PINE).log().get(), 225);
        expect(helper, TreeBlocks.of(WFWood.MAPLE).log().get(), 300);
        expect(helper, TreeBlocks.of(WFWood.BEECH).log().get(), 375);
        expect(helper, Blocks.SPRUCE_LOG, 225);
        expect(helper, Blocks.OAK_LOG, 375);
        helper.succeed();
    }

    private static void expect(GameTestHelper helper, ItemLike item, int ticks) {
        int burn = new ItemStack(item).getBurnTime(RecipeType.SMELTING);
        helper.assertTrue(burn == ticks, item.asItem() + " burns " + burn + ", expected " + ticks);
    }
}
