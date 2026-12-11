package com.wf.wflib.ammo.api.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** Client muzzle effect per fired variant id; gun owner plays it at its muzzle. */
public final class MuzzleEffects {

    @FunctionalInterface
    public interface MuzzleEffect {
        /** {@code direction} unit, along the shot. */
        void play(ClientLevel level, @Nullable Entity shooter, Vec3 muzzle, Vec3 direction);
    }

    private static final Map<ResourceLocation, MuzzleEffect> EFFECTS = new ConcurrentHashMap<>();

    private MuzzleEffects() {
    }

    /** Any thread; twice per variant => throws. */
    public static void register(ResourceLocation variant, MuzzleEffect effect) {
        if (EFFECTS.putIfAbsent(variant, effect) != null) {
            throw new IllegalStateException("muzzle effect for " + variant + " registered twice");
        }
    }

    public static void play(ResourceLocation fired, ClientLevel level, @Nullable Entity shooter, Vec3 muzzle,
                            Vec3 direction) {
        MuzzleEffect effect = EFFECTS.get(fired);
        if (effect != null) {
            effect.play(level, shooter, muzzle, direction);
        }
    }
}
