package com.wf.wflib.compat.spacecore;

import com.golem.spacecore.api.space.Bodies;
import com.golem.spacecore.api.space.Passage;
import com.golem.spacecore.api.space.Places;
import com.golem.spacecore.api.space.SpaceEvent;
import com.golem.spacecore.api.space.SpaceTravel;
import com.golem.spacecore.space.Altitudes;

import com.wf.wflib.core.api.SpaceCrosser;
import com.wf.wflib.core.api.Surroundings;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Space Core takes a ridden vehicle alone and keeps its yaw and pitch only: asked here a tick ahead of that, for all of it. */
final class SpaceCrossing {

    /** Blocks ahead of Space Core's own heights, past a tick of flight. */
    private static final double EARLY = 2;

    private SpaceCrossing() {}

    static void tick(ServerLevel level) {
        if (level.players().isEmpty() || !Places.isSpace(level) && Bodies.surface(level) == null) {
            return;
        }
        Set<Entity> asked = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            Entity seat = player.getRootVehicle();
            if (seat instanceof SpaceCrosser crosser && (Places.isSpace(level) || crosser.crossesToSpace())) {
                List<? extends Entity> all = crosser.crossesSpaceWith();
                if (!all.isEmpty() && asked.add(all.getFirst()) && !switchFrame(level, seat, all)) {
                    cross(level, all);
                }
            }
        }
    }

    /** Between the frames of space, which are coordinates of one level. Judged by {@code seat}, as Space Core does. */
    private static boolean switchFrame(ServerLevel level, Entity seat, List<? extends Entity> all) {
        Vec3 probe = seat.position();
        Passage way = Places.isSpace(level) ? Places.passage(level, probe) : null;
        if (way == null || !way.switchesFrame()) {
            return false;
        }
        Quaterniond turn = way.turn(probe);
        Vec3 there = way.point(probe);
        Vec3 velocity = way.velocity(probe, all.getFirst().getDeltaMovement());
        for (Entity e : all) {
            Vec3 to = there.add(turned(turn, e.position().subtract(probe)));
            ((SpaceCrosser) e).turnForSpace(turn);
            e.getIndirectPassengers().forEach(rider -> look(rider, turn));
            e.setPos(to);
            e.setOldPosAndRot();
            e.setDeltaMovement(velocity);
            for (Entity rider : e.getPassengers()) {
                e.positionRider(rider);
                if (rider instanceof ServerPlayer player) {
                    player.connection.resetPosition();
                }
            }
        }
        return true;
    }

    private static void cross(ServerLevel level, List<? extends Entity> all) {
        Entity first = all.getFirst();
        Vec3 probe = probe(level, all);
        Passage way = probe == null ? null : Places.passage(level, probe);
        if (way == null || way.switchesFrame()) {
            return;
        }
        Quaterniond turn = way.turn(probe);
        Vec3 there = way.point(probe);
        Vec3 velocity = way.velocity(probe, first.getDeltaMovement());
        List<Vec3> places = new ArrayList<>(all.size());
        for (Entity e : all) {
            places.add(there.add(turned(turn, e.position().subtract(probe))));
        }
        for (int i = 0; i < all.size(); i++) {
            Entity e = all.get(i);
            ((SpaceCrosser) e).turnForSpace(turn);
            e.getIndirectPassengers().forEach(rider -> look(rider, turn));
            var gone = way.direction() == SpaceEvent.Direction.TO_SPACE
                    ? SpaceTravel.toSpace(e, places.get(i), velocity)
                    : SpaceTravel.toSurface(e, way.body().key(), places.get(i), velocity);
            gone.thenAccept(arrived -> {
                if (arrived == null) {
                    Quaterniond back = turn.conjugate(new Quaterniond());
                    ((SpaceCrosser) e).turnForSpace(back);
                    e.getIndirectPassengers().forEach(rider -> look(rider, back));
                }
            });
        }
    }

    /** Where the crossing is due, above or below the middle of the first; null: not yet. */
    @Nullable
    private static Vec3 probe(ServerLevel level, List<? extends Entity> all) {
        Surroundings here = Surroundings.of(level);
        Entity first = all.getFirst();
        Vec3 at = first.position();
        Vec3 up = here.up(at);
        double climb = first.getDeltaMovement().dot(up);
        double height = here.height(at);
        if (here.space()) {
            return height + climb > Altitudes.HANDOFF_DOWN + EARLY ? null
                    : at.add(up.scale(Altitudes.HANDOFF_DOWN - 1 - height));
        }
        double top = height;
        for (Entity e : all) {
            top = Math.max(top, e.getY());
        }
        return top + climb < Altitudes.HANDOFF_UP - EARLY ? null : new Vec3(at.x, Altitudes.HANDOFF_UP + 1, at.z);
    }

    private static Vec3 turned(Quaterniond turn, Vec3 v) {
        Vector3d out = turn.transform(new Vector3d(v.x, v.y, v.z));
        return new Vec3(out.x, out.y, out.z);
    }

    private static void look(Entity rider, Quaterniond turn) {
        Vec3 way = turned(turn, rider.getLookAngle());
        rider.setYRot((float) Math.toDegrees(Math.atan2(-way.x, way.z)));
        rider.setXRot((float) Math.toDegrees(Math.asin(Math.clamp(-way.y, -1, 1))));
    }
}
