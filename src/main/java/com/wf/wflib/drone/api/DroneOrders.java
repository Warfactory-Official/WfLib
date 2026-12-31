package com.wf.wflib.drone.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.missile.api.WFEventType;
import com.wf.wflib.work.api.WorkAssignment;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import com.wf.wflib.platform.nbt.Nbt;

/** What the drone was told to do: the program queue, an arranged exchange, a work assignment, surveillance. */
public final class DroneOrders {

    /** How far around the point it was sent to watch a surveillance drone reports contacts from. */
    public static final double WATCH_RADIUS = 48.0;

    private final ControllableDrone drone;
    /** The queued mission steps. */
    private DroneProgram program = DroneProgram.EMPTY;
    /**
     * Who a watching drone has already called in, so the same player standing in the same field is reported once
     * rather than every tick.
     */
    private final Set<UUID> seenContacts = new HashSet<>();
    /**
     * True on a mission that is trying to hide: no telemetry is kept, and the listing redacts it.
     */
    private boolean classified;
    /**
     * True if this drone is going to its destination to pick a crate up rather than put one down.
     */
    private boolean collecting;
    /**
     * The exchange this drone is flying for, if any, and the station that sent it.
     */
    @Nullable
    private UUID exchangeId;
    @Nullable
    private String stationCode;
    /**
     * What this drone is doing for a construction or salvage job, or null if it is not on one.
     */
    @Nullable
    private WorkAssignment assignment;

    /** The {@code WorkBase} this drone belongs to; null = none. */
    @Nullable
    private UUID base;
    /** {@link WorkAssignment#lane}. */
    private int lane;

    public DroneOrders(ControllableDrone drone) {
        this.drone = drone;
    }

    public DroneProgram getProgram() {
        return this.program;
    }

    /** Give this drone a queue to fly, and send it to the first step. */
    public void setProgram(DroneProgram program) {
        this.program = program == null ? DroneProgram.EMPTY : program;
        Vec3 first = this.program.destination(this.drone.route().getExfil());
        if (first != null) {
            this.drone.route().setDestination(first);
        }
    }

    /** Step the queue on and take the next destination with it. */
    public void advanceTask() {
        this.program = this.program.advanced();
        this.seenContacts.clear();
        this.drone.route().setDestination(this.program.destination(this.drone.route().getExfil()));
    }

    public void abandonProgram(String reason) {
        this.program = this.program.abandoned();
        this.drone.recordEvent(WFEventType.MISSION_COMPLETE, "program abandoned: " + reason);
    }

    public boolean isClassified() {
        return this.classified;
    }

    public boolean isCollecting() {
        return this.collecting;
    }

    @Nullable
    public UUID getExchangeId() {
        return this.exchangeId;
    }

    @Nullable
    public String getStationCode() {
        return this.stationCode;
    }

    /**
     * Fly this as part of an arranged exchange: no telemetry, a dogleg out and back, and either dropping or
     * collecting at the far end.
     *
     * @param approach staging waypoints to fly before the destination
     * @param egress staging waypoints to fly after the drop, installed when the cargo changes hands
     */
    public void setExchange(@Nullable UUID exchangeId, @Nullable String stationCode, boolean classified,
                            boolean collecting, List<Vec3> approach, List<Vec3> egress) {
        this.exchangeId = exchangeId;
        this.stationCode = stationCode;
        this.classified = classified;
        this.collecting = collecting;
        this.drone.route().setLegs(approach, egress);
    }

    /**
     * Abandon the exchange and go home with whatever is aboard.
     */
    public void abortExchange() {
        this.exchangeId = null;
        this.drone.route().setDestination(null);
        this.drone.route().beginEgress();
    }

    @Nullable
    public WorkAssignment assignment() {
        return this.assignment;
    }

    public void setAssignment(@Nullable WorkAssignment assignment) {
        this.assignment = assignment == null ? null : assignment.withLane(this.lane);
    }

    public int lane() {
        return this.lane;
    }

    public void setLane(int lane) {
        this.lane = lane;
        this.setAssignment(this.assignment);
    }

    @Nullable
    public UUID base() {
        return this.base;
    }

    public void setBase(@Nullable UUID base) {
        this.base = base;
    }

    /**
     * @return false if anyone is standing near the drop point.
     */
    public boolean dropZoneClear(ServerLevel level) {
        Vec3 destination = this.drone.route().getDestination();
        if (!this.classified || destination == null) {
            return true;
        }
        Ground ground = Ground.of(level);
        double radiusSqr = ExchangeManager.WATCH_RADIUS * ExchangeManager.WATCH_RADIUS;
        for (Player player : level.players()) {
            if (player.isSpectator() || player.isDeadOrDying()) {
                continue;
            }
            if (ground.distanceSq(destination, player.position()) <= radiusSqr) {
                return false;
            }
        }
        return true;
    }

    /**
     * @return everyone who has come into view of a watching drone since the last time it looked.
     */
    public List<String> sweepForContacts(ServerLevel level) {
        Vec3 destination = this.drone.route().getDestination();
        if (this.drone.flight().getDroneState() != DroneState.SURVEIL || destination == null) {
            if (!this.seenContacts.isEmpty()) {
                this.seenContacts.clear();
            }
            return List.of();
        }
        Ground ground = Ground.of(level);
        double radiusSqr = WATCH_RADIUS * WATCH_RADIUS;
        List<String> fresh = null;
        for (Player player : level.players()) {
            if (player.isSpectator() || player.isDeadOrDying()) {
                continue;
            }
            if (ground.distanceSq(destination, player.position()) > radiusSqr) {
                continue;
            }
            if (this.seenContacts.add(player.getUUID())) {
                if (fresh == null) {
                    fresh = new ArrayList<>(2);
                }
                fresh.add(player.getGameProfile().getName());
            }
        }
        return fresh == null ? List.of() : fresh;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putBoolean("Classified", this.classified);
        tag.putBoolean("Collecting", this.collecting);
        if (this.exchangeId != null) {
            Nbt.putUUID(tag, "Exchange", this.exchangeId);
        }
        if (this.stationCode != null) {
            tag.putString("Station", this.stationCode);
        }
        tag.putInt("Lane", this.lane);
        if (this.base != null) {
            Nbt.putUUID(tag, "Base", this.base);
        }
        if (this.assignment != null) {
            tag.put("Work", this.assignment.save());
        }
        if (!this.program.isEmpty()) {
            tag.put("Program", this.program.save());
        }
        return tag;
    }

    public void load(CompoundTag tag) {
        this.classified = Nbt.getBoolean(tag, "Classified");
        this.collecting = Nbt.getBoolean(tag, "Collecting");
        this.exchangeId = Nbt.hasUUID(tag, "Exchange") ? Nbt.getUUID(tag, "Exchange") : null;
        this.stationCode = Nbt.contains(tag, "Station") ? Nbt.getString(tag, "Station") : null;
        this.lane = Nbt.getInt(tag, "Lane");
        this.base = Nbt.hasUUID(tag, "Base") ? Nbt.getUUID(tag, "Base") : null;
        this.assignment = Nbt.contains(tag, "Work") ? WorkAssignment.load(Nbt.getCompound(tag, "Work")) : null;
        this.program = Nbt.contains(tag, "Program") ? DroneProgram.load(Nbt.getCompound(tag, "Program")) : DroneProgram.EMPTY;
    }
}
