package com.wf.wflib.world.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

class SiteGroupingTest {

    private static SiteGrouping.Key key(String target, int grid, double known) {
        return new SiteGrouping.Key("test:system", target, 0, grid, known);
    }

    @Test
    void cellsWithinTheGapAreOneSite() {
        SiteGrouping grouping = new SiteGrouping();
        grouping.add(key("a", 1, 1), -10, -3);
        grouping.add(key("a", 1, 1), -10 + SiteGrouping.GAP, -3);
        grouping.add(key("a", 1, 1), -10 + 2 * SiteGrouping.GAP, -3);
        grouping.add(key("a", 1, 1), 40, -3);
        grouping.add(key("b", 1, 1), -10, -2);
        List<ResourceSite> sites = grouping.sites(1L);
        assertEquals(3, sites.size());
        ResourceSite chain = sites.getFirst();
        assertEquals(3, chain.cells());
        // chunks -10, -2, 6 on row -3
        assertEquals(-24, chain.x());
        assertEquals(-40, chain.z());
        assertEquals(8 * 16 + 8, chain.radius());
    }

    @Test
    void coarseGridsStillJoinNeighbours() {
        SiteGrouping grouping = new SiteGrouping();
        grouping.add(key("a", 16, 1), 0, 0);
        grouping.add(key("a", 16, 1), 1, 1);
        grouping.add(key("a", 16, 1), 3, 1);
        assertEquals(2, grouping.sites(1L).size());
    }

    @Test
    void sitesDoNotDependOnCellOrder() {
        SiteGrouping one = new SiteGrouping();
        SiteGrouping two = new SiteGrouping();
        for (int i = 0; i < 200; i++) {
            one.add(key("a", 1, 0.5), i * 37 % 101 - 50, i * 53 % 89 - 40);
        }
        for (int i = 199; i >= 0; i--) {
            two.add(key("a", 1, 0.5), i * 37 % 101 - 50, i * 53 % 89 - 40);
        }
        assertEquals(one.sites(7L), two.sites(7L));
    }

    @Test
    void theRollFollowsTheChanceAndTheSeed() {
        SiteGrouping never = new SiteGrouping();
        SiteGrouping always = new SiteGrouping();
        SiteGrouping mostly = new SiteGrouping();
        for (int i = 0; i < 2000; i++) {
            never.add(key("a", 1, 0), i * 100, 0);
            always.add(key("a", 1, 1), i * 100, 0);
            mostly.add(key("a", 1, 0.7), i * 100, 0);
        }
        assertTrue(never.sites(3L).stream().noneMatch(ResourceSite::rolled));
        assertTrue(always.sites(3L).stream().allMatch(ResourceSite::rolled));
        List<ResourceSite> first = mostly.sites(3L);
        long known = first.stream().filter(ResourceSite::rolled).count();
        assertTrue(known > 1330 && known < 1470, "known " + known);
        assertEquals(first, mostly.sites(3L));
        assertTrue(!first.equals(mostly.sites(4L)));
        assertEquals(2000, first.stream().map(ResourceSite::id).distinct().count());
    }

    @Test
    void namesDropTheDepositSuffix() {
        assertEquals("Blue Topaz", ResourceSite.pretty("blue_topaz_deposit"));
        assertEquals("Natural Gas", ResourceSite.pretty("natural_gas_deposit"));
    }
}
