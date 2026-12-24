package com.wf.wflib.colony.glyphid.ai;

import com.wf.wflib.colony.ColonyData;
import com.wf.wflib.colony.api.Colony;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.glyphid.PreyTracker;
import com.wf.wflib.colony.glyphid.brain.GlyphidBody;
import com.wf.wflib.colony.glyphid.brain.GlyphidBrain;
import com.wf.wflib.corpse.api.CorpseEntity;
import com.wf.wflib.ragdoll.api.Ragdolls;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/** Gathers on a player's body, one bug jumps on a limb and drags it to its nest, all eat. */
public class GlyphidFeedGoal extends Goal {

    private static final double NOTICE_RANGE = 24.0;
    /** Walked straight to the seat inside this range, pathed outside it. */
    private static final double CLOSE = 3.0;
    private static final int REPATH = 20;
    /** Never got to the body: left alone for {@link #SHUN_TICKS}. */
    private static final int REACH_TICKS = 300, SHUN_TICKS = 1200;
    /** Hauled past the mound's edge by this much counts as home. */
    private static final double NEST_MARGIN = 6.0;
    private static final double HAUL_SPEED = 0.7;
    private static final double APPROACH_SPEED = 0.8;
    /** Jump onto the limb: ticks in the air, longest wait for the landing. */
    private static final int HOP_TICKS = 8, HOP_LIMIT = 20;
    /** Jaws ahead of the centre, over the ground: share of the hitbox. */
    private static final double JAWS = 0.8, JAWS_UP = 0.3;
    /** Less than {@link GlyphidBrain#PROGRESS} closer to the nest over this long => eaten where it lies. */
    private static final int HAUL_STUCK_TICKS = 100;

    /** Vanilla horizontal drag per tick off the ground. */
    private static final double AIR_FRICTION = 0.91;
    private static final Ragdolls.Limb[] LIMBS = Ragdolls.Limb.values();

    private final EntityGlyphid glyphid;
    private @Nullable CorpseEntity corpse;
    private int shunned = -1, shunnedUntil;
    private int unreached;
    private int nextBite;
    private @Nullable Colony nest;
    /** Jumping for it. */
    private Ragdolls.@Nullable Limb limb;
    private int hop;
    private double haulBest;
    private int haulCheck;

    public GlyphidFeedGoal(EntityGlyphid glyphid) {
        this.glyphid = glyphid;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (PreyTracker.corpses(glyphid.level()).isEmpty() || busy()) {
            return false;
        }
        corpse = null;
        double best = NOTICE_RANGE * NOTICE_RANGE;
        for (CorpseEntity c : PreyTracker.corpses(glyphid.level())) {
            double d = c.distanceToSqr(glyphid);
            if (d < best && c.edible() && !c.feast().full() && !carriedByOther(c)
                    && (c.getId() != shunned || glyphid.tickCount > shunnedUntil)) {
                corpse = c;
                best = d;
            }
        }
        return corpse != null;
    }

    @Override
    public boolean canContinueToUse() {
        return corpse.getId() != shunned && corpse.edible() && !busy() && !carriedByOther(corpse)
                && corpse.distanceToSqr(glyphid) < 4 * NOTICE_RANGE * NOTICE_RANGE;
    }

    /** On a player's shoulder, not a glyphid's back. */
    private static boolean carriedByOther(CorpseEntity c) {
        LivingEntity by = Ragdolls.carrier(c);
        return by != null && !(by instanceof EntityGlyphid);
    }

