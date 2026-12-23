package com.wf.wflib.fx.api;

import com.wf.gemrender.particle.GemRenderParticleTypes;
import com.wf.gemrender.particle.LevelContactProbe;
import com.wf.gemrender.particle.ParticleCollision;
import com.wf.gemrender.particle.ParticleLook;
import com.wf.wflib.explosion.api.client.Removals;
import com.wf.wflib.fx.BlockChipModels;
import com.wf.wflib.fx.InstancedBurst;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Fine fragments of the removed blocks: most die in flight, the rest litter the ground. */
public final class BlastChips {

    private static final int MAX_BLOCKS = 140;
    private static final int PER_BLOCK = 14;
    private static final float LITTER_SHARE = 0.35F;
    private static final int SHADE = 0xD0D0D0;
    /** Removed blocks at which chips fly at unit strength. */
    private static final double FULL_BLOCKS = 216;

    private BlastChips() {
    }

    public static void spawn(ClientLevel level, double x, double y, double z, List<Removals.Removed> removed) {
        RandomSource random = level.random;
        int blocks = Math.min(removed.size(), MAX_BLOCKS);
        Map<BlockState, List<Removals.Removed>> byState = new HashMap<>();
        for (int i = 0; i < blocks; i++) {
            Removals.Removed r = removed.get(i * removed.size() / blocks);
            byState.computeIfAbsent(r.state(), k -> new ArrayList<>()).add(r);
        }
        double strength = Math.clamp(Math.cbrt(removed.size() / FULL_BLOCKS), 0.45, 1.2);
        int look = ParticleLook.lit(level, x, y + 1, z, SHADE);
        ParticleCollision.Probe probe = LevelContactProbe.of(level);
        byState.forEach((state, list) -> {
            int count = list.size() * PER_BLOCK / BlockChipModels.QUARTERS + 1;
            for (int quarter = 0; quarter < BlockChipModels.QUARTERS; quarter++) {
                FlywheelEffectManager.spawn(new InstancedBurst(level, GemRenderParticleTypes.BILLBOARD,
                        BlockChipModels.quarter(state, quarter), WFParticleStyles.blastChip(), count, x, y, z,
                        emitter -> {
                            float longest = 0F;
                            for (int i = 0; i < count; i++) {
                                Removals.Removed r = list.get(random.nextInt(list.size()));
                                double px = r.x() + random.nextDouble();
                                double py = r.y() + 0.5 + random.nextDouble();
                                double pz = r.z() + random.nextDouble();
                                double out = (9 + random.nextDouble() * 18) * strength;
                                double length = Math.max(0.5, Math.hypot(px - x, pz - z));
                                float life = random.nextFloat() < LITTER_SHARE
                                        ? 8F + random.nextFloat() * 4F : 1F + random.nextFloat() * 1.5F;
                                float size = 0.2F + random.nextFloat() * random.nextFloat() * 0.45F;
                                longest = Math.max(longest, life);
                                emitter.spawn(probe, px, py, pz,
                                        (px - x) / length * out + random.nextGaussian() * 2.5,
                                        (7 + random.nextDouble() * 20) * strength,
                                        (pz - z) / length * out + random.nextGaussian() * 2.5,
                                        life, size, 0F, 1F, size * 0.4F, look);
                            }
                            return longest;
                        }));
            }
        });
    }
}
