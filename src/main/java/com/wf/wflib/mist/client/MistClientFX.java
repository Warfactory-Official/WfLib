package com.wf.wflib.mist.client;

import com.wf.wflib.particle.api.client.MistParticle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.util.Mth;
import com.wf.wflib.particle.api.client.ParticleSprites;

public final class MistClientFX {

    private static final double PARTICLE_DENSITY = 0.06;
    private static final int MAX_PARTICLES = 120;

    private MistClientFX() {
    }

    static void spawn(ClientLevel level, GasVolumeCluster shape) {
        double[] boxes = shape.boxes();
        ParticleEngine engine = Minecraft.getInstance().particleEngine;
        int left = MAX_PARTICLES;
        for (int b = 0; b < boxes.length && left > 0; b += 6) {
            double volume = (boxes[b + 3] - boxes[b]) * (boxes[b + 4] - boxes[b + 1]) * (boxes[b + 5] - boxes[b + 2]);
            int count = Math.min(left, Mth.ceil(volume * PARTICLE_DENSITY));
            left -= count;
            for (int i = 0; i < count; i++) {
                double x = Mth.lerp(level.random.nextDouble(), boxes[b], boxes[b + 3]);
                double y = Mth.lerp(level.random.nextDouble(), boxes[b + 1], boxes[b + 4]);
                double z = Mth.lerp(level.random.nextDouble(), boxes[b + 2], boxes[b + 5]);
                MistParticle particle = new MistParticle(level, x, y, z, 0.75F, shape.rgb);
                particle.pickSprite(ParticleSprites.MIST.get());
                engine.add(particle);
            }
        }
    }
}
