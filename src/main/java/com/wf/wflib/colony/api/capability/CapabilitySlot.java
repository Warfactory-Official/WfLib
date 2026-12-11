package com.wf.wflib.colony.api.capability;

import com.wf.wflib.colony.api.EntityGlyphid;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/** One capability on a caste with its parsed params. Entity holds the matching state ({@code Object}); casts live here. */
@SuppressWarnings("unchecked")
public record CapabilitySlot<P, S>(GlyphidCapability<P, S> capability, P params) {

    public void link(java.util.function.Predicate<net.minecraft.resources.ResourceLocation> casteExists) {
        capability.link(params, casteExists);
    }

    public void validate() {
        capability.validate(params);
    }

    public Object newState() {
        return capability.newState(params);
    }

    public void serverStep(EntityGlyphid bug, Object state) {
        capability.serverStep(bug, params, (S) state);
    }

    public double readiness(EntityGlyphid bug, Object state, GlyphidOrder order) {
        return capability.tags().contains(order.tag()) ? capability.readiness(bug, params, (S) state, order) : 0;
    }

    public GlyphidOrder.Status perform(EntityGlyphid bug, Object state, GlyphidOrder order) {
        return capability.perform(bug, params, (S) state, order);
    }

    public boolean hurt(EntityGlyphid bug, Object state, DamageSource source, float amount) {
        return capability.hurt(bug, params, (S) state, source, amount);
    }

    public void bit(EntityGlyphid bug, Object state, Entity target) {
        capability.bit(bug, params, (S) state, target);
    }

    public void died(EntityGlyphid bug, Object state, DamageSource source) {
        capability.died(bug, params, (S) state, source);
    }

    public boolean ownsDeath() {
        return capability.ownsDeath(params);
    }

    public void tickDeath(EntityGlyphid bug, Object state) {
        capability.tickDeath(bug, params, (S) state);
    }

    public boolean holdsFacing(EntityGlyphid bug, Object state) {
        return capability.holdsFacing(bug, params, (S) state);
    }

    public void save(Object state, CompoundTag tag) {
        capability.save((S) state, tag);
    }

    public void load(Object state, CompoundTag tag) {
        capability.load((S) state, tag);
    }
}
