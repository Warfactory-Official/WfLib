package com.wf.wflib.mist;

import com.wf.wflib.mist.api.MistEntity;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import com.wf.wflib.mist.api.MistEffect;
import com.wf.wflib.respiration.api.AirThreats;
import com.wf.wflib.respiration.api.Respiration;


public class PhosgeneMistEffect implements MistEffect {

    /** Per hit at intensity 1, once a second. */
    public static final float DAMAGE = 2.0F;
    public static final int DAMAGE_INTERVAL = 20;
    /** Inhaled intensity below => no effect (filtered). */
    static final double MIN_INHALED = 0.01;

    @Override
    public void affect(MistEntity mist, Entity target, double intensity) {
        if (!(target instanceof LivingEntity living) || living.isInvulnerable()) return;
        intensity *= Respiration.inhale(living, AirThreats.BATTLE_GAS, intensity);
        if (intensity < MIN_INHALED) return;

        int duration = (int) (80 * intensity) + 20;
        living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, duration, 0));
        living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 0));
        living.addEffect(new MobEffectInstance(MobEffects.POISON, duration, (int) Math.min(intensity * 2, 2)));

        // Once a second so the i-frame window doesn't swallow the damage.
        if (living.tickCount % 20 == 0) {
            living.hurt(mist.level().damageSources().magic(), (float) (DAMAGE * intensity));
        }
    }

    @Override
    public int color(MistEntity mist) {
        return 0xCFE0C0; // pale sickly green-white
    }
}
