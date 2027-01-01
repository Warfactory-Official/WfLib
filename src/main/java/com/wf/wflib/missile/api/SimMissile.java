package com.wf.wflib.missile.api;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.warhead.api.Warheads;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

public final class SimMissile {
    public UUID id;
    public Vec3 pos;
    public Vec3 target;
    /** Past {@link #target}, blocks; > 0 => flown over, its owner ends the record there. */
    public double overshoot;
    /** Never an entity: its owner applies the impact off the record. */
    public boolean simOnly;
    public double simY;
    public double speed;
    public long lastGameTime;
    // Reconstruction parameters (mirror MissileEntity flight state).
    public MissileEntity.CruiseMode cruiseMode = MissileEntity.CruiseMode.TERRAIN_FOLLOW;
    public double cruiseAltitude = 200.0;
    public double terrainClearance = 24.0;
    public float explosionOffset = 0.0f;
    public double maxTurnRate = 0.0;
    public ResourceLocation modelId = MissileModels.defaultId();
    public ResourceLocation detonationId = Warheads.defaultId();
    public ResourceLocation flightSoundId = null; // null = the default missile_flight loop
    public double flightSoundRange = MissileEntity.DEFAULT_FLIGHT_SOUND_RANGE;
    public float flightSoundBasePitch = 1.0f;
    public double flightSoundSpeedPitch = 0.0;
    public ResourceLocation ascentStageId = null;
    public ResourceLocation cruiseStageId = null;
    public ResourceLocation attackStageId = null;
    public int fragmentCount = MissileEntity.DEFAULT_FRAGMENT_COUNT;
    public int impactPreloadRadius = MissileEntity.DEFAULT_IMPACT_PRELOAD_RADIUS;
    public int splitDepth = 0;
    public long swarmId = 0L;
    public UUID controlId = null;
    public UUID teamId = null;
    // Interception.
    public Role role = Role.NORMAL;
    public UUID interceptTarget = null;
    public float interceptChance = MissileConfig.defaultInterceptChance();
    // Propulsion & fuel (carried so an offloaded missile keeps burning down and reconstructs correctly).
    public MissileEntity.FuelType fuelType = MissileEntity.FuelType.SOLID;
    public int fuel = MissileConfig.defaultFuelTicks();
    public int fuelCapacity = MissileConfig.defaultFuelTicks();
    public double acceleration = MissileEntity.DEFAULT_ACCELERATION;
    public double deceleration = MissileEntity.DEFAULT_DECELERATION;
    /** Radar cross-section against a reference of 1.0; see {@link MissileEntity#getRcs}. */
    public float rcs = 1.0f;
    public float evasion = 0.0f;
    public boolean commander = false;
    public Vec3 formationOffset = Vec3.ZERO;

    // approach side
    public Vec3 attackApproachDir = null;
    public AttackProfile attackProfile = AttackProfile.SPEED;
    public double approachJoinCap = MissileEntity.DEFAULT_APPROACH_JOIN_CAP;
    public final List<SimMissile> swarmMembers = new ArrayList<>();
    /** Entity NBT at offload; null = synthetic record (orbital drop, sim interceptor), built from the fields. */
    @Nullable
    public CompoundTag body;
    /** Position before this tick's advance; transient. */
    public Vec3 prevPos;

    /** From the coordinates of {@link #body} to those of {@link #pos}. */
    private Turn turned = Turn.NONE;

    /** @param to in the coordinates of {@link #pos}; past an edge => onto the ground there */
    void moveTo(Ground ground, Vec3 to) {
        Turn turn = ground.leaving(this.pos.x, this.pos.z, to.x, to.z);
        this.pos = turn.point(to);
        if (turn.isNone()) {
            return;
        }
        this.prevPos = this.prevPos == null ? null : turn.point(this.prevPos);
        this.turned = this.turned.then(turn);
        for (SimMissile member : this.swarmMembers) {
            member.formationOffset = turn.direction(member.formationOffset);
            member.turned = member.turned.then(turn);
        }
    }