    private boolean busy() {
        LivingEntity target = glyphid.getTarget();
        int task = glyphid.getCurrentTask();
        return target != null && target.isAlive() && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target)
                || task != GlyphidTasks.TASK_IDLE && task != GlyphidTasks.TASK_FOLLOW
                || glyphid.order() != null || glyphid.isAirborne() || glyphid.hasBridgeSlot() || glyphid.caste().solitary();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        corpse.feast().join(glyphid);
        glyphid.setTarget(null);
        glyphid.setFeeding(true);
        limb = null;
        glyphid.getNavigation().stop();
        shunned = -1;
        unreached = 0;
        nextBite = glyphid.getId() % glyphid.swingDuration();
        nest = ColonyData.get((ServerLevel) glyphid.level()).nearestOwning(glyphid.homeX, glyphid.homeZ, NEST_MARGIN);
    }

    @Override
    public void stop() {
        corpse.feast().leave(glyphid);
        letGo();
        glyphid.getNavigation().stop();
        glyphid.setFeeding(false);
        corpse = null;
    }

    @Override
    public void tick() {
        if (glyphid.getTarget() != null) {
            glyphid.setTarget(null); // not busy() => dead or creative, and holding one stops the search
        }
        LivingEntity carrier = Ragdolls.carrier(corpse);
        if (carrier == glyphid) {
            haul();
            return;
        }
        if (limb != null) {
            if (carrier != null) {
                limb = null;
            } else {
                hop();
                return;
            }
        }
        double reach = 0.6 + glyphid.getBbWidth() * 0.8; // jaws on the body, not past it
        double dx = corpse.getX() - glyphid.getX(), dz = corpse.getZ() - glyphid.getZ();
        double distance = Math.sqrt(dx * dx + dz * dz);
        if (carrier != null) {
            unreached = 0;
            follow(distance, CLOSE + reach);
            return;
        }
        if (distance > CLOSE + reach || Math.abs(corpse.getY() - glyphid.getY()) > 1.5) {
            follow(distance, 0);
            if (++unreached > REACH_TICKS) {
                shunned = corpse.getId();
                shunnedUntil = glyphid.tickCount + SHUN_TICKS;
            }
            return;
        }
        glyphid.getNavigation().stop();
        Vec3 seat = corpse.feast().seat(glyphid, reach);
        boolean eating = distance < reach + 0.6;
        if (seat.distanceToSqr(glyphid.position()) > 0.4 * 0.4 && (!eating || unreached < REACH_TICKS / 5)) {
            unreached++;
            glyphid.getMoveControl().setWantedPosition(seat.x, seat.y, seat.z, APPROACH_SPEED);
        } else {
            glyphid.setYRot(Mth.approachDegrees(glyphid.getYRot(),
                    (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0F, 15.0F));
        }
        glyphid.getLookControl().setLookAt(corpse.getX(), corpse.getY() + 0.2, corpse.getZ(), 30.0F, 30.0F);
        if (eating && --nextBite <= 0) {
            nextBite = glyphid.swingDuration();
            if (!jump()) {
                glyphid.swing(InteractionHand.MAIN_HAND);
                corpse.bitten();
            }
        }
    }

    private void follow(double distance, double enough) {
        glyphid.getLookControl().setLookAt(corpse, 30.0F, 30.0F);
        if (distance <= enough) {
            glyphid.getNavigation().stop();
        } else if ((glyphid.tickCount + glyphid.getId()) % REPATH == 0 || unreached == 0 && glyphid.getNavigation().isDone()) {
            GlyphidBody.walkTo(glyphid, corpse.blockPosition(), glyphid.aiSpeed());
        }
    }

    private double toNest() {
        return Math.hypot(nest.x + 0.5 - glyphid.getX(), nest.z + 0.5 - glyphid.getZ()) - nest.footprintRadius() - NEST_MARGIN;
    }

    private void letGo() {
        if (Ragdolls.carrier(corpse) == glyphid) {
            Ragdolls.carry(corpse, null);
        }
        glyphid.setDragging(false);
    }

    /** Off to a random limb, landing on its far side from the body with the jaws over it. */
    private boolean jump() {
        if (nest == null || !corpse.haulable() || toNest() <= 0 || !glyphid.onGround()) {
            return false;
        }
        Ragdolls.Limb pick = LIMBS[glyphid.level().random.nextInt(LIMBS.length)];
        Vec3 at = Ragdolls.position(corpse, pick);
        if (at == null) {
            return false;
        }
        Vec3 out = at.subtract(corpse.position()).multiply(1, 0, 1).normalize().scale(glyphid.getBbWidth() * JAWS);
        double k = (1 - AIR_FRICTION) / (1 - Math.pow(AIR_FRICTION, HOP_TICKS));
        glyphid.setDeltaMovement((at.x + out.x - glyphid.getX()) * k, 0.08 * HOP_TICKS / 2, (at.z + out.z - glyphid.getZ()) * k);
        glyphid.hasImpulse = true;
        limb = pick;
        hop = 0;
        return true;
    }

    private void hop() {
        Vec3 at = Ragdolls.position(corpse, limb);
        if (at != null) {
            glyphid.setYRot(Mth.approachDegrees(glyphid.getYRot(),
                    (float) Math.toDegrees(Math.atan2(at.z - glyphid.getZ(), at.x - glyphid.getX())) - 90.0F, 30.0F));
            glyphid.yBodyRot = glyphid.getYRot();
            glyphid.getLookControl().setLookAt(at.x, at.y, at.z, 60.0F, 60.0F);
        }
        if (++hop < HOP_TICKS || !glyphid.onGround() && hop < HOP_LIMIT) {
            return;
        }
        glyphid.swing(InteractionHand.MAIN_HAND);
        if (Ragdolls.drag(corpse, glyphid, limb, glyphid.getBbWidth() * JAWS, glyphid.getBbHeight() * JAWS_UP)) {
            corpse.bitten();
            glyphid.setDragging(true);
            haulBest = toNest();
            haulCheck = HAUL_STUCK_TICKS;
        }
        limb = null;
    }

    private void haul() {
        double left = toNest();
        if (--haulCheck <= 0) {
            if (left > haulBest - GlyphidBrain.PROGRESS) {
                left = 0;
            }
            haulBest = left;
            haulCheck = HAUL_STUCK_TICKS;
        }
        if (left <= 0 || !corpse.hauled()) {
            corpse.settle();
            letGo();
            glyphid.getNavigation().stop();
            return;
        }
        if (!glyphid.getNavigation().isDone() && glyphid.tickCount % (REPATH * 3) != 0) {
            return;
        }
        double dx = nest.x + 0.5 - glyphid.getX(), dz = nest.z + 0.5 - glyphid.getZ();
        double k = Math.min(1.0, GlyphidBrain.HOP / Math.hypot(dx, dz));
        BlockPos hop = BlockPos.containing(glyphid.getX() + dx * k, glyphid.getY(), glyphid.getZ() + dz * k);
        if (!glyphid.level().hasChunk(hop.getX() >> 4, hop.getZ() >> 4)) {
            return;
        }
        hop = hop.atY(glyphid.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, hop.getX(), hop.getZ()));
        GlyphidBody.walkTo(glyphid, hop, HAUL_SPEED);
    }
}
