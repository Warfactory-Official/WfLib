package com.wf.wflib.drone.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import com.wf.wflib.cam.api.CameraSpec;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import com.wf.wflib.geom.api.flight.FlightAttitude;
import com.wf.wflib.work.api.WorkAssignment;
import com.wf.wflib.platform.nbt.Nbt;

/** A drone flying over unloaded terrain: the same idea as {@code SimMissile}, but it keeps running the real AI. */
public final class SimDrone implements DroneCarrier {

    public UUID id;
    public Vec3 pos = Vec3.ZERO;
    public Vec3 velocity = Vec3.ZERO;
    public float yaw;
    /** The airframe's lean and throttle. */
    public FlightAttitude attitude = FlightAttitude.LEVEL;
    public DroneState state = DroneState.TRANSIT;
    public int stateTicks;
    @Nullable
    public Vec3 destination;
    public Vec3 exfil = Vec3.ZERO;
    public double charge;
    public double capacity;
    /** The altitude held while offloaded. */
    public double simY;
    public long squadId;
    public boolean leader;
    /**
     * The queued mission steps, carried across the off-world boundary intact so a drone that offloads mid-program
     * picks up exactly where it left off when it comes back.
     */
    public DroneProgram program = DroneProgram.EMPTY;
    public ResourceLocation formationId = Formations.DEFAULT;
    public double formationSpacing = Formation.DEFAULT_SPACING;
    public ResourceLocation coordinationId = CoordinationModels.DEFAULT;
    public int squadSize = 1;
    /** The work job this drone was on when it offloaded. */
    @Nullable
    public WorkAssignment assignment;
    public double cruiseSpeed = DroneFlight.DEFAULT_CRUISE_SPEED;
    public double cruiseAltitude = DroneFlight.DEFAULT_CRUISE_ALTITUDE;
    public double climbRate = DroneFlight.DEFAULT_CLIMB_RATE;
    public ResourceLocation modelId = DroneModels.DEFAULT;
    /** The camera head bolted on, or null for none. */
    @Nullable
    public CameraSpec camera;
    /** The slung crate's saved contents, or null if the drone flew empty. */
    @Nullable
    public CompoundTag cargo;
    /**
     * Warhead still slung under a strike drone, by registered id, or null
     */
    @Nullable
    public ResourceLocation payloadId;
    /** {@link DroneHold#charge}. */
    @Nullable
    public CompoundTag chargeItem;
    /** {@link DroneEntity#stock}. */
    @Nullable
    public CompoundTag stock;
    /** The mine rack, carried whole so an off-world minelayer comes back with exactly the rack it left with. */
    public MineLoad mines;
    public double releaseSpeed = DroneFlight.DEFAULT_RELEASE_SPEED;
    public long lastGameTime;
    @Nullable
    public UUID teamId;
    @Nullable
    public UUID operatorId;
    @Nullable
    public String callsign;

    public static SimDrone fromEntity(DroneEntity drone, @Nullable CompoundTag cargo) {
        SimDrone sd = new SimDrone();
        sd.id = drone.getUUID();
        sd.pos = drone.position();
        sd.velocity = drone.getDeltaMovement();
        sd.yaw = drone.headingRadians();
        sd.attitude = drone.flight().getAttitude();
        sd.state = drone.flight().getDroneState();
        sd.destination = drone.route().getDestination();
        sd.exfil = drone.route().getExfil();
        sd.charge = drone.battery().charge();
        sd.capacity = drone.battery().capacity();
        sd.simY = drone.getY();
        sd.squadId = drone.squadId();
        sd.leader = drone.leader();
        sd.program = drone.orders().getProgram();
        sd.formationId = drone.formationId();
        sd.formationSpacing = drone.formationSpacing();
        sd.coordinationId = drone.coordinationId();
        sd.squadSize = drone.squad().squadSize();
        sd.assignment = drone.orders().assignment();
        sd.cruiseSpeed = drone.flight().getCruiseSpeed();
        sd.cruiseAltitude = drone.flight().getCruiseAltitude();
        sd.climbRate = drone.flight().getClimbRate();
        sd.modelId = drone.getModelId();
        sd.camera = drone.cameraSpec();
        sd.cargo = cargo;
        sd.payloadId = drone.hold().getPayloadId();
        sd.chargeItem = drone.hold().charge();
        sd.stock = drone.stock();
        sd.mines = drone.hold().getMines();
        sd.releaseSpeed = drone.flight().getReleaseSpeed();
        sd.lastGameTime = drone.level().getGameTime();
        sd.teamId = drone.getTeamId();
        sd.operatorId = drone.getOperatorId();
        sd.callsign = drone.callsign().equals(drone.getModelId().getPath()) ? null : drone.callsign();
        return sd;
    }

