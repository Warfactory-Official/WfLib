package com.wf.wflib.mist;

import com.wf.wflib.mist.api.MistEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.wf.wflib.mist.api.MistEffect;
import com.wf.wflib.mist.api.MistContact;
import com.wf.wflib.respiration.api.AirThreats;
import com.wf.wflib.respiration.api.Respiration;

/** Tear gas: blinded, coughing, slowed while in it and a few seconds after; no damage. */
public class TearGasMistEffect implements MistEffect {
    /** Condition points per exposure interval at full concentration; mustard 150. */
    private static final double EXPOSURE_TIER = 30.0D;

    @Override
    public void affect(MistEntity mist, Entity target, double intensity) {
        if (!(target instanceof LivingEntity living) || living.isInvulnerable()) return;
        double contact = intensity;
        // TODO: mask eye coverage not modelled: a half-face respirator spares the eyes as a full mask does.
        intensity *= Respiration.inhale(living, AirThreats.GAS, intensity);
        MistContact.chemical(living, EXPOSURE_TIER * contact);
        if (intensity < PhosgeneMistEffect.MIN_INHALED) return;

        int duration = (int) (80 * intensity) + 60;
        living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, duration, 0));
        living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, duration, 0));
        living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, 1));
        living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 1));
    }

    @Override
    public int color(MistEntity mist) {
        return 0xE4E4D0;
    }
}
