package com.wf.wflib.fire.api;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

import java.util.Locale;
import java.util.Objects;
import com.wf.wflib.platform.ids.Ids;

/**
 * A kind of burning, registered in {@link FireTypes}. Each kind burns on its own counter ({@link WFFireData}); damage
 * goes through {@code DamageClass.FIRE} every {@link #interval} ticks.
 */
public final class FireType {
    /** Ordinary burning fuel. Diesel, napalm, a ruptured tank. Goes out in water. */
    public static final FireType NORMAL = FireTypes.register(builder(wflib("normal"))
            .damage(2.0F).burnTicks(60).build());
    /** White phosphorus. Hotter, sticks far longer, and keeps burning underwater. */
    public static final FireType PHOSPHORUS = FireTypes.register(builder(wflib("phosphorus"))
            .damage(5.0F).burnTicks(300).heat(1700).survivesWater().light(Look.PHOSPHORUS_RGB, Look.PHOSPHORUS_INTENSITY)
            .build());
    /** Thermite slag: hottest, short, unaffected by water (own oxidiser). */
    public static final FireType THERMITE = FireTypes.register(builder(wflib("thermite"))
            .damage(7.0F).burnTicks(160).heat(2800).survivesWater().build());

    private final ResourceLocation id;
    private int index = -1;
    /** Damage per {@link #interval}. */
    public final float damage;
    /** Ticks between damage applications. */
    public final int interval;
    /** How long an entity caught by this keeps burning, in ticks. */
    public final int burnTicks;
    /** Flame temperature, K: melts metals below it ({@link Melting}), the hotter the faster. */
    public final int heat;
    /** Burning entities and lingering fire of this kind survive water (and rain). */
    public final boolean survivesWater;
    /** Burns {@code fireImmune} entities too. */
    public final boolean hurtsFireImmune;
    /** Holds vanilla fire on the burning entity (on-fire overlay; vanilla burn damage stacks). */
    public final boolean vanillaFire;
    public final Look look;
    public final Burn burn;

    private FireType(Builder b) {
        this.id = b.id;
        this.damage = b.damage;
        this.interval = b.interval;
        this.burnTicks = b.burnTicks;
        this.heat = b.heat;
        this.survivesWater = b.survivesWater;
        this.hurtsFireImmune = b.hurtsFireImmune;
        this.vanillaFire = b.vanillaFire;
        this.look = new Look(b.tint, b.glow, b.lightRgb, b.lightIntensity);
        this.burn = b.burn;
    }

    public static Builder builder(ResourceLocation id) {
        return new Builder(id);
    }

    public ResourceLocation id() {
        return id;
    }

    /** Registration order: identical on both sides, synched / attachment slot. */
    public int index() {
        return index;
    }

    void index(int i) {
        index = i;
    }

    /** Id path, upper case ({@code wfntm:balefire} -> {@code BALEFIRE}). */
    public String name() {
        return id.getPath().toUpperCase(Locale.ROOT);
    }

    /** Every registered kind, registration order. */
    public static FireType[] values() {
        return FireTypes.all().toArray(FireType[]::new);
    }

    @Override
    public String toString() {
        return id.toString();
    }

    private static ResourceLocation wflib(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    /**
     * Flames and light. {@code tint} 0xFFFFFF = stock flame ramp; else the ramp's brightness x tint. {@code glow} false
     * => alpha-blended (dark flames: additive cannot darken).
     */
    public record Look(int tint, boolean glow, int lightRgb, float lightIntensity) {
        public static final int FIRE_RGB = 0xFF8A3A, PHOSPHORUS_RGB = 0xFFF2DC;
        public static final float FIRE_INTENSITY = 13, PHOSPHORUS_INTENSITY = 30;

        public boolean stock() {
            return tint == 0xFFFFFF && glow;
        }
    }

    /** Per-kind rules beyond damage. Server side. */
    public interface Burn {
        Burn PLAIN = new Burn() {
        };

        /** Remaining ticks after being caught for {@code ticks} while {@code current} remain. */
        default int ignite(int current, int ticks) {
            return Math.max(current, ticks);
        }

        /** Once per burning tick, before the counter steps down. */
        default void tick(LivingEntity entity, int remaining) {
        }
    }

    public static final class Builder {
        private final ResourceLocation id;
        private float damage = 2.0F;
        private int interval = 20;
        private int burnTicks = 60;
        private int heat = 1300;
        private boolean survivesWater;
        private boolean hurtsFireImmune;
        private boolean vanillaFire = true;
        private int tint = 0xFFFFFF;
        private boolean glow = true;
        private int lightRgb = Look.FIRE_RGB;
        private float lightIntensity = Look.FIRE_INTENSITY;
        private Burn burn = Burn.PLAIN;

        private Builder(ResourceLocation id) {
            this.id = Objects.requireNonNull(id);
        }

        public Builder damage(float damage) {
            this.damage = damage;
            return this;
        }

        public Builder interval(int ticks) {
            this.interval = ticks;
            return this;
        }

        public Builder burnTicks(int ticks) {
            this.burnTicks = ticks;
            return this;
        }

        public Builder heat(int kelvin) {
            this.heat = kelvin;
            return this;
        }

        public Builder survivesWater() {
            this.survivesWater = true;
            return this;
        }

        public Builder hurtsFireImmune() {
            this.hurtsFireImmune = true;
            return this;
        }

        public Builder noVanillaFire() {
            this.vanillaFire = false;
            return this;
        }

        public Builder flames(int tint, boolean glow) {
            this.tint = tint & 0xFFFFFF;
            this.glow = glow;
            return this;
        }

        public Builder light(int rgb, float intensity) {
            this.lightRgb = rgb;
            this.lightIntensity = intensity;
            return this;
        }

        public Builder burn(Burn burn) {
            this.burn = Objects.requireNonNull(burn);
            return this;
        }

        public FireType build() {
            return new FireType(this);
        }
    }
}
