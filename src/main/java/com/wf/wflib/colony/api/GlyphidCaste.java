package com.wf.wflib.colony.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.capability.CapabilitySlot;
import com.wf.wflib.colony.api.capability.GlyphidCapabilities;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.glyphid.GlyphidBodyPlan;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Pack data {@code data/<ns>/wflib/glyphid_castes/<id>.json}: numbers + capabilities; no Java per caste.
 *
 * <pre>{@code
 * {"body_plan": "wflib:standard", "health": 35, "speed": 1, "damage": 10, "power": 3,
 *  "armor": {"plate_unit": 2, "resistance": .15, "plate_break": .25},
 *  "size": {"scale": 1.25, "width": 2, "height": 1.125},
 *  "skin": "wflib:textures/entity/glyphid_brawler.png",
 *  "spawn": {"evolution": .25, "weight": 4, "ramp": true},
 *  "senses": {"range": 16, "extended": true, "ignore_creative": false, "prey": true, "orders": true},
 *  "swing_ticks": 15, "fire_immune": false, "tags": [],
 *  "capabilities": {"wflib:dig": {"strength": 2, "ceiling": 25}, "wflib:leap": {..}}}
 * }</pre>
 * {@code plate_break} k: plate off chance per hit {@code (k x raw damage to the part)^2 %}. {@code ramp}: weight grows
 * from 25 % at {@code evolution} to full at 1. {@code senses}: target search radius ({@code extended} => config's map-wide
 * radius), creative players ignored, hunts animals, takes its squad's player. {@code tags}: on top of the capabilities'.
 *
 * @param index position in the loaded table (sorted by id): sim tier wire id
 */
