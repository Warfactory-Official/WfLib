package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.colony.glyphid.GlyphidBallistics;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Tears up the floor ahead and throws it at the target: removes the ground a defender stands on. Rips {@code length}
 * blocks over an {@code arc}-degree fan of {@code arc_steps} rays, at most {@code max_blocks}, nothing at or above
 * {@code resistance} blast resistance (that waits for chewing).
 */
public final class SlamCapability implements GlyphidCapability<SlamCapability.Params, SlamCapability.State> {

    public record Params(int interval, double range, double min, int length, int arcSteps, double arc, int maxBlocks,
                         float resistance, double rubbleSpeed, double rubbleGravity, int lead, float damagePerBlock,
                         int maxDamage) {
    }

    public static final class State {
        int cooldown;
    }

    @Override
    public ResourceLocation id() {
        return Capabilities.id("slam");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.ASSAULT);
    }

    @Override
    public Params parse(JsonObject o) {
        int steps = GsonHelper.getAsInt(o, "arc_steps");
        if (steps < 2) {
            throw new IllegalArgumentException("arc_steps must be >= 2");
        }
        return new Params(GsonHelper.getAsInt(o, "interval"), GsonHelper.getAsDouble(o, "range"),
                GsonHelper.getAsDouble(o, "min"), GsonHelper.getAsInt(o, "length"), steps,
                Math.toRadians(GsonHelper.getAsDouble(o, "arc")), GsonHelper.getAsInt(o, "max_blocks"),
                GsonHelper.getAsFloat(o, "resistance"), GsonHelper.getAsDouble(o, "rubble_speed"),
                GsonHelper.getAsDouble(o, "rubble_gravity"), GsonHelper.getAsInt(o, "lead"),
                GsonHelper.getAsFloat(o, "damage_per_block"), GsonHelper.getAsInt(o, "max_damage"));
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
        s.cooldown = p.interval;
        double distance = bug.distanceTo(target);
        if (distance > p.range || distance < p.min) {
            return;
        }
        Vec3 aim = bug.mind().lead(target, p.lead);
        Vec3 launch = GlyphidBallistics.solve(bug.position(), aim, p.rubbleSpeed, p.rubbleGravity, true);
        if (launch == null) {
            return;
        }
        bug.swing(InteractionHand.MAIN_HAND);
        double bearing = Math.atan2(aim.z - bug.getZ(), aim.x - bug.getX());
        int thrown = 0;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int step = 0; step < p.arcSteps && thrown < p.maxBlocks; step++) {
            double angle = bearing + p.arc * ((double) step / (p.arcSteps - 1) - 0.5);
            double dx = Math.cos(angle), dz = Math.sin(angle);
            for (int reach = 1; reach <= p.length && thrown < p.maxBlocks; reach++) {
                pos.set(Mth.floor(bug.getX() + dx * reach), bug.getBlockY() - 1, Mth.floor(bug.getZ() + dz * reach));
                if (rubble(bug, p, pos, launch)) {
                    thrown++;
                }
            }
        }
    }

    private static boolean rubble(EntityGlyphid bug, Params p, BlockPos pos, Vec3 launch) {
        BlockState state = bug.level().getBlockState(pos);
        if (state.isAir() || !state.isSolidRender(bug.level(), pos)
                || state.getExplosionResistance(bug.level(), pos, null) >= p.resistance
                || bug.level().getBlockEntity(pos) != null) {
            return false;
        }
        FallingBlockEntity rubble = FallingBlockEntity.fall(bug.level(), pos, state);
        rubble.setHurtsEntities(p.damagePerBlock, p.maxDamage);
        // The swarm's own: lands on a defender, not the diggers around it.
        rubble.addTag(EntityGlyphid.RUBBLE_TAG);
        rubble.setDeltaMovement(launch.x + bug.getRandom().nextGaussian() * 0.05, launch.y,
                launch.z + bug.getRandom().nextGaussian() * 0.05);
        return true;
    }
}
