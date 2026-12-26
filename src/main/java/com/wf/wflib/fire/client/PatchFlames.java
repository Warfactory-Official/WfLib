package com.wf.wflib.fire.client;

import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.client.Flames;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;

record PatchFlames(FireLingeringEntity fire) implements Flames.Source {

    @Override
    public boolean alive() {
        return !fire.isRemoved() && fire.isAlive();
    }

    @Override
    public void emit(Flames.Sink sink) {
        AABB box = fire.getBoundingBox();
        RandomSource random = fire.level().random;
        for (int k = perTick(); k > 0; k--) {
            sink.flame(box.minX + random.nextDouble() * box.getXsize(), box.minY + random.nextDouble() * 0.3,
                    box.minZ + random.nextDouble() * box.getZsize(),
                    // Hand-ticked FlameParticle used per-tick xd=+-0.01, yd=0.02..0.05.
                    (random.nextDouble() - 0.5) * 0.4, 0.4 + random.nextDouble() * 0.6, (random.nextDouble() - 0.5) * 0.4,
                    (8 + random.nextInt(InstancedFlameEffect.MAX_LIFE - 8)) / 20F, 0.5F + random.nextFloat() * 0.5F);
        }
    }

    int perTick() {
        AABB box = fire.getBoundingBox();
        return InstancedFlameEffect.flameCount(box.getXsize(), box.getZsize());
    }
}
