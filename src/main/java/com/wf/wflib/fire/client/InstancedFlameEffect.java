package com.wf.wflib.fire.client;

import com.wf.gemrender.particle.ParticleEmitter;
import com.wf.wflib.fire.api.FireType;
import com.wf.wflib.fire.api.client.Flames;
import com.wf.wflib.fx.api.WFFlywheelEffect;
import com.wf.wflib.fx.api.WFParticleStyles;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.Vec3;

public class InstancedFlameEffect implements WFFlywheelEffect {

    /** Per block of footprint per tick. */
    private static final float FLAMES_PER_BLOCK = 3.0F;

    /** Was 256. */
    private static final int MAX_EMIT = 768;

    /** Ticks; with the source's rate sizes the emitter's ring capacity. */
    static final int MAX_LIFE = 16;

    /** Ring capacity margin over live-flame count, so the cursor can't overwrite a still-burning flame. */
    private static final float RING_HEADROOM = 1.2F;

    private final Level level;
    private final Flames.Source source;
    private final ParticleEmitter emitter;

    private boolean sourceGone = false;

    public InstancedFlameEffect(Level level, FireType type, Vec3 origin, int perTick, Flames.Source source) {
        this.level = level;
        this.source = source;
        this.emitter = ParticleEmitter.create(WFParticleStyles.flame(type.look.tint(), type.look.glow()),
                (int) (perTick * MAX_LIFE * RING_HEADROOM), origin.x, origin.y, origin.z);
    }

    public static int flameCount(double spanX, double spanZ) {
        double area = Math.max(1.0, spanX * spanZ);
        return Mth.clamp((int) Math.ceil(area * FLAMES_PER_BLOCK), 4, MAX_EMIT);
    }

    ParticleEmitter emitter() {
        return emitter;
    }

    @Override
    public LevelAccessor level() {
        return level;
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext ctx, float partialTick) {
        return new InstancedFlameVisual(ctx, this, partialTick);
    }

    @Override
    public void tickEffect() {
        if (!source.alive()) {
            sourceGone = true;
            return;
        }
        source.emit((x, y, z, vx, vy, vz, life, size) -> emitter.spawn(x, y, z, vx, vy, vz,
                Math.min(life, MAX_LIFE / 20F), size, level.random.nextFloat() * Mth.TWO_PI,
                0.8F + level.random.nextFloat() * 0.4F));
    }

    @Override
    public boolean isExpired() {
        return sourceGone && emitter.isIdle();
    }

    @Override
    public void disposeEffect() {
        emitter.close();
    }
}