    /** Flies with {@code lead} from here on, at the offset it has now. */
    void join(Ground ground, SimMissile lead) {
        this.turned = ground.view(lead.pos.x, lead.pos.z, this.pos.x, this.pos.z);
        this.formationOffset = this.turned.point(this.pos).subtract(lead.pos);
        lead.swarmMembers.add(this);
    }

    public static SimMissile fromEntity(MissileEntity m) {
        SimMissile sm = new SimMissile();
        sm.id = m.getUUID();
        sm.pos = m.position();
        sm.target = m.flight().getTarget();
        sm.simY = m.getY();
        sm.speed = m.flight().getCruiseSpeed();
        sm.lastGameTime = m.level().getGameTime();
        sm.cruiseMode = m.flight().getCruiseMode();
        sm.cruiseAltitude = m.flight().getCruiseAltitude();
        sm.terrainClearance = m.flight().getTerrainClearance();
        sm.explosionOffset = m.fuze().getExplosionOffset();
        sm.maxTurnRate = m.flight().getMaxTurnRate();
        sm.modelId = m.getModelId();
        sm.detonationId = m.fuze().getDetonationId();
        sm.flightSoundId = m.getFlightSoundId();
        sm.flightSoundRange = m.getFlightSoundRange();
        sm.flightSoundBasePitch = m.getFlightSoundBasePitch();
        sm.flightSoundSpeedPitch = m.getFlightSoundSpeedPitch();
        sm.ascentStageId = m.flight().getAscentStageId();
        sm.cruiseStageId = m.flight().getCruiseStageId();
        sm.attackStageId = m.flight().getAttackStageId();
        sm.fragmentCount = m.getFragmentCount();
        sm.impactPreloadRadius = m.fuze().getImpactPreloadRadius();
        sm.splitDepth = m.swarm().getSplitDepth();
        sm.swarmId = m.swarm().getSwarmId();
        sm.controlId = m.getControlId();
        sm.teamId = m.getTeamId();
        sm.interceptChance = m.interceptor().getChance();
        sm.fuelType = m.motor().getFuelType();
        sm.fuel = m.motor().getFuel();
        sm.fuelCapacity = m.motor().getFuelCapacity();
        sm.acceleration = m.motor().getAcceleration();
        sm.deceleration = m.motor().getDeceleration();
        sm.rcs = m.signature().getRcs();
        sm.evasion = m.signature().getEvasion();
        sm.commander = m.swarm().isCommander();
        sm.attackApproachDir = m.flight().getAttackApproachDir();
        sm.attackProfile = m.flight().getAttackProfile();
        sm.approachJoinCap = m.flight().getApproachJoinCap();
        sm.role = Role.NORMAL;
        sm.body = m.saveWithoutId(new CompoundTag());
        return sm;
    }

