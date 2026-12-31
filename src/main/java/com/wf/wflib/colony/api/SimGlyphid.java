package com.wf.wflib.colony.api;

import com.wf.wflib.colony.debug.SwarmBench;
import com.wf.wflib.colony.glyphid.brain.GlyphidBrain;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.colony.glyphid.sim.SimWorldLive;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/** One glyphid, without an entity: §2's T1 tier. */
public final class SimGlyphid implements GlyphidCarrier {

    /** Blocks per tick per point of {@code MOVEMENT_SPEED}. */
    private static final double SPEED_PER_ATTRIBUTE = 0.55;
    /** Height gained or lost per tick. The field connects columns eight blocks apart; snapping teleports. */
    private static final double CLIMB_RATE = 0.4;
    /** How far the ground may be re-read from. Beyond it the record keeps the height it had. */
    private static final double MAX_FALL = 4.0;

    /** Negative, and unique per level. */
    public final int id;
    /** {@link GlyphidCaste} id; resolved per use: packs reload. */
    public final ResourceLocation casteId;

    public double x;
    public double y;
    public double z;
    /** Where it was last tick, so the client can interpolate and the walk cycle has something to run off. */
    public double prevX;
    public double prevY;
    public double prevZ;
    public float yRot;

    public float health;
    public byte armor = EntityGlyphid.FULL_ARMOR;
    /** {@code GlyphidAnatomy} save; null = intact. */
    public @Nullable CompoundTag anatomy;
    public byte subtype = EntityGlyphid.TYPE_NORMAL;
    public boolean persistent;
    /**
     * Carried across the boundary: a garrison bug that lost this on a round trip would stop being counted, and its
     * colony would regrow the population still standing in front of it.
     */
    public boolean garrison;

    /** Its own age, not the game time, so {@link GlyphidBrain#repathDue} staggers records created together. */
    public int tickCount;

    public int task = GlyphidTasks.TASK_FOLLOW;
    public int taskX;
    public int taskY;
    public int taskZ;

    boolean hasHome;
    public int homeX;
    int homeY;
    public int homeZ;

    public boolean hasRally;
    public int rallyX;
    public int rallyY;
    public int rallyZ;

    public int squad;

    private final GlyphidMind mind = new GlyphidMind();

    /** Set once the brain gives up walking round something: a request to become a body that can chew. */
    public boolean wantsChew;
    /** Set by anything that hurts this record. A wounded glyphid becomes real; a fight needs a body. */
    public boolean wounded;

    private double pushX;
    private double pushZ;
    /** The last place the brain told this record to walk to. */
    private boolean hasHop;
    private double hopX;
    private double hopY;
    private double hopZ;
    private boolean hopSampled;
    /** Ground height and the column it was read for, so the heightmap is re-read only when it changes. */
    private int groundColumnX = Integer.MIN_VALUE;
    private int groundColumnZ = Integer.MIN_VALUE;
    private double ground;

    SimGlyphid(int id, ResourceLocation casteId) {
        this.id = id;
        this.casteId = casteId;
        this.health = (float) stats().health();
    }

    /** Unknown (pack removed) => grunt default. */
    public GlyphidCaste caste() {
        GlyphidCaste c = GlyphidCastes.get(casteId);
        return c != null ? c : GlyphidCastes.fallback();
    }

    public GlyphidStats.StatBundle stats() {
        return caste().stats();
    }

    // --- carrier ---

    @Override
    public int carrierId() {
        return id;
    }

    @Override
    public boolean carrierAlive() {
        return health > 0.0F;
    }

    @Override
    public GlyphidMind mind() {
        return mind;
    }

    @Override
    public double carrierX() {
        return x;
    }

    @Override
    public double carrierY() {
        return y;
    }

    @Override
    public double carrierZ() {
        return z;
    }

    @Override
    public double carrierWidth() {
        return caste().width();
    }

    @Override
    public boolean carrierPushable() {
        return carrierAlive();
    }

    @Override
    public void carrierPush(double dx, double dz) {
        pushX += dx;
        pushZ += dz;
    }

