package com.wf.wflib.colony.glyphid.capability;

import com.wf.wflib.platform.world.Levels;
import net.minecraft.world.phys.Vec3;
import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.mist.api.GasCloud;
import com.wf.wflib.mist.api.WFFluids;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

import java.util.Set;

/**
 * Plants itself and breathes acid toward its target: {@code ticks} of breath every {@code cooldown}, a mist puff every
 * {@code puff_interval} landing {@code near..far} blocks along the line, only within {@code range}. Facing held while
 * breathing (look control would swing the head onto the target between puffs).
 */
public final class BreathCapability implements GlyphidCapability<BreathCapability.Params, BreathCapability.State> {

    public record Params(int cooldown, int ticks, double range, int puffInterval, int puffDuration, float puffRadius,
                         float puffHeight, double near, double far) {
    }

    public static final class State {
        int cooldown;
        int ticks;
    }

    /** Slowness amplifier on itself while breathing: rooted. */
    private static final int ROOTED = 6;

    @Override
    public ResourceLocation id() {
        return Capabilities.id("breath");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.ASSAULT, GlyphidTags.AREA);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "cooldown"), GsonHelper.getAsInt(o, "ticks"),
                GsonHelper.getAsDouble(o, "range"), GsonHelper.getAsInt(o, "puff_interval"),
                GsonHelper.getAsInt(o, "puff_duration"), GsonHelper.getAsFloat(o, "puff_radius"),
                GsonHelper.getAsFloat(o, "puff_height"), GsonHelper.getAsDouble(o, "near"),
                GsonHelper.getAsDouble(o, "far"));
    }

    @Override
    public State newState(Params p) {
        State s = new State();
        s.cooldown = p.cooldown;
        return s;
    }

    @Override
    public void serverStep(EntityGlyphid bug, Params p, State s) {
        LivingEntity target = bug.getTarget();
        if (target == null) {
            s.cooldown = p.cooldown;
            s.ticks = 0;
            return;
        }
        if (s.ticks > 0) {
            if (!bug.swinging) {
                bug.swing(InteractionHand.MAIN_HAND);
            }
            bug.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 2 * 20, ROOTED));
            if (s.ticks % p.puffInterval == 0) {
                spray(bug, p, target);
            }
            s.ticks--;
        } else if (--s.cooldown <= 0) {
            s.ticks = p.ticks;
            s.cooldown = p.cooldown;
        }
    }

    private static void spray(EntityGlyphid bug, Params p, LivingEntity target) {
        if (bug.distanceTo(target) > p.range) {
            return;
        }
        double dx = target.getX() - bug.getX(), dz = target.getZ() - bug.getZ();
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        if (horizontal < 1.0E-4) {
            return;
        }
        double reach = p.near + bug.getRandom().nextDouble() * (p.far - p.near);
        GasCloud.pool(bug.level(), WFFluids.GLYPHID_ACID.get(), Levels.vec(bug.getX() + dx / horizontal * reach, bug.getY(),
                bug.getZ() + dz / horizontal * reach), p.puffRadius, p.puffHeight, p.puffDuration);
    }

    @Override
    public boolean holdsFacing(EntityGlyphid bug, Params p, State s) {
        return s.ticks > 0;
    }
}