    /**
     * Rebuild the real entity (and its crate) at {@code spawnPos}.
     */
    public DroneEntity toEntity(ServerLevel level, Vec3 spawnPos) {
        DroneEntity drone = new DroneEntity(level, spawnPos);
        drone.setUUID(this.id);
        drone.setModelId(this.modelId);
        drone.setCameraSpec(this.camera);
        drone.setTeamId(this.teamId);
        drone.setOperatorId(this.operatorId);
        drone.setCallsign(this.callsign);
        drone.route().setDestination(this.destination);
        drone.route().setExfil(this.exfil);
        drone.flight().setCruiseSpeed(this.cruiseSpeed);
        drone.flight().setCruiseAltitude(this.cruiseAltitude);
        drone.battery().setCapacity(this.capacity);
        drone.battery().setCharge(this.charge);
        drone.squad().setSquad(this.squadId, this.leader, this.formationId);
        drone.squad().setFormationSpacing(this.formationSpacing);
        drone.squad().setCoordinationId(this.coordinationId);
        drone.squad().setSquadSize(this.squadSize);
        drone.orders().setAssignment(this.assignment);
        drone.orders().setProgram(this.program);
        drone.hold().setPayload(this.payloadId);
        if (this.chargeItem != null) {
            drone.hold().setCharge(this.chargeItem);
        }
        drone.setStock(this.stock);
        drone.hold().setMines(this.mines);
        drone.flight().setReleaseSpeed(this.releaseSpeed);
        drone.flight().setState(this.state);
        drone.setHeadingRadians(this.yaw);
        drone.flight().setAttitude(this.attitude);
        drone.setDeltaMovement(this.velocity);
        if (this.cargo != null) {
            drone.hold().loadCargo(this.cargo);
        }
        return drone;
    }

    @Override
    public UUID droneId() {
        return this.id;
    }

    @Override
    public Vec3 position() {
        return this.pos;
    }

    @Override
    public long squadId() {
        return this.squadId;
    }

    @Override
    public boolean leader() {
        return this.leader;
    }

    @Override
    public void promote() {
        this.leader = true;
    }

    @Override
    public ResourceLocation formationId() {
        return this.formationId;
    }

    @Override
    public double formationSpacing() {
        return this.formationSpacing;
    }

    @Override
    public ResourceLocation coordinationId() {
        return this.coordinationId;
    }

    @Override
    public boolean carrierAlive() {
        return true;
    }

    @Override
    public DroneSnapshot snapshot(ServerLevel level, long gameTime) {
        double groundY = this.simY - this.cruiseAltitude;
        double destGroundY = this.destination != null ? this.destination.y : groundY;
        return new DroneSnapshot(this.id, true, this.pos, this.velocity, this.yaw,
                this.attitude, DroneModels.airframe(this.modelId), DroneNav.NONE, this.state,
                this.stateTicks,
                this.destination, null, this.program, this.exfil,
                this.cargo != null, this.payloadId != null, this.mines, false, true, List.of(),
                this.charge, this.capacity, PowerProfile.DEFAULT,
                this.cruiseSpeed, this.cruiseAltitude, this.climbRate, this.releaseSpeed,
                groundY, destGroundY, this.squadId, this.leader, this.squadSize, this.assignment,
                gameTime,
                this.id.getLeastSignificantBits());
    }

