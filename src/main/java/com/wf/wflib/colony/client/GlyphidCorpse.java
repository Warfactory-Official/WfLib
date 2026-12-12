package com.wf.wflib.colony.client;

import com.wf.gemrender.render.PoseCache;
import com.wf.wflib.colony.GlyphidDeathPacket;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import com.wf.wflib.fx.api.Blood;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import com.wf.wflib.fx.api.WFBursts;
import com.wf.wflib.physics.api.BoxBuffer;
import com.wf.wflib.physics.api.ChunkCollisionCache;
import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4d;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * One dead glyphid or one severed part: client sim over a body subset, never synced. Main thread, except {@link #seed}
 * (flywheel worker, joined before tick).
 */
final class GlyphidCorpse implements Ragdoll.World {

    /** Ticks the visual gets to hand over its drawn pose before the rest pose is used. */
    private static final int SEED_WAIT = 2;
    private static final double MAX_START_SPEED = 20.0;
    /** Minecraft mob fall, 0.08 blocks/tick^2: user ruling over 9.81. */
    private static final double GRAVITY = 0.08 * 20 * 20;
    /** Severed piece: extra m/s along the force; tumble rad/s = {@code (CUT_SPIN + PIECE_SPIN x throw) x [0.6, 1]}. */
    private static final double CUT_FLING = 0.5, CUT_SPIN = 12.0, PIECE_SPIN = 2.0;
    /** Stump bleeding: ticks, drop every, drops per, trail splat spacing blocks, splat size. */
    private static final int BLEED_TICKS = 160, DRIP_EVERY = 3, DRIPS = 2, MAX_STUMPS = 4;
    private static final double SPLAT_SPACING = 0.45;
    private static final float SPLAT_SIZE = 0.35f;
    /** Blast: random limb spin rad/s per m/s of throw. */
    private static final double BLAST_SPIN = 0.6;
    /** Blood sprays per corpse; a blast severs ~10 joints => one each = a cloud. */
    private static final int MAX_SPRAYS = 3;
    private int sprays;
    /** Sim bodies bleeding at a stump; last trail splat per stump. */
    private int[] stumps = new int[0];
    private double[] splatAt = new double[0];

    final int entity;
    /** Severed part, not a corpse: never hides the entity. */
    final boolean piece;
    /** Sim body -> {@code GlyphidSkeleton} body. */
    final int[] bodies;
    /** {@code GlyphidSkeleton} joint -> sim joint, -1 absent. */
    private final int[] joints = new int[GlyphidSkeleton.JOINTS];
    final GlyphidCaste caste;
    final double scale;
    final byte armor;
    final ClientLevel level;
    final Ragdoll sim;
    final double[] prevX, prevQ;
    private final GlyphidDeathPacket death;
    private final double ex, ey, ez, yaw, vx, vy, vz;
    private final ChunkCollisionCache cache;
    private final BoxBuffer buffer = new BoxBuffer();
    private double[] flat = new double[64 * 6];
    private long epoch = -1, support;
    /** Pose placed (visual or rest); {@link #start} on the next tick. */
    private volatile boolean seeded;
    private boolean started;
    int age;
    int light;

    /** @param mask {@code GlyphidSkeleton} bodies simulated */
    GlyphidCorpse(EntityGlyphid bug, GlyphidCaste caste, int mask, boolean piece, GlyphidDeathPacket death) {
        entity = bug.getId();
        this.piece = piece;
        this.caste = caste;
        scale = bug.getGlyphidScale();
        armor = bug.armor();
        level = (ClientLevel) bug.level();
        bodies = GlyphidSkeleton.indices(mask);
        for (int j = 0, n = 0; j < GlyphidSkeleton.JOINTS; j++) {
            boolean kept = (mask & 1 << GlyphidSkeleton.JOINT_PARENT[j]) != 0 && (mask & 1 << GlyphidSkeleton.JOINT_CHILD[j]) != 0;
            joints[j] = kept ? n++ : -1;
        }
        sim = new Ragdoll(GlyphidSkeleton.of(scale, mask));
        sim.gravity = GRAVITY;
        prevX = new double[sim.x.length];
        prevQ = new double[sim.q.length];
        this.death = death;
        ex = bug.getX();
        ey = bug.getY();
        ez = bug.getZ();
        yaw = bug.yBodyRot;
        double speed = Math.sqrt(Mth.lengthSquared(bug.getX() - bug.xOld, bug.getY() - bug.yOld, bug.getZ() - bug.zOld)) * 20;
        double k = speed > MAX_START_SPEED ? MAX_START_SPEED / speed : 1;
        vx = (bug.getX() - bug.xOld) * 20 * k;
        vy = (bug.getY() - bug.yOld) * 20 * k;
        vz = (bug.getZ() - bug.zOld) * 20 * k;
        cache = ChunkCollisionCache.of(level);
    }

    boolean seeded() {
        return seeded;
    }

    boolean started() {
        return started;
    }

    /** From the visual's last drawn pose: body = {@code origin + root x node global x T(-pivot) x unposed}. */
    void seed(Vec3i origin, Matrix4fc root, PoseCache.Pose posed) {
        if (seeded) {
            return;
        }
        Matrix4d world = new Matrix4d().translation(origin.getX(), origin.getY(), origin.getZ()).mul(new Matrix4d(root));
        Matrix4f bone = new Matrix4f();
        Matrix4d w = new Matrix4d();
        for (int i = 0; i < bodies.length; i++) {
            GlyphidSkeleton.Part p = GlyphidSkeleton.PARTS[bodies[i]];
            w.set(world).mul(new Matrix4d(posed.boneMatrix(p.node(), bone)))
                    .translate(-p.pivot().x, -p.pivot().y, -p.pivot().z).mul(p.unposed());
            place(i, w);
        }
        seeded = true;
    }

    /** Joint zero at the entity: no drawn pose to start from. */
    private void seedRest() {
        Matrix4d w = new Matrix4d();
        for (int i = 0; i < bodies.length; i++) {
            w.translation(ex, ey + 1.0 / 128.0, ez).rotateY(Math.toRadians(-yaw)).scale(scale)
                    .mul(GlyphidSkeleton.PARTS[bodies[i]].frame());
            place(i, w);
        }
        seeded = true;
    }

    private final Quaterniond rotation = new Quaterniond();
    private final Vector3d position = new Vector3d();

    private void place(int i, Matrix4d w) {
        w.getTranslation(position);
        GlyphidSkeleton.rotation(w, rotation);
        sim.x[i * 3] = position.x;
        sim.x[i * 3 + 1] = position.y;
        sim.x[i * 3 + 2] = position.z;
        sim.q[i * 4] = rotation.x;
        sim.q[i * 4 + 1] = rotation.y;
        sim.q[i * 4 + 2] = rotation.z;
        sim.q[i * 4 + 3] = rotation.w;
    }

    private void start() {
        GlyphidDeathPacket d = death;
        RandomSource random = RandomSource.create(d.seed());
        sim.kick(vx + d.kickX(), vy + d.kickY(), vz + d.kickZ());
        int struck = local(d.body());
        if (struck >= 0) {
            int b = struck * 3;
            double m = 1.0 / sim.skeleton.inverseMass[struck];
            sim.impulse(struck, sim.x[b], sim.x[b + 1], sim.x[b + 2], d.pushX() * m, d.pushY() * m, d.pushZ() * m);
        }
        double throwSpeed = Math.sqrt(d.kickX() * d.kickX() + d.kickY() * d.kickY() + d.kickZ() * d.kickZ());
        if (piece) {
            tumble((1 << bodies.length) - 1, (CUT_SPIN + PIECE_SPIN * throwSpeed) * (0.6 + 0.4 * random.nextDouble()),
                    random);
            bleed(sim.skeleton.root);
        } else if (struck < 0 && throwSpeed > 0) {
            for (int i = 0; i < bodies.length; i++) {
                if (bodies[i] >= GlyphidSkeleton.LEG_UPPER) {
                    double s = throwSpeed * BLAST_SPIN;
                    sim.spin(i, (random.nextDouble() - 0.5) * 2 * s, (random.nextDouble() - 0.5) * 2 * s,
                            (random.nextDouble() - 0.5) * 2 * s);
                }
            }
        }
        for (int j = 0; j < GlyphidSkeleton.JOINTS; j++) {
            if ((d.cuts() & 1 << j) != 0 && joints[j] >= 0) {
                sever(joints[j], random, d);
            }
        }
        if (piece) {
            spray(sim.x[0], sim.x[1], sim.x[2], 1.0 + throwSpeed * CUT_FLING, random);
        }
        System.arraycopy(sim.x, 0, prevX, 0, prevX.length);
        System.arraycopy(sim.q, 0, prevQ, 0, prevQ.length);
        light = LevelRenderer.getLightColor(level, BlockPos.containing(sim.x[0], sim.x[1], sim.x[2]));
        started = true;
    }

    /** Sim body of {@code GlyphidSkeleton} body {@code body}, -1 absent. */
    private int local(int body) {
        return body < 0 ? -1 : Math.max(java.util.Arrays.binarySearch(bodies, body), -1);
    }

    private void sever(int j, RandomSource random, GlyphidDeathPacket d) {
        sim.cut[j] = true;
        int child = sim.skeleton.joints[j].b, parent = sim.skeleton.joints[j].a;
        int c = child * 3, p = parent * 3;
        double dx = sim.x[c] - sim.x[p], dy = sim.x[c + 1] - sim.x[p + 1], dz = sim.x[c + 2] - sim.x[p + 2];
        double len = Math.max(Math.sqrt(dx * dx + dy * dy + dz * dz), 1.0e-6);
        double fling = CUT_FLING * (1.0 + Math.sqrt(d.kickX() * d.kickX() + d.kickY() * d.kickY() + d.kickZ() * d.kickZ()));
        sim.v[c] += dx / len * fling;
        sim.v[c + 1] += dy / len * fling + fling * 0.5;
        sim.v[c + 2] += dz / len * fling;
        tumble(below(child), CUT_SPIN * (0.6 + 0.4 * random.nextDouble()), random);
        bleed(child);
        bleed(parent);
        spray((sim.x[c] + sim.x[p]) * 0.5, (sim.x[c + 1] + sim.x[p + 1]) * 0.5, (sim.x[c + 2] + sim.x[p + 2]) * 0.5, fling,
                random);
    }

    private void spray(double x, double y, double z, double fling, RandomSource random) {
        if (sprays++ >= MAX_SPRAYS) {
            return;
        }
        FlywheelEffectManager.spawn(WFBursts.bloodSpray(level, x, y, z, (float) (0.3 * scale), (float) (0.15 * fling),
                Blood.GLYPHID, random));
    }

    /** Sim bodies hanging below {@code body} through uncut joints, as a mask. */
    private int below(int body) {
        int set = 1 << body;
        for (boolean grew = true; grew; ) {
            grew = false;
            for (int j = 0; j < sim.skeleton.joints.length; j++) {
                Skeleton.Joint k = sim.skeleton.joints[j];
                if (!sim.cut[j] && (set & 1 << k.a) != 0 && (set & 1 << k.b) == 0) {
                    set |= 1 << k.b;
                    grew = true;
                }
            }
        }
        return set;
    }

    /** Rigid spin of the {@code set} bodies about their mass centre, random axis: a lone body's spin the joints eat. */
    private void tumble(int set, double rate, RandomSource random) {
        double ax = random.nextGaussian(), ay = random.nextGaussian(), az = random.nextGaussian();
        double len = Math.max(Math.sqrt(ax * ax + ay * ay + az * az), 1.0e-9);
        double wx = ax / len * rate, wy = ay / len * rate, wz = az / len * rate;
        double cx = 0, cy = 0, cz = 0, mass = 0;
        for (int i = 0; i < bodies.length; i++) {
            if ((set & 1 << i) != 0) {
                double m = 1.0 / sim.skeleton.inverseMass[i];
                cx += sim.x[i * 3] * m;
                cy += sim.x[i * 3 + 1] * m;
                cz += sim.x[i * 3 + 2] * m;
                mass += m;
            }
        }
        cx /= mass;
        cy /= mass;
        cz /= mass;
        for (int i = 0; i < bodies.length; i++) {
            if ((set & 1 << i) != 0) {
                double rx = sim.x[i * 3] - cx, ry = sim.x[i * 3 + 1] - cy, rz = sim.x[i * 3 + 2] - cz;
                sim.v[i * 3] += wy * rz - wz * ry;
                sim.v[i * 3 + 1] += wz * rx - wx * rz;
                sim.v[i * 3 + 2] += wx * ry - wy * rx;
                sim.spin(i, wx, wy, wz);
            }
        }
    }

    private void bleed(int body) {
        if (stumps.length >= MAX_STUMPS) {
            return;
        }
        stumps = java.util.Arrays.copyOf(stumps, stumps.length + 1);
        stumps[stumps.length - 1] = body;
        splatAt = java.util.Arrays.copyOf(splatAt, splatAt.length + 3);
        java.util.Arrays.fill(splatAt, splatAt.length - 3, splatAt.length, Double.NaN);
    }

    /** Drops off each stump; splats every {@link #SPLAT_SPACING} it travels => trail. */
    private void drip() {
        if (age > BLEED_TICKS || age % DRIP_EVERY != 0 || stumps.length == 0) {
            return;
        }
        RandomSource random = level.random;
        for (int s = 0; s < stumps.length; s++) {
            int b = stumps[s] * 3;
            double x = sim.x[b], y = sim.x[b + 1], z = sim.x[b + 2];
            FlywheelEffectManager.spawn(WFBursts.bloodDrops(level, x, y, z, sim.v[b], sim.v[b + 1], sim.v[b + 2], DRIPS,
                    Blood.GLYPHID, random));
            int o = s * 3;
            double dx = x - splatAt[o], dz = z - splatAt[o + 2];
            if (Double.isNaN(splatAt[o]) || dx * dx + dz * dz > SPLAT_SPACING * SPLAT_SPACING * scale * scale) {
                FlywheelEffectManager.spawn(WFBursts.bloodSplat(level, x, y, z, (float) (SPLAT_SIZE * scale) * (0.7f
                        + 0.6f * random.nextFloat()), Blood.GLYPHID, random));
                splatAt[o] = x;
                splatAt[o + 1] = y;
                splatAt[o + 2] = z;
            }
        }
    }

    /** @return false: done, drop it */
    boolean tick() {
        age++;
        if (!started) {
            if (!seeded) {
                if (age <= SEED_WAIT) {
                    return true;
                }
                seedRest();
            }
            start();
        }
        System.arraycopy(sim.x, 0, prevX, 0, prevX.length);
        System.arraycopy(sim.q, 0, prevQ, 0, prevQ.length);
        drip();
        if (sim.asleep) {
            long e = cache.epoch();
            if (e == epoch) {
                return true;
            }
            epoch = e;
            long s = support();
            if (s == support) {
                return true;
            }
            support = s;
            sim.wake();
        }
        double tx = sim.x[0], tz = sim.x[2];
        if (sim.x[1] < level.getMinBuildHeight()
                || !level.hasChunksAt(Mth.floor(tx - 3), Mth.floor(tz - 3), Mth.floor(tx + 3), Mth.floor(tz + 3))) {
            return sim.x[1] >= level.getMinBuildHeight();
        }
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        for (int i = 0; i < bodies.length; i++) {
            cursor.set(Mth.floor(sim.x[i * 3]), Mth.floor(sim.x[i * 3 + 1]), Mth.floor(sim.x[i * 3 + 2]));
            FluidState fluid = level.getFluidState(cursor);
            sim.submerged[i] = fluid.isEmpty() || !fluid.is(FluidTags.WATER) && !fluid.is(FluidTags.LAVA) ? 0.0
                    : Mth.clamp((cursor.getY() + fluid.getHeight(level, cursor) - sim.x[i * 3 + 1]) * 3.0 + 0.5, 0.0, 1.0);
        }
        sim.step(this);
        if (!Double.isFinite(sim.x[0]) || !Double.isFinite(sim.x[1]) || !Double.isFinite(sim.x[2])) {
            throw new IllegalStateException("glyphid ragdoll of entity " + entity + " diverged at age " + age);
        }
        light = LevelRenderer.getLightColor(level, BlockPos.containing(sim.x[0], sim.x[1], sim.x[2]));
        if (sim.asleep) {
            epoch = cache.epoch();
            support = support();
        }
        return true;
    }

    /** Box hash around sim body 0; a level-wide edit counter alone would wake every sleeper on any edit. */
    private long support() {
        double x = sim.x[0], y = sim.x[1], z = sim.x[2], r = 2 * scale;
        int n = collect(x - r, y - r, z - r, x + r, y + r, z + r);
        long h = n;
        for (int i = 0; i < n * 6; i++) {
            h = h * 31 + Double.doubleToLongBits(flat[i]);
        }
        return h;
    }

    @Override
    public int collect(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        buffer.clear();
        AABB bounds = new AABB(minX, minY, minZ, maxX, maxY, maxZ);
        cache.prepare(level, bounds);
        cache.collectBoxes(bounds, buffer);
        int n = buffer.size();
        if (flat.length < n * 6) {
            flat = new double[n * 12];
        }
        for (int i = 0; i < n; i++) {
            flat[i * 6] = buffer.minX(i);
            flat[i * 6 + 1] = buffer.minY(i);
            flat[i * 6 + 2] = buffer.minZ(i);
            flat[i * 6 + 3] = buffer.maxX(i);
            flat[i * 6 + 4] = buffer.maxY(i);
            flat[i * 6 + 5] = buffer.maxZ(i);
        }
        return n;
    }

    @Override
    public double[] boxes() {
        return flat;
    }
}
