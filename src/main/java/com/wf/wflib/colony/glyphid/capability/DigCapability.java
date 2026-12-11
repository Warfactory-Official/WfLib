package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.ColonyConfig;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidOrder;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Set;

/**
 * Chews through terrain: the shared brain's dig when stuck, and breach orders. {@code despite_config}: digs with the
 * colony digging switch off.
 */
public final class DigCapability implements GlyphidCapability<DigCapability.Params, Void> {

    /** @param strength hardness / s; @param ceiling hardness it never chews (obsidian 50, stone 1.5) */
    public record Params(double strength, double ceiling, boolean despiteConfig) {

        /** Ticks to chew {@code hardness}, -1 never. */
        public int ticksToChew(float hardness) {
            if (strength <= 0.0 || hardness < 0.0F || hardness > ceiling) {
                return -1;
            }
            return Math.max(1, (int) Math.ceil(hardness / strength * 20.0));
        }
    }

    /** Bite interval on a breach order, ticks. */
    private static final int BITE_TICKS = 20;
    /** Breach readiness distance scale, blocks. */
    private static final double FAR = 32;

    @Override
    public ResourceLocation id() {
        return Capabilities.id("dig");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.BREACH);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsDouble(o, "strength"), GsonHelper.getAsDouble(o, "ceiling"),
                GsonHelper.getAsBoolean(o, "despite_config"));
    }

    public static boolean active(Params p) {
        return p.despiteConfig || ColonyConfig.digging();
    }

    @Override
    public double readiness(EntityGlyphid bug, Params p, Void s, GlyphidOrder order) {
        BlockPos at = BlockPos.containing(order.aim());
        BlockState state = bug.level().getBlockState(at);
        if (!active(p) || state.isAir() || p.ticksToChew(state.getDestroySpeed(bug.level(), at)) < 0) {
            return 0;
        }
        return p.strength * bug.digRate() * bug.getHealth() / bug.getMaxHealth()
                / (1 + bug.position().distanceTo(order.aim()) / FAR);
    }

    @Override
    public GlyphidOrder.Status perform(EntityGlyphid bug, Params p, Void s, GlyphidOrder order) {
        BlockPos at = BlockPos.containing(order.aim());
        if (bug.level().getBlockState(at).isAir() && bug.level().getBlockState(at.above()).isAir()) {
            return GlyphidOrder.Status.DONE;
        }
        if (bug.position().distanceTo(order.aim()) <= order.radius() && bug.tickCount % BITE_TICKS == 0) {
            bug.digAt(at.getX(), at.getY(), at.getZ());
        }
        return GlyphidOrder.Status.RUNNING;
    }
}
