package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.Blasts;
import com.wf.wflib.audio.api.WfAudio;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidOrder;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.explosion.api.BlockAllocatorStandard;
import com.wf.wflib.explosion.api.BlockMutatorDebris;
import com.wf.wflib.explosion.api.BlockProcessorStandard;
import com.wf.wflib.explosion.api.EntityProcessorCross;
import com.wf.wflib.explosion.api.ExplosionAEF;
import com.wf.wflib.explosion.api.PlayerProcessorStandard;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

import java.util.Set;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.nbt.Nbt;

/**
 * Death arms a {@code fuse}-tick fuse, then a {@code power} blast (allocator {@code resolution}, {@code debris} block
 * left behind). At {@code blessing_at} neighbours within {@code blessing_radius} get regeneration + fire resistance
 * (late: cannot be farmed from out of range). Ordered (sabotage / breach): walks to the aim and dies there.
 */
public final class DetonateCapability implements GlyphidCapability<DetonateCapability.Params, DetonateCapability.State> {

    public record Params(int fuse, float power, int resolution, ResourceLocation debris, int blessingAt,
                         int blessingRadius, int pingInterval) {
    }

    public static final class State {
        int fuse;
    }

    /** Order readiness distance scale, blocks. */
    private static final double FAR = 32;

    @Override
    public ResourceLocation id() {
        return Capabilities.id("detonate");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.SABOTAGE, GlyphidTags.BREACH);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "fuse"), GsonHelper.getAsFloat(o, "power"),
                GsonHelper.getAsInt(o, "resolution"), Ids.parse(GsonHelper.getAsString(o, "debris")),
                GsonHelper.getAsInt(o, "blessing_at"), GsonHelper.getAsInt(o, "blessing_radius"),
                GsonHelper.getAsInt(o, "ping_interval"));
    }

    @Override
    public void validate(Params p) {
        if (!BuiltInRegistries.BLOCK.containsKey(p.debris)) {
            throw new IllegalArgumentException("unknown debris block " + p.debris);
        }
    }

    @Override
    public State newState(Params params) {
        return new State();
    }

    @Override
    public boolean ownsDeath(Params params) {
        return true;
    }

    @Override
    public double readiness(EntityGlyphid bug, Params p, State s, GlyphidOrder order) {
        return 1 / (1 + bug.position().distanceTo(order.aim()) / FAR);
    }

    @Override
    public GlyphidOrder.Status perform(EntityGlyphid bug, Params p, State s, GlyphidOrder order) {
        if (bug.position().distanceTo(order.aim()) > order.radius()) {
            return GlyphidOrder.Status.RUNNING;
        }
        bug.kill();
        return GlyphidOrder.Status.DONE;
    }

    @Override
    public void tickDeath(EntityGlyphid bug, Params p, State s) {
        s.fuse++;
        if (s.fuse == p.blessingAt) {
            AABB box = new AABB(bug.blockPosition()).inflate(p.blessingRadius);
            for (Entity e : bug.level().getEntities(bug, box)) {
                if (e instanceof EntityGlyphid other) {
                    other.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 20, 6));
                    other.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 15 * 20, 1));
                }
            }
        }
        if (s.fuse >= p.fuse) {
            if (!bug.level().isClientSide) {
                ExplosionAEF blast = new ExplosionAEF(bug.level(), bug.getX(), bug.getY(), bug.getZ(), p.power, bug);
                blast.setBlockAllocator(new BlockAllocatorStandard(p.resolution));
                blast.setBlockProcessor(new BlockProcessorStandard().withBlockEffect(new BlockMutatorDebris(BuiltInRegistries.BLOCK.get(p.debris)))
                        .setNoDrop());
                blast.setEntityProcessor(new EntityProcessorCross());
                blast.setPlayerProcessor(new PlayerProcessorStandard());
                blast.explode();
                WfAudio.at((ServerLevel) bug.level(), bug.position(), AudioCategory.EXPLOSIONS, Blasts.small());
            }
            bug.discard();
            return;
        }
        if (!bug.level().isClientSide && s.fuse % p.pingInterval == 0) {
            bug.level().playSound(null, bug.getX(), bug.getY(), bug.getZ(), SoundEvents.NOTE_BLOCK_PLING.value(),
                    SoundSource.HOSTILE, 5.0F, 0.5F);
        }
    }

    @Override
    public void save(State s, CompoundTag tag) {
        tag.putInt("fuse", s.fuse);
    }

    @Override
    public void load(State s, CompoundTag tag) {
        s.fuse = Nbt.getInt(tag, "fuse");
    }
}
