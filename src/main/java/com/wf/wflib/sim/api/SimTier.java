package com.wf.wflib.sim.api;

import com.wf.wflib.core.api.Ground;
import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WorldThread;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Predicate;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * One kind's records in one level. While a pass is in flight the list belongs to the worker: reads await it,
 * adds queue in an inbox merged at the join (=> a record added mid-tick is advanced from the next tick on).
 */
public final class SimTier<R> {

    private static final Logger LOGGER = LogUtils.getLogger();

    private final SimKind<R> kind;
    private final SimWorld world;
    private Ground ground = Ground.FLAT;
    private final List<R> records = new ArrayList<>();
    private final List<R> inbox = new ArrayList<>();
    /** Kind-owned persistent extras (id counters...). */
    private CompoundTag meta = new CompoundTag();
    /** Volatile only so a stale null cannot be read. */
    private volatile @Nullable Future<?> pass;
    private long stallNanos;
    private long passNanos;

    /** {@code world} null => detached: never saved. */
    public SimTier(SimKind<R> kind, SimWorld world) {
        this.kind = kind;
        this.world = world;
    }

    public ResourceKey<Level> dimension() {
        return this.world.dimension();
    }

    /** The level's, for {@link SimKind#advance}. */
    public Ground ground() {
        return this.ground;
    }

    /** Scheduler only. */
    public void ground(Ground ground) {
        this.ground = ground;
    }

    public SimKind<R> kind() {
        return this.kind;
    }

    /** Live list once no pass holds it. Mutated in place: copy before removing while walking. */
    public List<R> view() {
        this.await();
        return this.records;
    }

    /** Worker-side access, inside {@link SimKind#advance} only. */
    public List<R> passRecords() {
        return this.records;
    }

    public int count() {
        this.await();
        return this.records.size() + this.inbox.size();
    }

    public void add(R record) {
        WorldThread.assertOn("adding a sim record");
        if (this.pass != null) {
            this.inbox.add(record);
        } else {
            this.records.add(record);
        }
        this.setDirty();
    }

    public boolean remove(R record) {
        this.await();
        boolean removed = this.records.remove(record) || this.inbox.remove(record);
        this.setDirty();
        return removed;
    }

    @Nullable
    public R find(Predicate<R> test) {
        for (R r : this.inbox) {
            if (test.test(r)) {
                return r;
            }
        }
        for (R r : this.view()) {
            if (test.test(r)) {
                return r;
            }
        }
        return null;
    }

    public CompoundTag meta() {
        return this.meta;
    }

    public void setDirty() {
        if (this.world != null) {
            this.world.setDirty();
        }
    }

    /** Scheduler only. */
    public void dispatch(Future<?> running) {
        this.pass = running;
    }

    /** Wait for the pass, merge the inbox. */
    public void await() {
        Future<?> running = this.pass;
        if (running != null) {
            WorldThread.assertOn("waiting for a sim pass");
            long start = System.nanoTime();
            try {
                running.get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (ExecutionException e) {
                LOGGER.error("[wflib] sim pass {} failed", this.kind.id(), e.getCause());
            } finally {
                this.pass = null;
                this.stallNanos += System.nanoTime() - start;
            }
        }
        if (!this.inbox.isEmpty()) {
            this.records.addAll(this.inbox);
            this.inbox.clear();
        }
    }

    /** Tick-thread nanos spent waiting since last asked; reset. */
    public long takeStall() {
        long spent = this.stallNanos;
        this.stallNanos = 0L;
        return spent;
    }

    /** Wall time of the last advance. */
    /** Scheduler only. */
    public void passNanos(long nanos) {
        this.passNanos = nanos;
    }

    public long passNanos() {
        return this.passNanos;
    }

    /** {@link SimWorld} only. */
    public CompoundTag save() {
        this.await();
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (R r : this.records) {
            list.add(this.kind.save(r));
        }
        tag.put("Records", list);
        tag.put("Meta", this.meta);
        return tag;
    }

    /** {@link SimWorld} only. */
    public void load(CompoundTag tag) {
        ListTag list = Nbt.getList(tag, "Records", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            this.records.add(this.kind.load(Nbt.getCompound(list, i)));
        }
        this.meta = Nbt.getCompound(tag, "Meta");
    }
}
