package com.wf.wflib.drone.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.build.api.BuildJobs;
import com.wf.wflib.work.api.WorkAssignment;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.drone.ai.PowerPolicy;
import com.wf.wflib.drone.exchange.Obfuscation;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.util.Mth;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.drone.DroneLaunchQueue;
import com.wf.wflib.recon.api.ReconOwners;
import java.security.SecureRandom;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import com.wf.wflib.platform.nbt.Nbt;

/** A delivery order: what to fly, where to, where back, and how many. */
public final class DroneMission {

    /** Default gap between launches, in ticks. */
    public static final int DEFAULT_LAUNCH_INTERVAL = 20;
    /** The range a configured interval is held to, applied where it enters the system. */
    public static final int MAX_LAUNCH_INTERVAL = 1200;
    public static final int MAX_COUNT = 64;

    public ResourceLocation modelId = DroneModels.DEFAULT;
    public Vec3 destination = Vec3.ZERO;
    /**
     * Where the drones return to. Defaults to the dispatch point when left null.
     */
    @Nullable
    public Vec3 exfil;
    public int count = 1;
    public ResourceLocation formationId = Formations.DEFAULT;
    /** How far apart the flight holds its slots, in blocks. */
    public double formationSpacing = Formation.DEFAULT_SPACING;
    /**
     * Which architecture the flight holds its shape with: what the slots are measured <em>against</em>, as opposed
     * to where the slots are.
     */
    public ResourceLocation coordinationId = CoordinationModels.DEFAULT;
    /** Ticks between one drone leaving the pad and the next, or 0 to put the whole flight up at once. */
    public int launchInterval = DEFAULT_LAUNCH_INTERVAL;
    public double cruiseSpeed = DroneFlight.DEFAULT_CRUISE_SPEED;
    public double cruiseAltitude = DroneFlight.DEFAULT_CRUISE_ALTITUDE;
    public double batteryCapacity = DroneBattery.DEFAULT_CAPACITY;
    /** Warhead to sling under each drone, by registered id. */
    @Nullable
    public ResourceLocation payloadId;
    /** The rack of mines to sling under each drone, or null for a mission that lays none. */
    @Nullable
    public MineLoad mines;
    public double releaseSpeed = DroneFlight.DEFAULT_RELEASE_SPEED;
    /**
     * How hard this delivery tries to hide where it came from.
     */
    public ExchangeMode mode = ExchangeMode.DIRECT;
    /** The station being traded with, for a handshake. */
    @Nullable
    public String recipientCode;
    /** The queued mission steps. */
    public DroneProgram program = DroneProgram.EMPTY;

    /** Staging waypoints flown before the destination, and after the drop. */
    public List<Vec3> approachLegs = List.of();
    public List<Vec3> egressLegs = List.of();
    /**
     * True if this drone is going to pick a crate up rather than put one down.
     */
    public boolean collecting;
    @Nullable
    public UUID exchangeId;
    @Nullable
    public String stationCode;
    /** The construction or salvage job this flight is being sent to work, or null for an ordinary mission. */
    @Nullable
    public UUID jobId;
    /** Every drone starts on the origin itself; needs a {@link #launchInterval} that clears it. Not on the wire. */
    public boolean oneDeck;
    /** {@link DroneEntity#stock} per drone, launch order; drones past the end have none. Not on the wire. */
    public List<CompoundTag> stock = List.of();
    /** {@link DroneHold#setCharge} of every drone. Not on the wire. */
    @Nullable
    public CompoundTag charge;
    /** {@link DroneEntity#setOperatorId}; not on the wire. */
    @Nullable
    public UUID operator;

    /**
     * @return true if this mission drops an explosive rather than a crate.
     */
    public boolean isStrike() {
        return payloadId != null;
    }

    /**
     * @return true if this mission sows a minefield rather than dropping a warhead or a crate.
     */
    public boolean isMinelay() {
        return mines != null;
    }

