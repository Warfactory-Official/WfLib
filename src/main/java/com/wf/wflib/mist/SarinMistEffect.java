package com.wf.wflib.mist;

import net.minecraft.server.level.ServerLevel;

import com.wf.wflib.damage.api.WFDamage;
import com.wf.wflib.damage.api.WFDamageTypes;
import com.wf.wflib.mist.api.MistEffect;
import com.wf.wflib.respiration.api.AirThreats;
import com.wf.wflib.respiration.api.Respiration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/**
 * Sarin (GB) vapour, inhaled only: miosis (darkness), nausea, fasciculation (slow, mining fatigue, weakness), damage
 * once a second. Gaps: no lingering poisoning, no antidote; lethality untuned (harness 2026-12-10: unmasked bot
 * ~0.9 HP lost in 3 s at ~0.8 inhaled, 30 HP pool).
 */
public class SarinMistEffect implements MistEffect {
    public static final float DAMAGE = 6.0F;
    public static final int DAMAGE_INTERVAL = 20;
    private static final int PRUNE_INTERVAL = 200;

    /** Victim id -> tick last affected: overlapping cells count once. */
    private final Map<Integer, Long> lastAffected = new ConcurrentHashMap<>();
    private long lastPrune = Long.MIN_VALUE;

    @Override
    public void affect(ServerLevel level, LivingEntity living, double intensity) {
        if (living.isInvulnerable()) return;
        long now = level.getGameTime();
        if (now - lastPrune >= PRUNE_INTERVAL) {
            lastPrune = now;
            lastAffected.values().removeIf(last -> now - last > PRUNE_INTERVAL);
        }
        Long last = lastAffected.put(living.getId(), now);
        if (last != null && last == now) return;

        double inhaled = intensity * Respiration.inhale(living, AirThreats.NERVE, intensity);
        if (inhaled < PhosgeneMistEffect.MIN_INHALED) return;
        int duration = (int) (160 * inhaled) + 60;
        living.addEffect(new MobEffectInstance(MobEffects.DARKNESS, duration, 0));
        living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, duration, 0));
        living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, inhaled > 0.5 ? 2 : 1));
        living.addEffect(new MobEffectInstance(MobEffects.DIG_SLOWDOWN, duration, 1));
        living.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, duration, 1));
        if (now % DAMAGE_INTERVAL == 0) {
            WFDamage.hurtIgnoringIFrames(living, new DamageSource(level.registryAccess()
                    .lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(WFDamageTypes.GAS)), (float) (DAMAGE * inhaled));
        }
    }

    @Override
    public int color() {
        return 0xD6E2E0;
    }
}
