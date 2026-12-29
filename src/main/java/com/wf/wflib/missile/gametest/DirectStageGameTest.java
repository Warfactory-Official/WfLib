package com.wf.wflib.missile.gametest;

import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileModels;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.missile.api.MissilePreset;
import com.wf.wflib.missile.api.SeekerMode;
import com.wf.wflib.round.api.VehicleOrdnance;
import com.wf.wflib.testkit.api.ForcedChunks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Locale;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** TOW fired at a sky aim point (sight line end, nothing hit): passes it and flies on, never loops back. */
@PrefixGameTestTemplate(false)
public class DirectStageGameTest {

    private static final String TEMPLATE = "empty";
    /** Past TV lanes (2600..3240). */
    private static final int LANE_ORIGIN = 3600;
    private static final double ALTITUDE = 40.0;
    private static final int TICKS = 160;
    private static final MissilePreset TOW = VehicleOrdnance.missile(
            Ids.of(WFLib.MODID, "test_tow"), MissileModels.rl("atgm"),
            ThreatKind.TANDEM_HEAT, 152, 1000, 4, 0, 21.5, 3440, 600, 0.1075, 18, 2, SeekerMode.OPTICAL, 30);

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 800)
    public static void anAtgmPastASkyAimPointFliesStraightOn(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos lane = helper.absolutePos(BlockPos.ZERO).offset(0, 0, LANE_ORIGIN);
        Vec3 from = new Vec3(lane.getX() + 0.5, lane.getY() + ALTITUDE, lane.getZ() + 0.5);
        Vec3 aim = from.add(60.0, 20.0, 0.0);
        MissileEntity missile = TOW.build(level, aim);
        Vec3 dir = aim.subtract(from).normalize();
        missile.moveTo(from.x, from.y, from.z, (float) Math.toDegrees(Math.atan2(-dir.x, dir.z)),
                (float) Math.toDegrees(-Math.asin(dir.y)));
        int cx = SectionPos.blockToSectionCoord(lane.getX()), cz = SectionPos.blockToSectionCoord(lane.getZ());
        for (int ox = -1; ox <= 2; ox++) {
            ForcedChunks.set(level, cx + ox, cz, true);
        }
        level.addFreshEntity(missile);
        double[] worst = {Double.POSITIVE_INFINITY};
        int[] tick = {0};
        helper.onEachTick(() -> {
            if (!missile.isRemoved() && tick[0]++ > 5) {
                Vec3 v = missile.getDeltaMovement();
                worst[0] = Math.min(worst[0], v.lengthSqr() < 1.0E-8 ? 1.0 : v.normalize().dot(dir));
            }
        });
        helper.startSequence()
                .thenWaitUntil(() -> helper.assertTrue(missile.isRemoved() || missile.tickCount >= TICKS, "not ticked"))
                .thenExecute(() -> {
            double x = missile.getX() - from.x;
            boolean removed = missile.isRemoved();
            missile.discard();
            for (int ox = -1; ox <= 2; ox++) {
                ForcedChunks.set(level, cx + ox, cz, false);
            }
            if (removed) {
                helper.fail("round gone before " + TICKS + " ticks in open sky");
            } else if (x < 120.0) {
                helper.fail(String.format(Locale.ROOT, "round at +%.1f, short of 2x the aim point (+60)", x));
            } else if (worst[0] < 0.5) {
                helper.fail(String.format(Locale.ROOT, "round turned back: heading . launch line %.2f", worst[0]));
            } else {
                helper.succeed();
            }
        });
    }
}
