package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.util.Set;

/** Landed bites poison: {@code ticks} at {@code amplifier}. */
public final class VenomCapability implements GlyphidCapability<VenomCapability.Params, Void> {

    public record Params(int ticks, int amplifier) {
    }

    @Override
    public ResourceLocation id() {
        return Capabilities.id("venom");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of();
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "ticks"), GsonHelper.getAsInt(o, "amplifier"));
    }

    @Override
    public void bit(EntityGlyphid bug, Params p, Void s, Entity target) {
        if (target instanceof LivingEntity living) {
            living.addEffect(new MobEffectInstance(MobEffects.POISON, p.ticks, p.amplifier));
        }
    }
}
