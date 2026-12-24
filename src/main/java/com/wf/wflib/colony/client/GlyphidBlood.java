package com.wf.wflib.colony.client;

import com.wf.gemrender.particle.DecalRing;
import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.LevelContactProbe;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleModels;
import com.wf.gemrender.particle.ParticleMotion;
import com.wf.gemrender.particle.ParticleRegion;
import com.wf.gemrender.particle.ParticleStyle;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.WeakHashMap;

/**
 * Glyphid blood. Drops only: each leaves its mark where and when it lands, so trails, wall runs and puddles follow from
 * the emitters. Marks keep 16 px per block and the block pixel grid: never scaled, turned by quarters. Client thread.
 */
final class GlyphidBlood {

    private static final float GRAVITY = 20.0f, DROP_LIFE = 4.0f, MIST_LIFE = 0.3f;
    private static final float MARK_LIFE = 90.0f;
    /** Blocks from the camera; drops per tick, each a block sweep. */
    private static final double RANGE = 64.0;
    private static final int BUDGET = 300;

    private static final int DROPS = 0, MIST = 1;
    private static int dropStyle = -1, mistStyle = -1;
    private static ParticleRegion air;
    private static Sheet spot, splat, pool, run, smear;

    /** Variants of one mark, {@code size} blocks across. */
    private record Sheet(DecalRing[] rings, float size) {

        static Sheet of(String name, int variants, float size, int capacity) {
            // Dries darker over the first half of its life.
            ParticleStyle style = ParticleStyle.builder().size(1.0f, 0.0f).fadeOut(0.85f).cool(0.55f, 0.5f).build();
            DecalRing[] rings = new DecalRing[variants];
            for (int i = 0; i < variants; i++) {
                rings[i] = DecalRing.create(texture(name + i), style, capacity, DecalRing.Support.NOT_AIR, 128, 256);
            }
            return new Sheet(rings, size);
        }
    }

    /** Drop in flight; {@code due} = {@link #clock}. */
    private record Landing(long due, float x, float y, float z, float vx, float vy, float vz, boolean heavy) {
    }

    private static final PriorityQueue<Landing> LANDINGS = new PriorityQueue<>(Comparator.comparingLong(Landing::due));

    /** Blood in half a block of one face: spots -> splat -> pool, then nothing more to draw. */
    private static final class Patch {
        private int volume;
        private long until;
    }

    private static final int HEAVY = 3, TO_SPLAT = 5, TO_POOL = 16;
    private static final Map<Long, Patch> PATCHES = new HashMap<>();

    /** Severed parts seen, and until when the newest stump still spurts. */
    private static final class Stumps {
        private int lost;
        private int fresh;
        private long until;
    }

    private static final Map<EntityGlyphid, Stumps> STUMPS = new WeakHashMap<>();
    private static final int SPURT_TICKS = 70, BEAT_TICKS = 14;
    /** Drop every {@code round(DRIP / bleed)} ticks; standard plan: back 3, jaws 30. */
    private static final double DRIP = 0.1;
    /** Health share under which a walking bug leaves a trail; ticks per drop. */
    private static final float WOUNDED = 0.5f;
    private static final int WOUNDED_EVERY = 8;

    private static ClientLevel level;
    private static ParticleCollision.Probe probe;
    private static long clock;
    private static int budget;

    private GlyphidBlood() {
    }

    private static String texture(String name) {
        return WFLib.MODID + ":textures/particle/glyphid_blood_" + name + ".png";
    }