    @Override
    public void apply(ServerLevel level, DronePlan plan) {
        for (DroneAction action : plan.actions()) {
            if (action instanceof DroneAction.CompleteMission) {
                this.destination = null;
            } else if (action instanceof DroneAction.Retarget retarget) {
                this.destination = retarget.destination();
            } else if (action instanceof DroneAction.AdvanceTask) {
                this.program = this.program.advanced();
                this.destination = this.program.destination(this.exfil);
            } else if (action instanceof DroneAction.AbortProgram) {
                this.program = this.program.abandoned();
            }
        }
        if (plan.nextState() != null && plan.nextState() != this.state) {
            this.state = plan.nextState();
            this.stateTicks = 0;
        }
        this.yaw = plan.yaw();
        this.attitude = plan.attitude();
        this.advance(level, plan.velocity());
    }

    @Override
    public void coast(ServerLevel level) {
        this.advance(level, DroneBrain.coast(this.velocity));
    }

    private void advance(ServerLevel level, Vec3 velocity) {
        Vec3 to = this.pos.add(velocity);
        Turn turn = Ground.of(level).leaving(this.pos.x, this.pos.z, to.x, to.z);
        this.pos = turn.point(to);
        this.velocity = turn.direction(velocity);
        this.yaw = turn.heading(this.yaw);
        this.attitude = this.attitude.turned(turn);
        this.simY = this.pos.y;
        this.stateTicks++;
        boolean loaded = this.cargo != null || this.payloadId != null || this.mines != null;
        this.charge = Math.max(0.0, this.charge - PowerProfile.DEFAULT.drain(this.state,
                this.attitude.throttle(), PowerProfile.DEFAULT.massFactor(loaded),
                velocity.horizontalDistance()));
        this.lastGameTime = level.getGameTime();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "Id", id);
        putVec(tag, "Pos", pos);
        putVec(tag, "Vel", velocity);
        tag.putFloat("Yaw", yaw);
        tag.putDouble("TiltX", attitude.tiltX());
        tag.putDouble("TiltZ", attitude.tiltZ());
        tag.putDouble("Throttle", attitude.throttle());
        tag.putString("State", state.name());
        tag.putInt("StateTicks", stateTicks);
        if (destination != null) {
            putVec(tag, "Dest", destination);
        }
        putVec(tag, "Exfil", exfil);
        tag.putDouble("Charge", charge);
        tag.putDouble("Capacity", capacity);
        tag.putDouble("SimY", simY);
        tag.putLong("SquadId", squadId);
        tag.putBoolean("Leader", leader);
        tag.putString("Formation", formationId.toString());
        tag.putDouble("FormationSpacing", formationSpacing);
        tag.putString("Coordination", coordinationId.toString());
        tag.putInt("SquadSize", squadSize);
        if (assignment != null) {
            tag.put("Work", assignment.save());
        }
        tag.putDouble("CruiseSpeed", cruiseSpeed);
        tag.putDouble("CruiseAltitude", cruiseAltitude);
        tag.putDouble("ClimbRate", climbRate);
        tag.putString("ModelId", modelId.toString());
        tag.putByte("Camera", DroneEntity.cameraFitByte(camera));
        if (cargo != null) {
            tag.put("Cargo", cargo);
        }
        if (mines != null) {
            tag.put("Mines", mines.save());
        }
        if (payloadId != null) {
            tag.putString("Payload", payloadId.toString());
        }
        if (chargeItem != null) {
            tag.put("ChargeItem", chargeItem);
        }
        if (stock != null) {
            tag.put("Stock", stock);
        }
        tag.putDouble("ReleaseSpeed", releaseSpeed);
        tag.putLong("LastGameTime", lastGameTime);
        if (teamId != null) {
            Nbt.putUUID(tag, "TeamId", teamId);
        }
        if (operatorId != null) {
            Nbt.putUUID(tag, "Operator", operatorId);
        }
        if (callsign != null) {
            tag.putString("Callsign", callsign);
        }
        if (!program.isEmpty()) {
            tag.put("Program", program.save());
        }
        return tag;
    }

    public static SimDrone load(CompoundTag tag) {
        SimDrone sd = new SimDrone();
        sd.id = Nbt.getUUID(tag, "Id");
        sd.pos = getVec(tag, "Pos");
        sd.velocity = getVec(tag, "Vel");
        sd.yaw = Nbt.getFloat(tag, "Yaw");
        sd.attitude = Nbt.contains(tag, "Throttle")
                ? new FlightAttitude(Nbt.getDouble(tag, "TiltX"), Nbt.getDouble(tag, "TiltZ"), Nbt.getDouble(tag, "Throttle"))
                : FlightAttitude.LEVEL;
        try {
            sd.state = DroneState.valueOf(Nbt.getString(tag, "State"));
        } catch (IllegalArgumentException ignored) {
            sd.state = DroneState.TRANSIT;
        }
        sd.stateTicks = Nbt.getInt(tag, "StateTicks");
        if (Nbt.contains(tag, "DestX")) {
            sd.destination = getVec(tag, "Dest");
        }
        sd.exfil = getVec(tag, "Exfil");
        sd.charge = Nbt.getDouble(tag, "Charge");
        sd.capacity = Math.max(1.0, Nbt.getDouble(tag, "Capacity"));
        sd.simY = Nbt.getDouble(tag, "SimY");
        sd.squadId = Nbt.getLong(tag, "SquadId");
        sd.leader = Nbt.getBoolean(tag, "Leader");
        sd.formationId = Formations.parse(Nbt.getString(tag, "Formation"));
        sd.formationSpacing = Nbt.contains(tag, "FormationSpacing")
                ? Formation.clampSpacing(Nbt.getDouble(tag, "FormationSpacing")) : Formation.DEFAULT_SPACING;
        sd.coordinationId = Nbt.contains(tag, "Coordination")
                ? CoordinationModels.parse(Nbt.getString(tag, "Coordination")) : CoordinationModels.LEGACY;
        sd.squadSize = Math.max(1, Nbt.getInt(tag, "SquadSize"));
        sd.assignment = Nbt.contains(tag, "Work")
                ? WorkAssignment.load(Nbt.getCompound(tag, "Work")) : null;
        sd.cruiseSpeed = Nbt.getDouble(tag, "CruiseSpeed");
        sd.cruiseAltitude = Nbt.getDouble(tag, "CruiseAltitude");
        sd.climbRate = Nbt.getDouble(tag, "ClimbRate");
        sd.modelId = DroneModels.parse(Nbt.getString(tag, "ModelId"));
        sd.camera = Nbt.contains(tag, "Camera") ? DroneEntity.cameraFitOf(Nbt.getByte(tag, "Camera")) : null;
        if (Nbt.contains(tag, "Cargo")) {
            sd.cargo = Nbt.getCompound(tag, "Cargo");
        }
        if (Nbt.contains(tag, "Payload")) {
            sd.payloadId = Warheads.parse(Nbt.getString(tag, "Payload"));
        }
        sd.chargeItem = Nbt.contains(tag, "ChargeItem") ? Nbt.getCompound(tag, "ChargeItem") : null;
        sd.stock = Nbt.contains(tag, "Stock") ? Nbt.getCompound(tag, "Stock") : null;
        if (Nbt.contains(tag, "Mines")) {
            sd.mines = MineLoad.load(Nbt.getCompound(tag, "Mines"));
        }
        sd.teamId = Nbt.hasUUID(tag, "TeamId") ? Nbt.getUUID(tag, "TeamId") : null;
        sd.operatorId = Nbt.hasUUID(tag, "Operator") ? Nbt.getUUID(tag, "Operator") : null;
        sd.callsign = Nbt.contains(tag, "Callsign") ? Nbt.getString(tag, "Callsign") : null;
        sd.releaseSpeed = Nbt.contains(tag, "ReleaseSpeed")
                ? Nbt.getDouble(tag, "ReleaseSpeed") : DroneFlight.DEFAULT_RELEASE_SPEED;
        sd.lastGameTime = Nbt.getLong(tag, "LastGameTime");
        sd.program = Nbt.contains(tag, "Program") ? DroneProgram.load(Nbt.getCompound(tag, "Program")) : DroneProgram.EMPTY;
        return sd;
    }

    private static void putVec(CompoundTag tag, String key, Vec3 v) {
        tag.putDouble(key + "X", v.x);
        tag.putDouble(key + "Y", v.y);
        tag.putDouble(key + "Z", v.z);
    }

    private static Vec3 getVec(CompoundTag tag, String key) {
        return new Vec3(Nbt.getDouble(tag, key + "X"), Nbt.getDouble(tag, key + "Y"), Nbt.getDouble(tag, key + "Z"));
    }
}
