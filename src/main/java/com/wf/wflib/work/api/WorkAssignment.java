package com.wf.wflib.work.api;

import java.util.function.UnaryOperator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * What one drone is currently doing for a {@link WorkJob}, as the AI is allowed to see it.
 *
 * @param orderId the claim's id within the job's queue. Meaningless outside it, and the reason completing is
 *      a single integer rather than a position lookup
 * @param data the order's payload: a palette index for a construction
 * @param siteOpen false when the job has been suspended out from under this drone, so it stops rather than
 *      pressing on. Sampled because a worker cannot ask WarForge anything
 * @param clear lowest y to work the order from
 * @param lane which of the heights over a site is this drone's, 1 to {@link #LANES}; 0 is any. At one height,
 *      neighbours on adjacent blocks hold each other off
 */
public record WorkAssignment(UUID jobId, ResourceLocation kind, int orderId, @Nullable BlockPos order,
                             int data, @Nullable Vec3 station, boolean siteOpen, double clear, int lane) {

    public static final int LANES = 4;

    public WorkAssignment(UUID jobId, ResourceLocation kind, int orderId, @Nullable BlockPos order, int data,
                          @Nullable Vec3 station, boolean siteOpen) {
        this(jobId, kind, orderId, order, data, station, siteOpen, Double.NEGATIVE_INFINITY, 0);
    }

    public boolean hasOrder() {
        return this.order != null;
    }

    public boolean hasStation() {
        return this.station != null;
    }

    /**
     * @return true if there is nothing to fly to. The drone should go home.
     */
    public boolean idle() {
        return this.target() == null;
    }

    /**
     * @return where this drone is heading, or null if nowhere.
     */
    @Nullable
    public Vec3 target() {
        if (this.order != null && this.siteOpen) {
            return Vec3.atCenterOf(this.order);
        }
        return this.station;
    }

    public WorkAssignment withOrder(@Nullable BlockPos order, int orderId, int data) {
        return new WorkAssignment(this.jobId, this.kind, orderId, order, data, this.station, this.siteOpen,
                Double.NEGATIVE_INFINITY, this.lane);
    }

    /** For looking at only: the order is a block of the level and is finished by its real position. */
    public WorkAssignment mapped(UnaryOperator<Vec3> positions) {
        return new WorkAssignment(this.jobId, this.kind, this.orderId,
                this.order == null ? null : BlockPos.containing(positions.apply(Vec3.atCenterOf(this.order))), this.data,
                this.station == null ? null : positions.apply(this.station), this.siteOpen, this.clear, this.lane);
    }

    public WorkAssignment withClear(double clear) {
        return new WorkAssignment(this.jobId, this.kind, this.orderId, this.order, this.data, this.station,
                this.siteOpen, clear, this.lane);
    }

    public WorkAssignment withLane(int lane) {
        return new WorkAssignment(this.jobId, this.kind, this.orderId, this.order, this.data, this.station,
                this.siteOpen, this.clear, lane);
    }

    public WorkAssignment withStation(@Nullable Vec3 station) {
        return new WorkAssignment(this.jobId, this.kind, this.orderId, this.order, this.data, station,
                this.siteOpen, this.clear, this.lane);
    }

    public WorkAssignment withSiteOpen(boolean siteOpen) {
        return new WorkAssignment(this.jobId, this.kind, this.orderId, this.order, this.data, this.station,
                siteOpen, this.clear, this.lane);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "Job", this.jobId);
        tag.putString("Kind", this.kind.toString());
        tag.putInt("OrderId", this.orderId);
        if (this.order != null) {
            tag.putLong("Order", this.order.asLong());
        }
        tag.putInt("Data", this.data);
        if (this.clear != Double.NEGATIVE_INFINITY) {
            tag.putDouble("Clear", this.clear);
        }
        tag.putInt("Lane", this.lane);
        if (this.station != null) {
            tag.putDouble("StationX", this.station.x);
            tag.putDouble("StationY", this.station.y);
            tag.putDouble("StationZ", this.station.z);
        }
        return tag;
    }

    /**
     * @return the assignment in this tag, or null if there is not one.
     */
    @Nullable
    public static WorkAssignment load(@Nullable CompoundTag tag) {
        if (tag == null || !Nbt.hasUUID(tag, "Job")) {
            return null;
        }
        ResourceLocation kind = Ids.tryParse(Nbt.getString(tag, "Kind"));
        return new WorkAssignment(Nbt.getUUID(tag, "Job"),
                kind != null ? kind : Ids.withDefaultNamespace("unknown"),
                Nbt.getInt(tag, "OrderId"),
                Nbt.contains(tag, "Order") ? BlockPos.of(Nbt.getLong(tag, "Order")) : null,
                Nbt.getInt(tag, "Data"),
                Nbt.contains(tag, "StationX") ? new Vec3(Nbt.getDouble(tag, "StationX"), Nbt.getDouble(tag, "StationY"),
                        Nbt.getDouble(tag, "StationZ")) : null,
                true, Nbt.getDouble(tag, "Clear", Double.NEGATIVE_INFINITY), Nbt.getInt(tag, "Lane"));
    }
}
