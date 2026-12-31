package com.wf.wflib.colony.glyphid.ai;

import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.glyphid.nav.NestRoutes;
import com.wf.wflib.colony.api.GlyphidTasks;
import com.wf.wflib.colony.glyphid.flight.GlyphidFlight;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/** Flies a winged glyphid to where its orders point, and puts it back on the ground to fight. */
public class GlyphidFlightGoal extends Goal {

    /** Closer than this to the destination and it is not worth taking off for. */
    private static final double TAKEOFF_RANGE = 24.0;
    /** A target this close is fought on the ground, whatever the glyphid was doing. */
    private static final double ENGAGE_RANGE = 12.0;
    /** How far above its landing spot a glyphid switches from cruising to descending. */
    private static final double LANDING_ALTITUDE = 2.0;

    private final EntityGlyphid glyphid;

    public GlyphidFlightGoal(EntityGlyphid glyphid) {
        this.glyphid = glyphid;
        setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (!glyphid.flightworthy() || glyphid.isInWater() || glyphid.hasBridgeSlot()) {
            return false;
        }
        // Grounded: any target is fought first, else a fight at ENGAGE_RANGE flaps between goals.
        if (glyphid.isAirborne() ? nearTarget() : glyphid.getTarget() != null) {
            return false;
        }
        return glyphid.getCurrentTask() == GlyphidTasks.TASK_FOLLOW
                && !glyphid.isAtDestination()
                && destinationDistance() > TAKEOFF_RANGE
                && !(glyphid.level() instanceof ServerLevel level && NestRoutes.underground(level, glyphid));
    }

    @Override
    public boolean canContinueToUse() {
        // Landed short: walking takes over.
        if (!glyphid.isAirborne() || nearTarget()) {
            return false;
        }
        return glyphid.getCurrentTask() == GlyphidTasks.TASK_FOLLOW && !glyphid.isAtDestination();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        glyphid.setAirborne(true);
    }

    @Override
    public void stop() {
        glyphid.setAirborne(false);
        glyphid.setFlightTarget(null, false);
    }

    @Override
    public void tick() {
        glyphid.resolveTaskHeight();
        Vec3 destination = new Vec3(glyphid.taskX + 0.5, glyphid.taskY, glyphid.taskZ + 0.5);
        double horizontal = destinationDistance();

        boolean landing = horizontal < GlyphidFlight.ARRIVAL_RANGE;
        glyphid.setFlightTarget(destination, landing);

        if (landing && (glyphid.onGround() || glyphid.getY() <= groundBelow() + LANDING_ALTITUDE)) {
            glyphid.setAirborne(false);
        }
    }

    /**
     * @return whether something worth biting is close enough to come down for.
     */
    private boolean nearTarget() {
        LivingEntity target = glyphid.getTarget();
        // Creative players: the brain drops them again => landing and taking off once a second.
        return target != null && EntitySelector.NO_CREATIVE_OR_SPECTATOR.test(target) && target.distanceToSqr(glyphid) < ENGAGE_RANGE * ENGAGE_RANGE;
    }

    private double destinationDistance() {
        double dx = glyphid.taskX + 0.5 - glyphid.getX();
        double dz = glyphid.taskZ + 0.5 - glyphid.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private int groundBelow() {
        int x = glyphid.getBlockX();
        int z = glyphid.getBlockZ();
        if (!glyphid.level().hasChunk(x >> 4, z >> 4)) {
            return glyphid.getBlockY();
        }
        return glyphid.level().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
    }
}
