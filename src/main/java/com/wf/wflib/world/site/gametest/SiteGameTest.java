package com.wf.wflib.world.site.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.world.alloc.ResourceAllocation;
import com.wf.wflib.world.alloc.Zone;
import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.PlacedFeatures;
import com.wf.wflib.world.site.ResourceSite;
import com.wf.wflib.world.site.ResourceSites;
import com.wf.wflib.world.site.SiteData;
import com.wf.wflib.world.site.SiteScan;
import com.wf.wflib.world.site.SitesPacket;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Optional;

@PrefixGameTestTemplate(false)
public class SiteGameTest {

    private static final String RULED = "minecraft:ore_coal_upper";
    private static final String PAINTED = "minecraft:ore_iron_upper";
    private static final String SILENT = "minecraft:ore_gold";

    private static ResourceAllocation.Rule rule(String target, Optional<Double> known, String zone) {
        return new ResourceAllocation.Rule(PlacedFeatures.SYSTEM, List.of(target), true, 0.0, 1.0,
                List.of(new ResourceAllocation.Layer(zone, 1.0, Optional.empty())), Optional.empty(),
                Optional.empty(), known, Optional.empty(), Optional.empty());
    }

    private static AllocationIndex index(ServerLevel level) {
        ResourceAllocation allocation = new ResourceAllocation(level.dimension(),
                Map.of("here", new Zone.Circle(0, 0, 100, 0), "there", new Zone.Circle(2000, 0, 100, 0)),
                List.of(rule(RULED, Optional.of(0.0), "here"), rule(SILENT, Optional.empty(), "there")),
                List.of(new ResourceAllocation.Paint(PlacedFeatures.SYSTEM, PAINTED, 1.0,
                        List.of(List.of(50, 50), List.of(51, 50)), Optional.of(true))),
                Map.of(), List.of(), Map.of(), List.of());
        return AllocationIndex.build(level.getSeed(), level.getChunkSource().randomState(), level.registryAccess(),
                level.dimension(), List.of(Map.entry("test", allocation)), true);
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void countRuleWithoutWorldBoundsFailsLoudly(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ResourceAllocation allocation = new ResourceAllocation(level.dimension(), Map.of(),
                List.of(new ResourceAllocation.Rule(PlacedFeatures.SYSTEM, List.of(RULED), true, 1.0, 1.0, List.of(),
                        Optional.empty(), Optional.empty(), Optional.empty(), Optional.of(1), Optional.empty())),
                List.of(), Map.of(), List.of(), Map.of(), List.of());
        String message = "";
        try {
            AllocationIndex.build(level.getSeed(), level.getChunkSource().randomState(), level.registryAccess(),
                    level.dimension(), List.of(Map.entry("test", allocation)), true);
        } catch (IllegalStateException e) {
            message = e.getMessage();
        }
        helper.assertTrue(message.contains("count needs mode assign and an exclusive system"),
                "unexpected: " + message);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void onlyMarkedRulesAndPaintFormSites(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        List<ResourceSite> sites = SiteScan.scan(index(level), level.getSeed(), -200, -200, 200, 200, () -> false);
        helper.assertTrue(sites.size() == 2, "sites " + sites);
        ResourceSite ruled = sites.stream().filter(s -> s.target().equals(RULED)).findFirst().orElseThrow();
        ResourceSite painted = sites.stream().filter(s -> s.target().equals(PAINTED)).findFirst().orElseThrow();
        helper.assertTrue(!ruled.rolled() && Math.abs(ruled.x()) <= 16 && Math.abs(ruled.z()) <= 16
                && ruled.radius() > 80 && ruled.radius() < 140, "ruled " + ruled);
        helper.assertTrue(painted.rolled() && painted.cells() == 2 && painted.x() == 816 && painted.z() == 808,
                "painted " + painted);
        helper.succeed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = "empty")
    public static void aNonOperatorNeverGetsUnknownSitesAndOverridesPersist(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        SiteData data = new SiteData();
        data.sites(SiteScan.scan(index(level), level.getSeed(), -200, -200, 200, 200, () -> false));
        ResourceSite hidden = data.sites().stream().filter(s -> s.target().equals(RULED)).findFirst().orElseThrow();
        ResourceSite open = data.sites().stream().filter(s -> s.target().equals(PAINTED)).findFirst().orElseThrow();
        boolean operator = FakePlayerFactory.getMinecraft(level).hasPermissions(ResourceSites.OPERATOR);
        List<SitesPacket.Entry> sent = SitesPacket.of(data, operator).sites();
        helper.assertTrue(!operator, "fake player is an operator");
        helper.assertTrue(sent.size() == 1 && sent.getFirst().id() == open.id(), "sent " + sent);
        data.override(hidden, true);
        data.override(open, false);
        CompoundTag saved = data.save(new CompoundTag(), level.registryAccess());
        SiteData loaded = SiteData.load(saved, level.registryAccess());
        List<SitesPacket.Entry> after = SitesPacket.of(loaded, false).sites();
        helper.assertTrue(after.size() == 1 && after.getFirst().id() == hidden.id(), "after " + after);
        helper.succeed();
    }
}
