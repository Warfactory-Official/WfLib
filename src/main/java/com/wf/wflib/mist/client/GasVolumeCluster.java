package com.wf.wflib.mist.client;

import com.wf.gemrender.volume.Volume;
import com.wf.gemrender.volume.VolumeStyle;
import com.wf.wflib.fx.api.ParticleLight;
import com.wf.wflib.fx.api.WFFlywheelEffect;
import dev.engine_room.flywheel.api.visual.EffectVisual;
import dev.engine_room.flywheel.api.visualization.VisualizationContext;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** One gas in one chunk section, as merged boxes. Drawn as a volume; the sprite paths read the same shape. */
public class GasVolumeCluster implements WFFlywheelEffect {

    private static final int FADE_TICKS = 20;

    private final Level level;
    final int rgb;

    private volatile double[] boxes;
    private AABB bounds;
    private float density;
    private VolumeStyle style;

    /** Null until visualised; set from the visual. Client thread. */
    private Volume volume;

    private boolean dirty = true;
    private int age;
    private int goneTicks = -1;

    GasVolumeCluster(Level level, int rgb, double[] boxes, AABB bounds, float density) {
        this.level = level;
        this.rgb = rgb;
        set(boxes, bounds, density);
    }

    /** @param boxes flat {@code [minX, minY, minZ, maxX, maxY, maxZ]} */
    void set(double[] boxes, AABB bounds, float density) {
        this.boxes = boxes;
        this.bounds = bounds;
        this.density = density;
        this.dirty = true;
    }

    void release() {
        if (goneTicks < 0) {
            goneTicks = 0;
        }
    }

    boolean gone() {
        return goneTicks >= 0;
    }

    boolean contains(Vec3 at) {
        double[] flat = boxes;
        for (int i = 0; i < flat.length; i += 6) {
            if (at.x >= flat[i] && at.y >= flat[i + 1] && at.z >= flat[i + 2]
                    && at.x < flat[i + 3] && at.y < flat[i + 4] && at.z < flat[i + 5]) {
                return true;
            }
        }
        return false;
    }

    int packedLight() {
        Vec3 center = bounds.getCenter();
        return ParticleLight.surface(level, center.x, center.y, center.z);
    }

    public AABB bounds() {
        return bounds;
    }

    @Nullable
    Volume volume() {
        return volume;
    }

    void volume(@Nullable Volume value) {
        volume = value;
    }

    public VolumeStyle style() {
        if (style == null) {
            int packed = packedLight();
            style = WFVolumeStyles.mist(rgb, LightTexture.block(packed), LightTexture.sky(packed));
        }
        return style;
    }

    /** Volatile snapshot, safe off the tick thread. */
    public double[] boxes() {
        return boxes;
    }

    public boolean shouldRebuild() {
        return dirty;
    }

    public void rebuilt() {
        dirty = false;
    }

    public float fade() {
        float in = goneTicks >= 0
                ? Math.max(0F, 1F - goneTicks / (float) FADE_TICKS)
                : Math.min(1F, age / (float) FADE_TICKS);
        return in * density;
    }

    @Override
    public LevelAccessor level() {
        return level;
    }

    @Override
    public EffectVisual<?> visualize(VisualizationContext ctx, float partialTick) {
        return new GasVolumeClusterVisual(ctx, this, partialTick);
    }

    @Override
    public void tickEffect() {
        age++;
        if (goneTicks >= 0) {
            goneTicks++;
        }
    }

    @Override
    public boolean isExpired() {
        return goneTicks >= FADE_TICKS;
    }
}
