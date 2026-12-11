package com.wf.wflib.colony.api.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.EntityGlyphid;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

import java.util.Set;

/**
 * One ability a caste can carry: a singleton registered in {@link GlyphidCapabilities}. Never holds per-bug data:
 * {@code P} = immutable params parsed once per caste, {@code S} = mutable per-bug state ({@link #newState}). Server
 * hooks run on the entity's tick thread.
 *
 * <p>Two uses. Autonomous: {@link #serverStep} each AI tick (leap at the current target). Commanded: a squad asks
 * {@link #readiness} for an order carrying one of {@link #tags}, the best member gets it, {@link #perform} runs each tick
 * until done / failed / expired.
 */
public interface GlyphidCapability<P, S> {

    ResourceLocation id();

    /** What squads and colonies ask for ({@link GlyphidTags}). */
    Set<ResourceLocation> tags();

    /** @throws IllegalArgumentException bad params; fails the whole pack load */
    P parse(JsonObject params);

    /** After every caste parsed: check references to other castes. @throws IllegalArgumentException dangling */
    default void link(P params, java.util.function.Predicate<ResourceLocation> casteExists) {
    }

    /** In game only (registries live), before the table is used: check registry references. */
    default void validate(P params) {
    }

    /** Per bug; null = stateless. */
    default S newState(P params) {
        return null;
    }

    default void serverStep(EntityGlyphid bug, P params, S state) {
    }

    /** 0 = cannot carry {@code order} out now; higher = better fit. Real-time: health, parts, cooldowns, distance. */
    default double readiness(EntityGlyphid bug, P params, S state, GlyphidOrder order) {
        return 0;
    }

    /** Each tick while {@code order} is this bug's; the bug paths to {@link GlyphidOrder#destination}. */
    default GlyphidOrder.Status perform(EntityGlyphid bug, P params, S state, GlyphidOrder order) {
        return GlyphidOrder.Status.FAILED;
    }

    /** @return false cancels the hit */
    default boolean hurt(EntityGlyphid bug, P params, S state, DamageSource source, float amount) {
        return true;
    }

    /** After a landed bite. */
    default void bit(EntityGlyphid bug, P params, S state, Entity target) {
    }

    default void died(EntityGlyphid bug, P params, S state, DamageSource source) {
    }

    /** True => this capability runs the death ({@link #tickDeath}); no ragdoll, never sim tier. */
    default boolean ownsDeath(P params) {
        return false;
    }

    /** Only called when {@link #ownsDeath}. Discarding the entity is the capability's job. */
    default void tickDeath(EntityGlyphid bug, P params, S state) {
    }

    /** Keeps its own orders: never in a squad, ignores {@code communicate}, never sim tier. */
    default boolean solitary() {
        return false;
    }

    /** Facing held this tick (look control would swing it). */
    default boolean holdsFacing(EntityGlyphid bug, P params, S state) {
        return false;
    }

    default void save(S state, CompoundTag tag) {
    }

    default void load(S state, CompoundTag tag) {
    }
}
