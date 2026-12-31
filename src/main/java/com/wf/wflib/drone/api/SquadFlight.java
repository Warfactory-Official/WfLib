package com.wf.wflib.drone.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.core.api.Turn;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A squad as the planner sees it, all of it in its leader's coordinates.
 *
 * @param own the members, each in its own coordinates
 * @param turns from those to the squad's, member by member
 */
record SquadFlight(SquadView squad, List<DroneSnapshot> own, List<Turn> turns) {

    /** @param members as their carriers took them, the leader first */
    static SquadFlight of(Ground ground, long squadId, ResourceLocation formation, double spacing,
                          ResourceLocation coordination, @Nullable Held anchor, List<DroneSnapshot> members) {
        List<DroneSnapshot> own = new ArrayList<>(members.size());
        List<DroneSnapshot> slots = new ArrayList<>(members.size());
        List<Turn> turns = new ArrayList<>(members.size());
        Vec3 lead = members.get(0).pos();
        for (DroneSnapshot member : members) {
            DroneSnapshot unfolded = member.unfolded(ground);
            Turn turn = ground.view(lead.x, lead.z, member.pos().x, member.pos().z);
            own.add(unfolded);
            turns.add(turn);
            slots.add(unfolded.turned(turn));
        }
        return new SquadFlight(new SquadView(squadId, formation, spacing, coordination,
                anchor == null ? null : anchor.seenFrom(ground, lead), slots.get(0), List.copyOf(slots)), own, turns);
    }

    /** Every member's plan in that member's own coordinates, the anchor in the leader's. */
    SquadPlan plan() {
        SquadPlan planned = DroneBrain.planSquad(squad);
        if (turns.stream().allMatch(Turn::isNone)) {
            return planned;
        }
        Map<UUID, Turn> back = new HashMap<>();
        for (int i = 0; i < own.size(); i++) {
            back.put(own.get(i).id(), turns.get(i).inverse());
        }
        return new SquadPlan(planned.squadId(),
                planned.plans().stream().map(plan -> plan.turned(back.get(plan.droneId()))).toList(), planned.anchor());
    }

    /** @param from where the leader was in the level, whose coordinates the anchor is in */
    record Held(Vec3 from, SquadAnchor anchor) {

        static Held of(SquadPlan plan) {
            return new Held(plan.plans().get(0).from(), plan.anchor());
        }

        SquadAnchor seenFrom(Ground ground, Vec3 leader) {
            return anchor.turned(ground.view(leader.x, leader.z, from.x, from.z));
        }
    }
}
