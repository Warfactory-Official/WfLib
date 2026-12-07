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

/**
 * Burning magnesium / zirconium sparks of a dragon's breath shell: one emitter per level, white-hot streaks cooling
 * to orange, packed densely along every pellet's path, a burst where it ends. Fed by {@link AmmoClient}.
 */
public final class MagnesiumSparks implements WFFlywheelEffect {
    static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(WFLib.MODID,
            "textures/particle/spark.png");
    /** Ring size; ~10 pellets x {@link #PER_SEGMENT} x life ticks. */
    static final int CAPACITY = 16384;
    /** Blocks between laid sparks along a path. */
    static final double SPACING = 0.1;
    /** Cap on sparks bridging one tick's travel (a pellet flies ~20 blocks / tick). */
    static final int PER_SEGMENT = 48;
    static final float LIFE_MIN = 0.25f;
    static final float LIFE_MAX = 0.9f;
    static final int BURST = 36;

    private static int style = -1;

    private final Level level;
    private final ParticleEmitter emitter;
    private final Model model;
    private final ParticleCollision.Probe probe;
    private float idle;

    public MagnesiumSparks(Level level, Vec3 at) {
        this.level = level;
        this.emitter = ParticleEmitter.create(style(), CAPACITY, at.x, at.y, at.z);
        this.model = ParticleModels.glowing(TEXTURE);
        this.probe = LevelContactProbe.of(level);
    }

    private static int style() {
        if (style < 0) {
            style = ParticleBuffer.getInstance().registerStyle(ParticleStyle.builder()
                    .drag(ParticleStyle.dragFromPerTickFactor(0.9F))
                    .gravity(6)
                    .size(0.045F, 0)
                    .tint(0xFFF2D0)
                    .cool(0.25F, 0.8F)
                    .streak(0.06F)
                    .glow(2)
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
                    vel.x * 0.04 + random.nextGaussian() * 1.4, vel.y * 0.04 + random.nextGaussian() * 1.4,
                    vel.z * 0.04 + random.nextGaussian() * 1.4, random);
        }
    }

    /** Spray where a pellet ended, mostly back off the surface it struck ({@code dir} = its flight). */
    public void burst(Vec3 at, Vec3 dir, RandomSource random) {
        idle = 0;
        Vec3 back = dir.lengthSqr() < 1.0E-6 ? Vec3.ZERO : dir.normalize().scale(-4);
        for (int i = 0; i < BURST; i++) {
            spark(at.x, at.y, at.z, back.x + random.nextGaussian() * 3, back.y + random.nextGaussian() * 3 + 1,
                    back.z + random.nextGaussian() * 3, random);
        }
    }

    private void spark(double x, double y, double z, double vx, double vy, double vz, RandomSource random) {
        emitter.spawn(probe, x, y, z, vx, vy, vz, LIFE_MIN + random.nextFloat() * (LIFE_MAX - LIFE_MIN),
                0.6f + random.nextFloat() * 0.9f, random.nextFloat() * 6.2832f, 1, 0.02f);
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

    private static final class Visual extends AbstractVisual implements EffectVisual<MagnesiumSparks> {
        private final ParticlePool pool;

        Visual(VisualizationContext ctx, MagnesiumSparks e, float partialTick) {
            super(ctx, e.level, partialTick);
            this.pool = new ParticlePool(ctx, e.emitter, GemRenderParticleTypes.STREAK, e.model);
        }

        @Override
        protected void _delete() {
            pool.delete();
        }
    }
}
