package com.wf.wflib.orbital.spacemap.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.orbital.OrbitalData;
import com.wf.wflib.orbital.api.DeorbitReason;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatHandle;
import com.wf.wflib.orbital.api.SatPayloads;
import com.wf.wflib.orbital.api.SatSpec;
import com.wf.wflib.orbital.api.SpaceMap;
import com.wf.wflib.orbital.spacemap.MapEntry;
import com.wf.wflib.orbital.spacemap.SpaceMapServer;
import com.wf.wflib.pda.api.PdaContent;
import com.wf.wflib.platform.item.Stacks;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.pda.gametest.PdaUplinkGameTest;
import com.wf.wflib.recon.api.ReconNet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Space map, server end: orders through the command bus, who sees what, subscription lifetime. */
@PrefixGameTestTemplate(false)
public class SpaceMapGameTest {
    private static final String TEMPLATE = "empty";
    private static final double LINK_RANGE = 64;

    private static long net(int team) {
        return ReconNet.netId(new UUID(0x9DA0_0000L, team));
    }

    /** A hub, its net's player with a PDA beside it, and no satellites left over from a failed run. */
    private static final class Rig {
        final ServerLevel level;
        final BlockPos hub;
        final int team;
        final FakePlayer player;

        Rig(GameTestHelper helper, int team) {
            this.level = helper.getLevel();
            this.team = team;
            this.hub = helper.absolutePos(new BlockPos(1, 2, 1));
            hub();
            clear(level, SpaceMapGameTest.net(team));
            player = PdaUplinkGameTest.player(helper, team, 1, hub.offset(3, 0, 0));
            player.setItemInHand(InteractionHand.MAIN_HAND, Stacks.of(PdaContent.PDA.get()));
        }

        /** The hub's heartbeat: a node not re-registered goes offline. */
        void hub() {
            ReconNet.registerNode(level, hub, net(), LINK_RANGE, 2, true, "hub");
        }

        long net() {
            return SpaceMapGameTest.net(team);
        }

        SatHandle launch(ServerLevel in, long net, String callsign, double offset) {
            return OrbitalNet.orbit(in, SatSpec.of(SatPayloads.INERT).netId(net).callsign(callsign),
                    OrbitElements.leo(Levels.time(level), hub.getX(), hub.getZ() + offset, 0));
        }

        void done() {
            SpaceMapServer.close(player);
            ReconNet.unregisterNode(level, hub, net());
            clear(level, net());
        }
    }

    private static void clear(ServerLevel level, long net) {
        List.copyOf(OrbitalNet.onNet(level, net))
                .forEach(old -> OrbitalNet.deorbit(level, old.id(), DeorbitReason.REMOVED));
    }

    private static String callsign(ServerLevel level, SatHandle sat) {
        return OrbitalNet.view(level, sat.id()).orElseThrow().callsign();
    }

    /** The player's uplink must reach the net before the map opens: the net comes from their team. */
    private static void openMap(GameTestHelper helper, Rig rig) {
        rig.hub();
        helper.assertTrue(SpaceMap.open(rig.player), "map refused beside the hub");
    }

