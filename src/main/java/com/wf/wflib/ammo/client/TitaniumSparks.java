package com.wf.wflib.ammo.client;

import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.LevelContactProbe;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleModels;
import com.wf.gemrender.particle.ParticlePool;
import com.wf.gemrender.particle.ParticleStyle;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fx.api.WFFlywheelEffect;
import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import dev.engine_room.flywheel.lib.visual.AbstractVisual;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;
import com.wf.wflib.platform.ids.Ids;

import java.util.ArrayDeque;

/**
 * Burning titanium sparks of a dragon's breath shell: one emitter per level, white streaks yellowing as they burn out
 * along every pellet's path, a burst where it ends; every {@link #CRACKLE_EVERY}th spark bursts into a small star in
 * flight. Fed by {@link AmmoClient}.
 */
public final class TitaniumSparks implements WFFlywheelEffect {
    static final ResourceLocation TEXTURE = Ids.of(WFLib.MODID,
            "textures/particle/spark.png");
    /** Ring size; ~10 pellets x {@link #PER_SEGMENT} x life ticks. */
    static final int CAPACITY = 16384;
    /** Blocks between laid sparks along a path. */
    static final double SPACING = 0.05;
    /** Cap on sparks bridging one tick's travel (a pellet flies ~20 blocks / tick). */
    static final int PER_SEGMENT = 110;
    static final float LIFE_MIN = 0.35f;
    static final float LIFE_MAX = 1.3f;
    static final int BURST = 90;
    static final int CRACKLE_EVERY = 9;
    static final int CRACKLE_RAYS = 9;
    static final int CRACKLES_MAX = 1024;
    private static final double DRAG = 0.95;
    private static final double GRAVITY = 7;

    private static int style = -1;

    private final Level level;
    private final ParticleEmitter emitter;
    private final Model model;
    private final ArrayDeque<Crackle> crackles = new ArrayDeque<>();
    private int sparked;
    private final ParticleCollision.Probe probe;
    private float idle;

    public TitaniumSparks(Level level, Vec3 at) {
        this.level = level;
        this.emitter = ParticleEmitter.create(style(), CAPACITY, at.x, at.y, at.z);
        this.model = ParticleModels.glowing(TEXTURE);
        this.probe = LevelContactProbe.of(level);
    }

    private static int style() {
        if (style < 0) {
            style = ParticleBuffer.getInstance().registerStyle(ParticleStyle.builder()
                    .drag(ParticleStyle.dragFromPerTickFactor((float) DRAG))
                    .gravity((float) GRAVITY)
                    .size(0.065F, 0)
                    // clamp(tint * cool): white -> yellow -> gold
                    .tint(4, 3.2F, 1.35F)
                    .cool(0.25F, 1F)
                    .streak(0.15F)
                    .glow(1)
                    .bouncesOnContact(0.3F, 0.5F)
                    .build());
        }
        return style;
    }

    /** Sparks laid on {@code from -> to}, thrown a little sideways, a fraction of {@code vel} carried along. */
    public void lay(Vec3 from, Vec3 to, Vec3 vel, RandomSource random) {
        idle = 0;
        Vec3 d = to.subtract(from);
        int n = Math.max(1, Math.min(PER_SEGMENT, (int) (d.length() / SPACING)));
        for (int i = 0; i < n; i++) {
            double t = (i + random.nextFloat()) / n;
            spark(from.x + d.x * t, from.y + d.y * t, from.z + d.z * t,
                    vel.x * 0.04 + random.nextGaussian() * 3, vel.y * 0.04 + random.nextGaussian() * 3,
                    vel.z * 0.04 + random.nextGaussian() * 3, random);
        }
    }

    /** Spray where a pellet ended, mostly back off the surface it struck ({@code dir} = its flight). */
    public void burst(Vec3 at, Vec3 dir, RandomSource random) {
        idle = 0;
        Vec3 back = dir.lengthSqr() < 1.0E-6 ? Vec3.ZERO : dir.normalize().scale(-4);
        for (int i = 0; i < BURST; i++) {
            spark(at.x, at.y, at.z, back.x + random.nextGaussian() * 7, back.y + random.nextGaussian() * 7 + 1.5,
                    back.z + random.nextGaussian() * 7, random);
        }
    }

    private void spark(double x, double y, double z, double vx, double vy, double vz, RandomSource random) {
        float life = LIFE_MIN + random.nextFloat() * (LIFE_MAX - LIFE_MIN);
        emitter.spawn(probe, x, y, z, vx, vy, vz, life, 0.6f + random.nextFloat() * 0.9f,
                random.nextFloat() * 6.2832f, 1, 0.02f);
        if (sparked++ % CRACKLE_EVERY == 0 && crackles.size() < CRACKLES_MAX) {
            crackles.add(new Crackle(x, y, z, vx, vy, vz,
                    Math.max(2, Math.round(life * 20 * (0.3f + random.nextFloat() * 0.5f)))));
        }
    }

    /** Spark followed until it bursts; rays evenly mixed in speed => star, not a shell. */
    private static final class Crackle {
        private double x, y, z, vx, vy, vz;
        private int ticks;

        private Crackle(double x, double y, double z, double vx, double vy, double vz, int ticks) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.ticks = ticks;
        }

        private boolean tick() {
            vx *= DRAG;
            vy = vy * DRAG - GRAVITY * 0.05;
            vz *= DRAG;
            x += vx * 0.05;
            y += vy * 0.05;
            z += vz * 0.05;
            return --ticks <= 0;
        }
    }

    private void crackle(Crackle c, RandomSource random) {
        for (int i = 0; i < CRACKLE_RAYS; i++) {
            emitter.spawn(probe, c.x, c.y, c.z, random.nextGaussian() * 3.5, random.nextGaussian() * 3.5,
                    random.nextGaussian() * 3.5, 0.12f + random.nextFloat() * 0.16f,
                    0.5f + random.nextFloat() * 0.3f, random.nextFloat() * 6.2832f, 1, 0.02f);
        }
    }

    @Override
    public LevelAccessor level() {
        return level;
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext ctx, float partialTick) {
        return new Visual(ctx, this, partialTick);
    }

    @Override
    public void tickEffect() {
        idle += 0.05f;
        crackles.removeIf(c -> {
            boolean done = c.tick();
            if (done) {
                crackle(c, level.random);
            }
            return done;
        });
    }

    /** Nothing laid for a spark's lifetime. */
    @Override
    public boolean isExpired() {
        return idle > LIFE_MAX + 0.5f;
    }

    @Override
    public void disposeEffect() {
        emitter.close();
    }

    private static final class Visual extends AbstractVisual implements EffectVisual<TitaniumSparks> {
        private final ParticlePool pool;

        Visual(VisualizationContext ctx, TitaniumSparks e, float partialTick) {
            super(ctx, e.level, partialTick);
            this.pool = new ParticlePool(ctx, e.emitter, GemRenderParticleTypes.STREAK, e.model);
        }

        @Override
        protected void _delete() {
            pool.delete();
        }
    }
}