    public static SimMissile load(CompoundTag tag) {
        SimMissile sm = new SimMissile();
        sm.id = Nbt.getUUID(tag, "Id");
        sm.pos = getVec(tag, "Pos");
        sm.target = getVec(tag, "Target");
        sm.overshoot = Nbt.getDouble(tag, "Overshoot");
        sm.simOnly = Nbt.getBoolean(tag, "SimOnly");
        sm.simY = Nbt.getDouble(tag, "SimY");
        sm.speed = Nbt.getDouble(tag, "Speed");
        sm.lastGameTime = Nbt.getLong(tag, "LastGameTime");
        try {
            sm.cruiseMode = MissileEntity.CruiseMode.valueOf(Nbt.getString(tag, "CruiseMode"));
        } catch (IllegalArgumentException ignored) {
        }
        sm.cruiseAltitude = Nbt.getDouble(tag, "CruiseAltitude");
        sm.terrainClearance = Nbt.getDouble(tag, "TerrainClearance");
        sm.explosionOffset = Nbt.getFloat(tag, "ExplosionOffset");
        sm.maxTurnRate = Nbt.getDouble(tag, "MaxTurnRate");
        sm.modelId = MissileModels.parse(Nbt.getString(tag, "ModelId"));
        if (Nbt.contains(tag, "DetonationId")) {
            sm.detonationId = Warheads.parse(Nbt.getString(tag, "DetonationId"));
        }
        if (Nbt.contains(tag, "FlightSound")) {
            sm.flightSoundId = Ids.tryParse(Nbt.getString(tag, "FlightSound"));
        }
        if (Nbt.contains(tag, "FlightSoundRange")) {
            sm.flightSoundRange = Nbt.getDouble(tag, "FlightSoundRange");
        }
        if (Nbt.contains(tag, "FlightSoundBasePitch")) {
            sm.flightSoundBasePitch = Nbt.getFloat(tag, "FlightSoundBasePitch");
        }
        if (Nbt.contains(tag, "FlightSoundSpeedPitch")) {
            sm.flightSoundSpeedPitch = Nbt.getDouble(tag, "FlightSoundSpeedPitch");
        }
        if (Nbt.contains(tag, "AscentStage")) {
            sm.ascentStageId = FlightStages.parse(MissileEntity.Phase.ASCEND, Nbt.getString(tag, "AscentStage"));
        }
        if (Nbt.contains(tag, "CruiseStage")) {
            sm.cruiseStageId = FlightStages.parse(MissileEntity.Phase.CRUISE, Nbt.getString(tag, "CruiseStage"));
        }
        if (Nbt.contains(tag, "AttackStage")) {
            sm.attackStageId = FlightStages.parse(MissileEntity.Phase.ATTACK, Nbt.getString(tag, "AttackStage"));
        }
        if (Nbt.contains(tag, "FragmentCount")) {
            sm.fragmentCount = Nbt.getInt(tag, "FragmentCount");
        }
        if (Nbt.contains(tag, "ImpactPreloadRadius")) {
            sm.impactPreloadRadius = Nbt.getInt(tag, "ImpactPreloadRadius");
        }
        if (Nbt.contains(tag, "SplitDepth")) {
            sm.splitDepth = Nbt.getInt(tag, "SplitDepth");
        }
        sm.swarmId = Nbt.getLong(tag, "SwarmId");
        if (Nbt.hasUUID(tag, "ControlId")) {
            sm.controlId = Nbt.getUUID(tag, "ControlId");
        }
        if (Nbt.hasUUID(tag, "TeamId")) {
            sm.teamId = Nbt.getUUID(tag, "TeamId");
        }
        try {
            sm.role = Role.valueOf(Nbt.getString(tag, "Role"));
        } catch (IllegalArgumentException ignored) {
        }
        if (Nbt.hasUUID(tag, "InterceptTarget")) {
            sm.interceptTarget = Nbt.getUUID(tag, "InterceptTarget");
        }
        if (Nbt.contains(tag, "InterceptChance")) {
            sm.interceptChance = Nbt.getFloat(tag, "InterceptChance");
        }
        if (Nbt.contains(tag, "FuelType")) {
            try {
                sm.fuelType = MissileEntity.FuelType.valueOf(Nbt.getString(tag, "FuelType"));
            } catch (IllegalArgumentException ignored) {
            }
        }
        if (Nbt.contains(tag, "Fuel")) {
            sm.fuel = Nbt.getInt(tag, "Fuel");
        }
        if (Nbt.contains(tag, "FuelCapacity")) {
            sm.fuelCapacity = Nbt.getInt(tag, "FuelCapacity");
        }
        if (Nbt.contains(tag, "Acceleration")) {
            sm.acceleration = Nbt.getDouble(tag, "Acceleration");
        }
        if (Nbt.contains(tag, "Deceleration")) {
            sm.deceleration = Nbt.getDouble(tag, "Deceleration");
        }
        // Records saved before the cross-section conversion carry a boolean; read it as the equivalent.
        sm.rcs = Nbt.contains(tag, "Rcs") ? Nbt.getFloat(tag, "Rcs")
                : (Nbt.getBoolean(tag, "Stealth") ? MissileConfig.stealthRcs() : 1.0f);
        if (Nbt.contains(tag, "Evasion")) {
            sm.evasion = Nbt.getFloat(tag, "Evasion");
        }
        sm.commander = Nbt.getBoolean(tag, "Commander");
        sm.formationOffset = getVec(tag, "FormationOffset");
        if (Nbt.contains(tag, "AttackApproachX")) {
            sm.attackApproachDir = new Vec3(Nbt.getDouble(tag, "AttackApproachX"), 0.0, Nbt.getDouble(tag, "AttackApproachZ"));
        }
        if (Nbt.contains(tag, "AttackProfile")) {
            sm.attackProfile = AttackProfile.byName(Nbt.getString(tag, "AttackProfile"));
        }
        if (Nbt.contains(tag, "ApproachJoinCap")) {
            sm.approachJoinCap = Nbt.getDouble(tag, "ApproachJoinCap");
        }
        if (Nbt.contains(tag, "TurnedXX")) {
            int xx = Nbt.getInt(tag, "TurnedXX");
            int xz = Nbt.getInt(tag, "TurnedXZ");
            sm.turned = new Turn(xx, xz, -xz, xx, Nbt.getDouble(tag, "TurnedX"), Nbt.getDouble(tag, "TurnedZ"));
        }
        sm.body = Nbt.contains(tag, "Body") ? Nbt.getCompound(tag, "Body") : null;
        if (Nbt.contains(tag, "SwarmMembers")) {
            ListTag memberList = Nbt.getList(tag, "SwarmMembers", Tag.TAG_COMPOUND);
            for (int i = 0; i < memberList.size(); i++) {
                sm.swarmMembers.add(load(Nbt.getCompound(memberList, i)));
            }
        }
        return sm;
    }

