package com.wf.wflib.gas.gametest;

import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.mist.api.GasCloud;
import com.wf.wflib.mist.api.MistGases;
import com.wf.wflib.mist.api.WFFluids;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Mist agents on the gas grid: release, contact, expiry. */
@PrefixGameTestTemplate(false)
public class GasGameTest {
    private static final String TEMPLATE = "empty";
    /** Sealed stone room, inner side 5. */
    private static final int HEIGHT = 190;

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 200)
    public static void anAgentReachesWhoStandsInItAndThenClears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).above(HEIGHT);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-3, 0, -3), origin.offset(3, 6, 3))) {
            boolean shell = Math.abs(pos.getX() - origin.getX()) == 3 || Math.abs(pos.getZ() - origin.getZ()) == 3
                    || pos.getY() == origin.getY() || pos.getY() == origin.getY() + 6;
            level.setBlockAndUpdate(pos, (shell ? Blocks.STONE : Blocks.AIR).defaultBlockState());
        }
        Vec3 stand = Vec3.atBottomCenterOf(origin.above());
        Husk husk = new Husk(EntityType.HUSK, level);
        husk.setPersistenceRequired();
        husk.setNoAi(true);
        husk.moveTo(stand.x, stand.y, stand.z, 0, 0);
        level.addFreshEntity(husk);

        String sarin = MistGases.of(WFFluids.SARIN.get(), -1).name();
        int filled = GasCloud.spawn(level, WFFluids.SARIN.get(), stand.add(0, 1, 0), 4, 512, 40);
        helper.assertTrue(filled > 0, "nothing filled");
        helper.runAfterDelay(10, () -> {
            boolean present = VolatileApi.gasesAt(level, origin.above()).gases().stream()
                    .anyMatch(gas -> gas.name().equals(sarin));
            helper.assertTrue(present, "no sarin at the feet");
            helper.assertTrue(husk.hasEffect(MobEffects.DARKNESS), "sarin did not reach the husk");
        });
        helper.runAfterDelay(120, () -> {
            var left = VolatileApi.gasIn(level, origin.offset(-3, 0, -3), origin.offset(3, 6, 3));
            husk.discard();
            helper.assertTrue(left.isEmpty(), "gas outlived its release: " + left);
            helper.succeed();
        });
    }

    /** Opt-in ({@code WFLIB_GAS_BENCH=1}): wall time of the gas step under many open-air releases. Prints, never fails. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 400, required = false)
    public static void benchmarkLargeClouds(GameTestHelper helper) {
        if (System.getenv("WFLIB_GAS_BENCH") == null) {
            helper.succeed();
            return;
        }
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO).above(HEIGHT + 20);
        for (int i = 0; i < 8; i++) {
            GasCloud.spawn(level, WFFluids.PHOSGENE.get(), Vec3.atCenterOf(origin.offset(i * 14, 0, 0)), 6, 2048, 300);
        }
        long[] total = new long[3];
        for (int tick = 2; tick < 240; tick++) {
            helper.runAfterDelay(tick, () -> {
                long nanos = GasStore.of(level).tickNanos;
                total[0] += nanos;
                total[1] = Math.max(total[1], nanos);
                total[2]++;
            });
        }
        helper.runAfterDelay(240, () -> {
            LogUtils.getLogger().info("GASBENCH mean {} us, max {} us over {} ticks", total[0] / total[2] / 1000,
                    total[1] / 1000, total[2]);
            helper.succeed();
        });
    }
}
