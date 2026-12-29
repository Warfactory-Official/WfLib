package com.wf.wflib.mist;

import net.minecraft.server.level.ServerLevel;

import com.wf.wflib.damage.api.WFDamage;
import com.wf.wflib.damage.api.WFDamageTypes;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import com.wf.wflib.mist.api.MistEffect;
import com.wf.wflib.mist.api.MistContact;
import com.wf.wflib.respiration.api.AirThreats;
import com.wf.wflib.respiration.api.Respiration;

/** Mustard gas: a blistering agent that damages continuously for as long as a victim stands in it. */
public class MustardGasMistEffect implements MistEffect {

    /** Damage per application at full concentration, and how often it is applied. */
    public static final float DAMAGE = 4.0F;
    public static final int DAMAGE_INTERVAL = 10;
    /** Damage share through the skin (blister agent): mask filters do not cut it. */
    static final double SKIN_SHARE = 0.5;

    /**
     * What the agent costs armour at full concentration, in condition points per exposure interval. The
     * suit's own CHEMICAL tier is subtracted from it, so a suit rated above this stands in the cloud
     * indefinitely, which is the entire reason to own a sealed one rather than a merely better one.
     *
     * <p>150 against an unsealed 600-durability garment is about a hundred seconds of standing in it.
     */
    public static final double EXPOSURE_TIER = 150.0D;

    /**
     * How often stale entries are swept out of {@link #lastAffected}, and how old an entry has to be to go.
     */
    private static final int PRUNE_INTERVAL = 200;

    /**
     * Victim entity id to the game tick it was last affected on, so overlapping cells of the same cloud count as
     * one.
     */
    private final Map<Integer, Long> lastAffected = new ConcurrentHashMap<>();
    private long lastPrune = Long.MIN_VALUE;

    @Override
    public void affect(ServerLevel level, LivingEntity living, double intensity) {
        if (living.isInvulnerable()) return;

        long now = level.getGameTime();
        if (!claim(living, now)) return;
        double inhaled = intensity * Respiration.inhale(living, AirThreats.BATTLE_GAS, intensity);

        if (inhaled >= PhosgeneMistEffect.MIN_INHALED) {
            int duration = (int) (100 * inhaled) + 40;
            living.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, duration, 0));
            living.addEffect(new MobEffectInstance(MobEffects.CONFUSION, duration, 0));
            living.addEffect(new MobEffectInstance(MobEffects.WITHER, duration, (int) Math.min(inhaled * 2, 1)));
            living.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, duration, 1));
        }

        if (now % DAMAGE_INTERVAL == 0) {
            WFDamage.hurtIgnoringIFrames(living, gasSource(level),
                    (float) (DAMAGE * (SKIN_SHARE * intensity + (1 - SKIN_SHARE) * inhaled)));
        }

        // Armour wear is not this effect's business any more. It declares the contact and the armour
        // system decides what that costs, which is what stops a hazmat suit and a leather cap from
        // corroding at the same flat rate.
        MistContact.chemical(living, EXPOSURE_TIER * intensity);
    }

    /**
     * @return true if this call is the first to reach {@code victim} on tick {@code now}, i.e. the one that
     *      should do the work
     */
    private boolean claim(LivingEntity victim, long now) {
        if (now - lastPrune >= PRUNE_INTERVAL) {
            lastPrune = now;
            lastAffected.values().removeIf(last -> now - last > PRUNE_INTERVAL);
        }
        Long last = lastAffected.put(victim.getId(), now);
        return last == null || last != now;
    }

    private static DamageSource gasSource(ServerLevel level) {
        return new DamageSource(level.registryAccess()
                .lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(WFDamageTypes.GAS));
    }

    @Override
    public int color() {
        return 0xB8A038; // mustard yellow-brown
    }
}