    /** Serialise for the wire. */
    public void write(FriendlyByteBuf b) {
        b.writeResourceLocation(modelId);
        b.writeEnum(mode);
        b.writeUtf(recipientCode == null ? "" : recipientCode, StationCode.LENGTH);
        if (!mode.resolvesDestination()) {
            b.writeDouble(destination.x);
            b.writeDouble(destination.y);
            b.writeDouble(destination.z);
        }
        b.writeBoolean(exfil != null);
        if (exfil != null) {
            b.writeDouble(exfil.x);
            b.writeDouble(exfil.y);
            b.writeDouble(exfil.z);
        }
        b.writeVarInt(count);
        b.writeResourceLocation(formationId);
        b.writeDouble(formationSpacing);
        b.writeResourceLocation(coordinationId);
        b.writeVarInt(launchInterval);
        b.writeDouble(cruiseSpeed);
        b.writeDouble(cruiseAltitude);
        b.writeDouble(batteryCapacity);
        b.writeBoolean(payloadId != null);
        if (payloadId != null) {
            b.writeResourceLocation(payloadId);
        }
        b.writeBoolean(mines != null);
        if (mines != null) {
            mines.write(b);
        }
        b.writeDouble(releaseSpeed);
        program.write(b);
    }

    public static DroneMission read(FriendlyByteBuf b) {
        DroneMission m = new DroneMission();
        m.modelId = DroneModels.parse(b.readResourceLocation().toString());
        m.mode = b.readEnum(ExchangeMode.class);
        String code = StationCode.normalise(b.readUtf(StationCode.LENGTH));
        m.recipientCode = StationCode.valid(code) ? code : null;
        m.destination = m.mode.resolvesDestination()
                ? Vec3.ZERO : new Vec3(b.readDouble(), b.readDouble(), b.readDouble());
        m.exfil = b.readBoolean() ? new Vec3(b.readDouble(), b.readDouble(), b.readDouble()) : null;
        m.count = b.readVarInt();
        m.formationId = Formations.parse(b.readResourceLocation().toString());
        m.formationSpacing = Formation.clampSpacing(b.readDouble());
        m.coordinationId = CoordinationModels.parse(b.readResourceLocation().toString());
        m.launchInterval = clampInterval(b.readVarInt());
        m.cruiseSpeed = b.readDouble();
        m.cruiseAltitude = b.readDouble();
        m.batteryCapacity = b.readDouble();
        m.payloadId = b.readBoolean() ? Warheads.parse(b.readResourceLocation().toString()) : null;
        m.mines = b.readBoolean() ? MineLoad.read(b) : null;
        m.releaseSpeed = b.readDouble();
        m.program = DroneProgram.read(b);
        return m;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("ModelId", modelId.toString());
        tag.putDouble("DestX", destination.x);
        tag.putDouble("DestY", destination.y);
        tag.putDouble("DestZ", destination.z);
        if (exfil != null) {
            tag.putDouble("ExfilX", exfil.x);
            tag.putDouble("ExfilY", exfil.y);
            tag.putDouble("ExfilZ", exfil.z);
        }
        tag.putInt("Count", count);
        tag.putString("Formation", formationId.toString());
        tag.putDouble("FormationSpacing", formationSpacing);
        tag.putString("Coordination", coordinationId.toString());
        tag.putInt("LaunchInterval", launchInterval);
        tag.putDouble("CruiseSpeed", cruiseSpeed);
        tag.putDouble("CruiseAltitude", cruiseAltitude);
        tag.putDouble("BatteryCapacity", batteryCapacity);
        if (payloadId != null) {
            tag.putString("Payload", payloadId.toString());
        }
        if (mines != null) {
            tag.put("Mines", mines.save());
        }
        tag.putDouble("ReleaseSpeed", releaseSpeed);
        tag.putString("Mode", mode.name());
        if (recipientCode != null) {
            tag.putString("Recipient", recipientCode);
        }
        if (!program.isEmpty()) {
            tag.put("Program", program.save());
        }
        putLegs(tag, "ApproachLegs", approachLegs);
        putLegs(tag, "EgressLegs", egressLegs);
        if (collecting) {
            tag.putBoolean("Collecting", true);
        }
        if (exchangeId != null) {
            Nbt.putUUID(tag, "ExchangeId", exchangeId);
        }
        if (stationCode != null) {
            tag.putString("StationCode", stationCode);
        }
        if (jobId != null) {
            Nbt.putUUID(tag, "JobId", jobId);
        }
        if (operator != null) {
            Nbt.putUUID(tag, "Operator", operator);
        }
        if (oneDeck) {
            tag.putBoolean("OneDeck", true);
        }
        if (!stock.isEmpty()) {
            ListTag list = new ListTag();
            list.addAll(stock);
            tag.put("Stock", list);
        }
        if (charge != null) {
            tag.put("Charge", charge);
        }
        return tag;
    }