public record GlyphidCaste(ResourceLocation id, GlyphidStats.StatBundle stats, GlyphidBodyPlan plan, double plateBreak,
                           double scale, float width, float height, ResourceLocation skin, float minEvolution,
                           float weight, boolean ramp, Senses senses, int swingTicks, boolean fireImmune,
                           List<CapabilitySlot<?, ?>> capabilities, Set<ResourceLocation> tags, int index) {

    public record Senses(double range, boolean extended, boolean ignoreCreative, boolean prey, boolean orders) {
    }

    /** Share of its full weight a caste carries the instant it unlocks. */
    private static final float UNLOCK_SHARE = 0.25F;

    static GlyphidCaste parse(ResourceLocation id, JsonObject o, Map<ResourceLocation, GlyphidBodyPlan> plans, int index) {
        ResourceLocation planId = ResourceLocation.parse(GsonHelper.getAsString(o, "body_plan"));
        GlyphidBodyPlan plan = plans.get(planId);
        if (plan == null) {
            throw new IllegalArgumentException("unknown body_plan " + planId);
        }
        JsonObject armor = GsonHelper.getAsJsonObject(o, "armor");
        JsonObject size = GsonHelper.getAsJsonObject(o, "size");
        JsonObject spawn = GsonHelper.getAsJsonObject(o, "spawn");
        JsonObject senses = GsonHelper.getAsJsonObject(o, "senses");
        GlyphidStats.StatBundle stats = new GlyphidStats.StatBundle(positive(o, "health"), positive(o, "speed"),
                GsonHelper.getAsDouble(o, "damage"), GsonHelper.getAsFloat(armor, "plate_unit"),
                GsonHelper.getAsFloat(armor, "resistance"), GsonHelper.getAsDouble(o, "power"));
        if (stats.resistanceMult() < 0 || stats.resistanceMult() > 1) {
            throw new IllegalArgumentException("armor.resistance outside 0..1");
        }
        List<CapabilitySlot<?, ?>> slots = new ArrayList<>();
        Set<ResourceLocation> tags = new LinkedHashSet<>();
        JsonObject caps = GsonHelper.getAsJsonObject(o, "capabilities");
        for (Map.Entry<String, JsonElement> e : caps.entrySet()) {
            ResourceLocation capId = ResourceLocation.parse(e.getKey());
            GlyphidCapability<?, ?> cap = GlyphidCapabilities.get(capId);
            if (cap == null) {
                throw new IllegalArgumentException("unknown capability " + capId);
            }
            try {
                slots.add(slot(cap, GsonHelper.convertToJsonObject(e.getValue(), e.getKey())));
            } catch (RuntimeException ex) {
                throw new IllegalArgumentException(capId + ": " + ex.getMessage(), ex);
            }
            tags.addAll(cap.tags());
        }
        if (slots.stream().filter(CapabilitySlot::ownsDeath).count() > 1) {
            throw new IllegalArgumentException("two capabilities own the death");
        }
        for (JsonElement t : GsonHelper.getAsJsonArray(o, "tags")) {
            tags.add(ResourceLocation.parse(t.getAsString()));
        }
        int swing = GsonHelper.getAsInt(o, "swing_ticks");
        if (swing <= 0) {
            throw new IllegalArgumentException("swing_ticks must be > 0");
        }
        return new GlyphidCaste(id, stats, plan, GsonHelper.getAsDouble(armor, "plate_break"),
                positive(size, "scale"), (float) positive(size, "width"), (float) positive(size, "height"),
                ResourceLocation.parse(GsonHelper.getAsString(o, "skin")), GsonHelper.getAsFloat(spawn, "evolution"),
                GsonHelper.getAsFloat(spawn, "weight"), GsonHelper.getAsBoolean(spawn, "ramp"),
                new Senses(positive(senses, "range"), GsonHelper.getAsBoolean(senses, "extended"),
                        GsonHelper.getAsBoolean(senses, "ignore_creative"), GsonHelper.getAsBoolean(senses, "prey"),
                        GsonHelper.getAsBoolean(senses, "orders")),
                swing, GsonHelper.getAsBoolean(o, "fire_immune"), List.copyOf(slots), Set.copyOf(tags), index);
    }

    private static <P, S> CapabilitySlot<P, S> slot(GlyphidCapability<P, S> cap, JsonObject params) {
        return new CapabilitySlot<>(cap, cap.parse(params));
    }

    private static double positive(JsonObject o, String key) {
        double v = GsonHelper.getAsDouble(o, key);
        if (!(v > 0)) {
            throw new IllegalArgumentException(key + " must be > 0, was " + v);
        }
        return v;
    }

    /** {@code capability}'s params on this caste, or null. */
    @SuppressWarnings("unchecked")
    public <P> @Nullable P params(GlyphidCapability<P, ?> capability) {
        for (CapabilitySlot<?, ?> slot : capabilities) {
            if (slot.capability() == capability) {
                return (P) slot.params();
            }
        }
        return null;
    }

    public boolean has(ResourceLocation tag) {
        return tags.contains(tag);
    }

    public boolean solitary() {
        return capabilities.stream().anyMatch(s -> s.capability().solitary());
    }

    /** Sim records cannot carry solitary orders or a death sequence. */
    public boolean simmable() {
        return !solitary() && capabilities.stream().noneMatch(CapabilitySlot::ownsDeath);
    }

    public boolean unlockedAt(float evolution) {
        return evolution >= minEvolution;
    }

    /** How often this caste turns up in a warband at {@code evolution}, unnormalised. */
    public float weightAt(float evolution) {
        if (evolution < minEvolution) {
            return 0.0F;
        }
        if (!ramp) {
            return weight;
        }
        float span = Math.max(1.0E-4F, 1.0F - minEvolution);
        float grown = Math.min(1.0F, (evolution - minEvolution) / span);
        return weight * (UNLOCK_SHARE + (1.0F - UNLOCK_SHARE) * grown);
    }

    /** Chat / log name. */
    public String label() {
        return id.getNamespace().equals("wflib") ? id.getPath() : id.toString();
    }
}
