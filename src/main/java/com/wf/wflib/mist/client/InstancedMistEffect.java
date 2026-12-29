package com.wf.wflib.mist.client;

import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.gemrender.particle.ParticleOptics;
import net.minecraft.client.renderer.LightTexture;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.fx.api.WFFlywheelEffect;
import com.wf.wflib.fx.api.WFParticleStyles;

public class InstancedMistEffect implements WFFlywheelEffect {

    private static final double PARTICLE_DENSITY = 0.045;

    private static final int MAX_EMIT = 180;

    private static final int LIFE_TICKS_MIN = 50;
    private static final int LIFE_TICKS_JITTER = 10;
    private static final float MEAN_LIFE_TICKS = LIFE_TICKS_MIN + (LIFE_TICKS_JITTER - 1) * 0.5F;

    /** Ring capacity margin over live-particle count, so the cursor can't overwrite one still alive. */
    private static final float RING_HEADROOM = 1.2F;

    /** Vanilla {@code getQuadSize} is a half-extent (quad spans +-that); GemRender spans [-0.5, 0.5], scaled by full width. */
    private static final float BASE_SIZE = 1.5F;

    /** Live effects, client thread. */
    private static final List<InstancedMistEffect> LIVE = new ArrayList<>();

    private final GasVolumeCluster source;
    private final ParticleEmitter emitter;
    private final int style;

    private AABB opticsBox;
    private float extinction;
    /** Fractional emission carried between ticks. */
    private double owed;

    public InstancedMistEffect(GasVolumeCluster source) {
        this.source = source;

        AABB box = source.bounds();
        Vec3 center = box.getCenter();
        int packed = source.packedLight();
        int capacity = (int) Math.ceil(emitFor(box) * (LIFE_TICKS_MIN + LIFE_TICKS_JITTER) * RING_HEADROOM) + 1;
        style = WFParticleStyles.mist(source.rgb, LightTexture.block(packed), LightTexture.sky(packed));
        emitter = ParticleEmitter.create(style, capacity, center.x, center.y, center.z);
        LIVE.add(this);
    }

    /** Live effect whose gas holds {@code at}; null => none. */
    @Nullable
    static InstancedMistEffect containing(Vec3 at) {
        for (InstancedMistEffect effect : LIVE) {
            if (!effect.source.gone() && effect.source.contains(at)) {
                return effect;
            }
        }
        return null;
    }

    /** {@code box} grown by every live cell of the same style touching {@code near}. */
    static AABB cloud(AABB box, int style, AABB near) {
        for (InstancedMistEffect effect : LIVE) {
            AABB cell = effect.source.bounds();
            if (effect.style == style && !effect.source.gone() && cell.intersects(near)) {
                box = box.minmax(cell);
            }
        }
        return box;
    }

    int style() {
        return style;
    }

    /** Steady-state density = emission rate x mean life / cell volume. */
    float extinction(float[] spriteAlpha) {
        AABB box = source.bounds();
        if (!box.equals(opticsBox)) {
            double volume = box.getXsize() * box.getYsize() * box.getZsize();
            float density = (float) (emitFor(box) * MEAN_LIFE_TICKS / volume);
            extinction = ParticleOptics.extinction(ParticleBuffer.getInstance()
                    .style(style), BASE_SIZE, density, spriteAlpha);
            opticsBox = box;
        }
        return extinction;
    }

    /** Particles/tick; fractional => small cells keep the large-cell density. */
    private static double emitFor(AABB box) {
        double volume = (box.maxX - box.minX) * (box.maxY - box.minY) * (box.maxZ - box.minZ);
        return Math.min(volume * PARTICLE_DENSITY, MAX_EMIT);
    }

    ParticleEmitter emitter() {
        return emitter;
    }

    @Override
    public LevelAccessor level() {
        return source.level();
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext ctx, float partialTick) {
        return new InstancedMistVisual(ctx, this, partialTick);
    }

    @Override
    public void tickEffect() {
        source.tickEffect();
        if (source.gone()) {
            return;
        }

        RandomSource random = ((Level) source.level()).random;
        double[] boxes = source.boxes();
        for (int b = 0; b < boxes.length; b += 6) {
            owed += (boxes[b + 3] - boxes[b]) * (boxes[b + 4] - boxes[b + 1]) * (boxes[b + 5] - boxes[b + 2])
                    * PARTICLE_DENSITY;
            int emit = Math.min((int) owed, MAX_EMIT);
            owed -= (int) owed;
            for (int i = 0; i < emit; i++) {
                emitter.spawn(Mth.lerp(random.nextDouble(), boxes[b], boxes[b + 3]),
                        Mth.lerp(random.nextDouble(), boxes[b + 1], boxes[b + 4]),
                        Mth.lerp(random.nextDouble(), boxes[b + 2], boxes[b + 5]),
                        0.0, 0.4, 0.0,
                        (LIFE_TICKS_MIN + random.nextInt(LIFE_TICKS_JITTER)) / 20F,
                        BASE_SIZE,
                        random.nextFloat() * Mth.TWO_PI,
                        1.0F);
            }
        }
    }

    @Override
    public boolean isExpired() {
        return source.gone() && emitter.isIdle();
    }

    @Override
    public void disposeEffect() {
        LIVE.remove(this);
        emitter.close();
    }
}
