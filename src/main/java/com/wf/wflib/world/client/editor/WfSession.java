package com.wf.wflib.world.client.editor;

import com.wf.wflib.world.WorldSystem;

import com.wf.wflib.world.gen.RoadRouter;
import com.wf.wflib.world.gen.WfConfig;
import com.wf.wflib.world.live.WfBase;
import com.wf.wflib.world.live.WfLive;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Config -> {@link WfLive} on one background thread, newest request wins (Go page schedule()). Terrain reused while
 * only resources change; overview by terrain + grid; roads by road key.
 */
final class WfSession implements AutoCloseable {

    /** Everything the overview panels draw for one config (Go app.Report). */
    record Snapshot(long gen, WfConfig cfg, WfLive live, WfLive.Eval overview, byte[] classes, double[] stats,
            double landPct, double riverPct, RoadRouter.Network roads, List<String> problems, long terrainMs,
            long evalMs, long totalMs) {}

    /** The land alone, long before the figures and roads of its {@link Snapshot}. */
    record Land(long gen, WfConfig cfg, WfLive live) {}

    private record Request(long gen, WfConfig cfg, int n) {}

    final WfBase base;
    private final ExecutorService exec = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "wflib-wfworld");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY + 1);
        return t;
    });
    private final AtomicReference<Request> pending = new AtomicReference<>();
    private long gen;
    private boolean running;

    @Nullable
    private WfLive.Terrain terrain;
    @Nullable
    private WfLive.Eval overview;
    private String overviewKey = "";
    @Nullable
    private RoadRouter.Network roads;
    private String roadKey = "";

    volatile Land land;
    volatile Snapshot snapshot;
    volatile String error;
    volatile boolean busy;

    WfSession(WfBase base) {
        this.base = base;
    }

    /** Main thread. */
    synchronized void submit(WfConfig cfg, int n) {
        pending.set(new Request(++gen, cfg.copy(), n));
        busy = true;
        if (!running) {
            running = true;
            exec.execute(this::drain);
        }
    }

    private void drain() {
        while (true) {
            Request r;
            synchronized (this) {
                r = pending.getAndSet(null);
                if (r == null) {
                    running = false;
                    busy = false;
                    return;
                }
            }
            try {
                Snapshot s = build(r);
                if (s != null) {
                    snapshot = s;
                }
                error = null;
            } catch (Throwable t) {
                WorldSystem.LOGGER.error("wfworld preview build failed", t);
                error = String.valueOf(t.getMessage() != null ? t.getMessage() : t);
            }
        }
    }

    /** Null once a newer request waits. */
    @Nullable
    private Snapshot build(Request r) {
        long started = System.nanoTime();
        WfConfig cfg = r.cfg;
        String tKey = WfLive.terrainKey(cfg);
        long terrainMs = 0;
        if (terrain == null || !terrain.key().equals(tKey)) {
            terrain = WfLive.terrain(base, cfg);
            terrainMs = terrain.millis();
            overview = null;
        }
        WfLive live = WfLive.build(base, cfg, terrain);
        land = new Land(r.gen, cfg, live);
        if (pending.get() != null) {
            return null;
        }
        String oKey = tKey + "|" + r.n;
        if (overview == null || !overviewKey.equals(oKey)) {
            overview = live.overview(r.n);
            overviewKey = oKey;
        }
        if (pending.get() != null) {
            return null;
        }
        String rKey = WfLive.roadKey(cfg);
        if (roads == null || !roadKey.equals(rKey)) {
            roads = live.roads();
            roadKey = rKey;
        }
        WfLive.Eval e = overview;
        byte[] classes = e.classify();
        int landN = 0, riverN = 0;
        for (int i = 0; i < classes.length; i++) {
            landN += e.land[i] ? 1 : 0;
            riverN += classes[i] == 3 ? 1 : 0;
        }
        return new Snapshot(r.gen, cfg, live, e, classes, e.heightStats(), 100.0 * landN / classes.length,
                100.0 * riverN / classes.length, roads, live.problems(), terrainMs, e.millis,
                (System.nanoTime() - started) / 1_000_000L);
    }

    @Override
    public void close() {
        exec.shutdownNow();
        base.close();
    }
}
