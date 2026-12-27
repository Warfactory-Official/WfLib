package com.wf.wflib.recon.gametest;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.pda.gametest.PdaUplinkGameTest;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.ReconSystem;
import com.wf.wflib.recon.api.GridNode;
import com.wf.wflib.recon.api.HubIndex;
import com.wf.wflib.recon.api.OrbitalNodeBlockEntity;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.ReconConfig;
import com.wf.wflib.recon.api.ReconGrid;
import com.wf.wflib.recon.api.ReconLink;
import com.wf.wflib.recon.api.ReconNet;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/** Signals through a network: hops, islands, jamming, unloaded relays, whose hub may be joined. */
@PrefixGameTestTemplate(false)
public class NetworkLinkGameTest {
    private static final String TEMPLATE = "empty";
    private static final double RANGE = 64;
    /** Above every other test's blocks (one builds at 249) and nodes. */
    private static final int UP = 330;

    private static UUID side(int n) {
        return new UUID(0x9DA2_0000L, n);
    }

    private static BlockPos base(GameTestHelper helper) {
        return helper.absolutePos(new BlockPos(1, UP, 1));
    }

    private static void node(ServerLevel level, BlockPos at, UUID side, boolean root) {
        ReconNet.registerNode(level, at, ReconNet.netId(side), RANGE, 0, root, "test");
    }