    private static void putLegs(CompoundTag tag, String key, List<Vec3> legs) {
        if (legs.isEmpty()) {
            return;
        }
        ListTag list = new ListTag();
        for (Vec3 leg : legs) {
            CompoundTag one = new CompoundTag();
            one.putDouble("X", leg.x);
            one.putDouble("Y", leg.y);
            one.putDouble("Z", leg.z);
            list.add(one);
        }
        tag.put(key, list);
    }

    private static List<Vec3> readLegs(CompoundTag tag, String key) {
        if (!Nbt.contains(tag, key)) {
            return List.of();
        }
        ListTag list = Nbt.getList(tag, key, Tag.TAG_COMPOUND);
        List<Vec3> legs = new ArrayList<>(list.size());
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = Nbt.getCompound(list, i);
            legs.add(new Vec3(Nbt.getDouble(one, "X"), Nbt.getDouble(one, "Y"), Nbt.getDouble(one, "Z")));
        }
        return List.copyOf(legs);
    }

    public static DroneMission load(CompoundTag tag) {
        DroneMission m = new DroneMission();
        m.modelId = DroneModels.parse(Nbt.getString(tag, "ModelId"));
        m.destination = new Vec3(Nbt.getDouble(tag, "DestX"), Nbt.getDouble(tag, "DestY"), Nbt.getDouble(tag, "DestZ"));
        if (Nbt.contains(tag, "ExfilX")) {
            m.exfil = new Vec3(Nbt.getDouble(tag, "ExfilX"), Nbt.getDouble(tag, "ExfilY"), Nbt.getDouble(tag, "ExfilZ"));
        }
        m.count = Math.max(1, Nbt.getInt(tag, "Count"));
        m.formationId = Formations.parse(Nbt.getString(tag, "Formation"));
        m.formationSpacing = Nbt.contains(tag, "FormationSpacing")
                ? Formation.clampSpacing(Nbt.getDouble(tag, "FormationSpacing")) : Formation.DEFAULT_SPACING;
        m.coordinationId = Nbt.contains(tag, "Coordination")
                ? CoordinationModels.parse(Nbt.getString(tag, "Coordination")) : CoordinationModels.LEGACY;
        m.launchInterval = Nbt.contains(tag, "LaunchInterval") ? clampInterval(Nbt.getInt(tag, "LaunchInterval")) : 0;
        m.cruiseSpeed = Nbt.contains(tag, "CruiseSpeed") ? Nbt.getDouble(tag, "CruiseSpeed") : DroneFlight.DEFAULT_CRUISE_SPEED;
        m.cruiseAltitude = Nbt.contains(tag, "CruiseAltitude")
                ? Nbt.getDouble(tag, "CruiseAltitude") : DroneFlight.DEFAULT_CRUISE_ALTITUDE;
        m.batteryCapacity = Nbt.contains(tag, "BatteryCapacity")
                ? Nbt.getDouble(tag, "BatteryCapacity") : DroneBattery.DEFAULT_CAPACITY;
        if (Nbt.contains(tag, "Payload")) {
            m.payloadId = Warheads.parse(Nbt.getString(tag, "Payload"));
        }
        if (Nbt.contains(tag, "Mines")) {
            m.mines = MineLoad.load(Nbt.getCompound(tag, "Mines"));
        }
        m.releaseSpeed = Nbt.contains(tag, "ReleaseSpeed")
                ? Nbt.getDouble(tag, "ReleaseSpeed") : DroneFlight.DEFAULT_RELEASE_SPEED;
        m.mode = ExchangeMode.byName(Nbt.getString(tag, "Mode"));
        m.recipientCode = Nbt.contains(tag, "Recipient") ? Nbt.getString(tag, "Recipient") : null;
        m.program = Nbt.contains(tag, "Program") ? DroneProgram.load(Nbt.getCompound(tag, "Program")) : DroneProgram.EMPTY;
        m.approachLegs = readLegs(tag, "ApproachLegs");
        m.egressLegs = readLegs(tag, "EgressLegs");
        m.collecting = Nbt.getBoolean(tag, "Collecting");
        m.exchangeId = Nbt.hasUUID(tag, "ExchangeId") ? Nbt.getUUID(tag, "ExchangeId") : null;
        m.stationCode = Nbt.contains(tag, "StationCode") ? Nbt.getString(tag, "StationCode") : null;
        m.jobId = Nbt.hasUUID(tag, "JobId") ? Nbt.getUUID(tag, "JobId") : null;
        m.operator = Nbt.hasUUID(tag, "Operator") ? Nbt.getUUID(tag, "Operator") : null;
        m.oneDeck = Nbt.getBoolean(tag, "OneDeck");
        ListTag stock = Nbt.getList(tag, "Stock", Tag.TAG_COMPOUND);
        m.stock = IntStream.range(0, stock.size()).mapToObj(i -> Nbt.getCompound(stock, i)).toList();
        m.charge = Nbt.contains(tag, "Charge") ? Nbt.getCompound(tag, "Charge") : null;
        return m;
    }

    /**
     * @return the charge a single drone is short by for the outbound leg, or 0 if it can make it. A mission
     *      it cannot even reach the destination on is refused rather than launched to strand halfway.
     */
    public double shortfall(Ground ground, Vec3 origin, boolean hasCargo) {
        return PowerPolicy.shortfallForRoute(batteryCapacity, PowerProfile.DEFAULT, DroneModels.airframe(modelId),
                cruiseSpeed, outboundDistance(ground, origin), hasCargo);
    }

    public boolean canRoundTrip(Ground ground, Vec3 origin, boolean hasCargo) {
        return PowerPolicy.canRoundTripForRoute(batteryCapacity, PowerProfile.DEFAULT, DroneModels.airframe(modelId),
                cruiseSpeed, outboundDistance(ground, origin), returnDistance(ground, origin), hasCargo);
    }

    /**
     * @return how far the drone actually flies to reach the destination, following every staging waypoint.
     */
    public double outboundDistance(Ground ground, Vec3 origin) {
        Vec3 from = origin;
        double total = 0.0;
        for (Vec3 leg : approachLegs) {
            total += ground.distance(from, leg);
            from = leg;
        }
        if (!program.isEmpty()) {
            return total + program.routeLength(ground, from, exfilOr(origin));
        }
        return total + ground.distance(from, destination);
    }

    /**
     * @return how far the drone flies home, following the egress dogleg.
     */
    public double returnDistance(Ground ground, Vec3 origin) {
        Vec3 from = program.endsAt(destination, exfilOr(origin));
        double total = 0.0;
        for (Vec3 leg : egressLegs) {
            total += ground.distance(from, leg);
            from = leg;
        }
        return total + ground.distance(from, exfilOr(origin));
    }

    /** Draw the staging waypoints for this mission's mode. */
    public void planObfuscation(Ground ground, RandomGenerator rng, Vec3 origin) {
        if (mode == ExchangeMode.DIRECT) {
            approachLegs = List.of();
            egressLegs = List.of();
            return;
        }
        approachLegs = Obfuscation.approachLegs(ground, rng, origin, destination);
        egressLegs = Obfuscation.egressLegs(ground, rng, destination, exfilOr(origin));
    }

    public Vec3 exfilOr(Vec3 origin) {
        return exfil != null ? exfil : origin;
    }

    /**
     * Spawn and launch the drones.
     *
     * @param cargo optional cargo for the leader, as saved container contents. Non-null means "a crate,
     *      even if it is empty": no crate entity is created here or at any point in flight
     */
    public Result dispatch(ServerLevel level, Vec3 origin, @Nullable CompoundTag cargo) {
        Ground ground = Ground.of(level);
        if (!program.isEmpty()) {
            Vec3 first = program.destination(exfilOr(origin));
            if (first != null) {
                destination = first;
            }
        }
        if (approachLegs.isEmpty() && egressLegs.isEmpty() && mode != ExchangeMode.DIRECT) {
            planObfuscation(ground, OBFUSCATION_RNG, origin);
        }
        double missing = shortfall(ground, origin, cargo != null);
        if (missing > 0.0) {
            return new Result(List.of(), 0, mode.classified()
                    ? "not enough battery for this exchange"
                    : String.format("battery is %.0f charge short of the destination (%.0f blocks away)",
                            missing, ground.distance(origin, destination)));
        }

        int wanted = Mth.clamp(count, 1, MAX_COUNT);
        long squadId = wanted > 1 ? squadId(level) : 0L;
        List<DroneEntity> spawned = new ArrayList<>(wanted);

        spawned.add(spawn(level, origin, squadId, 0, wanted));
        if (launchInterval <= 0) {
            for (int i = 1; i < wanted; i++) {
                spawned.add(spawn(level, origin, squadId, i, wanted));
            }
        } else if (wanted > 1) {
            DroneLaunchQueue.get(level).enqueue(this, origin, squadId, wanted,
                    level.getGameTime() + launchInterval);
        }

        if (cargo != null) {
            spawned.get(0).hold().loadCargo(cargo);
        }
        return new Result(List.<ControllableDrone>copyOf(spawned), wanted, null);
    }

    /**
     * Put one drone of this mission on the ground and hand it over to the AI.
     *
     * @param index how far into the flight this drone is; 0 leads
     * @param total how many the mission ordered, which the drone has to know before the rest of them exist
     */
    public DroneEntity spawn(ServerLevel level, Vec3 origin, long squadId, int index, int total) {
        Vec3 at = oneDeck ? origin : origin.add((index % 2 == 0 ? -1 : 1) * ((index + 1) / 2) * DroneEntity.SPAWN_SPACING,
                0.0, 0.0);
        DroneEntity drone = new DroneEntity(level, at);
        drone.setTeamId(ReconOwners.owningAt(
                level, BlockPos.containing(origin)));
        drone.setModelId(modelId);
        drone.setOperatorId(operator);
        drone.route().setDestination(destination);
        drone.route().setExfil(exfilOr(origin));
        drone.flight().setCruiseSpeed(cruiseSpeed);
        drone.flight().setCruiseAltitude(cruiseAltitude);
        drone.battery().setCapacity(batteryCapacity);
        drone.battery().recharge(batteryCapacity);
        drone.squad().setSquad(squadId, index == 0, formationId);
        drone.squad().setFormationSpacing(formationSpacing);
        drone.squad().setCoordinationId(coordinationId);
        drone.squad().setSquadSize(total);
        drone.orders().setProgram(program);
        drone.orders().setExchange(exchangeId, stationCode, mode.classified(), collecting,
                approachLegs, egressLegs);
        if (jobId != null && WFSystems.enabled("build")) {
            drone.orders().setLane(index % WorkAssignment.LANES + 1);
            drone.orders().setAssignment(BuildJobs.joining(jobId, level));
        }
        if (payloadId != null) {
            drone.hold().setPayload(payloadId);
            drone.flight().setReleaseSpeed(releaseSpeed);
        }
        if (charge != null) {
            drone.hold().setCharge(charge);
            drone.flight().setReleaseSpeed(releaseSpeed);
        }
        if (index < stock.size()) {
            drone.setStock(stock.get(index));
        }
        if (mines != null) {
            drone.hold().setMines(mines);
            drone.flight().setReleaseSpeed(releaseSpeed);
        }
        level.addFreshEntity(drone);
        return drone;
    }

    /**
     * @return {@code interval} brought inside 0..{@link #MAX_LAUNCH_INTERVAL}.
     */
    public static int clampInterval(int interval) {
        return Math.max(0, Math.min(MAX_LAUNCH_INTERVAL, interval));
    }

    /** Staging bearings come from a cryptographic source, not the level's seeded random. */
    private static final SecureRandom OBFUSCATION_RNG = new SecureRandom();

    private static long squadId(ServerLevel level) {
        long id = level.getRandom().nextLong();
        return id != 0L ? id : 1L;
    }

    /**
     * @param drones the drones that exist <em>now</em>. With a staggered launch that is just the leader:
     *      the rest are still queued, so anything counting aircraft wants {@link #ordered} instead
     * @param ordered how many the mission asked for
     * @param error null on success, otherwise why the mission was refused
     */
    public record Result(List<ControllableDrone> drones, int ordered, @Nullable String error) {
        public boolean ok() {
            return error == null;
        }
    }
}
