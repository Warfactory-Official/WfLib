package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.ColonyContent;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.api.GlyphidWaypoint;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;

import java.util.Set;
import java.util.function.Predicate;
import com.wf.wflib.platform.ids.Ids;

/**
 * Brood mother: death hatches {@code count} of {@code caste} and drops a rally marker ({@code rally_radius},
 * {@code rally_max_age}) the neighbours converge on instead of carrying on past.
 */
public final class BroodCapability implements GlyphidCapability<BroodCapability.Params, Void> {

    public record Params(int count, ResourceLocation caste, int rallyRadius, int rallyMaxAge) {
    }

    @Override
    public ResourceLocation id() {
        return Capabilities.id("brood");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.REINFORCE);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "count"), Ids.parse(GsonHelper.getAsString(o, "caste")),
                GsonHelper.getAsInt(o, "rally_radius"), GsonHelper.getAsInt(o, "rally_max_age"));
    }

    @Override
    public void link(Params p, Predicate<ResourceLocation> casteExists) {
        if (!casteExists.test(p.caste)) {
            throw new IllegalArgumentException("brood caste " + p.caste + " is not loaded");
        }
    }

    @Override
    public void died(EntityGlyphid bug, Params p, Void s, DamageSource source) {
        if (!(bug.level() instanceof ServerLevel server)) {
            return;
        }
        GlyphidWaypoint marker = new GlyphidWaypoint(ColonyContent.GLYPHID_WAYPOINT.get(), server);
        marker.setWaypointType(GlyphidTasks.TASK_FOLLOW);
        marker.radius = p.rallyRadius;
        marker.maxAge = p.rallyMaxAge;
        marker.moveTo(bug.getX(), bug.getY(), bug.getZ(), 0.0F, 0.0F);
        server.addFreshEntity(marker);
        bug.communicate(GlyphidTasks.TASK_FOLLOW, marker);

        GlyphidCaste caste = GlyphidCastes.get(p.caste);
        if (caste == null) {
            return;
        }
        for (int i = 0; i < p.count; i++) {
            EntityGlyphid young = ColonyContent.GLYPHID.get().create(server);
            if (young == null) {
                return;
            }
            young.setCaste(caste);
            young.moveTo(bug.getX(), bug.getY() + 0.5D, bug.getZ(), bug.getRandom().nextFloat() * 360.0F, 0.0F);
            young.setSubtype(bug.subtype());
            server.addFreshEntity(young);
            young.move(MoverType.SELF, new Vec3(bug.getRandom().nextGaussian(), 0.0, bug.getRandom().nextGaussian()));
        }
    }
}
