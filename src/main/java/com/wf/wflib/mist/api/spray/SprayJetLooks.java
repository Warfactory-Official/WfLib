package com.wf.wflib.mist.api.spray;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Client particles of a {@link SprayJetEntity}, per tick. First look returning true drew it; else the default. */
public final class SprayJetLooks {

    @FunctionalInterface
    public interface Look {
        boolean tick(SprayJetEntity jet);
    }

    public static final OrderedRegistry<Look> LOOKS = OrderedRegistry.create("mist", "spray jet looks");

    private static final int DEFAULT_COLOR = 0x9FB0C0;

    private SprayJetLooks() {
    }

    static void tick(SprayJetEntity jet) {
        for (Look look : LOOKS.values()) {
            if (look.tick(jet)) {
                return;
            }
        }
        Level level = jet.level();
        SprayPayload payload = SprayPayloads.get(jet.fluid());
        int rgb = payload == null || payload.color() == -1 ? DEFAULT_COLOR : payload.color();
        Vec3 v = jet.getDeltaMovement();
        if (jet.jet().cloud() > 0D) {
            level.addParticle(ParticleTypes.CLOUD, jet.getX(), jet.getY(), jet.getZ(), v.x * 0.2, v.y * 0.2, v.z * 0.2);
            return;
        }
        level.addParticle(new DustParticleOptions(new Vector3f((rgb >> 16 & 255) / 255F, (rgb >> 8 & 255) / 255F,
                        (rgb & 255) / 255F), 1F), jet.getX(), jet.getY(), jet.getZ(),
                v.x + jet.getRandom().nextGaussian() * 0.05D, v.y - 0.2D + jet.getRandom().nextGaussian() * 0.05D,
                v.z + jet.getRandom().nextGaussian() * 0.05D);
    }
}
