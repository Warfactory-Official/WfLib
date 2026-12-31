package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** One network's physical topology: who can talk to whom, and what dies when you break a block. */
public final class ReconGrid {

    /** Ticks a node may go without its owner refreshing it before it drops off. */
    public static final int NODE_TIMEOUT = 60;
    /** Ticks between unforced relinks. */
    public static final int RELINK_INTERVAL = 100;
    /** Most links a node may sit behind the hub; {@link ReconConfig} {@code maxHops} lowers it. */
    public static final int MAX_HOPS = 8;
    /** Blocks a link may span, unless a node asks for less. */
    public static final double DEFAULT_LINK_RANGE = 128.0;
    /** Blocks between height samples along a link. */
    private static final int SAMPLE = 8;

    private final long netId;
    private final Map<Long, GridNode> nodes = new LinkedHashMap<>();

    private int epoch;
    private int linkedEpoch = -1;
    private long lastLink = Long.MIN_VALUE;
    private volatile int onlineCount;
    private volatile int rootCount;
    private volatile GridNode[] view = new GridNode[0];

    /**
     * Owned by the {@code ReconNetwork} with the same id, which is the only thing that should be calling the
     * mutators below.
     */
    public ReconGrid(long netId) {
        this.netId = netId;
    }

    public long netId() {
        return netId;
    }

    /** Snapshot: safe to walk from any thread. */
    public Collection<GridNode> nodes() {
        return Collections.unmodifiableList(Arrays.asList(view));
    }

    public int nodeCount() {
        return view.length;
    }

    private void republish() {
        this.view = nodes.values().toArray(new GridNode[0]);
    }

    /**
     * @return how many nodes currently have a path to a hub.
     */
    public int onlineCount() {
        return onlineCount;
    }

    /**
     * @return how many hubs are on this net. Zero means every probe is orphaned, which is the single most
     *      common reason a freshly built grid shows nothing.
     */
    public int rootCount() {
        return rootCount;
    }

    @Nullable
    public GridNode node(BlockPos pos) {
        return nodes.get(pos.asLong());
    }

    /**
     * @return this node's hop count, or {@code -1} if there is no node here at all.
     */
    public int hopsAt(BlockPos pos) {
        GridNode node = nodes.get(pos.asLong());
        return node == null ? -1 : node.hops();
    }

    /**
     * The topology as the detection layer needs it, which is subtly different from {@link #hopsAt}.
     *
     * @return hop count; {@code 0} for a sensor that is not a grid member; {@code -1} for one that is a member
     *      and currently has no route to a hub, which means it must not contribute at all.
     */
    public int hopsForSensor(BlockPos pos) {
        GridNode node = nodes.get(pos.asLong());
        return node == null ? 0 : node.hops();
    }

    public GridNode register(BlockPos pos, double linkRange, double mastHeight, boolean root, String label,
                             long gameTime) {
        GridNode existing = nodes.get(pos.asLong());
        if (existing != null) {
            boolean shape = existing.root() != root || existing.linkRange() != linkRange;
            existing.refresh(linkRange, mastHeight, root, label, gameTime);
            if (shape) {
                epoch++;
            }
            return existing;
        }
        GridNode node = new GridNode(netId, pos, linkRange, mastHeight, root, label, gameTime);
        nodes.put(node.id(), node);
        republish();
        epoch++;
        return node;
    }

    public void unregister(BlockPos pos) {
        GridNode removed = nodes.remove(pos.asLong());
        if (removed != null) {
            removed.kill();
            republish();
            epoch++;
        }
    }

    void hold(BlockPos pos) {
        GridNode node = nodes.get(pos.asLong());
        if (node != null) {
            node.hold();
        }
    }

    public boolean isQuiet() {
        return nodes.isEmpty();
    }

    /**
     * Drop timed-out nodes, and relink if anything has changed or enough time has passed.
     */
    public void tick(ServerLevel level, long gameTime) {
        boolean dropped = false;
        for (Iterator<Map.Entry<Long, GridNode>> it = nodes.entrySet().iterator(); it.hasNext(); ) {
            GridNode node = it.next().getValue();
            if (!node.held() && gameTime - node.lastRefresh() > NODE_TIMEOUT) {
                node.kill();
                it.remove();
                dropped = true;
                epoch++;
            }
        }
        if (dropped) {
            republish();
        }
        if (epoch != linkedEpoch || gameTime - lastLink >= RELINK_INTERVAL) {
            relink(level);
            linkedEpoch = epoch;
            lastLink = gameTime;
        }
    }

