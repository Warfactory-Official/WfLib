package com.wf.wflib.work.api;

import com.wf.wflib.core.api.LevelCache;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/** Every open {@link WorkJob} on the server. */
public final class WorkData extends SavedData {

    public static final String NAME = "wflib_work";
    /** How long a finished job stays in the list before it is swept, in ticks. */
    static final long RETENTION = 24000L;

    private static final LevelCache<WorkData> CACHE = LevelCache.overworld(NAME,
            new SavedData.Factory<>(WorkData::new, (tag, reg) -> WorkData.load(tag)));

    private final Map<UUID, WorkJob> jobs = new LinkedHashMap<>();
    private final Map<UUID, Long> finishedAt = new LinkedHashMap<>();

    public static WorkData get(MinecraftServer server) {
        return CACHE.get(server);
    }

    public static WorkData get(ServerLevel level) {
        return get(level.getServer());
    }

    public synchronized void add(WorkJob job) {
        this.jobs.put(job.id(), job);
        setDirty();
    }

    @Nullable
    public synchronized WorkJob byId(UUID id) {
        return id == null ? null : this.jobs.get(id);
    }

    public synchronized List<WorkJob> all() {
        return new ArrayList<>(this.jobs.values());
    }

    /**
     * @return every job in this dimension that is still worth working, nearest first.
     */
    List<WorkJob> openNear(ResourceKey<Level> dimension, BlockPos near) {
        List<WorkJob> open = new ArrayList<>();
        for (WorkJob job : this.jobs.values()) {
            if (job.dimension().equals(dimension) && job.workable()) {
                open.add(job);
            }
        }
        open.sort(Comparator.comparingDouble(job -> job.centre().distSqr(near)));
        return open;
    }

    public synchronized boolean cancel(UUID id) {
        WorkJob job = this.byId(id);
        if (job == null || job.cancelled()) {
            return false;
        }
        job.cancel();
        setDirty();
        return true;
    }

    public synchronized boolean remove(UUID id) {
        boolean gone = this.jobs.remove(id) != null;
        if (gone) {
            this.finishedAt.remove(id);
            setDirty();
        }
        return gone;
    }

    public synchronized int size() {
        return this.jobs.size();
    }

    /** Expire lapsed claims and sweep jobs that have been over for a while. */
    public synchronized void tick(ServerLevel level) {
        long now = level.getGameTime();
        List<UUID> sweep = null;
        for (WorkJob job : this.jobs.values()) {
            if (!job.dimension().equals(level.dimension())) {
                continue;
            }
            if (job.over()) {
                Long since = this.finishedAt.putIfAbsent(job.id(), now);
                if (since != null && now - since >= RETENTION) {
                    if (sweep == null) {
                        sweep = new ArrayList<>();
                    }
                    sweep.add(job.id());
                }
                continue;
            }
            if (job.queue().lapse(now) > 0) {
                setDirty();
            }
        }
        if (sweep != null) {
            for (UUID id : sweep) {
                this.jobs.remove(id);
                this.finishedAt.remove(id);
            }
            setDirty();
        }
    }

    /**
     * Give back everything this worker was holding, everywhere.
     *
     * @return how many claims were released
     */
    public synchronized int abandonAll(UUID worker) {
        int released = 0;
        for (WorkJob job : this.jobs.values()) {
            released += job.queue().abandon(worker);
        }
        if (released > 0) {
            setDirty();
        }
        return released;
    }

    public static WorkData load(CompoundTag tag) {
        WorkData registry = new WorkData();
        ListTag list = Nbt.getList(tag, "Jobs", Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            WorkJob job = WorkJob.load(Nbt.getCompound(list, i));
            registry.jobs.put(job.id(), job);
        }
        return registry;
    }

    @Override
    public synchronized CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (WorkJob job : this.jobs.values()) {
            list.add(job.save());
        }
        tag.put("Jobs", list);
        return tag;
    }
}