    private static float route(ServerLevel level, UUID side, BlockPos from, BlockPos to) {
        return ReconLink.route(level, side, Vec3.atCenterOf(from), Vec3.atCenterOf(to), RANGE);
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void aSignalHopsAlongTheNodes(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID side = side(1);
        BlockPos hub = base(helper);
        BlockPos middle = hub.offset(50, 0, 0);
        BlockPos end = hub.offset(100, 0, 0);
        BlockPos from = hub.offset(-10, 0, 0);
        BlockPos to = end.offset(10, 0, 0);
        node(level, hub, side, true);
        node(level, middle, side, false);
        node(level, end, side, false);
        float[] linked = new float[2];
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            linked[0] = route(level, side, from, to);
            linked[1] = route(level, side(99), from, to);
            ReconNet.unregisterNode(level, middle, ReconNet.netId(side));
        }).thenIdle(3).thenExecute(() -> {
            float cut = route(level, side, from, to);
            ReconNet.unregisterNode(level, hub, ReconNet.netId(side));
            ReconNet.unregisterNode(level, end, ReconNet.netId(side));
            helper.assertTrue(linked[0] > 0.9f && linked[1] == 0.0f && cut == 0.0f, "through three nodes " + linked[0]
                    + ", for a stranger " + linked[1] + ", with the middle one gone " + cut);
        }).thenSucceed();
    }

    /** Two hubs of one side out of each other's reach carry nothing between them until a relay joins them. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void separateHubsNeedARelayBetweenThem(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID side = side(2);
        BlockPos west = base(helper);
        BlockPos east = west.offset(100, 0, 0);
        BlockPos middle = west.offset(50, 0, 0);
        node(level, west, side, true);
        node(level, east, side, true);
        float[] apart = new float[1];
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            apart[0] = route(level, side, west, east);
            node(level, middle, side, false);
        }).thenIdle(3).thenExecute(() -> {
            float joined = route(level, side, west, east);
            for (BlockPos at : new BlockPos[]{west, east, middle}) {
                ReconNet.unregisterNode(level, at, ReconNet.netId(side));
            }
            helper.assertTrue(apart[0] == 0.0f && joined > 0.9f, "apart " + apart[0] + ", joined " + joined);
        }).thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void aJammerAtEitherEndCutsTheRoute(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        UUID side = side(3);
        BlockPos hub = base(helper).offset(0, 60, 0);
        BlockPos to = hub.offset(50, 0, 0);
        node(level, hub, side, true);
        helper.startSequence().thenIdle(3).thenExecute(() -> {
            float clean = route(level, side, hub, to);
            float[] jammed = new float[2];
            BlockPos[] at = {hub, to};
            for (int i = 0; i < 2; i++) {
                Interference.put(level, side, new Interference.Area(Band.RADAR, Interference.Scope.TARGET,
                        Vec3.atCenterOf(at[i]), 5, ReconConfig.get().jammerFactor(), level.getLevelData().getGameTime() + 5, 0));
                jammed[i] = route(level, side, hub, to);
            }
            Interference.put(level, side, new Interference.Area(Band.RADAR, Interference.Scope.TARGET,
                    Vec3.ZERO, 0, 1, level.getLevelData().getGameTime(), 0));
            helper.assertTrue(clean > 0.3f && jammed[0] == 0.0f && jammed[1] == 0.0f, "clean " + clean + ", node jammed " + jammed[0] + ", body jammed " + jammed[1]);
        }).thenSucceed();
    }

    /** The block jams, whatever anything is called. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 60)
    public static void aRenamedOrbitalJammerStillJams(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long net = ReconNet.netId(side(7));
        BlockPos jammer = helper.absolutePos(new BlockPos(1, 2, 1));
        BlockPos hub = jammer.above(3);
        ReconNet.registerNode(level, hub, net, RANGE, 0, true, "jammer");
        level.setBlockAndUpdate(jammer, ReconSystem.ORBITAL_JAMMER.get().defaultBlockState());
        level.setBlockAndUpdate(jammer.east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        OrbitalNodeBlockEntity block = (OrbitalNodeBlockEntity) level.getBlockEntity(jammer);
        block.bindNet(side(7));
        block.rename("Lighthouse");
        helper.startSequence().thenIdle(8).thenExecute(() -> {
            GridNode node = ReconNet.grid(level, net).node(jammer);
            boolean named = ReconNet.grid(level, net).node(hub).jamming();
            ReconNet.unregisterNode(level, hub, net);
            helper.assertTrue(node != null && node.online() && node.jamming() && !named, "jammer node " + node
                    + ", jams " + (node != null && node.jamming()) + ", hub called jammer jams " + named);
        }).thenSucceed();
    }

    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE, timeoutTicks = 200)
    public static void aHeldNodeOutlivesItsTimeout(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        long net = ReconNet.netId(side(4));
        BlockPos held = base(helper);
        BlockPos dropped = held.offset(10, 0, 0);
        node(level, held, side(4), true);
        node(level, dropped, side(4), true);
        ReconNet.holdNode(level, held, net);
        helper.startSequence().thenIdle(ReconGrid.NODE_TIMEOUT + 20).thenExecute(() -> {
            ReconGrid grid = ReconNet.grid(level, net);
            boolean kept = grid != null && grid.node(held) != null;
            boolean gone = grid == null || grid.node(dropped) == null;
            ReconNet.unregisterNode(level, held, net);
            helper.assertTrue(kept && gone, "held node kept " + kept + ", silent node gone " + gone);
        }).thenSucceed();
    }

    /** On claimed ground the nearer hub of another side is passed over; unclaimed ground takes the nearest. */
    @GameTest(templateNamespace = WFLib.MODID, template = TEMPLATE)
    public static void aStrangersHubIsNotJoined(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos at = base(helper).offset(0, 90, 0);
        BlockPos theirs = at.offset(5, 0, 0);
        BlockPos ours = at.offset(20, 0, 0);
        long own = ReconNet.netId(side(5));
        long other = ReconNet.netId(side(6));
        PdaUplinkGameTest.CLAIMS.put(theirs, side(6));
        PdaUplinkGameTest.CLAIMS.put(ours, side(5));
        HubIndex.register(level, theirs, other);
        HubIndex.register(level, ours, own);
        long neutral = HubIndex.netFor(level, at, 50, 0L);
        PdaUplinkGameTest.CLAIMS.put(at, side(5));
        long claimed = HubIndex.netFor(level, at, 50, 0L);
        boolean strangerListed = ReconLink.nets(level, side(5)).contains(other);
        for (BlockPos pos : new BlockPos[]{at, theirs, ours}) {
            PdaUplinkGameTest.CLAIMS.remove(pos);
            HubIndex.unregister(level, pos);
        }
        helper.assertTrue(neutral == other && claimed == own && !strangerListed, "unclaimed ground took "
                + (neutral == other ? "the nearest" : "another") + ", claimed ground took "
                + (claimed == own ? "its own" : "a stranger's") + ", stranger's net open " + strangerListed);
        helper.succeed();
    }
}