    /** Breadth-first from every hub, so each node ends up on its shortest path to one. */
    private void relink(ServerLevel level) {
        Ground ground = Ground.of(level);
        for (GridNode node : nodes.values()) {
            node.clearRoute();
        }
        List<GridNode> unvisited = new ArrayList<>(nodes.size());
        Deque<GridNode> frontier = new ArrayDeque<>();
        int roots = 0;
        for (GridNode node : nodes.values()) {
            if (node.root()) {
                node.route(0, 0L, node.id());
                frontier.add(node);
                roots++;
            } else {
                unvisited.add(node);
            }
        }
        this.rootCount = roots;

        while (!frontier.isEmpty()) {
            GridNode from = frontier.poll();
            if (from.pendingHops() >= ReconConfig.get().maxHops()) {
                continue;
            }
            for (Iterator<GridNode> it = unvisited.iterator(); it.hasNext(); ) {
                GridNode to = it.next();
                if (!from.withinRange(ground, to) || !clearBetween(level, from, to)) {
                    continue;
                }
                to.route(from.pendingHops() + 1, from.id(), from.pendingCluster());
                it.remove();
                frontier.add(to);
            }
        }

        if (roots > 1) {
            mergeClusters(level);
        }

        int online = 0;
        for (GridNode node : nodes.values()) {
            if (node.pendingHops() < 0) {
                continue;
            }
            online++;
            long up = node.pendingUplink();
            for (int guard = 0; up != 0L && guard <= MAX_HOPS; guard++) {
                GridNode parent = nodes.get(up);
                if (parent == null) {
                    break;
                }
                parent.addDownstream();
                up = parent.pendingUplink();
            }
        }
        for (GridNode node : nodes.values()) {
            node.commitRoute();
        }
        this.onlineCount = online;
    }

    /** The search tests no link between nodes two hubs already claimed; one such link joins both halves. */
    private void mergeClusters(ServerLevel level) {
        Ground ground = Ground.of(level);
        List<GridNode> online = new ArrayList<>(nodes.size());
        for (GridNode node : nodes.values()) {
            if (node.pendingHops() >= 0) {
                online.add(node);
            }
        }
        for (int i = 0; i < online.size(); i++) {
            GridNode a = online.get(i);
            for (int j = i + 1; j < online.size(); j++) {
                GridNode b = online.get(j);
                long from = b.pendingCluster();
                long into = a.pendingCluster();
                if (from == into || !a.withinRange(ground, b) || !clearBetween(level, a, b)) {
                    continue;
                }
                for (GridNode node : online) {
                    if (node.pendingCluster() == from) {
                        node.joinCluster(into);
                    }
                }
            }
        }
    }

    private static boolean clearBetween(ServerLevel level, GridNode from, GridNode to) {
        return clear(level, Vec3.ZERO.add(from.pos().getX() + 0.5, from.eyeY(), from.pos().getZ() + 0.5),
                Vec3.ZERO.add(to.pos().getX() + 0.5, to.eyeY(), to.pos().getZ() + 0.5));
    }

    /** Surface line of sight, as a height-profile walk; unloaded ground is taken as clear. */
    static boolean clear(ServerLevel level, Vec3 from, Vec3 target) {
        ReconConfig.Snapshot config = ReconConfig.get();
        if (!config.terrain()) {
            return true;
        }
        Ground ground = Ground.of(level);
        Vec3 to = ground.seen(from, target);
        double x0 = from.x;
        double z0 = from.z;
        double y0 = from.y;
        double dx = to.x - x0;
        double dz = to.z - z0;
        double dy = to.y - y0;
        int steps = (int) Math.ceil(Math.sqrt(dx * dx + dz * dz) / SAMPLE);
        if (steps <= 1) {
            return true;
        }
        LevelChunk chunk = null;
        int cx = Integer.MIN_VALUE;
        int cz = 0;
        for (int i = 1; i < steps; i++) {
            double t = (double) i / steps;
            Turn there = ground.leaving(x0, z0, x0 + dx * t, z0 + dz * t);
            int sx = Mth.floor(there.x(x0 + dx * t, z0 + dz * t));
            int sz = Mth.floor(there.z(x0 + dx * t, z0 + dz * t));
            if (sx >> 4 != cx || sz >> 4 != cz) {
                cx = sx >> 4;
                cz = sz >> 4;
                chunk = level.getChunkSource().getChunkNow(cx, cz);
            }
            if (chunk == null) {
                continue;
            }
            // The lower of the two heightmaps, which is the top of the solid ground with leaves and fluid
            // both discounted. MOTION_BLOCKING_NO_LEAVES counts water as surface and on its own makes a
            // submerged node unreachable at any range - a hydrophone is wired along the bottom, not talking
            // through the sea - while OCEAN_FLOOR counts a leaf canopy as ground.
            int solid = Math.min(chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, sx & 15, sz & 15),
                    chunk.getHeight(Heightmap.Types.OCEAN_FLOOR, sx & 15, sz & 15));
            if (solid - config.terrainMargin() > y0 + dy * t) {
                return false;
            }
        }
        return true;
    }
}
