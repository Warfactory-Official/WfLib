package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.colony.glyphid.GlyphidBallistics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Throws itself at its target on a ballistic arc. {@code interval} + random {@code jitter} ticks apart (a rank does
 * not jump in unison); {@code range} capped: past it the arc is so high the flight is spent being shot at. Shrugs
 * off fall damage up to {@code fall_tolerance}.
 */
public final class LeapCapability implements GlyphidCapability<LeapCapability.Params, LeapCapability.State> {

    public record Params(int interval, int jitter, double range, double min, double speed, double gravity, int lead,
                         float fallTolerance) {
    }

    public static final class State {
        int cooldown;
    }

    @Override
    public ResourceLocation id() {
        return Capabilities.id("leap");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.ASSAULT);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "interval"), GsonHelper.getAsInt(o, "jitter"),
                GsonHelper.getAsDouble(o, "range"), GsonHelper.getAsDouble(o, "min"), GsonHelper.getAsDouble(o, "speed"),
                GsonHelper.getAsDouble(o, "gravity"), GsonHelper.getAsInt(o, "lead"),
                GsonHelper.getAsFloat(o, "fall_tolerance"));
    }

    @Override
    public State newState(Params params) {
        return new State();
    }

    @Override
    public void serverStep(EntityGlyphid bug, Params p, State s) {
        LivingEntity target = bug.getTarget();
        if (target == null || !bug.isAlive() || bug.order() != null || --s.cooldown > 0) {
            return;
        }
        s.cooldown = p.interval + bug.getRandom().nextInt(p.jitter);
        double distance = bug.distanceTo(target);
        if (distance > p.range || distance < p.min || !bug.onGround()) {
            return;
        }
        Vec3 launch = GlyphidBallistics.solve(bug.position(), bug.mind().lead(target, p.lead), p.speed, p.gravity, false);
        if (launch == null) {
            return;
        }
        bug.setDeltaMovement(launch);
        // Sent to clients this tick rather than smoothed into a walk.
        bug.hasImpulse = true;
        bug.setYRot((float) (Math.atan2(launch.x, launch.z) * (180.0 / Math.PI)));
        bug.yBodyRot = bug.getYRot();
    }

    @Override
    public boolean hurt(EntityGlyphid bug, Params p, State s, DamageSource source, float amount) {
        return !source.is(DamageTypes.FALL) || amount > p.fallTolerance;
    }
}
