package com.wf.wflib.fire.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fire.FireSystem;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.Melting;
import com.wf.wflib.fire.melt.MoltenMetalBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Metal under fire: only a flame hotter than its melting point melts it; layers conserved from melt to slag. */
@PrefixGameTestTemplate(false)
public class MeltingGameTest {
    private static final BlockPos AT = new BlockPos(1, 2, 1);

    private static void burn(GameTestHelper helper, FireType type) {
        Vec3 top = Vec3.atBottomCenterOf(helper.absolutePos(AT.above()));
        FireLingeringEntity.spawn(helper.getLevel(), top.x, top.y, top.z, 0.6f, 1, 280, type);
    }

    /** Layers of metal, molten or set, within 6 of the block. */
    private static int layers(GameTestHelper helper, boolean molten, boolean clear) {
        int sum = 0;
        for (BlockPos pos : BlockPos.betweenClosed(helper.absolutePos(AT.offset(-6, -4, -6)),
                helper.absolutePos(AT.offset(6, 2, 6)))) {
            BlockState state = helper.getLevel().getBlockState(pos);
            if (state.is(FireSystem.SLAG.get()) || molten && state.is(FireSystem.MOLTEN_METAL.get())) {
                sum += state.getValue(MoltenMetalBlock.LAYERS);
                if (clear) {
                    helper.getLevel().removeBlock(pos, false);
                }
            }
        }
        return sum;
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "melt_iron", timeoutTicks = 1600)
    public static void thermiteMeltsIronIntoSlag(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.IRON_BLOCK);
        burn(helper, FireType.THERMITE);
        helper.succeedWhen(() -> {
            helper.assertTrue(!helper.getBlockState(AT).is(Blocks.IRON_BLOCK), "iron still solid");
            int set = layers(helper, false, false);
            helper.assertTrue(set == MoltenMetalBlock.FULL, "slag layers " + set + ", with melt " + layers(helper, true, false));
            layers(helper, true, true);
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "melt_fuel", timeoutTicks = 400)
    public static void burningFuelLeavesIronStanding(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.IRON_BLOCK);
        burn(helper, FireType.NORMAL);
        helper.runAfterDelay(300, () -> {
            helper.assertBlockPresent(Blocks.IRON_BLOCK, AT);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "melt_fall", skyAccess = true)
    public static void aFlameFallsWhenItsGroundGoes(GameTestHelper helper) {
        BlockPos high = AT.above(4);
        helper.setBlock(AT, Blocks.STONE);
        helper.setBlock(high, Blocks.STONE);
        Vec3 top = Vec3.atBottomCenterOf(helper.absolutePos(high.above()));
        FireLingeringEntity fire = FireLingeringEntity.spawn(helper.getLevel(), top.x, top.y, top.z, 0.6f, 1, 280, FireType.NORMAL);
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(Math.abs(fire.getY() - top.y) < 0.1, "fell off standing ground: " + (fire.getY() - top.y));
            helper.setBlock(high, Blocks.AIR);
        });
        helper.runAfterDelay(60, () -> {
            helper.assertTrue(Math.abs(top.y - 4 - fire.getY()) < 0.1, "fell " + (top.y - fire.getY()) + " of 4");
            fire.discard();
            helper.setBlock(AT, Blocks.AIR);
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "melt_time")
    public static void hotterFireAndThinnerMetalMeltSooner(GameTestHelper helper) {
        int[] ticks = new int[3];
        BlockState[] metal = {Blocks.IRON_BLOCK.defaultBlockState(), Blocks.IRON_BLOCK.defaultBlockState(),
                Blocks.IRON_BARS.defaultBlockState()};
        int[] kelvin = {2400, 3400, 2400};
        for (int i = 0; i < 3; i++) {
            helper.setBlock(AT, metal[i]);
            do {
                ticks[i] += 10;
            } while (ticks[i] < 10_000 && !Melting.heat(helper.getLevel(), helper.absolutePos(AT), kelvin[i], 10, null));
            helper.setBlock(AT, Blocks.AIR);
        }
        helper.assertTrue(ticks[1] < ticks[0] && ticks[2] < ticks[0], "ticks " + ticks[0] + " " + ticks[1] + " " + ticks[2]);
        helper.assertTrue(Melting.point(Blocks.STONE.defaultBlockState()) == Integer.MAX_VALUE, "stone melts");
        helper.assertTrue(Melting.point(Blocks.GOLD_BLOCK.defaultBlockState()) < Melting.STEEL, "gold as hard as steel");
        helper.succeed();
    }
}