    /** The carrier form, for callers that do not know which tier they hold. Same code, world read direct. */
    @Override
    public GlyphidSnapshot snapshot(ServerLevel level) {
        return snapshot(new SimWorldLive(level));
    }

    @Override
    public void apply(ServerLevel level, GlyphidPlan plan) {
        apply(new SimWorldLive(level), plan);
    }

    /** What the brain is allowed to see. */
    public GlyphidSnapshot snapshot(SimWorld world) {
        boolean stagger = SwarmBench.staggerSearches();
        SimWorld.Destination destination = task == GlyphidTasks.TASK_FOLLOW
                ? world.destination(taskX, taskY, taskZ)
                : SimWorld.Destination.NONE;
        if (destination.height() != SimWorld.UNKNOWN
                && GlyphidBrain.repathDue(mind, tickCount, id, true, stagger)) {
            taskY = destination.height();
        }
        return new GlyphidSnapshot(
                id,
                tickCount,
                new Vec3(x, y, z),
                task,
                false,
                0,
                taskX,
                taskY,
                taskZ,
                atDestination(),
                false,
                false,
                true,
                null,
                0.0,
                false,
                false,
                SwarmBench.chargeMelee(),
                stagger,
                flowStep(destination),
                null);
    }

    public void apply(SimWorld world, GlyphidPlan plan) {
        prevX = x;
        prevY = y;
        prevZ = z;

        switch (plan.move()) {
            case FLOW, TUNNEL ->
                // The field hands back the floor of the column, so the step is already a world position.
                    walk(world, plan.hopX() + 0.5, plan.hopY(), plan.hopZ() + 0.5, false);
            case PATH ->
                // No pathfinder. The hop is a waypoint along the bearing, which is all a straight walk needs.
                    aim(world, plan.hopX() + 0.5, plan.hopY(), plan.hopZ() + 0.5, true);
            case CHARGE -> {
                Vec3 destination = plan.destination();
                if (destination != null) {
                    aim(world, destination.x, destination.y, destination.z, true);
                }
            }
            case CHEW -> wantsChew = true;
            case NONE -> {
                if (hasHop) {
                    walk(world, hopX, hopY, hopZ, hopSampled);
                } else {
                    drift(world);
                }
            }
            case STOP -> {
                hasHop = false;
                drift(world);
            }
        }

        if (plan.elapsed() > 0) {
            Vec3 chew = GlyphidBrain.resolve(plan, mind, true);
            if (chew != null) {
                wantsChew = true;
            }
        }
    }

    /** Ask the shared field which way, on the same terms as the entity tier. */
    private @Nullable Vec3 flowStep(SimWorld.Destination destination) {
        GlyphidFlowField field = destination.field();
        if (field == null || mind.chewing) {
            return null;
        }
        double[] step = field.step(x, y, z);
        return step == null ? null : new Vec3(step[0], step[1], step[2]);
    }

    /** Take a new walk and remember it, for the nineteen ticks in twenty the brain leaves it alone. */
    private void aim(SimWorld world, double tx, double ty, double tz, boolean sampleGround) {
        hasHop = true;
        hopX = tx;
        hopY = ty;
        hopZ = tz;
        hopSampled = sampleGround;
        walk(world, tx, ty, tz, sampleGround);
    }

    /**
     * Move one tick toward a point.
     *
     * @param sampleGround true when the height at the far end is a guess and the surface should be consulted.
     *      False for a flow step, whose height came out of the field and is already the floor
     *      of a column something can stand in.
     */
    private void walk(SimWorld world, double tx, double ty, double tz, boolean sampleGround) {
        double speed = stats().movementSpeed() * SPEED_PER_ATTRIBUTE;
        double dx = tx - x;
        double dz = tz - z;
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (distance > 1.0E-4) {
            double reach = Math.min(distance, speed);
            x += dx / distance * reach;
            z += dz / distance * reach;
            yRot = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90.0F;
        }
        spendPush();
        settleOnto(sampleGround ? groundAt(world, x, z) : ty);
    }

