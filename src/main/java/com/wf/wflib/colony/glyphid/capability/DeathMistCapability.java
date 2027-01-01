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
import net.minecraft.world.damagesource.DamageSource;

import java.util.Set;

/** Bursts into acid mist on death: whatever killed it stands in what it was full of. */
public final class DeathMistCapability implements GlyphidCapability<DeathMistCapability.Params, Void> {

    public record Params(float radius, float height, int duration) {
    }

    @Override
    public ResourceLocation id() {
        return Capabilities.id("death_mist");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.AREA);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsFloat(o, "radius"), GsonHelper.getAsFloat(o, "height"),
                GsonHelper.getAsInt(o, "duration"));
    }

    @Override
    public void died(EntityGlyphid bug, Params p, Void s, DamageSource source) {
        GasCloud.pool(bug.level(), WFFluids.GLYPHID_ACID.get(), Levels.vec(bug.getX(), bug.getY(), bug.getZ()), p.radius,
                p.height, p.duration);
    }
}