    private static void putVec(CompoundTag tag, String key, Vec3 v) {
        tag.putDouble(key + "X", v.x);
        tag.putDouble(key + "Y", v.y);
        tag.putDouble(key + "Z", v.z);
    }

    private static Vec3 getVec(CompoundTag tag, String key) {
        return new Vec3(Nbt.getDouble(tag, key + "X"), Nbt.getDouble(tag, key + "Y"), Nbt.getDouble(tag, key + "Z"));
    }

    private Vec3 beyond(ServerLevel level, Vec3 from) {
        Ground ground = Ground.of(level);
        Vec3 seen = ground.seen(from, this.target);
        Vec3 way = new Vec3(seen.x - from.x, 0.0, seen.z - from.z).normalize();
        return ground.real(from, seen.add(way.scale(this.overshoot)));
    }

    public MissileEntity toEntity(ServerLevel level, Vec3 spawnPos) {
        if (this.body != null) {
            MissileEntity m = new MissileEntity(MissileContent.STEALTH_MISSILE.get(), level);
            m.load(this.body);
            m.motor().setFuel(this.fuel);
            m.turn(this.turned);
            m.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, m.getYRot(), m.getXRot());
            return m;
        }
        MissileBuilder b = MissileEntity.builder(MissileContent.STEALTH_MISSILE.get(), level)
                .target(this.overshoot > 0.0 ? this.beyond(level, spawnPos) : this.target);
        if (this.cruiseMode == MissileEntity.CruiseMode.HIGH_ALTITUDE) {
            b.highAltitude(this.cruiseAltitude);
        } else {
            b.terrainFollow(this.terrainClearance);
        }
        b.explosionOffset(this.explosionOffset)
                .turnRate(this.maxTurnRate)
                .cruiseSpeed(this.speed)
                .model(this.modelId)
                .detonation(this.detonationId)
                .ascentStage(this.ascentStageId)
                .cruiseStage(this.cruiseStageId)
                .attackStage(this.attackStageId)
                .fragmentCount(this.fragmentCount)
                .impactPreloadRadius(this.impactPreloadRadius)
                .splitDepth(this.splitDepth)
                .swarmId(this.swarmId)
                .commander(this.commander)
                .controlId(this.controlId)
                .teamId(this.teamId)
                .fuel(this.fuelType, this.fuel) // preserve remaining fuel across the offload/respawn
                .acceleration(this.acceleration)
                .deceleration(this.deceleration)
                .rcs(this.rcs)
                .evasion(this.evasion)
                .startInCruise()
                .startArmed(); // a simulated missile has already flown clear of its launcher

        if (this.role == Role.INTERCEPTOR && this.interceptTarget != null) {
            b.interceptor(true).lockTarget(this.interceptTarget).interceptChance(this.interceptChance);
        }

        if (this.attackApproachDir != null) {
            b.attackFrom(this.attackApproachDir.x, this.attackApproachDir.z);
        }
        b.attackProfile(this.attackProfile);
        b.approachJoinCap(this.approachJoinCap);