    /** Standing still, but still on the ground and still shoved by the crowd. */
    private void drift(SimWorld world) {
        spendPush();
        settleOnto(groundAt(world, x, z));
    }

    private void spendPush() {
        x += pushX;
        z += pushZ;
        pushX = 0.0;
        pushZ = 0.0;
    }

    /** Approach a new floor rather than snapping to it, so a climb takes as long as one and a drop falls. */
    private void settleOnto(double floor) {
        double delta = floor - y;
        if (Math.abs(delta) <= CLIMB_RATE) {
            y = floor;
        } else {
            y += Math.copySign(delta > 0.0 ? CLIMB_RATE : Math.min(MAX_FALL, -delta), delta);
        }
    }

    /**
     * Surface height in a column, re-read only when the column changes, about one lookup every five ticks, which is
     * this tier's entire cost of knowing about terrain.
     */
    private double groundAt(SimWorld world, double px, double pz) {
        int columnX = Mth.floor(px);
        int columnZ = Mth.floor(pz);
        if (columnX == groundColumnX && columnZ == groundColumnZ) {
            return ground;
        }
        int height = world.height(columnX, columnZ);
        if (height == SimWorld.UNKNOWN) {
            // Keeping the last height is what a warband record does for a whole crossing.
            return ground == 0.0 ? y : ground;
        }
        groundColumnX = columnX;
        groundColumnZ = columnZ;
        ground = height;
        return ground;
    }

    boolean atDestination() {
        double dx = taskX - x;
        double dy = taskY - y;
        double dz = taskZ - z;
        return dx * dx + dy * dy + dz * dz <= GlyphidTasks.DEFAULT_DESTINATION_RADIUS_SQ;
    }

    /**
     * Take a hit.
     *
     * @return true if this killed it
     */
    public boolean hurt(float amount) {
        health -= amount;
        wounded = true;
        return health <= 0.0F;
    }

    /** Take everything off a live body that has to survive becoming a record and back again. */
    public static SimGlyphid fromEntity(int id, EntityGlyphid glyphid) {
        SimGlyphid sim = new SimGlyphid(id, glyphid.caste().id());
        sim.x = sim.prevX = glyphid.getX();
        sim.y = sim.prevY = glyphid.getY();
        sim.z = sim.prevZ = glyphid.getZ();
        sim.yRot = glyphid.getYRot();
        sim.health = glyphid.getHealth();
        sim.armor = glyphid.armor();
        sim.anatomy = glyphid.anatomyTag();
        sim.subtype = glyphid.subtype();
        sim.persistent = glyphid.isPersistenceRequired();
        sim.garrison = glyphid.garrison;
        sim.tickCount = glyphid.tickCount;
        sim.task = glyphid.getCurrentTask();
        sim.taskX = glyphid.taskX;
        sim.taskY = glyphid.taskY;
        sim.taskZ = glyphid.taskZ;
        sim.hasHome = glyphid.hasHome;
        sim.homeX = glyphid.homeX;
        sim.homeY = glyphid.homeY;
        sim.homeZ = glyphid.homeZ;
        sim.hasRally = glyphid.hasRally;
        sim.rallyX = glyphid.rallyX;
        sim.rallyY = glyphid.rallyY;
        sim.rallyZ = glyphid.rallyZ;
        sim.squad = glyphid.squad;
        sim.copyMindFrom(glyphid.mind());
        return sim;
    }

    /** Build the body back. */
    public @Nullable EntityGlyphid toEntity(ServerLevel level) {
        GlyphidCaste caste = caste();
        EntityGlyphid glyphid = ColonyContent.GLYPHID.get().create(level);
        if (glyphid == null) {
            return null;
        }
        glyphid.setCaste(caste);
        glyphid.moveTo(x, y, z, yRot, 0.0F);
        if (anatomy != null) {
            glyphid.setAnatomy(anatomy);
        }
        glyphid.setHealth(Math.max(1.0F, health));
        glyphid.setArmor(armor);
        glyphid.setSubtype(subtype);
        if (persistent) {
            glyphid.setPersistenceRequired();
        }
        glyphid.garrison = garrison;
        glyphid.hasHome = hasHome;
        glyphid.homeX = homeX;
        glyphid.homeY = homeY;
        glyphid.homeZ = homeZ;
        glyphid.hasRally = hasRally;
        glyphid.rallyX = rallyX;
        glyphid.rallyY = rallyY;
        glyphid.rallyZ = rallyZ;
        glyphid.squad = squad;
        glyphid.taskX = taskX;
        glyphid.taskY = taskY;
        glyphid.taskZ = taskZ;
        glyphid.setCurrentTask(task, null);
        glyphid.mind().copyFrom(mind);
        return glyphid;
    }