    private static List<MapEntry.Key> keys(Map<MapEntry.Key, MapEntry> view, MapEntry.Kind kind) {
        return view.keySet().stream().filter(k -> k.kind() == kind).toList();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 120)
    public static void anOrderInContactIsDone(GameTestHelper helper) {
        Rig rig = new Rig(helper, 61);
        SatHandle own = rig.launch(rig.level, rig.net(), "MAP-OWN", 0);
        helper.startSequence()
                .thenWaitUntil(() -> {
                    rig.hub();
                    helper.assertTrue(OrbitalNet.view(rig.level, own.id()).orElseThrow().inContact(), "no contact");
                })
                .thenExecute(() -> {
                    openMap(helper, rig);
                    String reply = SpaceMapServer.order(rig.player, own.id().value(), "callsign",
                            List.of("MAP-NEW"));
                    helper.assertTrue("queued".equals(reply), "reply " + reply);
                })
                .thenWaitUntil(() -> {
                    rig.hub();
                    helper.assertTrue(callsign(rig.level, own).equals("MAP-NEW"), callsign(rig.level, own));
                })
                .thenExecute(rig::done)
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 100)
    public static void anOrderOutOfContactWaitsAndOneWithoutUplinkIsRefused(GameTestHelper helper) {
        Rig rig = new Rig(helper, 62);
        SatHandle far = rig.launch(rig.level, rig.net(), "MAP-FAR", 9000);
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    openMap(helper, rig);
                    String reply = SpaceMapServer.order(rig.player, far.id().value(), "callsign",
                            List.of("MAP-SOON"));
                    helper.assertTrue(reply != null && reply.startsWith("queued (out of contact"), "reply " + reply);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    rig.hub();
                    helper.assertTrue(callsign(rig.level, far).equals("MAP-FAR"), "ran out of contact");
                    rig.player.setPos(rig.hub.getX() + 400.5, rig.hub.getY(), rig.hub.getZ() + 0.5);
                })
                .thenIdle(25)
                .thenExecute(() -> {
                    rig.hub();
                    String reply = SpaceMapServer.order(rig.player, far.id().value(), "callsign",
                            List.of("MAP-LOST"));
                    helper.assertTrue("err: no uplink".equals(reply), "reply " + reply);
                    helper.assertTrue(SpaceMapServer.view(rig.player).isEmpty(), "still sees without uplink");
                    rig.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 80)
    public static void someoneElsesSatelliteTakesNoOrderAndShowsNoName(GameTestHelper helper) {
        Rig rig = new Rig(helper, 63);
        clear(rig.level, net(64));
        SatHandle own = rig.launch(rig.level, rig.net(), "MAP-MINE", 0);
        SatHandle foreign = rig.launch(rig.level, net(64), "MAP-THEIRS", 0);
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    openMap(helper, rig);
                    String reply = SpaceMapServer.order(rig.player, foreign.id().value(), "callsign",
                            List.of("HIJACKED"));
                    helper.assertTrue("err: no link to that satellite".equals(reply), "reply " + reply);
                    MapEntry seen = SpaceMapServer.view(rig.player).get(new MapEntry.Key(MapEntry.Kind.OTHER,
                            designator(rig.level, foreign)));
                    helper.assertTrue(seen != null && seen.info().name().isEmpty() && seen.state() == null
                            && seen.verbs().isEmpty(), "foreign entry " + seen);
                })
                .thenIdle(5)
                .thenExecute(() -> {
                    helper.assertTrue(callsign(rig.level, foreign).equals("MAP-THEIRS"), "hijacked");
                    OrbitalNet.deorbit(rig.level, foreign.id(), DeorbitReason.REMOVED);
                    OrbitalNet.deorbit(rig.level, own.id(), DeorbitReason.REMOVED);
                    rig.done();
                })
                .thenSucceed();
    }

    private static long designator(ServerLevel level, SatHandle sat) {
        return OrbitalData.designator(OrbitalData.get(level).byId(sat.id()));
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 80)
    public static void aSatelliteShowsItsOwnBodyOnly(GameTestHelper helper) {
        Rig rig = new Rig(helper, 65);
        ServerLevel elsewhere = rig.level.getServer().getLevel(Level.NETHER);
        clear(rig.level, net(66));
        clear(elsewhere, net(66));
        SatHandle near = rig.launch(rig.level, net(66), "MAP-NEAR", 0);
        SatHandle away = rig.launch(elsewhere, net(66), "MAP-AWAY", 4321);
        MapEntry.Key nearKey = new MapEntry.Key(MapEntry.Kind.OTHER, designator(rig.level, near));
        // Ids count per level: only the track tells the two apart.
        double awayTrack = OrbitalData.get(elsewhere).byId(away.id()).elements().trackZ();
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    openMap(helper, rig);
                    Map<MapEntry.Key, MapEntry> blind = SpaceMapServer.view(rig.player);
                    helper.assertTrue(keys(blind, MapEntry.Kind.OTHER).isEmpty(),
                            "sees others with no satellite of its own: " + blind.keySet());
                    rig.launch(rig.level, rig.net(), "MAP-EYE", 0);
                    Map<MapEntry.Key, MapEntry> sighted = SpaceMapServer.view(rig.player);
                    helper.assertTrue(sighted.containsKey(nearKey), "same body not seen: " + sighted.keySet());
                    helper.assertTrue(sighted.values().stream().noneMatch(e -> e.orbit().trackZ() == awayTrack),
                            "sees another body");
                    helper.assertTrue(keys(sighted, MapEntry.Kind.STATION).size() == 1, "stations " + sighted.keySet());
                    OrbitalNet.deorbit(rig.level, near.id(), DeorbitReason.REMOVED);
                    OrbitalNet.deorbit(elsewhere, away.id(), DeorbitReason.REMOVED);
                    rig.done();
                })
                .thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 80)
    public static void closingEndsTheSubscriptionAndAStationOneEndsWhenLeft(GameTestHelper helper) {
        Rig rig = new Rig(helper, 67);
        helper.startSequence()
                .thenIdle(3)
                .thenExecute(() -> {
                    openMap(helper, rig);
                    helper.assertTrue(SpaceMapServer.subscribed(rig.player), "not subscribed");
                    SpaceMapServer.close(rig.player);
                    helper.assertTrue(!SpaceMapServer.subscribed(rig.player), "still subscribed");
                    helper.assertTrue(SpaceMapServer.order(rig.player, 1, "deorbit", List.of()) == null,
                            "order taken from a closed map");
                    helper.assertTrue(!SpaceMap.openAtStation(rig.player, rig.hub.above(3)), "opened at no station");
                    rig.hub();
                    PdaUplinkGameTest.CLAIMS.put(rig.hub, new UUID(0x9DA0_0000L, 68));
                    boolean taken = SpaceMap.openAtStation(rig.player, rig.hub);
                    PdaUplinkGameTest.CLAIMS.remove(rig.hub);
                    helper.assertTrue(!taken, "opened a station on another faction's ground");
                    helper.assertTrue(SpaceMap.openAtStation(rig.player, rig.hub), "station refused its own");
                    rig.player.setPos(rig.hub.getX() + 30.5, rig.hub.getY(), rig.hub.getZ() + 0.5);
                })
                .thenIdle(2 * SpaceMapServer.PERIOD_TICKS)
                .thenExecute(() -> {
                    rig.hub();
                    helper.assertTrue(!SpaceMapServer.subscribed(rig.player), "still open 30 blocks away");
                    rig.done();
                })
                .thenSucceed();
    }
}
