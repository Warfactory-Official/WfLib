package com.wf.wflib.colony.glyphid.capability;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.capability.GlyphidCapability;
import com.wf.wflib.colony.api.capability.GlyphidOrder;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import com.wf.wflib.colony.glyphid.EntityGlyphidBomb;
import com.wf.wflib.colony.glyphid.GlyphidBallistics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Set;

/**
 * Artillery: a salvo of {@code count} bombs every {@code interval} ticks, solved once and fanned by {@code spread} per
 * bomb. Past {@code loft_range} the high arc (clears cover). Below {@code min} it is the melee's problem. Ordered: shells
 * the order's aim from within {@code reach}. {@code explosive}: blast bombs, else acid; also what it drops on the wing.
 */
public final class BombardCapability implements GlyphidCapability<BombardCapability.Params, Void> {

    public record Params(int interval, double loftRange, double min, int leadFlat, int leadLoft, int count, float spread,
                         double muzzleSpeed, boolean explosive, double reach) {
    }

    /** Order readiness distance scale, blocks. */
    private static final double FAR = 64;

    @Override
    public ResourceLocation id() {
        return Capabilities.id("bombard");
    }

    @Override
    public Set<ResourceLocation> tags() {
        return Set.of(GlyphidTags.RANGED, GlyphidTags.SIEGE);
    }

    @Override
    public Params parse(JsonObject o) {
        return new Params(GsonHelper.getAsInt(o, "interval"), GsonHelper.getAsDouble(o, "loft_range"),
                GsonHelper.getAsDouble(o, "min"), GsonHelper.getAsInt(o, "lead_flat"), GsonHelper.getAsInt(o, "lead_loft"),
                GsonHelper.getAsInt(o, "count"), GsonHelper.getAsFloat(o, "spread"),
                GsonHelper.getAsDouble(o, "muzzle_speed"), GsonHelper.getAsBoolean(o, "explosive"),
                GsonHelper.getAsDouble(o, "reach"));
    }

    @Override
    public void serverStep(EntityGlyphid bug, Params p, Void s) {
        LivingEntity target = bug.getTarget();
        // Offset by one: never the tracking sample's tick.
        if (target != null && bug.order() == null && bug.tickCount % p.interval == 1) {
            boolean loft = bug.distanceTo(target) > p.loftRange;
            volley(bug, p, bug.mind().lead(target, loft ? p.leadLoft : p.leadFlat), loft);
        }
    }

    @Override
    public double readiness(EntityGlyphid bug, Params p, Void s, GlyphidOrder order) {
        return bug.getHealth() / bug.getMaxHealth() / (1 + bug.position().distanceTo(order.aim()) / FAR);
    }

    @Override
    public GlyphidOrder.Status perform(EntityGlyphid bug, Params p, Void s, GlyphidOrder order) {
        Vec3 aim = order.aim();
        double d = bug.position().distanceTo(aim);
        if (d <= p.reach && bug.tickCount % p.interval == 1) {
            volley(bug, p, order.target() instanceof LivingEntity living ? bug.mind().lead(living, p.leadLoft) : aim,
                    d > p.loftRange);
        }
        return GlyphidOrder.Status.RUNNING;
    }

    private static void volley(EntityGlyphid bug, Params p, Vec3 aim, boolean loft) {
        Vec3 muzzle = new Vec3(bug.getX(), bug.getY() + 1.0, bug.getZ());
        if (muzzle.distanceTo(aim) < p.min) {
            return;
        }
        Vec3 launch = GlyphidBallistics.solve(muzzle, aim, p.muzzleSpeed, EntityGlyphidBomb.GRAVITY, loft);
        if (launch == null) {
            return;
        }
        for (int i = 0; i < p.count; i++) {
            EntityGlyphidBomb bomb = new EntityGlyphidBomb(bug.level(), bug);
            bomb.setPos(muzzle.x, muzzle.y, muzzle.z);
            bomb.setExplosive(p.explosive);
            bomb.shoot(launch.x, launch.y, launch.z, (float) p.muzzleSpeed, i * p.spread);
            bug.level().addFreshEntity(bomb);
        }
        bug.swing(InteractionHand.MAIN_HAND);
    }

    /** What {@code bug} drops on the wing. */
    public static boolean explosive(@Nullable Params p) {
        return p != null && p.explosive;
    }
}
