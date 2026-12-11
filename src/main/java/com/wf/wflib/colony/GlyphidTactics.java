package com.wf.wflib.colony;

import com.wf.wflib.colony.api.capability.GlyphidOrder;
import com.wf.wflib.colony.api.capability.GlyphidTags;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * How a squad uses its members' capabilities against its objective: queries by tag, commands the best fit. Per
 * objective kind; numbers here, composition in pack doctrines.
 *
 * <table>
 *   <tr><th>objective</th><th>orders</th></tr>
 *   <tr><td>machines</td><td>1 sabotage walks in and goes off; up to {@link #SIEGE_MAX} siege shell it from range</td></tr>
 *   <tr><td>breach</td><td>1 breach opens the wall</td></tr>
 *   <tr><td>player</td><td>1 sabotage hunts the player once within {@link #SAPPER_RANGE}</td></tr>
 *   <tr><td>rally</td><td>none</td></tr>
 * </table>
 */
public final class GlyphidTactics {

    /** Squad centre within this of the objective before specials start, blocks. */
    static final double ENGAGE = 48;
    static final double SAPPER_RANGE = 24;
    static final int SIEGE_MAX = 3;
    static final double SIEGE_STANDOFF = 18;
    /** Order lifetimes, ticks. */
    static final int SABOTAGE_TICKS = 600, SIEGE_TICKS = 300, BREACH_TICKS = 600, HUNT_TICKS = 300;
    /** Arrival radii, blocks. */
    static final double AT_CHARGE = 2.5, AT_WALL = 3, AT_GUN = 4, AT_PLAYER = 3;

    private GlyphidTactics() {
    }

    static void run(ServerLevel level, GlyphidSquad squad) {
        Vec3 centre = squad.centre();
        Vec3 objective = new Vec3(squad.objective.x() + 0.5, squad.objective.y(), squad.objective.z() + 0.5);
        long now = level.getGameTime();
        switch (squad.objective.kind()) {
            case MACHINES -> {
                if (centre.distanceTo(objective) > ENGAGE) {
                    return;
                }
                if (!squad.busy(GlyphidTags.SABOTAGE)) {
                    order(squad, new GlyphidOrder(GlyphidTags.SABOTAGE, objective, null, 0, AT_CHARGE, now + SABOTAGE_TICKS));
                }
                for (int n = squad.count(GlyphidTags.SIEGE); n < SIEGE_MAX; n++) {
                    if (!order(squad, new GlyphidOrder(GlyphidTags.SIEGE, objective, null, SIEGE_STANDOFF, AT_GUN,
                            now + SIEGE_TICKS))) {
                        break;
                    }
                }
            }
            case BREACH -> {
                if (centre.distanceTo(objective) <= ENGAGE && !squad.busy(GlyphidTags.BREACH)) {
                    order(squad, new GlyphidOrder(GlyphidTags.BREACH, objective, null, 0, AT_WALL, now + BREACH_TICKS));
                }
            }
            case PLAYER -> {
                Entity player = squad.objective.player() == null ? null : level.getEntity(squad.objective.player());
                if (player instanceof LivingEntity living && living.isAlive()
                        && centre.distanceTo(living.position()) <= SAPPER_RANGE && !squad.busy(GlyphidTags.SABOTAGE)) {
                    order(squad, new GlyphidOrder(GlyphidTags.SABOTAGE, living.position(), living, 0, AT_PLAYER,
                            now + HUNT_TICKS));
                }
            }
            case RALLY -> {
            }
        }
    }

    /** @return true: someone took it */
    private static boolean order(GlyphidSquad squad, GlyphidOrder order) {
        GlyphidSquad.Pick pick = squad.best(order);
        if (pick == null) {
            return false;
        }
        pick.bug().command(order, pick.slot());
        return true;
    }
}