        if (this.flightSoundId != null) {
            b.flightSound(this.flightSoundId);
        }
        b.flightSoundRange(this.flightSoundRange)
                .flightSoundBasePitch(this.flightSoundBasePitch)
                .flightSoundSpeedPitch(this.flightSoundSpeedPitch);

        MissileEntity m = b.build();
        m.setStowed(false);
        m.setUUID(this.id);
        m.moveTo(spawnPos.x, spawnPos.y, spawnPos.z, m.getYRot(), m.getXRot());
        return m;
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        Nbt.putUUID(tag, "Id", id);
        putVec(tag, "Pos", pos);
        putVec(tag, "Target", target);
        tag.putDouble("Overshoot", overshoot);
        tag.putBoolean("SimOnly", simOnly);
        tag.putDouble("SimY", simY);
        tag.putDouble("Speed", speed);
        tag.putLong("LastGameTime", lastGameTime);
        tag.putString("CruiseMode", cruiseMode.name());
        tag.putDouble("CruiseAltitude", cruiseAltitude);
        tag.putDouble("TerrainClearance", terrainClearance);
        tag.putFloat("ExplosionOffset", explosionOffset);
        tag.putDouble("MaxTurnRate", maxTurnRate);
        tag.putString("ModelId", modelId.toString());
        tag.putString("DetonationId", detonationId.toString());
        if (flightSoundId != null) {
            tag.putString("FlightSound", flightSoundId.toString());
        }
        tag.putDouble("FlightSoundRange", flightSoundRange);
        tag.putFloat("FlightSoundBasePitch", flightSoundBasePitch);
        tag.putDouble("FlightSoundSpeedPitch", flightSoundSpeedPitch);
        if (ascentStageId != null) {
            tag.putString("AscentStage", ascentStageId.toString());
        }
        if (cruiseStageId != null) {
            tag.putString("CruiseStage", cruiseStageId.toString());
        }
        if (attackStageId != null) {
            tag.putString("AttackStage", attackStageId.toString());
        }
        tag.putInt("FragmentCount", fragmentCount);
        tag.putInt("ImpactPreloadRadius", impactPreloadRadius);
        tag.putInt("SplitDepth", splitDepth);
        tag.putLong("SwarmId", swarmId);
        if (controlId != null) {
            Nbt.putUUID(tag, "ControlId", controlId);
        }
        if (teamId != null) {
            Nbt.putUUID(tag, "TeamId", teamId);
        }
        tag.putString("Role", role.name());
        if (interceptTarget != null) {
            Nbt.putUUID(tag, "InterceptTarget", interceptTarget);
        }
        tag.putFloat("InterceptChance", interceptChance);
        tag.putString("FuelType", fuelType.name());
        tag.putInt("Fuel", fuel);
        tag.putInt("FuelCapacity", fuelCapacity);
        tag.putDouble("Acceleration", acceleration);
        tag.putDouble("Deceleration", deceleration);
        tag.putFloat("Rcs", rcs);
        tag.putFloat("Evasion", evasion);
        tag.putBoolean("Commander", commander);
        putVec(tag, "FormationOffset", formationOffset);
        if (!turned.isNone()) {
            tag.putInt("TurnedXX", turned.xx());
            tag.putInt("TurnedXZ", turned.xz());
            tag.putDouble("TurnedX", turned.tx());
            tag.putDouble("TurnedZ", turned.tz());
        }
        if (attackApproachDir != null) {
            tag.putDouble("AttackApproachX", attackApproachDir.x);
            tag.putDouble("AttackApproachZ", attackApproachDir.z);
        }
        tag.putString("AttackProfile", attackProfile.name());
        tag.putDouble("ApproachJoinCap", approachJoinCap);
        if (body != null) {
            tag.put("Body", body);
        }
        if (!swarmMembers.isEmpty()) {
            ListTag memberList = new ListTag();
            for (SimMissile mem : swarmMembers) {
                memberList.add(mem.save());
            }
            tag.put("SwarmMembers", memberList);
        }
        return tag;
    }

    public enum Role {
        NORMAL,
        INTERCEPTOR
    }
}
