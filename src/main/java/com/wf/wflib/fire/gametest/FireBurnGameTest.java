package com.wf.wflib.fire.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.WFFire;
import com.wf.wflib.fire.api.WFFireData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Burning entities: one counter per {@link FireType}, each with its own damage; water spares waterproof kinds. */
@PrefixGameTestTemplate(false)
public class FireBurnGameTest {
    private static final BlockPos AT = new BlockPos(1, 2, 1);

    /** NORMAL 2 + PHOSPHORUS 5 per 20 t, both running. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "fire_burn", timeoutTicks = 400)
    public static void twoKindsBurnAtOnce(GameTestHelper helper) {
        Mob golem = helper.spawnWithNoFreeWill(EntityType.IRON_GOLEM, AT);
        float full = golem.getHealth();
        WFFire.ignite(golem, FireType.NORMAL, 100);
        WFFire.ignite(golem, FireType.PHOSPHORUS, 100);
        int start = golem.tickCount;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(golem.tickCount - start >= 25, "not ticked"))
                .thenExecute(() -> {
            WFFireData fire = WFFire.get(golem);
            helper.assertTrue(fire.getTicks(FireType.NORMAL) <= 76 && fire.getTicks(FireType.PHOSPHORUS) <= 76,
                    "both count down: " + fire.getTicks(FireType.NORMAL) + " / " + fire.getTicks(FireType.PHOSPHORUS));
            helper.assertTrue(full - golem.getHealth() >= 7F, "2 + 5 dealt: " + (full - golem.getHealth()));
            golem.discard();
                }).thenSucceed();
    }

    /** Water: NORMAL out, PHOSPHORUS burns on. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "fire_water", timeoutTicks = 400)
    public static void waterPutsOutOnlyWhatItCan(GameTestHelper helper) {
        helper.setBlock(AT, Blocks.WATER);
        Mob pig = helper.spawnWithNoFreeWill(EntityType.PIG, AT);
        WFFire.ignite(pig, FireType.NORMAL, 200);
        WFFire.ignite(pig, FireType.PHOSPHORUS, 200);
        int start = pig.tickCount;
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(pig.tickCount - start >= 5, "not ticked"))
                .thenExecute(() -> {
            WFFireData fire = WFFire.get(pig);
            helper.assertTrue(!fire.isBurning(FireType.NORMAL), "normal fire survived water");
            helper.assertTrue(fire.isBurning(FireType.PHOSPHORUS), "phosphorus put out by water");
            pig.discard();
                }).thenSucceed();
    }

    /** 60 vanilla fire ticks: NORMAL's damage at 60, 40, 20. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "fire_vanilla", timeoutTicks = 400)
    public static void vanillaFireBurnsAsNormal(GameTestHelper helper) {
        Mob bear = helper.spawnWithNoFreeWill(EntityType.POLAR_BEAR, AT);
        float full = bear.getHealth();
        bear.setRemainingFireTicks(60);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(!bear.isOnFire(), "still burning"))
                .thenExecute(() -> {
            float lost = full - bear.getHealth();
            helper.assertTrue(Math.abs(lost - 3 * FireType.NORMAL.damage) < 0.01F, "lost " + lost);
            bear.discard();
                }).thenSucceed();
    }

    /** Vanilla fire under a running burn adds nothing. */
    @GameTest(templateNamespace = WFLib.MODID, template = "empty", batch = "fire_vanilla_stack", timeoutTicks = 400)
    public static void vanillaFireDoesNotStack(GameTestHelper helper) {
        Mob bear = helper.spawnWithNoFreeWill(EntityType.POLAR_BEAR, AT);
        float full = bear.getHealth();
        WFFire.ignite(bear, FireType.PHOSPHORUS, 60);
        bear.setRemainingFireTicks(50);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(
                        !WFFire.get(bear).isBurning() && !bear.isOnFire(), "still burning"))
                .thenExecute(() -> {
            float lost = full - bear.getHealth();
            helper.assertTrue(Math.abs(lost - 3 * FireType.PHOSPHORUS.damage) < 0.01F, "lost " + lost);
            bear.discard();
                }).thenSucceed();
    }
}
