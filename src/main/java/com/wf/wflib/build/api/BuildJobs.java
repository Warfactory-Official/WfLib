package com.wf.wflib.build.api;

import com.wf.wflib.build.BlueprintLibrary;
import com.wf.wflib.work.api.WorkAssignment;
import com.wf.wflib.work.api.WorkJob;
import com.wf.wflib.work.api.WorkQueue;
import com.wf.wflib.work.api.WorkData;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

import com.wf.wflib.work.api.WorkOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

public final class BuildJobs {

    static final ResourceLocation CONSTRUCT = rl("construct");
    static final ResourceLocation SALVAGE = rl("salvage");

    private static final String BLUEPRINT = "Blueprint";
    private static final String TURN = "Turn";
    private static final String SUPPLY = "Supply";
    private static final String DEPOT = "Depot";
    private static final String FACTION = "Faction";
    private static final String PALETTE = "Palette";
    private static final String BASE = "Base";

    private BuildJobs() {
    }

    private static ResourceLocation rl(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    /** {@code supply}: station code to draw from, or null to let the worker pick. */
    public static WorkJob construct(ServerLevel level, WorkPlan plan, String blueprint,
                                    @Nullable String supply, @Nullable UUID faction) {
        return construct(level, plan, blueprint, Rotation.NONE, supply, faction);
    }

    /** {@code turn}: what {@code plan} was made with, {@link Blueprint#turned(Rotation)}. */
    public static WorkJob construct(ServerLevel level, WorkPlan plan, String blueprint, Rotation turn,
                                    @Nullable String supply, @Nullable UUID faction) {
        CompoundTag detail = new CompoundTag();
        detail.putString(BLUEPRINT, blueprint);
        detail.putInt(TURN, turn.ordinal());
        if (supply != null) {
            detail.putString(SUPPLY, supply);
        }
        if (faction != null) {
            Nbt.putUUID(detail, FACTION, faction);
        }
        return new WorkJob(UUID.randomUUID(), CONSTRUCT, level.dimension(), plan.bounds(),
                "build " + BlueprintLibrary.title(level.getServer(), blueprint), level.getGameTime(), WorkQueue.of(plan.orders()), detail);
    }

    /** Blocks a {@link WorkBase}'s own drones put down, lowest first. */
    public static WorkJob place(ServerLevel level, Map<BlockPos, BlockState> blocks, String label, UUID base,
                                @Nullable UUID faction) {
        List<BlockState> palette = blocks.values().stream().distinct().toList();
        ListTag states = new ListTag();
        palette.forEach(state -> states.add(NbtUtils.writeBlockState(state)));
        CompoundTag detail = new CompoundTag();
        detail.put(PALETTE, states);
        Nbt.putUUID(detail, BASE, base);
        if (faction != null) {
            Nbt.putUUID(detail, FACTION, faction);
        }
        List<WorkOrder> orders = blocks.entrySet().stream()
                .map(e -> new WorkOrder(-1, e.getKey(), e.getKey().getY(), palette.indexOf(e.getValue()))).toList();
        return new WorkJob(UUID.randomUUID(), CONSTRUCT, level.dimension(),
                BoundingBox.encapsulatingPositions(blocks.keySet()).orElseThrow(), label, level.getGameTime(),
                WorkQueue.of(orders), detail);
    }

    /** Null: not a job of {@link #place}, or no such entry. */
    @Nullable
    static BlockState placed(ServerLevel level, WorkJob job, int index) {
        ListTag states = Nbt.getList(job.detail(), PALETTE, Tag.TAG_COMPOUND);
        return index < 0 || index >= states.size() ? null
                : NbtUtils.readBlockState(level.holderLookup(Registries.BLOCK), Nbt.getCompound(states, index));
    }

    /** Null: any drone may work it. */
    @Nullable
    public static UUID baseOf(WorkJob job) {
        return Nbt.hasUUID(job.detail(), BASE) ? Nbt.getUUID(job.detail(), BASE) : null;
    }

    /** {@code depot}: station code to return material to, or null for whatever the worker calls home. */
    public static WorkJob salvage(ServerLevel level, WorkPlan plan, @Nullable String depot,
                                  @Nullable UUID faction) {
        CompoundTag detail = new CompoundTag();
        if (depot != null) {
            detail.putString(DEPOT, depot);
        }
        if (faction != null) {
            Nbt.putUUID(detail, FACTION, faction);
        }
        String where = plan.bounds().getCenter().toShortString();
        return new WorkJob(UUID.randomUUID(), SALVAGE, level.dimension(), plan.bounds(),
                "salvage " + where, level.getGameTime(), WorkQueue.of(plan.orders()), detail);
    }

    /** Of {@link #construct} or {@link #salvage}: only {@code base}'s own drones work it. */
    public static WorkJob reserve(WorkJob job, UUID base) {
        Nbt.putUUID(job.detail(), BASE, base);
        return job;
    }

    /** Null: no such job (a mission saved across a reload that outlived its job flies as an ordinary one). */
    @Nullable
    public static WorkAssignment joining(UUID jobId, ServerLevel level) {
        WorkJob job = WorkData.get(level).byId(jobId);
        return job == null ? null
                : new WorkAssignment(jobId, job.kind(), -1, null, 0, null, job.workable());
    }

    @Nullable
    public static String blueprintOf(WorkJob job) {
        return job.kind().equals(CONSTRUCT) && Nbt.contains(job.detail(), BLUEPRINT)
                ? Nbt.getString(job.detail(), BLUEPRINT) : null;
    }

    static Rotation turnOf(WorkJob job) {
        return Rotation.values()[Nbt.getInt(job.detail(), TURN) & 3];
    }

    @Nullable
    public static String stationOf(WorkJob job) {
        String key = job.kind().equals(CONSTRUCT) ? SUPPLY : DEPOT;
        return Nbt.contains(job.detail(), key) ? Nbt.getString(job.detail(), key) : null;
    }

    /** Null: console-started, or started by someone with no faction. */
    @Nullable
    public static UUID factionOf(WorkJob job) {
        return Nbt.hasUUID(job.detail(), FACTION) ? Nbt.getUUID(job.detail(), FACTION) : null;
    }
}
