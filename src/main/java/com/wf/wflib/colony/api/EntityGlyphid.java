package com.wf.wflib.colony.api;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.colony.glyphid.GlyphidRagdolls;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidBodyPlan;
import com.wf.wflib.colony.api.capability.CapabilitySlot;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidOrder;
import com.wf.wflib.colony.glyphid.ai.GlyphidFeedGoal;
import com.wf.wflib.colony.glyphid.capability.BombardCapability;
import com.wf.wflib.colony.glyphid.capability.Capabilities;
import com.wf.wflib.colony.glyphid.capability.DigCapability;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.Pose;
import com.wf.wflib.colony.glyphid.GlyphidAnimator;
import com.wf.wflib.colony.glyphid.GlyphidMotion;
import com.wf.wflib.colony.glyphid.GlyphidStance;
import com.wf.wflib.colony.glyphid.nav.SurfaceWalk;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import org.joml.Quaterniond;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.geom.api.OBBEntity;
import com.wf.ahf.hit.AhfHitSource;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;

import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.colony.glyphid.BlockAllocatorGlyphidDig;
import com.wf.wflib.explosion.api.BlockProcessorStandard;
import com.wf.wflib.damage.api.DynamicResistance;
import com.wf.wflib.damage.api.WFDamageTypes;
import com.wf.wflib.colony.debug.ProfiledGoal;
import com.wf.wflib.colony.debug.SwarmBench;
import com.wf.wflib.colony.debug.SwarmProfiler;
import com.wf.wflib.geom.api.flight.FlightAttitude;
import com.wf.wflib.geom.api.flight.Multirotor;
import com.wf.wflib.colony.glyphid.ai.GlyphidBombGoal;
import com.wf.wflib.colony.glyphid.ai.GlyphidBrainGoal;
import com.wf.wflib.colony.glyphid.ai.GlyphidFlightGoal;
import com.wf.wflib.colony.glyphid.ai.GlyphidTargetGoal;
import com.wf.wflib.colony.glyphid.brain.GlyphidBody;
import com.wf.wflib.colony.glyphid.flight.GlyphidFlight;
import com.wf.wflib.colony.glyphid.ai.GlyphidWanderGoal;
import com.wf.wflib.colony.glyphid.nav.GlyphidBridges;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import com.wf.wflib.colony.GlyphidNestBlock;
import com.wf.wflib.colony.GlyphidSpawnerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import com.wf.wflib.colony.glyphid.PreyTracker;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** The base glyphid: an armoured, wall-climbing, terrain-chewing swarm mob. */
public class EntityGlyphid extends Monster implements DynamicResistance, GlyphidCarrier, OBBEntity {

    static final byte TYPE_NORMAL = 0;
    public static final byte TYPE_INFECTED = 1;
    static final byte TYPE_RADIOACTIVE = 2;

    /** All five plates intact. */
    public static final byte FULL_ARMOR = 0b11111;

