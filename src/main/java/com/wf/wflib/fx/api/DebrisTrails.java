package com.wf.wflib.fx.api;

import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleStyle;
import com.wf.wflib.fx.InstancedBurst;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** Dust puffs along the closed-form arcs of some of the flying chunks. */
public final class DebrisTrails {

    private static final float SHARE = 0.4F;
    private static final float TRAIL_SECONDS = 2.2F;
    private static final double SPACING = 0.45;
    private static final int MAX_STEPS = 8;
    private static final int CAPACITY = 6000;
    private static final float EMITTER_SECONDS = 8F;
    /** Older emitter takes no new puffs: its last ones must die before it is disposed. */
    private static final long EMITTER_REUSE_TICKS = 80;

    private static final List<Trail> TRAILS = new ArrayList<>();
    private static ParticleEmitter emitter;
    private static Level emitterLevel;
    private static long emitterTick;
    private static long ticks;

    private DebrisTrails() {
    }

    /** {@code velocity}: blocks/s; {@code rgb}: colour of the block the chunk is made of. */
    public static void add(Level level, Vec3 origin, Vec3 velocity, ParticleCollision.Contact contact, int rgb) {
        if (level.random.nextFloat() >= SHARE) {
            return;
        }
        BlockPos pos = BlockPos.containing(origin);
        int look = ParticleLook.of(dust(rgb), level.getBrightness(LightLayer.BLOCK, pos.above(2)),
                level.getBrightness(LightLayer.SKY, pos.above(2)));
        TRAILS.add(new Trail(level, origin, velocity.toVector3f(), contact, look));
    }

    /** Half block colour, half warm grey. */
    private static int dust(int rgb) {
        return ((rgb >> 1) & 0x7F7F7F) + 0x48423A;
    }

    public static void tick() {
        ticks++;
        Level level = Minecraft.getInstance().level;
        TRAILS.removeIf(t -> t.level != level);
        if (TRAILS.isEmpty()) {
            return;
        }
        ParticleStyle curve = ParticleBuffer.getInstance().style(WFParticleStyles.debris());
        RandomSource random = level.random;
        Vector3f at = new Vector3f();
        for (var it = TRAILS.iterator(); it.hasNext(); ) {
            Trail t = it.next();
            float age = ++t.ticks / 20F;
            if (curve == null || age > TRAIL_SECONDS || age > t.contact.life()) {
                it.remove();
                continue;
            }
            ParticleCollision.positionAt(curve, at.set(0F), new Vector3f(t.velocity), t.contact, age, at);
            Vec3 now = t.origin.add(at.x, at.y, at.z);
            int steps = Math.min(MAX_STEPS, Mth.ceil(now.distanceTo(t.last) / SPACING));
            ParticleEmitter into = emitter(level, t.origin);
            for (int i = 1; i <= steps; i++) {
                Vec3 p = t.last.lerp(now, i / (double) steps);
                into.spawn(p.x, p.y, p.z, random.nextGaussian() * 0.2, random.nextGaussian() * 0.2,
                        random.nextGaussian() * 0.2, 1F + random.nextFloat() * 0.8F,
                        (0.7F + random.nextFloat() * 0.4F) * (1F - age / 3F), random.nextFloat() * Mth.TWO_PI,
                        0.45F + random.nextFloat() * 0.35F, t.look);
            }
            t.last = now;
        }
    }

    private static ParticleEmitter emitter(Level level, Vec3 at) {
        if (emitter == null || emitterLevel != level || ticks - emitterTick > EMITTER_REUSE_TICKS) {
            emitterLevel = level;
            emitterTick = ticks;
            FlywheelEffectManager.spawn(new InstancedBurst(level, BlastSmoke.TYPE, BlastSmoke.soft(3),
                    WFParticleStyles.blastTrail(), CAPACITY, at.x, at.y, at.z, created -> {
                emitter = created;
                return EMITTER_SECONDS;
            }));
        }
        return emitter;
    }

    public static void clear() {
        TRAILS.clear();
        emitter = null;
        emitterLevel = null;
    }

    private static final class Trail {
        private final Level level;
        private final Vec3 origin;
        private final Vector3f velocity;
        private final ParticleCollision.Contact contact;
        private final int look;
        private Vec3 last;
        private int ticks;

        private Trail(Level level, Vec3 origin, Vector3f velocity, ParticleCollision.Contact contact, int look) {
            this.level = level;
            this.origin = origin;
            this.velocity = velocity;
            this.contact = contact;
            this.look = look;
            this.last = origin;
        }
    }
}