    static void init() {
        ParticleBuffer buffer = ParticleBuffer.getInstance();
        dropStyle = buffer.registerStyle(ParticleStyle.builder().gravity(GRAVITY).drag(ParticleStyle.dragFromPerTickFactor(0.98f))
                .size(1.0f, 0.0f).streak(0.035f).diesOnContact().build());
        mistStyle = buffer.registerStyle(ParticleStyle.builder().gravity(3.0f).drag(6.0f).size(0.45f, 0.75f).alpha(0.8f, 1.0f)
                .fadeOut(0.3f).build());
        air = ParticleRegion.create(List.of(
                new ParticleRegion.Kind(GemRenderParticleTypes.STREAK, () -> dropStyle,
                        () -> ParticleModels.cutout(Ids.parse(texture("drop"))), 4096, false),
                new ParticleRegion.Kind(GemRenderParticleTypes.BILLBOARD, () -> mistStyle,
                        () -> ParticleModels.cutout(Ids.parse(texture("mist"))), 512, false)), 128, 256);
        spot = Sheet.of("spot", 3, 0.5f, 1024);
        splat = Sheet.of("splat", 3, 1.0f, 512);
        pool = Sheet.of("pool", 2, 2.0f, 128);
        run = Sheet.of("run", 2, 1.0f, 256);
        smear = Sheet.of("smear", 2, 1.0f, 256);
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != level) {
            level = mc.level;
            probe = level == null ? null : LevelContactProbe.of(level);
            LANDINGS.clear();
            PATCHES.clear();
            STUMPS.clear();
        }
        if (level == null || mc.isPaused()) {
            return;
        }
        clock++;
        budget = BUDGET;
        while (!LANDINGS.isEmpty() && LANDINGS.peek().due <= clock) {
            land(LANDINGS.poll());
        }
        if (clock % 200 == 0) {
            PATCHES.values().removeIf(p -> p.until < clock);
        }
        for (Entity e : level.entitiesForRendering()) {
            if (e instanceof EntityGlyphid bug && near(bug.getX(), bug.getY(), bug.getZ())) {
                bleed(bug);
            }
        }
    }

    private static boolean near(double x, double y, double z) {
        Entity eye = Minecraft.getInstance().getCameraEntity();
        return eye != null && eye.distanceToSqr(x, y, z) < RANGE * RANGE;
    }

    // --- emitters ---

    private static void bleed(EntityGlyphid bug) {
        RandomSource random = level.random;
        int wound = bug.takeWound();
        if (wound != 0) {
            struck(bug, wound, bug.woundStrength(), random);
        }
        Stumps s = STUMPS.get(bug);
        int lost = bug.canFly() ? bug.lost() : bug.lost() & ~GlyphidAnatomy.WINGS;
        if (lost == 0 && s == null || !bug.isAlive()) {
            if (bug.isAlive() && bug.getHealth() < bug.getMaxHealth() * WOUNDED && bug.walking()
                    && (clock + bug.getId()) % WOUNDED_EVERY == 0) {
                double r = 0.25 * bug.getGlyphidScale();
                drop(bug.getX() + random.nextGaussian() * r, bug.getY() + 0.3 * bug.getGlyphidScale(),
                        bug.getZ() + random.nextGaussian() * r, 0, 0, 0, random.nextInt(4) == 0, random);
            }
            return;
        }
        if (s == null) {
            s = new Stumps();
            // Lost before it was seen: no spurt.
            s.lost = bug.tickCount <= 1 ? lost : 0;
            STUMPS.put(bug, s);
        }
        if ((lost & ~s.lost) != 0) {
            s.fresh = lost & ~s.lost;
            s.until = clock + SPURT_TICKS;
        }
        s.lost = lost;
        var plan = bug.caste().plan();
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            if ((lost & p.bit()) == 0 || p.isWing()) {
                continue;
            }
            float spurt = (s.fresh & p.bit()) != 0 && clock < s.until ? (s.until - clock) / (float) SPURT_TICKS : 0;
            boolean drips = plan.bleed(p) > 0 && (clock + bug.getId()) % Math.max(1, Math.round(DRIP / plan.bleed(p))) == 0;
            if (spurt == 0 && !drips) {
                continue;
            }
            int root = GlyphidSkeleton.indices(p.bodies)[0];
            GlyphidSkeleton.Part part = GlyphidSkeleton.PARTS[root];
            double yaw = Math.toRadians(-bug.yBodyRot);
            Vector3d out = part.frame().getTranslation(new Vector3d()).sub(part.pivot()).rotateY(yaw).normalize();
            Vector3d at = new Vector3d(part.pivot()).rotateY(yaw).mul(bug.getGlyphidScale()).add(bug.getX(), bug.getY(), bug.getZ());
            Vec3 v = bug.getDeltaMovement().scale(20);
            stump(at.x, at.y, at.z, out.x, out.y, out.z, v.x, v.y, v.z, spurt, random);
        }
    }

    /** One tick of a stump facing {@code (ox, oy, oz)}: {@code spurt} 1 fresh .. 0 dripping, in time with a heart. */
    static void stump(double x, double y, double z, double ox, double oy, double oz, double vx, double vy, double vz,
                      float spurt, RandomSource random) {
        double beat = Math.max(0, Math.sin(clock * Math.PI * 2 / BEAT_TICKS)) * spurt;
        int n = beat > 0.25 ? 1 + (int) (beat * 3) : random.nextInt(3) == 0 || spurt == 0 ? 1 : 0;
        double speed = 0.4 + 5.0 * beat;
        for (int i = 0; i < n; i++) {
            drop(x, y, z, vx + ox * speed + random.nextGaussian() * 0.35, vy + (oy + 0.45 * beat) * speed + random.nextGaussian() * 0.3,
                    vz + oz * speed + random.nextGaussian() * 0.35, random.nextInt(3) == 0, random);
        }
    }

    private static void struck(EntityGlyphid bug, int parts, float strength, RandomSource random) {
        List<OBB> boxes = bug.getOBBs();
        double s = bug.getGlyphidScale(), cy = bug.getY() + 0.5 * s;
        int count = Integer.bitCount(parts);
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            if ((parts & p.bit()) == 0) {
                continue;
            }
            OBB box = boxes.get(GlyphidSkeleton.indices(p.bodies)[0]);
            double x = box.centerX(), y = box.centerY(), z = box.centerZ();
            burst(x, y, z, x - bug.getX(), y - cy, z - bug.getZ(), p.isWing() ? 0.1f : strength, count, random);
        }
    }

    /** Thrown off a wound along {@code (dx, dy, dz)}, any length; {@code share} = wounds splitting the drops. */
    static void burst(double x, double y, double z, double dx, double dy, double dz, float strength, int share,
                      RandomSource random) {
        if (!near(x, y, z)) {
            return;
        }
        double len = Math.sqrt(dx * dx + dy * dy + dz * dz), k = len < 1.0e-4 ? 0 : 1 / len;
        ParticleEmitter mist = air.emitter(MIST, x, y, z);
        if (mist != null) {
            mist.spawn(x, y, z, dx * k * 1.5, dy * k * 1.5 + 0.5, dz * k * 1.5, MIST_LIFE + random.nextFloat() * 0.15f,
                    0.7f + 0.7f * strength, 0, 1, look(x, y, z));
        }
        int n = Math.max(2, Math.round((5 + 26 * strength) / share));
        double speed = 2.0 + 4.5 * strength;
        for (int i = 0; i < n; i++) {
            // Few fast, most slow: a dense foot and long rays.
            double v = speed * (0.25 + random.nextDouble() * random.nextDouble() * 1.4);
            drop(x, y, z, (dx * k + random.nextGaussian() * 0.55) * v, (dy * k + 0.55 + random.nextGaussian() * 0.45) * v,
                    (dz * k + random.nextGaussian() * 0.55) * v, random.nextFloat() < 0.15f + 0.3f * strength, random);
        }
    }

    private static int look(double x, double y, double z) {
        return ParticleLook.lit(level, x, y, z, ParticleLook.WHITE);
    }

    private static void drop(double x, double y, double z, double vx, double vy, double vz, boolean heavy, RandomSource random) {
        ParticleEmitter emitter = budget > 0 && near(x, y, z) ? air.emitter(DROPS, x, y, z) : null;
        if (emitter == null) {
            return;
        }
        budget--;
        float width = heavy ? 0.13f + random.nextFloat() * 0.05f : 0.06f + random.nextFloat() * 0.05f;
        ParticleCollision.Contact contact = emitter.spawn(probe, x, y, z, vx, vy, vz, DROP_LIFE, width, 0, 1, 0, look(x, y, z));
        if (contact.life() >= DROP_LIFE) {
            return;
        }
        ParticleStyle style = ParticleBuffer.getInstance().style(dropStyle);
        Vector3f v0 = new Vector3f((float) vx, (float) vy, (float) vz);
        Vector3f flown = ParticleMotion.position(style, new Vector3f(), v0, contact.life(), new Vector3f());
        Vector3f v = ParticleMotion.velocity(style, v0, contact.life(), new Vector3f());
        LANDINGS.add(new Landing(clock + Math.round(contact.life() * 20), (float) (x + flown.x), (float) (y + flown.y),
                (float) (z + flown.z), v.x, v.y, v.z, heavy));
    }

    // --- marks ---

    private static void land(Landing l) {
        double speed = Math.max(1.0e-3, Math.sqrt(l.vx * l.vx + l.vy * l.vy + l.vz * l.vz)), k = 0.3 / speed;
        BlockHitResult hit = clip(l.x - l.vx * k, l.y - l.vy * k, l.z - l.vz * k, l.x + l.vx * k, l.y + l.vy * k, l.z + l.vz * k);
        // Mined since, or into water.
        if (hit.getType() == HitResult.Type.MISS || !level.getFluidState(BlockPos.containing(l.x, l.y + 0.05, l.z)).isEmpty()) {
            return;
        }
        Direction face = hit.getDirection();
        Vec3 at = hit.getLocation();
        RandomSource random = level.random;
        Patch patch = PATCHES.computeIfAbsent(cell(at, face), c -> new Patch());
        int before = patch.volume;
        patch.volume += l.heavy ? HEAVY : 1;
        patch.until = clock + (long) (MARK_LIFE * 20);
        if (face.getAxis() != Direction.Axis.Y) {
            if (l.heavy && before < TO_POOL) {
                mark(run, hit, 0, random);
            } else if (before < TO_SPLAT) {
                mark(spot, hit, random.nextInt(4), random);
            }
        } else if (face == Direction.UP && crossed(before, patch.volume, TO_POOL)) {
            mark(pool, hit, random.nextInt(4), random);
        } else if (crossed(before, patch.volume, TO_SPLAT)) {
            mark(splat, hit, random.nextInt(4), random);
        } else if (before < TO_SPLAT) {
            double along = Math.sqrt(l.vx * l.vx + l.vz * l.vz);
            if (l.heavy && face == Direction.UP && along > 2.5 && along > -l.vy * 0.6) {
                mark(smear, hit, quarter(l.vx, l.vz), random);
            } else {
                mark(l.heavy ? splat : spot, hit, random.nextInt(4), random);
            }
        }
    }

    private static boolean crossed(int before, int now, int at) {
        return before < at && now >= at;
    }

    /** Quarter turns from the sheet's up (+x on a floor) to the travel direction. */
    private static int quarter(double vx, double vz) {
        return Math.floorMod((int) Math.round(Math.atan2(-vz, vx) / (Math.PI / 2)), 4);
    }

    /** Blood that ran out of a body lying at {@code (x, y, z)}. */
    static void puddle(double x, double y, double z, boolean large, RandomSource random) {
        BlockHitResult hit = clip(x, y + 0.2, z, x, y - 1.5, z);
        if (hit.getType() != HitResult.Type.MISS && hit.getDirection() == Direction.UP) {
            Patch patch = PATCHES.computeIfAbsent(cell(hit.getLocation(), Direction.UP), c -> new Patch());
            patch.volume = Math.max(patch.volume, large ? TO_POOL : TO_SPLAT);
            patch.until = clock + (long) (MARK_LIFE * 20);
            mark(large ? pool : splat, hit, random.nextInt(4), random);
        }
    }

    private static BlockHitResult clip(double x0, double y0, double z0, double x1, double y1, double z1) {
        return Levels.clip(level, new Vec3(x0, y0, z0), new Vec3(x1, y1, z1));
    }

    private static long cell(Vec3 at, Direction face) {
        return BlockPos.containing(at.x * 2, at.y * 2, at.z * 2).asLong() * 31 + face.ordinal();
    }

    /** On the block pixel grid; a sheet overhanging its surface steps down a size, the smallest is moved onto the block. */
    private static void mark(Sheet sheet, BlockHitResult hit, int turns, RandomSource random) {
        Direction face = hit.getDirection();
        BlockPos block = hit.getBlockPos();
        double[] at = {hit.getLocation().x, hit.getLocation().y, hit.getLocation().z};
        int n = face.getAxis().ordinal();
        for (int i = 0; i < 3; i++) {
            if (i != n) {
                at[i] = Math.round(at[i] * 16) / 16.0;
            }
        }
        while (sheet != spot && !fits(at, n, face, sheet.size)) {
            sheet = sheet == pool ? splat : spot;
        }
        if (sheet == spot) {
            int[] low = {block.getX(), block.getY(), block.getZ()};
            for (int i = 0; i < 3; i++) {
                if (i != n) {
                    at[i] = Math.clamp(at[i], low[i] + spot.size * 0.5, low[i] + 1 - spot.size * 0.5);
                }
            }
        }
        // Later marks above earlier ones, not in one plane.
        at[n] += face.getAxisDirection().getStep() * (clock % 8) * 0.0004;
        sheet.rings[random.nextInt(sheet.rings.length)].spawn(level, at[0], at[1], at[2], face.getStepX(), face.getStepY(),
                face.getStepZ(), MARK_LIFE * (0.8f + 0.4f * random.nextFloat()), sheet.size, (float) (turns * Math.PI / 2),
                ParticleLook.lit(level, at[0] + face.getStepX() * 0.5, at[1] + face.getStepY() * 0.5,
                        at[2] + face.getStepZ() * 0.5, ParticleLook.WHITE));
    }

    /** Full open faces under all four corners. */
    private static boolean fits(double[] at, int n, Direction face, float size) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int a = n == 0 ? 1 : 0, b = n == 2 ? 1 : 2, out = face.getAxisDirection().getStep();
        double[] p = new double[3];
        for (int c = 0; c < 4; c++) {
            p[n] = at[n] - out * 0.05;
            p[a] = at[a] + ((c & 1) == 0 ? -1 : 1) * (size * 0.5 - 0.125);
            p[b] = at[b] + ((c & 2) == 0 ? -1 : 1) * (size * 0.5 - 0.125);
            pos.set(p[0], p[1], p[2]);
            if (!level.getBlockState(pos).isFaceSturdy(level, pos, face)) {
                return false;
            }
            pos.move(face);
            if (level.getBlockState(pos).isFaceSturdy(level, pos, face.getOpposite())) {
                return false;
            }
        }
        return true;
    }
}
