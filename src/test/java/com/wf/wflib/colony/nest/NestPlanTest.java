package com.wf.wflib.colony.nest;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NestPlanTest {

    @ParameterizedTest
    @EnumSource(NestShape.class)
    void everyRoomStaysPutAndLeadsOut(NestShape shape) {
        for (int tier = 0; tier <= 4; tier++) {
            for (long seed = 1; seed <= 12; seed++) {
                NestPlan before = null;
                for (int stage = 2; stage <= NestShape.stages(tier); stage++) {
                    String at = shape + " tier " + tier + " seed " + seed + " stage " + stage;
                    NestPlan plan = NestPlan.of(shape, seed * 7919, tier, stage);
                    assertEquals(stage, plan.sites().size(), at);
                    for (NestPlan.Site site : plan.sites()) {
                        NestPlan.Spot h = site.hatch();
                        assertTrue(solid(plan, h.x(), h.y() - 1, h.z()), at + ": spawner floor");
                        assertTrue(site.floor().size() >= 10, at + ": floor of " + site.floor().size());
                        for (NestPlan.Spot f : site.floor()) {
                            assertTrue(plan.dug(f.x(), f.y(), f.z()) && !plan.dug(f.x(), f.y() - 1, f.z()), at + ": floor spot");
                        }
                        int[] cell = {h.x(), h.y(), h.z()};
                        while (plan.stepsOut(cell[0], cell[1], cell[2]) != 1) {
                            cell = plan.wayOut(cell[0], cell[1], cell[2]);
                            assertTrue(cell != null, at + ": room cut off");
                        }
                    }
                    if (before != null) {
                        before.changes(null, (x, y, z, flesh) -> assertTrue(flesh || plan.dug(x, y, z), at + ": filled in"));
                        assertTrue(hatches(plan).containsAll(hatches(before)), at + ": room moved");
                    }
                    before = plan;
                }
            }
        }
    }

    @Test
    void sameSeedSameNest() {
        assertEquals(NestPlan.of(NestShape.BULBS, 5, 3, 4), NestPlan.of(NestShape.BULBS, 5, 3, 4));
        assertNotEquals(NestPlan.of(NestShape.BULBS, 5, 3, 4), NestPlan.of(NestShape.BULBS, 6, 3, 4));
    }

    private static boolean solid(NestPlan plan, int x, int y, int z) {
        return !plan.dug(x, y, z) && !plan.untouched(x, y, z);
    }

    private static List<NestPlan.Spot> hatches(NestPlan plan) {
        return plan.sites().stream().map(NestPlan.Site::hatch).toList();
    }
}