    private void copyMindFrom(GlyphidMind source) {
        mind.copyFrom(source);
    }

    // --- persistence ---

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putInt("id", id);
        tag.putString("caste", casteId.toString());
        tag.putDouble("x", x);
        tag.putDouble("y", y);
        tag.putDouble("z", z);
        tag.putFloat("yRot", yRot);
        tag.putFloat("health", health);
        tag.putByte("armor", armor);
        if (anatomy != null) {
            tag.put("anatomy", anatomy);
        }
        tag.putByte("subtype", subtype);
        tag.putBoolean("persistent", persistent);
        tag.putBoolean("garrison", garrison);
        tag.putInt("age", tickCount);
        tag.putInt("task", task);
        tag.putInt("taskX", taskX);
        tag.putInt("taskY", taskY);
        tag.putInt("taskZ", taskZ);
        tag.putBoolean("hasHome", hasHome);
        tag.putInt("homeX", homeX);
        tag.putInt("homeY", homeY);
        tag.putInt("homeZ", homeZ);
        tag.putBoolean("hasRally", hasRally);
        tag.putInt("rallyX", rallyX);
        tag.putInt("rallyY", rallyY);
        tag.putInt("rallyZ", rallyZ);
        tag.putInt("squad", squad);
        return tag;
    }

    public static SimGlyphid load(CompoundTag tag) {
        ResourceLocation caste = Ids.tryParse(Nbt.getString(tag, "caste"));
        SimGlyphid sim = new SimGlyphid(Nbt.getInt(tag, "id"), caste != null ? caste : GlyphidCastes.FALLBACK);
        sim.x = sim.prevX = Nbt.getDouble(tag, "x");
        sim.y = sim.prevY = Nbt.getDouble(tag, "y");
        sim.z = sim.prevZ = Nbt.getDouble(tag, "z");
        sim.yRot = Nbt.getFloat(tag, "yRot");
        sim.health = Nbt.getFloat(tag, "health");
        sim.armor = Nbt.getByte(tag, "armor");
        sim.anatomy = Nbt.contains(tag, "anatomy") ? Nbt.getCompound(tag, "anatomy") : null;
        sim.subtype = Nbt.getByte(tag, "subtype");
        sim.persistent = Nbt.getBoolean(tag, "persistent");
        sim.garrison = Nbt.getBoolean(tag, "garrison");
        sim.tickCount = Nbt.getInt(tag, "age");
        sim.task = Nbt.getInt(tag, "task");
        sim.taskX = Nbt.getInt(tag, "taskX");
        sim.taskY = Nbt.getInt(tag, "taskY");
        sim.taskZ = Nbt.getInt(tag, "taskZ");
        sim.hasHome = Nbt.getBoolean(tag, "hasHome");
        sim.homeX = Nbt.getInt(tag, "homeX");
        sim.homeY = Nbt.getInt(tag, "homeY");
        sim.homeZ = Nbt.getInt(tag, "homeZ");
        sim.hasRally = Nbt.getBoolean(tag, "hasRally");
        sim.rallyX = Nbt.getInt(tag, "rallyX");
        sim.rallyY = Nbt.getInt(tag, "rallyY");
        sim.rallyZ = Nbt.getInt(tag, "rallyZ");
        sim.squad = Nbt.getInt(tag, "squad");
        sim.mind.reset(sim.id, sim.x, sim.z);
        return sim;
    }
}