    private static final EntityDataAccessor<Boolean> DW_WALL =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> DW_ARMOR =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DW_SUBTYPE =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BYTE);
    /** {@link GlyphidAnatomy.Part} bits severed. */
    private static final EntityDataAccessor<Integer> DW_LOST =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.INT);
    /** Server means to walk (path / move order), whatever its speed. */
    /** {@link GlyphidCaste} id; empty = {@link GlyphidCastes#fallback}. */
    private static final EntityDataAccessor<String> DW_CASTE =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DW_GAIT =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BOOLEAN);
    /** Server walk phase mod 2pi every {@link #GAIT_SYNC} ticks (sent on change only): client legs = server hit boxes. */
    private static final EntityDataAccessor<Float> DW_GAIT_PHASE =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.FLOAT);

    /** This tick's hits: part mask, {@link #FLINCH_LEVELS} strength, tick (equal hits still sync). */
    private static final EntityDataAccessor<Integer> DW_FLINCH =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.INT);
    private static final int FLINCH_LEVELS = 15, FLINCH_STRENGTH = 16, FLINCH_TICK = 20;

    /** Wings, packed: bit 0 is "has them", bit 1 is "using them right now". */
    private static final EntityDataAccessor<Byte> DW_FLIGHT =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BYTE);
    /** Lean, quantised for the wire as {@code DroneEntity} does. Only written while airborne. */
    private static final EntityDataAccessor<Byte> DW_ROLL =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> DW_PITCH =
            SynchedEntityData.defineId(EntityGlyphid.class, EntityDataSerializers.BYTE);

    static final byte FLIGHT_CAPABLE = 0b01;
    static final byte FLIGHT_AIRBORNE = 0b10;
    /** On {@link #DW_FLIGHT}: walking backwards, jaws on what it drags. */
    static final byte DRAGGING = 0b100;
    /** Client: ticks the flipped {@code yRot} takes to arrive. */
    private static final int DRAG_FLIP = 5;

    /** Radians per unit of the quantised lean, matching {@code DroneEntity.TILT_QUANTUM}. */
    static final float TILT_QUANTUM = 90.0F;

    /** Ticks between looking for something to push. See {@link #pushEntities}. */
    private static final int PUSH_INTERVAL = 4;

    /** How far a glyphid notices non-players. Short: a colony crosses the map for what provoked it. */
    private static final double PREY_RANGE = 24.0;
    /** Target radius with {@code senses.extended} and the config switch on. */
    private static final double EXTENDED_RANGE = 128.0;

    /** What a water cell costs the pathfinder, against a vanilla default of 8. */
    private static final float WATER_MALUS = 0.0F;

    /** Ticks a submerged glyphid lasts, against a vanilla 300. */
    private static final int MAX_AIR = 600;

    public boolean hasHome = false;
    public int homeX;
    public int homeY;
    public int homeZ;

    /** This bug is a nest's standing defence, and the colony at {@link #homeX}/{@link #homeZ} is counting it. */
    public boolean garrison = false;

    public int taskX;
    public int taskY;
    public int taskZ;

    /** Where this glyphid was headed before a squad sent it somewhere else. */
    public boolean hasRally;
    public int rallyX;
    public int rallyY;
    public int rallyZ;

    protected int currentTask = GlyphidTasks.TASK_IDLE;
    protected int previousTask;
    protected @Nullable GlyphidWaypoint previousWaypoint;
    protected boolean hasWaypoint = false;
    protected @Nullable GlyphidWaypoint taskWaypoint = null;

    public int blastSize;

    /** Where the flight goal wants this glyphid to be. Null while walking. */
    protected @Nullable Vec3 flightTarget;
    /** True while descending onto {@link #flightTarget} rather than cruising toward it. */
    protected boolean landing;
    /** Current lean and thrust. Server-side truth; the quantised copy on the wire is what the client draws. */
    protected FlightAttitude attitude = FlightAttitude.LEVEL;
    /** Ordnance left to drop. Finite, so a bombing run is a raid rather than a permanent siege. */
    protected int bombs;

    /** AI memory. On the entity rather than a goal so a record can run the same behaviour; see
     * {@link GlyphidCarrier}. */
    private final GlyphidMind mind = new GlyphidMind();

    /** Server-side mirrors of the two synched flags rewritten every tick. See {@link #setAggressive}. */
    private boolean climbableFlag;
    private boolean aggressiveFlag;

    /** The same for the frozen-tick counter, which vanilla rewrites every tick from {@code aiStep}. */
    private int frozenTicksMirror;

    /** Whether every equipment slot has only ever held an empty stack. See {@link #setItemSlot}. */
    private boolean equipmentEmpty = true;

    /** The bridge this glyphid is walking out to join or holding still in, and the slot it has on it. */
    private @Nullable GlyphidBridge bridge;
    private @Nullable GlyphidBridge.Slot bridgeSlot;
    /** Tick the slot was claimed on, so one that cannot reach its slot gives it back rather than blocking. */
    private int bridgeClaimedAt;
    /** True once in place: no AI, no gravity, and a surface the rest of the swarm can walk over. */
    private boolean anchored;

    /** Which squad this glyphid is in and what it was sent to do. */
    public int squad;
    public @Nullable GlyphidObjective objective;

    public EntityGlyphid(EntityType<? extends EntityGlyphid> type, Level level) {
        super(type, level);
        setPathfindingMalus(PathType.WATER, WATER_MALUS);
        setPathfindingMalus(PathType.WATER_BORDER, WATER_MALUS);
        blastSize = blastSize(getGlyphidScale());
        applyEntityAttributes();
    }

    /** Base values here are placeholders: {@link #applyEntityAttributes} sets them per caste (packs load later). */
    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH)
                .add(Attributes.MOVEMENT_SPEED)
                .add(Attributes.ATTACK_DAMAGE)
                .add(Attributes.WATER_MOVEMENT_EFFICIENCY, 1.0D);
    }

    /** How wide a bite this caste takes. From body scale, so a bigger caste digs faster for free. */
    public static int blastSize(double scale) {
        return Math.min((int) (3 * scale) / 2, 5);
    }

    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();
    private @Nullable GlyphidCaste caste;
    private int casteGeneration;
    private static final java.util.Set<String> UNKNOWN_CASTES = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Pack caste; unknown id (pack removed) => {@link GlyphidCastes#fallback}, logged once per id. */
    public GlyphidCaste caste() {
        GlyphidCaste c = caste;
        if (c != null && casteGeneration == GlyphidCastes.generation()) {
            return c;
        }
        String id = entityData.get(DW_CASTE);
        c = id.isEmpty() ? null : GlyphidCastes.get(Ids.parse(id));
        if (c == null) {
            c = GlyphidCastes.fallback();
            if (!id.isEmpty() && UNKNOWN_CASTES.add(id)) {
                LOGGER.warn("Glyphid caste {} is not loaded; {} stands in", id, c.id());
            }
        }
        caste = c;
        casteGeneration = GlyphidCastes.generation();
        return c;
    }

    public void setCaste(GlyphidCaste caste) {
        entityData.set(DW_CASTE, caste.id().toString());
    }

    /** Per-bug state of each {@link GlyphidCaste#capabilities} slot, same order. */
    private Object[] capStates = new Object[0];
    private List<CapabilitySlot<?, ?>> capSlots = List.of();

    /** Caste set, or packs reloaded: plan, size, capability state (kept while the capability list is unchanged). */
    private void refreshCaste() {
        GlyphidCaste c = caste();
        if (anatomy != null) {
            anatomy.plan(c.plan());
        }
        List<CapabilitySlot<?, ?>> slots = c.capabilities();
        if (!sameCapabilities(slots, capSlots)) {
            capStates = new Object[slots.size()];
            for (int i = 0; i < slots.size(); i++) {
                capStates[i] = slots.get(i).newState();
            }
        }
        capSlots = slots;
        blastSize = blastSize(c.scale());
        refreshDimensions();
        if (!level().isClientSide) {
            applyEntityAttributes();
        }
    }

    private static boolean sameCapabilities(List<CapabilitySlot<?, ?>> a, List<CapabilitySlot<?, ?>> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (a.get(i).capability() != b.get(i).capability()) {
                return false;
            }
        }
        return true;
    }

    /** Slot of {@code capability} on this caste, -1 none. */
    public int slotOf(GlyphidCapability<?, ?> capability) {
        caste();
        for (int i = 0; i < capSlots.size(); i++) {
            if (capSlots.get(i).capability() == capability) {
                return i;
            }
        }
        return -1;
    }

    // --- orders ---

    private @Nullable GlyphidOrder order;
    /** Gathered on a body: keeps this glyphid real and loaded. */
    private boolean feeding;
    private int dragTicks;
    private int orderSlot = -1;
    private int orderPrevTask;
    private @Nullable GlyphidWaypoint orderPrevWaypoint;
    private int orderPrevX, orderPrevY, orderPrevZ;

    /** The squad command this bug is carrying out, or null. */
    /** Server: turns the walk round, not the body. */
    public void setDragging(boolean dragging) {
        byte flags = entityData.get(DW_FLIGHT);
        if ((flags & DRAGGING) != 0 == dragging) {
            return;
        }
        entityData.set(DW_FLIGHT, (byte) (flags ^ DRAGGING));
        setYRot(dragging ? getYRot() + 180 : yBodyRot);
    }

    public boolean feeding() {
        return feeding;
    }

    public void setFeeding(boolean feeding) {
        this.feeding = feeding;
    }

    public @Nullable GlyphidOrder order() {
        return order;
    }

    /** Best slot for {@code order} and its readiness; {@code [slot, readiness]}, slot -1 = cannot. */
    public double[] readiness(GlyphidOrder order) {
        caste();
        int best = -1;
        double score = 0;
        for (int i = 0; i < capSlots.size(); i++) {
            double r = capSlots.get(i).readiness(this, capStates[i], order);
            if (r > score) {
                score = r;
                best = i;
            }
        }
        return new double[]{best, score};
    }

    /** Take {@code order} through slot {@code slot} (from {@link #readiness}); replaces any current order. */
    public void command(GlyphidOrder order, int slot) {
        if (this.order == null) {
            orderPrevTask = currentTask;
            orderPrevWaypoint = taskWaypoint;
            orderPrevX = taskX;
            orderPrevY = taskY;
            orderPrevZ = taskZ;
        }
        this.order = order;
        this.orderSlot = slot;
        currentTask = GlyphidTasks.TASK_ORDER;
        getNavigation().stop();
    }

    /** Order done, failed or lapsed: back to what the bug was doing. */
    private void endOrder() {
        order = null;
        orderSlot = -1;
        taskX = orderPrevX;
        taskY = orderPrevY;
        taskZ = orderPrevZ;
        setCurrentTask(orderPrevTask, orderPrevWaypoint != null && orderPrevWaypoint.isAlive() ? orderPrevWaypoint : null);
    }

    private void stepOrder() {
        GlyphidOrder o = order;
        if (o == null) {
            return;
        }
        if (level().getGameTime() > o.until() || orderSlot >= capSlots.size()) {
            endOrder();
            return;
        }
        Vec3 dest = o.destination(position());
        taskX = Mth.floor(dest.x);
        taskY = Mth.floor(dest.y);
        taskZ = Mth.floor(dest.z);
        currentTask = GlyphidTasks.TASK_ORDER;
        if (capSlots.get(orderSlot).perform(this, capStates[orderSlot], o) != GlyphidOrder.Status.RUNNING
                && order == o) {
            endOrder();
        }
    }

    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        GlyphidCaste c = caste();
        return EntityDimensions.scalable(c.width(), c.height());
    }

    public ResourceLocation getSkin() {
        return caste().skin();
    }

    public double getGlyphidScale() {
        return caste().scale();
    }

    public GlyphidStats.StatBundle getStats() {
        return caste().stats();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DW_WALL, false);
        builder.define(DW_ARMOR, FULL_ARMOR);
        builder.define(DW_SUBTYPE, TYPE_NORMAL);
        builder.define(DW_LOST, 0);
        builder.define(DW_CASTE, "");
        builder.define(DW_GAIT, false);
        builder.define(DW_GAIT_PHASE, 0.0F);
        builder.define(DW_FLINCH, 0);
        builder.define(DW_FLIGHT, (byte) 0);
        builder.define(DW_ROLL, (byte) 0);
        builder.define(DW_PITCH, (byte) 0);
    }

    protected void applyEntityAttributes() {
        byte variant = subtype();
        GlyphidStats.StatBundle stats = getStats();
        getAttribute(Attributes.MAX_HEALTH).setBaseValue(stats.health());
        getAttribute(Attributes.MOVEMENT_SPEED)
                .setBaseValue(stats.movementSpeed() * (variant == TYPE_RADIOACTIVE ? 2D : 1D));
        getAttribute(Attributes.ATTACK_DAMAGE)
                .setBaseValue(stats.damage() * (variant == TYPE_RADIOACTIVE ? 5D : 1D));
        super.setHealth(anatomy.dead() ? 0 : anatomy.health(getMaxHealth()));
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        if (SwarmBench.vanillaMeleeGoal()) {
            goalSelector.addGoal(2, new ProfiledGoal(new MeleeAttackGoal(this, 1.0D, true),
                    SwarmProfiler.Phase.PATH_MELEE));
        }
        goalSelector.addGoal(3, new GlyphidBrainGoal(this));
        // Takes no movement flag, so it runs alongside flight rather than instead of it.
        goalSelector.addGoal(2, new GlyphidBombGoal(this));
        // Before flight: a grounded flyer eats what it killed, then takes off.
        if (WFSystems.enabled("corpse")) {
            goalSelector.addGoal(2, new GlyphidFeedGoal(this));
        }
        // Flight outranks walking to the same place, and falls back to it for anything without wings.
        goalSelector.addGoal(2, new GlyphidFlightGoal(this));
        goalSelector.addGoal(4, new GlyphidWanderGoal(this, 1.0D));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new GlyphidTargetGoal(this));
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public void tick() {
        long t = SwarmProfiler.begin();
        if (casteGeneration != GlyphidCastes.generation()) {
            refreshCaste();
        }
        boolean held = false;
        if (!level().isClientSide) {
            for (int i = 0; i < capSlots.size() && !held; i++) {
                held = capSlots.get(i).holdsFacing(this, capStates[i]);
            }
        }
        float heldYaw = getYRot();
        super.tick();
        if (held) {
            setYRot(heldYaw);
            yBodyRot = heldYaw;
            yHeadRot = heldYaw;
        }
        if ((entityData.get(DW_FLIGHT) & DRAGGING) == 0) {
            dragTicks = 0;
        } else {
            float to = getYRot() + 180;
            yBodyRot = !level().isClientSide || ++dragTicks > DRAG_FLIP ? Mth.approachDegrees(yBodyRotO, to, 12) : yBodyRotO;
            yHeadRot = yBodyRot;
        }
        stance.step(this, isBesideClimbableBlock() && !isAirborne() && !isDeadOrDying(), yBodyRot);
        stepAnimation();
        if (!level().isClientSide) {
            bleed();
        }
        SwarmProfiler.end(SwarmProfiler.Phase.TICK, t);
    }

    // The AI bucket cannot be an override: Mob#serverAiStep is final. It is taken in MixinMob instead.

    /**
     * Glyphids do not shove each other, and only look for anything else to shove every {@link #PUSH_INTERVAL}
     * ticks.
     */
    @Override
    protected void pushEntities() {
        long t = SwarmProfiler.begin();
        if (SwarmBench.vanillaPush()) {
            super.pushEntities();
            SwarmProfiler.end(SwarmProfiler.Phase.PUSH, t);
            return;
        }
        // Staggered by entity id so the whole swarm does not search on the same tick.
        if (!level().isClientSide && (tickCount + getId()) % PUSH_INTERVAL == 0) {
            Predicate<Entity> pushable = EntitySelector.pushableBy(this);
            List<Entity> nearby = level().getEntities(this, getBoundingBox(),
                    other -> !(other instanceof EntityGlyphid) && pushable.test(other));
            for (Entity other : nearby) {
                doPush(other);
            }
        }
        SwarmProfiler.end(SwarmProfiler.Phase.PUSH, t);
    }

    @Override
    public void travel(Vec3 travelVector) {
        long t = SwarmProfiler.begin();
        if (isAirborne()) {
            // Client has no flight target: it would brake, and overwrite the synced lean.
            if (!level().isClientSide) {
                fly();
            }
        } else if (!level().isClientSide && tickCount < mind.crawlUntil && mind.tunnelTo != null) {
            surfaceWalk.stop();
            crawl(mind.tunnelTo);
        } else if (!level().isClientSide && walkSurface()) {
            resetFallDistance();
        } else {
            super.travel(travelVector);
            if (!level().isClientSide) {
                spiral();
            }
        }
        SwarmProfiler.end(SwarmProfiler.Phase.MOVE, t);
    }

    /** Vanilla walks every block the hitbox overlaps. */
    @Override
    protected void checkInsideBlocks() {
        long t = SwarmProfiler.begin();
        super.checkInsideBlocks();
        SwarmProfiler.end(SwarmProfiler.Phase.INSIDE, t);
    }

    /** Fire, air, effects, portals, freezing. Was the largest unattributed block in the report. */
    @Override
    public void baseTick() {
        long t = SwarmProfiler.begin();
        super.baseTick();
        SwarmProfiler.end(SwarmProfiler.Phase.BASE, t);
    }

    @Override
    protected boolean updateInWaterStateAndDoFluidPushing() {
        long t = SwarmProfiler.begin();
        boolean inFluid = super.updateInWaterStateAndDoFluidPushing();
        SwarmProfiler.end(SwarmProfiler.Phase.FLUID, t);
        return inFluid;
    }

    /** Mirrors the frozen-tick counter so the common no-op write never reaches the synched data. */
    @Override
    public void setTicksFrozen(int ticks) {
        if (!level().isClientSide && ticks == frozenTicksMirror) {
            return;
        }
        frozenTicksMirror = ticks;
        super.setTicksFrozen(ticks);
    }

    /**
     * Notes the first time this glyphid is given anything to wear, so the equipment scan can be skipped until then.
     */
    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
        super.setItemSlot(slot, stack);
        if (!stack.isEmpty()) {
            equipmentEmpty = false;
        }
    }

    /**
     * @return true while every equipment slot has only ever held {@link ItemStack#EMPTY}.
     * @see com.wf.wflib.mixin.colony.MixinLivingEntityGlyphid
     */
    public boolean equipmentEmpty() {
        return equipmentEmpty;
    }

    // --- flight ---

    public boolean canFly() {
        return (entityData.get(DW_FLIGHT) & FLIGHT_CAPABLE) != 0;
    }

    public void setCanFly(boolean value) {
        byte flags = entityData.get(DW_FLIGHT);
        entityData.set(DW_FLIGHT, (byte) (value ? flags | FLIGHT_CAPABLE : flags & ~FLIGHT_CAPABLE));
    }

    public boolean isAirborne() {
        return (entityData.get(DW_FLIGHT) & FLIGHT_AIRBORNE) != 0;
    }

    /** Both wings on. */
    public boolean flightworthy() {
        return (lost() & GlyphidAnatomy.WINGS) == 0;
    }

    /** Shot out of the air, not down yet. */
    public boolean crashing() {
        return canFly() && !flightworthy() && !isAirborne() && !onGround() && !isInWater() && isAlive();
    }

    /** Take off or land. */
    public void setAirborne(boolean value) {
        if (value && !flightworthy()) {
            return;
        }
        byte flags = entityData.get(DW_FLIGHT);
        entityData.set(DW_FLIGHT, (byte) (value ? flags | FLIGHT_AIRBORNE : flags & ~FLIGHT_AIRBORNE));
        setNoGravity(value);
        if (value) {
            getNavigation().stop();
        } else {
            attitude = FlightAttitude.LEVEL;
            publishAttitude();
        }
    }

    public int bombs() {
        return bombs;
    }

    public void spendBomb() {
        bombs = Math.max(0, bombs - 1);
    }

    /** Load this glyphid up. Called when a flight materialises; a glyphid that walked to the fight carries none. */
    public void setBombs(int count) {
        bombs = Math.max(0, count);
    }

    /** On the wing: blasts if it bombards with them, else acid. */
    public boolean dropsExplosives() {
        return BombardCapability.explosive(caste().params(Capabilities.BOMBARD));
    }

    public void setFlightTarget(@Nullable Vec3 target, boolean landing) {
        this.flightTarget = target;
        this.landing = landing;
    }

    /** Yaw degrees per tick and lean, radians, of a bug falling on one wing pair or none. */
    private static final float SPIRAL = 24.0F;
    private static final double SPIRAL_LEAN = 0.7;
    private boolean spiralling;

    /** Straight at the spot, up walls and along ceilings, as fast as it walks. */
    private void crawl(Vec3 to) {
        Vec3 way = to.subtract(position());
        double distance = way.length();
        double pace = Math.min(distance, crawlPace());
        setDeltaMovement(distance < 1.0E-4 ? Vec3.ZERO : way.scale(pace / distance));
        noPhysics = tickCount < mind.squeezeUntil;
        move(MoverType.SELF, getDeltaMovement());
        noPhysics = false;
        resetFallDistance();
        if (way.horizontalDistanceSqr() > 0.01) {
            setYRot(getYRot() + 0.3F * Mth.wrapDegrees((float) (Mth.atan2(way.z, way.x) * (180.0 / Math.PI)) - 90.0F - getYRot()));
            yBodyRot = getYRot();
        }
        calculateEntityAnimation(false);
    }

    private double crawlPace() {
        double speed = aiSpeed() * getAttributeValue(Attributes.MOVEMENT_SPEED);
        return Math.max(MIN_CRAWL, GROUND_PACE * speed * speed);
    }

    private final SurfaceWalk surfaceWalk = new SurfaceWalk();
    private int surfaceUntil, surfaceSince;

    /** Out of paths below its prey. */
    private boolean preyOverhead(LivingEntity prey) {
        return onGround() && !mind.chewing && !feeding() && getNavigation().isDone() && prey.getY() - getY() > SurfaceWalk.LEDGE
                && prey.position().subtract(position()).horizontalDistanceSqr() < WALL_RANGE_SQ;
    }

    private static final double WALL_RANGE_SQ = 12.0 * 12.0;

    /** On a wall or ceiling and not there for so long that it must be going round in circles. */
    public boolean climbing() {
        return surfaceWalk.active() && tickCount - surfaceSince < CLIMB_TICKS;
    }

    private static final int CLIMB_TICKS = 400;

    /** Up a wall it runs into, across ceilings and round edges. */
    private boolean walkSurface() {
        if (anchored || isInWater() || isPassenger() || getHealth() <= 0) {
            surfaceWalk.stop();
            return false;
        }
        LivingEntity prey = getTarget();
        Vec3 goal = getMoveControl().hasWanted()
                ? new Vec3(getMoveControl().getWantedX(), getMoveControl().getWantedY(), getMoveControl().getWantedZ()) : null;
        if (prey != null && (surfaceWalk.active() || goal == null && preyOverhead(prey))) {
            goal = prey.position();
        }
        if (!surfaceWalk.active()) {
            if (goal != null && !getMoveControl().hasWanted()) {
                getMoveControl().setWantedPosition(goal.x, getY(), goal.z, aiSpeed());
            }
            if (goal == null || !horizontalCollision) {
                return false;
            }
            surfaceWalk.approach(this, goal);
            if (!surfaceWalk.active()) {
                return false;
            }
            surfaceSince = tickCount;
        }
        if (goal != null) {
            surfaceUntil = tickCount + HOLD_TICKS;
        } else if (tickCount > surfaceUntil) {
            surfaceWalk.stop();
            return false;
        }
        Vec3 move = surfaceWalk.step(this, mind.chewing ? null : goal, crawlPace());
        if (move == null) {
            return false;
        }
        setDeltaMovement(move);
        move(MoverType.SELF, move);
        return true;
    }

    /** Hangs on without anywhere to go for this long, then drops. */
    private static final int HOLD_TICKS = 200;

    /** Steady walking pace on plain ground = this * speed^2. */
    private static final double GROUND_PACE = 2.16;
    private static final double MIN_CRAWL = 0.08;

    /** Autorotation about the wing still on; ends at the ground. */
    private void spiral() {
        if (!crashing() || !spiralling && fallDistance < 1.0F) {
            if (spiralling) {
                spiralling = false;
                attitude = FlightAttitude.LEVEL;
                publishAttitude();
            }
            return;
        }
        spiralling = true;
        float side = anatomy.has(GlyphidAnatomy.Part.WING_L) ? 1 : -1;
        setYRot(getYRot() + SPIRAL * side);
        yBodyRot = getYRot();
        yHeadRot = getYRot();
        double off = Math.toRadians(getYRot()) + (side > 0 ? Math.PI : 0);
        attitude = new FlightAttitude(SPIRAL_LEAN * Math.cos(off), SPIRAL_LEAN * Math.sin(off), 0);
        publishAttitude();
    }

    /** One tick of flight, replacing the walking physics entirely. */
    protected void fly() {
        Vec3 target = flightTarget;
        if (target == null) {
            target = position();
        }

        Vec3 desired = landing
                ? GlyphidFlight.descentVelocity(position(), target)
                : GlyphidFlight.desiredVelocity(position(), target, floorHeight(target), cruiseSpeed());

        Multirotor.Step step = Multirotor.step(getDeltaMovement(), attitude, desired, GlyphidFlight.WINGS, 1.0);
        attitude = step.attitude();
        publishAttitude();

        setDeltaMovement(step.velocity());
        move(MoverType.SELF, getDeltaMovement());

        if (horizontalCollision && !landing) {
            setDeltaMovement(getDeltaMovement().add(0.0, GlyphidFlight.WINGS.maxClimbRate() * 0.5, 0.0));
            unstick();
        }
        // Nothing in the air is falling, and a glyphid that flew down a cliff should not land hurt.
        resetFallDistance();

        // Face the way it is going, so the lean reads as banking into a turn rather than sliding.
        double speedSq = getDeltaMovement().horizontalDistanceSqr();
        if (speedSq > 1.0E-4) {
            setYRot((float) (Mth.atan2(getDeltaMovement().z, getDeltaMovement().x) * (180.0 / Math.PI)) - 90.0F);
            yBodyRot = getYRot();
        }
    }

    /**
     * Lift a glyphid that has ended up inside terrain back to open air: the one state flight cannot recover from,
     * since every axis is blocked.
     */
    private void unstick() {
        if (level().noCollision(this)) {
            return;
        }
        int surface = surfaceAt(getBlockX(), getBlockZ());
        setPos(getX(), surface + GlyphidFlight.CLEARANCE, getZ());
        setDeltaMovement(0.0, 0.0, 0.0);
        attitude = FlightAttitude.LEVEL;
    }

    /** How fast this caste cruises. Scaled by body size so a bigger bug is not simply a slower one. */
    public double cruiseSpeed() {
        return GlyphidFlight.CRUISE_SPEED / Math.max(0.5, getGlyphidScale());
    }

    /** The ground to hold clearance above: the highest of what is under and ahead, so it climbs early. */
    protected int floorHeight(Vec3 target) {
        int highest = surfaceAt(getBlockX(), getBlockZ());
        double dx = target.x - getX();
        double dz = target.z - getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance < 1.0) {
            return highest;
        }

        double reach = Math.min(distance, GlyphidFlight.LOOKAHEAD);
        for (int i = 1; i <= GlyphidFlight.LOOKAHEAD_SAMPLES; i++) {
            double step = reach * i / GlyphidFlight.LOOKAHEAD_SAMPLES;
            int x = Mth.floor(getX() + dx / distance * step);
            int z = Mth.floor(getZ() + dz / distance * step);
            highest = Math.max(highest, surfaceAt(x, z));
        }
        return highest;
    }

    /**
     * @return the surface height of a column, or this glyphid's own altitude where the chunk is not loaded,
     *      which keeps it holding station rather than diving at terrain nobody has generated.
     */
    protected int surfaceAt(int x, int z) {
        if (!level().hasChunk(x >> 4, z >> 4)) {
            return getBlockY();
        }
        return level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }

    private void publishAttitude() {
        float yaw = (float) ((getYRot() + 90.0F) * (Math.PI / 180.0));
        entityData.set(DW_ROLL, quantise(attitude.roll(yaw)));
        entityData.set(DW_PITCH, quantise(attitude.pitch(yaw)));
    }

    private static byte quantise(double radians) {
        return (byte) Math.max(-127, Math.min(127, Math.round(radians * TILT_QUANTUM)));
    }

    /**
     * @return lean about the nose axis, radians, as the client sees it.
     */
    public float getRoll() {
        return entityData.get(DW_ROLL) / TILT_QUANTUM;
    }

    /**
     * @return lean about the wing axis, radians: positive is nose down.
     */
    public float getPitch() {
        return entityData.get(DW_PITCH) / TILT_QUANTUM;
    }

    // --- damage ---

    /** Struck part's chitin + plates still on it; spread hits => weighted over intact parts. */
    @Override
    public float[] currentDTDR(DamageSource damage) {
        if (damage.is(DamageTypeTags.BYPASSES_ARMOR)) return new float[]{0F, 0F};

        GlyphidStats.StatBundle stats = getStats();
        GlyphidBodyPlan plan = caste().plan();
        double[] w = hit != null && hit.source == damage ? hit.weights : plan.spread();
        double sum = 0, dt = 0, dr = 0;
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            if (anatomy.has(p) && !p.isWing() && w[p.ordinal()] > 0) {
                double[] r = plan.dtdr(p, stats.thresholdMultForArmor(), stats.resistanceMult(), armor());
                sum += w[p.ordinal()];
                dt += r[0] * w[p.ordinal()];
                dr += r[1] * w[p.ordinal()];
            }
        }
        float threshold = sum > 0 ? (float) (dt / sum) : 0F;
        float resistance = sum > 0 ? (float) (dr / sum) : 0F;

        GlyphidBodyPlan.Kind kind = damage.is(WFDamageTypes.LASER) ? plan.laser()
                : damage.is(WFDamageTypes.ELECTRIC) ? plan.electric()
                : isFireDamage(damage) ? plan.fire()
                : isExplosionDamage(damage) ? plan.explosion() : null;
        return kind == null ? new float[]{threshold, resistance}
                : new float[]{(float) (threshold * kind.dt()), (float) (resistance * kind.dr())};
    }

    static boolean isFireDamage(DamageSource source) {
        return source.is(DamageTypeTags.IS_FIRE) || source.is(WFDamageTypes.FIRE);
    }

    static boolean isExplosionDamage(DamageSource source) {
        return source.is(DamageTypeTags.IS_EXPLOSION) || source.is(WFDamageTypes.EXPLOSIVE);
    }

    /** Marks a block a glyphid threw, so the swarm's own siege engineering cannot cut it down. */
    public static final String RUBBLE_TAG = "wflib_glyphid_rubble";

    // --- anatomy ---

    /** Severed => blast falloff of {@link GlyphidAnatomy#blast}, blocks at scale 1. */
    private static final double BLAST_FALLOFF = 0.6;
    /** Melee reach searched for the struck part, blocks. */
    private static final double MELEE_REACH = 8.0;
    private static final ResourceLocation LEGS = Ids.of(com.wf.wflib.core.api.WFLib.MODID, "glyphid_legs");
    private static final ResourceLocation JAWS = Ids.of(com.wf.wflib.core.api.WFLib.MODID, "glyphid_jaws");
    /** Speed = {@code LEG_FLOOR + (1 - LEG_FLOOR) legs / 6}. */
    private static final double LEG_FLOOR = 0.25;
    /** Attack x per arm lost, x mandibles lost; dig x per arm lost. */
    private static final double ARM_ATTACK = 0.7, JAW_ATTACK = 0.6, ARM_DIG = 0.6;

    /** Null in {@code LivingEntity}'s constructor, which already sets health. */
    private final GlyphidAnatomy anatomy = new GlyphidAnatomy(caste().plan());
    private final List<OBB> boxes = new ArrayList<>(GlyphidSkeleton.BODIES);
    private double boxX = Double.NaN, boxY, boxZ;
    private float boxYaw;
    private int boxLost = -1, boxTick;
    private final GlyphidMotion.Pose pose = new GlyphidMotion.Pose();

    /** The hit being resolved: its part weights, read by {@link #currentDTDR} and {@link #setHealth}. */
    private record Hit(DamageSource source, double[] weights, boolean blast) {
    }

    private @Nullable Hit hit;
    /** Killing damage / health before it; 0 = bled out. */
    private double killRatio;
    /** Parts drained by the killing blow: cut off the corpse, never sent as pieces. */
    private int killDrained;
    /** Client: severed ahead of {@link #DW_LOST}. */
    private int severedEarly;

    /** {@link GlyphidAnatomy.Part} bits gone; wings of a caste without any included. */
    public int lost() {
        return entityData.get(DW_LOST) | severedEarly | (canFly() ? 0 : GlyphidAnatomy.WINGS);
    }

    /** Client: sever packet arrived. */
    public void markSevered(GlyphidAnatomy.Part part) {
        severedEarly |= part.bit();
    }

    /** Drawn pose, flight lean included. */
    @Override
    public List<OBB> getOBBs() {
        int lost = lost();
        if (tickCount != boxTick || getX() != boxX || getY() != boxY || getZ() != boxZ || yBodyRot != boxYaw
                || lost != boxLost) {
            Quaterniond orient = new Quaterniond().rotationY(Math.toRadians(-yBodyRot));
            double roll = getRoll(), pitch = getPitch();
            if (roll != 0 || pitch != 0) {
                double heading = Math.toRadians(getYRot() + 90.0);
                FlightAttitude.leanRotationPrecise(roll * Math.cos(heading) + pitch * Math.sin(heading),
                        pitch * Math.cos(heading) - roll * Math.sin(heading), new Quaterniond()).mul(orient, orient);
            }
            Vec3 feet = position();
            if (stance.tilted()) {
                stance.rotation(orient);
                feet = feet.add(stance.offset(1));
            }
            GlyphidAnatomy.boxes(boxes, lost, feet.x, feet.y, feet.z, orient, getGlyphidScale(), pose());
            GlyphidAnatomy.stroke(boxes, lost, animator.fly(1), getGlyphidScale());
            boxTick = tickCount;
            boxX = getX();
            boxY = getY();
            boxZ = getZ();
            boxYaw = yBodyRot;
            boxLost = lost;
        }
        return boxes;
    }

    private org.joml.Matrix4d[] pose() {
        GlyphidAnimator a = animator;
        pose.clear();
        GlyphidMotion.locomotion(pose, GlyphidMotion.phase(a.gait(1)), a.stride(1), a.turn(1), a.fly(1),
                a.flinch(GlyphidAnatomy.Part.CENTER, 1));
        GlyphidMotion.idle(pose, idleTime(1), idleWeight(1));
        GlyphidMotion.bite(pose, getAttackAnim(1.0F));
        if (canFly()) {
            GlyphidMotion.wings(pose, a.fly(1));
        }
        if (a.flinching()) {
            for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
                GlyphidMotion.flinch(pose, p, a.flinch(p, 1));
            }
        }
        return pose.resolve();
    }

    /** Part weights: blast by distance; struck part on segment / projectile path / melee look / source -> centre; else spread. */
    private double[] weights(DamageSource source) {
        List<OBB> boxes = getOBBs();
        int lost = lost();
        if (isExplosionDamage(source)) {
            Vec3 origin = source instanceof AhfHitSource h ? h.hitFrom() : source.getSourcePosition();
            GlyphidBodyPlan plan = caste().plan();
            if (origin == null) {
                return plan.spread();
            }
            double[] w = plan.blast(boxes, origin, BLAST_FALLOFF * getGlyphidScale());
            for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
                w[p.ordinal()] *= (lost & p.bit()) != 0 ? 0 : 1;
            }
            return w;
        }
        Entity direct = source.getDirectEntity();
        Vec3 from, to;
        if (source instanceof AhfHitSource h) {
            from = h.hitFrom();
            to = h.hitTo();
        } else if (direct != null && direct != source.getEntity()) {
            Vec3 v = direct.getDeltaMovement();
            from = direct.position().subtract(v);
            to = direct.position().add(v.scale(2));
        } else if (direct instanceof LivingEntity melee) {
            from = melee.getEyePosition();
            to = from.add(melee.getViewVector(1.0F).scale(MELEE_REACH));
        } else if (source.getSourcePosition() != null) {
            from = source.getSourcePosition();
            to = position().add(0, getBbHeight() * 0.5, 0);
        } else {
            return caste().plan().spread();
        }
        GlyphidAnatomy.Part part = GlyphidAnatomy.clip(boxes, lost, from, to);
        return GlyphidAnatomy.at(part != null ? part : GlyphidAnatomy.nearest(boxes, lost, from));
    }

    /** Damage and heals land on parts; health = their sum, 0 once {@link GlyphidAnatomy.Part#CENTER} is drained. */
    @Override
    public void setHealth(float value) {
        if (anatomy == null || level().isClientSide) {
            super.setHealth(value);
            return;
        }
        float now = getHealth();
        double max = getMaxHealth();
        if (value < now) {
            Hit h = hit != null ? hit : new Hit(null, anatomy.plan().spread(), false);
            double damage = now - value;
            boolean alive = !anatomy.dead();
            int drained = anatomy.damage(h.weights, damage, max);
            if (alive && anatomy.dead()) {
                killRatio = damage / now;
                killDrained = drained & ~GlyphidAnatomy.Part.CENTER.bit();
            }
            for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
                if (p != GlyphidAnatomy.Part.CENTER && (drained & p.bit()) != 0) {
                    severed(p, h, damage * h.weights[p.ordinal()] / (anatomy.plan().share(p) * max));
                }
            }
        } else if (value > now) {
            anatomy.heal(value - now, max);
        }
        super.setHealth(anatomy.dead() ? 0 : anatomy.health(max));
    }

    private void severed(GlyphidAnatomy.Part part, Hit h, double k) {
        playSound(ColonyContent.GLYPHID_SEVER.get(), 1.0F, getVoicePitch());
        playSound(ColonyContent.GLYPHID_SPLAT.get(), 1.0F, 0.75F * getVoicePitch());
        if (anatomy.dead()) {
            return;
        }
        entityData.set(DW_LOST, entityData.get(DW_LOST) | part.bit());
        limbs();
        if (part.isWing() && isAirborne()) {
            setFlightTarget(null, false);
            setAirborne(false);
        }
        if (WFSystems.enabled("ragdoll")) {
            GlyphidRagdolls.sever(this, part, h.source, k, h.blast);
        }
    }

    /** Leg / arm / jaw losses -> speed and attack modifiers. */
    private void limbs() {
        int legs = 0, arms = 0;
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            if (anatomy.has(p)) {
                legs += p.isLeg() ? 1 : 0;
            } else {
                arms += p == GlyphidAnatomy.Part.ARM_L || p == GlyphidAnatomy.Part.ARM_R ? 1 : 0;
            }
        }
        modifier(Attributes.MOVEMENT_SPEED, LEGS, LEG_FLOOR + (1 - LEG_FLOOR) * legs / 6.0 - 1);
        modifier(Attributes.ATTACK_DAMAGE, JAWS, Math.pow(ARM_ATTACK, arms)
                * (anatomy.has(GlyphidAnatomy.Part.MANDIBLES) ? 1 : JAW_ATTACK) - 1);
    }

    private void modifier(Holder<net.minecraft.world.entity.ai.attributes.Attribute> attribute, ResourceLocation id,
                          double amount) {
        AttributeInstance instance = getAttribute(attribute);
        instance.removeModifier(id);
        if (amount != 0) {
            instance.addTransientModifier(new AttributeModifier(id, amount, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
        }
    }

    /** Chew / bite-dig rate x; arms do the digging. */
    public double digRate() {
        return Math.pow(ARM_DIG, (anatomy.has(GlyphidAnatomy.Part.ARM_L) ? 0 : 1) + (anatomy.has(GlyphidAnatomy.Part.ARM_R) ? 0 : 1));
    }

    /** Severed parts drain {@link GlyphidAnatomy.Part#CENTER}; drained => dies of it. Not AI: NoAI bugs bleed too. */
    private void bleed() {
        double rate = anatomy.bleed();
        if (rate <= 0 || tickCount % 20 != 0 || !isAlive()) {
            return;
        }
        if (anatomy.drain(rate)) {
            killRatio = 0;
            kill();
            return;
        }
        super.setHealth(anatomy.health(getMaxHealth()));
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        Entity attacker = source.getEntity();
        if (attacker instanceof EntityGlyphid || (attacker != null && attacker.getTags().contains(RUBBLE_TAG))) {
            return false;
        }
        if (level().isClientSide) {
            return super.hurt(source, amount);
        }
        for (int i = 0; i < capSlots.size(); i++) {
            if (!capSlots.get(i).hurt(this, capStates[i], source, amount)) {
                return false;
            }
        }
        Hit outer = hit;
        Hit h = new Hit(source, weights(source), isExplosionDamage(source));
        hit = h;
        float before = getHealth();
        healthBefore = before;
        boolean landed;
        try {
            landed = super.hurt(source, amount);
        } finally {
            hit = outer;
        }
        // On the raw amount, not what got through.
        if (landed) {
            chipPlates(h.weights, amount);
            flinch(h, before - getHealth());
        }
        return landed;
    }

    /** Share of max health taken by one hit => full flinch; plates that stop everything still jolt. */
    private static final float FLINCH_FULL = 0.25F, FLINCH_LEAST = 0.2F;
    private int flinchParts, flinchTick;
    private float flinchStrength;
    /** Client: parts that drew blood since {@link #takeWound}. */
    private int wound;
    private float woundStrength, takenStrength;

    /** Client: {@link GlyphidAnatomy.Part#bit} mask of new wounds, 0 none. */
    public int takeWound() {
        int parts = wound;
        takenStrength = woundStrength;
        wound = 0;
        woundStrength = 0;
        return parts;
    }

    /** Strength 0..1 of the last {@link #takeWound}. */
    public float woundStrength() {
        return takenStrength;
    }

    public boolean walking() {
        return entityData.get(DW_GAIT);
    }

    private static final int VOICE_GAP = 3;
    private float healthBefore;
    private int voicedTick;

    /** Automatic fire: at most one per {@link #VOICE_GAP} ticks. Unlocated damage (fire, poison): vanilla's. */
    @Override
    protected void playHurtSound(DamageSource source) {
        int struck = 0;
        for (double w : hit.weights) {
            struck += w > 0 ? 1 : 0;
        }
        if (struck != 1 && !hit.blast) {
            super.playHurtSound(source);
        } else if (tickCount - voicedTick >= VOICE_GAP) {
            voicedTick = tickCount;
            if (getHealth() < healthBefore) {
                playSound(ColonyContent.GLYPHID_SPLAT.get(), 0.8F, getVoicePitch());
                playSound(ColonyContent.GLYPHID_HURT.get(), getSoundVolume(), getVoicePitch());
            } else {
                playSound(ColonyContent.GLYPHID_PLATE.get(), getSoundVolume(), getVoicePitch());
            }
        }
    }

    @Override
    protected net.minecraft.sounds.SoundEvent getDeathSound() {
        return ColonyContent.GLYPHID_DEATH.get();
    }

    /** Big ones low. */
    public float pitchOfSize() {
        return (float) Math.clamp(Math.pow(getGlyphidScale(), -0.45), 0.65, 1.2);
    }

    @Override
    public float getVoicePitch() {
        return pitchOfSize() * (0.93F + 0.14F * random.nextFloat());
    }

    /** Struck parts recoil; unlocated damage (fire, poison) does not. */
    private void flinch(Hit h, float dealt) {
        double top = 0;
        int struck = 0;
        for (double w : h.weights) {
            top = Math.max(top, w);
            struck += w > 0 ? 1 : 0;
        }
        if (struck == 0 || struck > 1 && !h.blast) {
            return;
        }
        int parts = 0;
        for (int i = 0; i < h.weights.length; i++) {
            parts |= h.weights[i] >= top * 0.5 ? 1 << i : 0;
        }
        // Any wound >= 1 level, 0 = stopped by the plates.
        float strength = dealt <= 0 ? 0 : Math.clamp(dealt / (getMaxHealth() * FLINCH_FULL), 1.0F / FLINCH_LEVELS, 1.0F);
        if (flinchTick != tickCount) {
            flinchTick = tickCount;
            flinchParts = 0;
            flinchStrength = 0;
        }
        flinchParts |= parts;
        flinchStrength = Math.max(flinchStrength, strength);
        animator.hit(parts, Math.max(strength, FLINCH_LEAST));
        entityData.set(DW_FLINCH, flinchParts | Math.round(flinchStrength * FLINCH_LEVELS) << FLINCH_STRENGTH
                | tickCount << FLINCH_TICK);
    }

    /** Each struck plated part may lose a plate, on its share of the raw amount. */
    private void chipPlates(double[] weights, float amount) {
        double sum = 0;
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            sum += weights[p.ordinal()];
        }
        byte plates = armor();
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            int on = plates & p.plates;
            if (on != 0 && weights[p.ordinal()] > 0 && isArmorBroken((float) (amount * weights[p.ordinal()] / sum))) {
                int[] bits = new int[Integer.bitCount(on)];
                for (int b = 0, n = 0; b < 5; b++) {
                    if ((on & 1 << b) != 0) {
                        bits[n++] = 1 << b;
                    }
                }
                plates &= (byte) ~bits[random.nextInt(bits.length)];
            }
        }
        if (plates != armor()) {
            entityData.set(DW_ARMOR, plates);
            playSound(ColonyContent.GLYPHID_PLATE.get(), 1.0F, 0.75F * getVoicePitch());
        }
    }

    @Override
    public void die(DamageSource source) {
        boolean wasDead = dead;
        super.die(source);
        if (level().isClientSide || wasDead) {
            return;
        }
        if (ragdolls() && WFSystems.enabled("ragdoll")) {
            GlyphidRagdolls.died(this, source, killRatio, isExplosionDamage(source), entityData.get(DW_LOST), killDrained);
        }
        for (int i = 0; i < capSlots.size(); i++) {
            capSlots.get(i).died(this, capStates[i], source);
        }
    }

    /** Client ragdoll unless a capability runs the death. */
    private boolean ragdolls() {
        return owningDeath() < 0;
    }

    private int owningDeath() {
        for (int i = 0; i < capSlots.size(); i++) {
            if (capSlots.get(i).ownsDeath()) {
                return i;
            }
        }
        return -1;
    }

    /** A death-owning capability keeps the entity for its whole sequence; vanilla discards after 20 ticks. */
    @Override
    protected void tickDeath() {
        int i = owningDeath();
        if (i < 0) {
            super.tickDeath();
        } else {
            capSlots.get(i).tickDeath(this, capStates[i]);
        }
    }

    @Override
    public boolean fireImmune() {
        return caste().fireImmune();
    }

    /** Client: a ragdoll took the body; the removal poof would pop where the entity stood. */
    private boolean ragdolled;

    public void markRagdolled() {
        ragdolled = true;
    }

    /** {@code 60} = removal poof. */
    private static final byte POOF = 60;

    @Override
    public void handleEntityEvent(byte id) {
        if (id != POOF || !ragdolled) {
            super.handleEntityEvent(id);
        }
    }

    /** Plate off chance {@code (k x amount)^2 %}, k = caste {@code plate_break}. */
    public boolean isArmorBroken(float amount) {
        return random.nextInt(100) <= Math.min(Math.pow(amount * caste().plateBreak(), 2), 100);
    }

    /** Put a plate pattern back, for a body rebuilt from a {@code SimGlyphid}. Not a gameplay setter. */
    void setArmor(byte plates) {
        entityData.set(DW_ARMOR, plates);
    }

    /** Parts back, for a body rebuilt from a {@code SimGlyphid}; before its health. Not a gameplay setter. */
    void setAnatomy(CompoundTag tag) {
        anatomy.load(tag);
        entityData.set(DW_LOST, anatomy.destroyed());
        limbs();
        super.setHealth(anatomy.dead() ? 0 : anatomy.health(getMaxHealth()));
    }

    CompoundTag anatomyTag() {
        return anatomy.save();
    }

    public byte armor() {
        return entityData.get(DW_ARMOR);
    }

    public byte subtype() {
        return entityData.get(DW_SUBTYPE);
    }

    public void setSubtype(byte subtype) {
        entityData.set(DW_SUBTYPE, subtype);
        applyEntityAttributes();
    }

    // --- behaviour ---

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();

        if (!hasHome) {
            homeX = (int) getX();
            homeY = (int) getY();
            homeZ = (int) getZ();
            hasHome = true;
        }

        if (hasEffect(MobEffects.BLINDNESS)) {
            onBlinded();
        }

        if (isAirborne() && (getCurrentTask() != GlyphidTasks.TASK_FOLLOW || isInWater())) {
            setAirborne(false);
        }

        if (getCurrentTask() == GlyphidTasks.TASK_FOLLOW) {
            if (isAtDestination() && !hasWaypoint) {
                setCurrentTask(GlyphidTasks.TASK_IDLE, null);
            }
        } else if (getCurrentTask() == GlyphidTasks.TASK_DIG
                && tickCount % GlyphidTasks.DIG_EXPLOSION_INTERVAL_TICKS == 0
                && isAtDestination()) {
            dig();
        }

        mind.track(getTarget(), tickCount);
        stepOrder();
        for (int i = 0; i < capSlots.size(); i++) {
            capSlots.get(i).serverStep(this, capStates[i]);
        }

        setBesideClimbableBlock(surfaceWalk.active() || tickCount < mind.crawlUntil);
        setGait(!anchored && (getNavigation().isInProgress() || getMoveControl().hasWanted()));

        if (tickCount % 100 == 0) {
            swing(InteractionHand.MAIN_HAND);
        }
    }

    /** Take a bite out of the dig site, then go back to whatever this bug was doing before. */
    protected void dig() {
        if (random.nextDouble() < digRate()) {
            digAt(taskX, taskY + 2, taskZ);
        }
        setCurrentTask(previousTask, previousWaypoint);
    }

    /** Chew one bite, leaving orders alone, so something blocked on its way can bite through. */
    public void digAt(int x, int y, int z) {
        swing(InteractionHand.MAIN_HAND);

        long t = SwarmProfiler.begin();
        long pathBefore = SwarmProfiler.accrued(SwarmProfiler.Phase.PATH);
        ExplosionAEF blast = new ExplosionAEF(level(), x, y, z, blastSize, this);
        DigCapability.Params dig = caste().params(Capabilities.DIG);
        blast.setBlockAllocator(new BlockAllocatorGlyphidDig(dig != null ? dig.ceiling() : 0, EntityGlyphid::isSpawnerBlock));
        blast.setBlockProcessor(new BlockProcessorStandard().setNoDrop());
        blast.setEntityProcessor(null);
        blast.setPlayerProcessor(null);
        blast.explode();
        SwarmProfiler.endExcluding(SwarmProfiler.Phase.DIG, t, SwarmProfiler.Phase.PATH, pathBefore);
    }

    /**
     * What this glyphid would attack if it looked right now: players first and furthest, then anything alive and
     * worth biting: livestock and villagers included, since a colony that walked past a farm would not read as an
     * infestation.
     */
    public @Nullable LivingEntity findTargetCandidate() {
        if (hasEffect(MobEffects.BLINDNESS)) return null;

        GlyphidCaste.Senses senses = caste().senses();
        // Feeding: only a player walking in on it, else the respawned victim 100 blocks off ends every meal.
        double radius = !feeding && senses.extended() && ColonyConfig.extendedTargeting() ? EXTENDED_RANGE : senses.range();

        LivingEntity assigned = senses.orders() ? assignedTarget(radius) : null;
        if (assigned != null) {
            return assigned;
        }

        Player player = level().getNearestPlayer(getX(), getY(), getZ(), radius, e -> e.isAlive()
                && (feeding || senses.ignoreCreative() ? EntitySelector.NO_CREATIVE_OR_SPECTATOR : EntitySelector.NO_SPECTATORS).test(e));
        if (player != null) {
            return player;
        }
        return senses.prey() && !feeding ? nearestPrey(Math.min(radius, PREY_RANGE)) : null;
    }

    /**
     * @return the player this glyphid's squad was pointed at, if they are alive and in range.
     */
    private @Nullable LivingEntity assignedTarget(double radius) {
        if (objective == null || objective.player() == null || !(level() instanceof ServerLevel server)) {
            return null;
        }
        if (!(server.getEntity(objective.player()) instanceof LivingEntity assigned)) {
            return null;
        }
        return assigned.isAlive() && distanceToSqr(assigned) <= radius * radius ? assigned : null;
    }

    /**
     * @return the nearest non-player thing worth attacking, or null.
     */
    protected @Nullable LivingEntity nearestPrey(double radius) {
        AABB box = getBoundingBox().inflate(radius);

        Iterable<LivingEntity> candidates = PreyTracker.worthScanning(level())
                ? PreyTracker.prey(level())
                : level().getEntitiesOfClass(LivingEntity.class, box, EntityGlyphid::isPrey);

        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (LivingEntity candidate : candidates) {
            if (!candidate.getBoundingBox().intersects(box) || !isPrey(candidate)) {
                continue;
            }
            double distSq = candidate.distanceToSqr(this);
            if (distSq < bestSq) {
                bestSq = distSq;
                best = candidate;
            }
        }
        return best;
    }

    static boolean isPrey(LivingEntity entity) {
        return entity.isAlive()
                && entity.attackable()
                && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(entity)
                && !(entity instanceof EntityGlyphid)
                && !(entity instanceof Monster);
    }

    public boolean canDig() {
        DigCapability.Params dig = caste().params(Capabilities.DIG);
        return dig != null && DigCapability.active(dig);
    }

    /** Dig params, or null: cannot chew. */
    public @Nullable DigCapability.Params digParams() {
        return caste().params(Capabilities.DIG);
    }

    /** Blind glyphids stop hunting; the big castes lash out at the light source that did it. */
    void onBlinded() {
        setTarget(null);
        getNavigation().stop();

        if (getGlyphidScale() < 1.25 || tickCount % 20 != 0) {
            return;
        }

        for (int i = 0; i < 16; i++) {
            float angle = (float) Math.toRadians(360D / 16 * i);
            Vec3 rot = new Vec3(0, 0, 4).yRot(angle);
            Vec3 from = new Vec3(getX(), getY() + 1, getZ());
            Vec3 to = new Vec3(getX() + rot.x, getY() + 1, getZ() + rot.z);

            ClipContext context = new ClipContext(from, to, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty());
            BlockHitResult hit = level().clip(context);

            if (hit.getType() == HitResult.Type.BLOCK) {
                BlockPos pos = hit.getBlockPos();
                Block block = level().getBlockState(pos).getBlock();

                if (isLanternBlock(block)) {
                    setYRot(360F / 16 * i);
                    swing(InteractionHand.MAIN_HAND);
                    level().destroyBlock(pos, false, this);
                }
            }
        }
    }

    boolean isLanternBlock(Block block) {
        return block == Blocks.LANTERN || block == Blocks.SOUL_LANTERN;
    }

    /** Blocks the colony will not chew through, whatever their resistance: its own mound. */
    public static boolean isSpawnerBlock(BlockState state) {
        Block block = state.getBlock();
        return block instanceof GlyphidSpawnerBlock || block instanceof GlyphidNestBlock;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return getTarget() == null && !feeding && getCurrentTask() == GlyphidTasks.TASK_IDLE && tickCount > 100;
    }

    @Override
    protected void dropCustomDeathLoot(ServerLevel level, DamageSource damageSource, boolean recentlyHit) {
        super.dropCustomDeathLoot(level, damageSource, recentlyHit);

        int looting = 0;
        if (damageSource.getEntity() instanceof LivingEntity attacker) {
            Holder<Enchantment> lootingEnchant = level.registryAccess()
                    .lookupOrThrow(Registries.ENCHANTMENT)
                    .getOrThrow(Enchantments.LOOTING);
            looting = EnchantmentHelper.getEnchantmentLevel(lootingEnchant, attacker);
        }

        dropGlyphidLoot(level, looting);
    }

    /** Caste-specific drops. Empty until the glyphid item set lands with the hive port. */
    protected void dropGlyphidLoot(ServerLevel level, int looting) {
    }

    @Override
    public boolean doHurtTarget(Entity target) {
        swing(InteractionHand.MAIN_HAND);

        if (subtype() == TYPE_INFECTED && target instanceof LivingEntity livingTarget) {
            livingTarget.addEffect(new MobEffectInstance(MobEffects.POISON, 100, 2));
            livingTarget.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 100, 0));
        }

        if (!super.doHurtTarget(target)) {
            return false;
        }
        for (int i = 0; i < capSlots.size(); i++) {
            capSlots.get(i).bit(this, capStates[i], target);
        }
        return true;
    }

    // --- brain ---

    /** Speed every walk is issued at. On the body: a plan says where to go, the body says how fast. */
    public double aiSpeed() {
        return 1.0D;
    }

    @Override
    public int carrierId() {
        return getId();
    }

    @Override
    public boolean carrierAlive() {
        return isAlive();
    }

    @Override
    public GlyphidMind mind() {
        return mind;
    }

    @Override
    public double carrierX() {
        return getX();
    }

    @Override
    public double carrierY() {
        return getY();
    }

    @Override
    public double carrierZ() {
        return getZ();
    }

    @Override
    public double carrierWidth() {
        return getBbWidth();
    }

    @Override
    public boolean carrierPushable() {
        return isAlive() && !isPassenger() && !isAirborne() && !anchored;
    }

    @Override
    public void carrierPush(double dx, double dz) {
        push(dx, 0.0, dz);
    }

    /** How near the slot centre a glyphid has to get before it sits down. */
    private static final double ANCHOR_REACH = 0.5;
    /** Ticks to reach a claimed slot before giving it back, so one that cannot get there blocks nothing. */
    private static final int ANCHOR_WALK_TICKS = 100;
    /** How far below the deck a recruit has to be for its walk to count as a fall rather than a detour. */
    private static final double ANCHOR_FALL = 4.0;

    public @Nullable GlyphidBridge bridge() {
        return bridge;
    }

    boolean isAnchored() {
        return anchored;
    }

    /** Whether this glyphid is doing bridge work, either walking out to a slot or holding one. */
    public boolean hasBridgeSlot() {
        return bridgeSlot != null;
    }

    /** Take a slot offered by {@link GlyphidBridges#recruit}. */
    public void takeBridgeSlot(GlyphidBridge bridge, GlyphidBridge.Slot slot) {
        this.bridge = bridge;
        this.bridgeSlot = slot;
        this.bridgeClaimedAt = tickCount;
        GlyphidBody.clearCracks(this, mind);
        mind.stopChewing();
        getNavigation().stop();
    }

    /** Stop being part of a bridge, whether seated or still walking out. */
    public void dropBridgeSlot() {
        if (anchored) {
            setNoGravity(false);
            anchored = false;
        }
        bridge = null;
        bridgeSlot = null;
    }

    /**
     * One tick of being part of a bridge: walk out to the slot, then hold it.
     *
     * @return true while this glyphid is on bridge duty and the brain should be left alone
     */
    public boolean tickBridgeSlot(ServerLevel level) {
        GlyphidBridge span = bridge;
        GlyphidBridge.Slot slot = bridgeSlot;
        if (span == null || slot == null) {
            return false;
        }
        if (slot.occupantId() != getId()) {
            // The claim timed out and somebody nearer took the slot.
            dropBridgeSlot();
            return false;
        }

        double x = slot.x + 0.5;
        double z = slot.z + 0.5;
        double y = span.deckY - getBbHeight();

        if (anchored) {
            if (distanceToSqr(x, y, z) > 1.0E-6) {
                setPos(x, y, z);
            }
            setDeltaMovement(Vec3.ZERO);
            return true;
        }

        int[] approach = span.approach(slot);
        double dx = approach[0] + 0.5 - getX();
        double dz = approach[1] + 0.5 - getZ();
        if (dx * dx + dz * dz <= ANCHOR_REACH * ANCHOR_REACH) {
            anchored = true;
            getNavigation().stop();
            setNoGravity(true);
            setPos(x, y, z);
            setDeltaMovement(Vec3.ZERO);
            GlyphidBridges.seat(level, span, slot, getBoundingBox());
            return true;
        }
        if (tickCount - bridgeClaimedAt > ANCHOR_WALK_TICKS || getY() < span.deckY - ANCHOR_FALL) {
            GlyphidBridges.release(level, this);
            return false;
        }
        getMoveControl().setWantedPosition(approach[0] + 0.5, span.deckY, approach[1] + 0.5, aiSpeed());
        return true;
    }

    /** An anchor is a floor. Nothing else about a glyphid is solid, and nothing else here returns true. */
    @Override
    public boolean canBeCollidedWith() {
        return anchored;
    }

    @Override
    public boolean isPushable() {
        return !anchored && super.isPushable();
    }

    /**
     * A glyphid killed mid-bite leaves its cracks on the block, and the client only expires an abandoned overlay
     * after twenty seconds.
     */
    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide) {
            GlyphidBody.clearCracks(this, mind);
            if (bridgeSlot != null && level() instanceof ServerLevel server) {
                // Takes the rest of the span with it: the deck past a hole cannot be reached.
                GlyphidBridges.release(server, this);
            }
        }
        super.remove(reason);
    }

    @Override
    public GlyphidSnapshot snapshot(ServerLevel level) {
        return GlyphidBody.snapshot(this);
    }

    @Override
    public void apply(ServerLevel level, GlyphidPlan plan) {
        GlyphidBody.apply(this, plan);
    }

    // --- colony tasks ---

    public int getCurrentTask() {
        return currentTask;
    }

    public @Nullable GlyphidWaypoint getWaypoint() {
        return taskWaypoint;
    }

    public void setCurrentTask(int task, @Nullable GlyphidWaypoint waypoint) {
        this.currentTask = task;
        this.taskWaypoint = waypoint;
        this.hasWaypoint = waypoint != null;

        if (taskWaypoint != null) {
            taskX = (int) taskWaypoint.getX();
            taskY = (int) taskWaypoint.getY();
            taskZ = (int) taskWaypoint.getZ();

            if (taskWaypoint.highPriority) {
                setTarget(null);
                getNavigation().stop();
            }
        }
        carryOutTask();
    }

    void carryOutTask() {
        switch (getCurrentTask()) {
            case GlyphidTasks.TASK_RETREAT_FOR_REINFORCEMENTS -> {
                if (taskWaypoint != null) {
                    communicate(GlyphidTasks.TASK_FOLLOW, taskWaypoint);
                    setCurrentTask(GlyphidTasks.TASK_FOLLOW, taskWaypoint);
                }
            }
            case GlyphidTasks.TASK_INITIATE_RETREAT -> {
                if (level() instanceof ServerLevel serverLevel && taskWaypoint == null) {
                    initiateRetreat(serverLevel);
                }
            }
            default -> {
            }
        }
    }

    /** Drop a waypoint on home carrying a second one back here, so reinforcements know where the fight is. */
    private void initiateRetreat(ServerLevel serverLevel) {
        EntityType<GlyphidWaypoint> type = ColonyContent.GLYPHID_WAYPOINT.get();

        GlyphidWaypoint additional = new GlyphidWaypoint(type, serverLevel);
        additional.moveTo(getX(), getY(), getZ(), 0F, 0F);

        GlyphidWaypoint home = new GlyphidWaypoint(type, serverLevel);
        home.setWaypointType(GlyphidTasks.TASK_RETREAT_FOR_REINFORCEMENTS);
        home.setAdditionalWaypoint(additional);
        home.setHighPriority();
        home.moveTo(homeX, homeY, homeZ, 0F, 0F);
        serverLevel.addFreshEntity(home);

        this.taskWaypoint = home;
        communicate(GlyphidTasks.TASK_FOLLOW, home);
        setCurrentTask(GlyphidTasks.TASK_FOLLOW, taskWaypoint);
    }

    /** Pass an order to every non-scout bug in the waypoint's radius. Scouts carry their own orders. */
    public void communicate(int task, @Nullable GlyphidWaypoint waypoint) {
        int radius = waypoint != null ? waypoint.radius : 4;
        AABB bb = new AABB(getX(), getY(), getZ(), getX(), getY(), getZ()).inflate(radius);

        List<Entity> bugs = level().getEntities(this, bb);
        for (Entity e : bugs) {
            if (e instanceof EntityGlyphid bug && !bug.caste().solitary() && bug.getCurrentTask() != task) {
                bug.setCurrentTask(task, waypoint);
            }
        }
    }

    /** Pull the destination height onto real terrain once its column is loaded. */
    public void resolveTaskHeight() {
        if (!level().hasChunk(taskX >> 4, taskZ >> 4)) {
            return;
        }
        taskY = level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, taskX, taskZ);
    }

    public boolean isAtDestination() {
        if (order != null) {
            return position().distanceToSqr(taskX + 0.5, taskY, taskZ + 0.5) <= order.radius() * order.radius();
        }
        long thresholdSq = hasWaypoint && taskWaypoint != null
                ? (long) taskWaypoint.radius * taskWaypoint.radius
                : GlyphidTasks.DEFAULT_DESTINATION_RADIUS_SQ;
        double dx = taskX - getX();
        double dy = taskY - getY();
        double dz = taskZ - getZ();
        return (dx * dx + dy * dy + dz * dz) <= (double) thresholdSq;
    }

    boolean expandHive() {
        return false;
    }

    // --- movement quirks ---

    @Override
    protected void updateSwingTime() {
        int duration = swingDuration();

        if (swinging) {
            swingTime++;
            if (swingTime >= duration) {
                swingTime = 0;
                swinging = false;
            }
        } else {
            swingTime = 0;
        }

        attackAnim = (float) swingTime / (float) duration;
    }

    public int swingDuration() {
        return caste().swingTicks();
    }

    /** Glyphids are not slowed by cobwebs or soul sand: a swarm bogged down in terrain stops being a swarm. */
    @Override
    public void makeStuckInBlock(BlockState state, Vec3 motionMultiplier) {
    }

    @Override
    public int getMaxAirSupply() {
        return MAX_AIR;
    }

    /** Climbing is off in the air: vanilla clamps a climber's motion, so a brushed wall would drop it. Ledges too low for {@link SurfaceWalk}: straight up. */
    @Override
    public boolean onClimbable() {
        return !isAirborne() && (isBesideClimbableBlock() || horizontalCollision && !level().isClientSide);
    }

    public boolean isBesideClimbableBlock() {
        return entityData.get(DW_WALL);
    }

    private final GlyphidAnimator animator = new GlyphidAnimator();
    private boolean gaitFlag;

    public GlyphidAnimator animator() {
        return animator;
    }

    /** Turns 0..1 every {@code ticks}. Level clock => same on both sides; {@link #PHASES} offsets, so a crowd shares poses. */
    public float cycle(int ticks, float partialTick) {
        float turns = (level().getGameTime() % ticks + partialTick) / ticks + (getId() % PHASES) / (float) PHASES;
        return turns - (int) turns;
    }

    public float idleTime(float partialTick) {
        return cycle(Math.round(GlyphidMotion.IDLE_SECONDS * 20), partialTick) * GlyphidMotion.IDLE_SECONDS;
    }

    /** Fades out with the stride. */
    public float idleWeight(float partialTick) {
        return 1 - Math.max(Math.abs(animator.stride(partialTick)), Math.abs(animator.turn(partialTick)));
    }

    private static final int PHASES = 8;

    private void setGait(boolean walking) {
        if (walking != gaitFlag) {
            gaitFlag = walking;
            entityData.set(DW_GAIT, walking);
        }
    }

    private static final int GAIT_SYNC = 10;

    private final GlyphidStance stance = new GlyphidStance();

    public GlyphidStance stance() {
        return stance;
    }

    /** Both sides; climbing counts (vertical motion), turning on the spot counts. */
    private void stepAnimation() {
        double dx = getX() - xo, dy = getY() - yo, dz = getZ() - zo;
        double moved = Math.sqrt(dx * dx + dy * dy + dz * dz);
        double yaw = Math.toRadians(yBodyRot);
        boolean back = !stance.tilted() && dz * Math.cos(yaw) - dx * Math.sin(yaw) < -0.5 * moved;
        animator.step((back ? -moved : moved) / getGlyphidScale(), Mth.wrapDegrees(yBodyRot - yBodyRotO),
                entityData.get(DW_GAIT), isAirborne() || crashing());
        if (!level().isClientSide && tickCount % GAIT_SYNC == 0) {
            entityData.set(DW_GAIT_PHASE, (float) (animator.gait(1) % (Math.PI * 2.0)));
        }
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key.equals(DW_CASTE) && anatomy != null) {
            caste = null;
            refreshCaste();
        }
        if (key.equals(DW_GAIT_PHASE) && level().isClientSide && animator != null) {
            animator.phase(entityData.get(DW_GAIT_PHASE));
        }
        // Tick 0: a past hit, sent with the spawn data.
        if (key.equals(DW_FLINCH) && level().isClientSide && tickCount > 0) {
            int hit = entityData.get(DW_FLINCH);
            int parts = hit & (1 << GlyphidAnatomy.PARTS) - 1;
            float strength = (hit >> FLINCH_STRENGTH & FLINCH_LEVELS) / (float) FLINCH_LEVELS;
            animator.hit(parts, Math.max(strength, FLINCH_LEAST));
            if (strength > 0) {
                wound |= parts;
                woundStrength = Math.max(woundStrength, strength);
            }
        }
    }

    void setBesideClimbableBlock(boolean climbable) {
        if (climbable == climbableFlag) {
            return;
        }
        climbableFlag = climbable;
        entityData.set(DW_WALL, climbable);
    }

    /**
     * Written through a mirror, so the common unchanged case costs a boolean compare instead of a trip through the
     * data table.
     */
    @Override
    public void setAggressive(boolean aggressive) {
        if (aggressive == aggressiveFlag) {
            return;
        }
        aggressiveFlag = aggressive;
        super.setAggressive(aggressive);
    }

    // --- persistence ---

    @Override
    public void addAdditionalSaveData(CompoundTag compound) {
        super.addAdditionalSaveData(compound);
        compound.putString("caste", caste().id().toString());
        CompoundTag caps = new CompoundTag();
        for (int i = 0; i < capSlots.size(); i++) {
            CompoundTag t = new CompoundTag();
            capSlots.get(i).save(capStates[i], t);
            if (!t.isEmpty()) {
                caps.put(capSlots.get(i).capability().id().toString(), t);
            }
        }
        compound.put("capabilities", caps);
        compound.putByte("armor", armor());
        compound.putByte("subtype", subtype());
        compound.put("anatomy", anatomy.save());
        // Only the wings are saved, not whether they were in use: a glyphid reloads on the ground.
        compound.putBoolean("canFly", canFly());
        compound.putInt("bombs", bombs);

        compound.putBoolean("hasHome", hasHome);
        compound.putBoolean("garrison", garrison);
        compound.putInt("homeX", homeX);
        compound.putInt("homeY", homeY);
        compound.putInt("homeZ", homeZ);

        compound.putBoolean("hasWaypoint", hasWaypoint);
        compound.putInt("taskX", taskX);
        compound.putInt("taskY", taskY);
        compound.putInt("taskZ", taskZ);

        compound.putBoolean("hasRally", hasRally);
        compound.putInt("rallyX", rallyX);
        compound.putInt("rallyY", rallyY);
        compound.putInt("rallyZ", rallyZ);

        compound.putInt("task", currentTask);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag compound) {
        super.readAdditionalSaveData(compound);
        entityData.set(DW_CASTE, Nbt.getString(compound, "caste"));
        refreshCaste();
        CompoundTag caps = Nbt.getCompound(compound, "capabilities");
        for (int i = 0; i < capSlots.size(); i++) {
            capSlots.get(i).load(capStates[i], Nbt.getCompound(caps, capSlots.get(i).capability().id().toString()));
        }
        entityData.set(DW_ARMOR, Nbt.contains(compound, "armor") ? Nbt.getByte(compound, "armor") : FULL_ARMOR);
        entityData.set(DW_SUBTYPE, Nbt.getByte(compound, "subtype"));
        if (Nbt.contains(compound, "anatomy")) {
            anatomy.load(Nbt.getCompound(compound, "anatomy"));
            entityData.set(DW_LOST, anatomy.destroyed());
            limbs();
        }
        setCanFly(Nbt.getBoolean(compound, "canFly"));
        setAirborne(false);
        bombs = Nbt.getInt(compound, "bombs");

        hasHome = Nbt.getBoolean(compound, "hasHome");
        garrison = Nbt.getBoolean(compound, "garrison");
        homeX = Nbt.getInt(compound, "homeX");
        homeY = Nbt.getInt(compound, "homeY");
        homeZ = Nbt.getInt(compound, "homeZ");

        hasWaypoint = Nbt.getBoolean(compound, "hasWaypoint");
        taskX = Nbt.getInt(compound, "taskX");
        taskY = Nbt.getInt(compound, "taskY");
        taskZ = Nbt.getInt(compound, "taskZ");

        hasRally = Nbt.getBoolean(compound, "hasRally");
        rallyX = Nbt.getInt(compound, "rallyX");
        rallyY = Nbt.getInt(compound, "rallyY");
        rallyZ = Nbt.getInt(compound, "rallyZ");

        currentTask = Nbt.getInt(compound, "task");
        applyEntityAttributes();
    }
}
