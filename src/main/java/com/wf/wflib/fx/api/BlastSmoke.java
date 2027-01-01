package com.wf.wflib.fx.api;

import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.ParticleBuffer;
import com.wf.gemrender.particle.ParticleInstance;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.gemrender.particle.ParticleModels;
import com.wf.gemrender.particle.ParticleMotion;
import com.wf.gemrender.particle.ParticleQuad;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fx.InstancedBurst;
import com.wf.wflib.platform.ids.Ids;
import dev.engine_room.flywheel.api.instance.InstanceType;
import dev.engine_room.flywheel.api.model.Model;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Blast cloud: see-through campfire smoke that starts as fire, plus an opening burst of small puffs. */
public final class BlastSmoke {

    static final InstanceType<ParticleInstance> TYPE = GemRenderParticleTypes.custom(
            Ids.of(WFLib.MODID, "instance/blast_smoke.vert"), WFParticleTextures.BILLBOARD_CULL);

    /** Puffs per unit of the packet's cloud count. */
    private static final int RISING = 9;
    private static final int BASE = 4;
    private static final int SPECKS = 22;

    private static final float SIZE_MIN = 0.6F;
    private static final float SIZE_SPAN = 0.8F;
    private static final float RISING_SIZE = 0.95F;
    private static final float BASE_SIZE = 0.85F;
    private static final float SPECK_SIZE = 0.3F;
    private static final int FRAMES = 4;

    private BlastSmoke() {
    }

    /** Smallest puff's mid-life radius, blocks. */
    public static float puffRadiusMin(float scale) {
        return ParticleMotion.size(ParticleBuffer.getInstance().style(WFParticleStyles.blastSmoke()),
                scale * BASE_SIZE * SIZE_MIN, 0.5F);
    }

    /** {@code speed}: launch multiplier; {@code vent}: +y -> open side. */
    public static void spawn(ClientLevel level, double x, double y, double z, int count, float scale, float speed,
                      Quaternionf vent, RandomSource random) {
        int look = ParticleLook.lit(level, x, y + 1, z, ParticleLook.WHITE);
        Burst burst = new Burst(x, y, z, vent, random, look);
        for (int frame = 0; frame < FRAMES; frame++) {
            Model smoke = soft(frame * 3);
            burst.spawn(level, smoke, WFParticleStyles.blastSmoke(), count * RISING / FRAMES, scale * RISING_SIZE,
                    speed * 5F, speed * 4F, speed * 26F, 6F, 5F, 0.28F, 0.72F);
            burst.spawn(level, smoke, WFParticleStyles.blastSmoke(), count * BASE / FRAMES, scale * BASE_SIZE,
                    speed * 8F, speed * 0.5F, speed * 7F, 5F, 4F, 0.28F, 0.6F);
            burst.spawn(level, cutout("generic_" + (frame + 4)), WFParticleStyles.blastSpeck(),
                    count * SPECKS / FRAMES, scale * SPECK_SIZE, speed * 11F, speed * 2F, speed * 24F,
                    0.5F, 0.8F, 0.6F, 0.9F);
        }
    }

    /** Narrow cone: {@code along} turns +y onto its axis, {@code speed} blocks/s at the tip, {@code spread} side / speed. */
    public static void cone(ClientLevel level, double x, double y, double z, Quaternionf along, int puffs, int specks,
                            float scale, float speed, float spread, RandomSource random) {
        int look = ParticleLook.lit(level, x, y + 1, z, ParticleLook.WHITE);
        Burst burst = new Burst(x, y, z, along, random, look);
        for (int frame = 0; frame < FRAMES; frame++) {
            if (puffs > 0) {
                burst.spawn(level, soft(frame * 3), WFParticleStyles.blastSmoke(), puffs / FRAMES, scale,
                        speed * spread, speed * 0.1F, speed, 2F, 2F, 0.5F, 0.9F);
            }
            burst.spawn(level, cutout("generic_" + (frame + 4)), WFParticleStyles.blastSpeck(), specks / FRAMES,
                    scale * SPECK_SIZE, speed * 1.6F * spread, speed * 0.4F, speed * 1.6F, 0.4F, 0.6F, 0.7F, 1F);
        }
    }

    static Model soft(int frame) {
        return ParticleModels.glowingCrisp(vanilla("big_smoke_" + frame));
    }

    private static Model cutout(String name) {
        return ParticleModels.sprite(ParticleQuad.INSTANCE, vanilla(name));
    }

    private static ResourceLocation vanilla(String name) {
        return Ids.of("minecraft", "textures/particle/" + name + ".png");
    }

    private record Burst(double x, double y, double z, Quaternionf vent, RandomSource random, int look) {

        void spawn(ClientLevel level, Model model, int style, int count, float scale, float side, float upMin,
                   float upMax, float lifeMin, float lifeSpan, float shadeMin, float shadeMax) {
            FlywheelEffectManager.spawn(new InstancedBurst(level, TYPE, model, style, count, x, y, z, emitter -> {
                Vector3f v = new Vector3f();
                for (int i = 0; i < count; i++) {
                    vent.transform(v.set((float) Math.clamp(random.nextGaussian(), -1.6, 1.6) * side,
                            upMin + random.nextFloat() * (upMax - upMin),
                            (float) Math.clamp(random.nextGaussian(), -1.6, 1.6) * side));
                    emitter.spawn(x, y, z, v.x, v.y, v.z, lifeMin + random.nextFloat() * lifeSpan,
                            scale * (SIZE_MIN + random.nextFloat() * SIZE_SPAN), random.nextFloat() * Mth.TWO_PI,
                            shadeMin + random.nextFloat() * (shadeMax - shadeMin), look);
                }
                return lifeMin + lifeSpan;
            }));
        }
    }
}
