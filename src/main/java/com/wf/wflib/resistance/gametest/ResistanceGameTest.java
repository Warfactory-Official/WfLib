package com.wf.wflib.resistance.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.resistance.FixedResistance;
import com.wf.wflib.resistance.api.BlockResistances;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@PrefixGameTestTemplate(false)
public class ResistanceGameTest {

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void foreignBlocksAndFluidsAreFixedOwnedAndUnbreakableAreNot(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        for (Block b : new Block[] {Blocks.OBSIDIAN, Blocks.ANVIL, Blocks.DIRT, Blocks.WATER, Blocks.LAVA}) {
            helper.assertTrue(b.getExplosionResistance() == BlockResistances.GLOBAL, b + " " + b.getExplosionResistance());
            helper.assertTrue(b.defaultBlockState().getExplosionResistance(level, pos, null) == BlockResistances.GLOBAL,
                    b + " hook " + b.defaultBlockState().getExplosionResistance(level, pos, null));
        }
        for (Fluid f : new Fluid[] {Fluids.WATER, Fluids.FLOWING_LAVA}) {
            helper.assertTrue(f.defaultFluidState().getExplosionResistance() == BlockResistances.GLOBAL, f + " getter");
            helper.assertTrue(f.defaultFluidState().getExplosionResistance(level, pos, null) == BlockResistances.GLOBAL, f + " hook");
        }
        helper.assertTrue(Blocks.BEDROCK.getExplosionResistance() > 1.0E6F, "bedrock " + Blocks.BEDROCK.getExplosionResistance());
        helper.assertTrue(Blocks.AIR.getExplosionResistance() == 0.0F, "air");
        helper.assertTrue(Fluids.EMPTY.defaultFluidState().getExplosionResistance() == 0.0F, "empty fluid");
        for (Block b : BuiltInRegistries.BLOCK) {
            if (BuiltInRegistries.BLOCK.getKey(b).getNamespace().equals(WFLib.MODID)) {
                helper.assertFalse(((FixedResistance) b).wflib$fixed(), "owned " + b);
            }
        }
        helper.succeed();
    }

    /** Simulated vanilla TNT, 1-block pocket in r=15: mean 6.9, max 9 broken. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", timeoutTicks = 40)
    public static void tntInADirtPocketBreaksAtMostNine(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos c = helper.absolutePos(BlockPos.ZERO).above(80);
        int r = 4;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            level.setBlock(p, Blocks.DIRT.defaultBlockState(), 2);
        }
        level.setBlock(c, Blocks.AIR.defaultBlockState(), 2);
        level.explode(null, c.getX() + 0.5, c.getY() + 0.06125, c.getZ() + 0.5, 4.0F, Level.ExplosionInteraction.TNT);
        int broken = -1;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -r, -r), c.offset(r, r, r))) {
            if (level.getBlockState(p).isAir()) {
                broken++;
            }
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
        }
        helper.assertTrue(broken <= 9, "broken " + broken);
        helper.succeed();
    }
}
