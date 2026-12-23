package com.wf.wflib.ragdoll;

import com.wf.wflib.geom.api.OBB;
import com.wf.wflib.physics.api.CompoundBody;
import com.wf.wflib.physics.api.HullPiece;
import com.wf.wflib.physics.api.PhysicsBody;
import com.wf.wflib.ragdoll.api.sim.Ragdoll;
import com.wf.wflib.ragdoll.api.sim.Skeleton;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/** Vehicle hulls near one body, as {@link Ragdoll.World} movers. Boxes, not convex shapes; turning adds no surface speed. */
final class Hulls {

    private static final double REACH = 3.0;
    /** The hull may have swept over the body between the hit and the first step, ticks. */
    private static final double SWEPT = 3.0;
    private static final double STIR = 0.05;

    double[] data = new double[8 * Ragdoll.World.MOVER];
    int count;
    /** Vehicle in reach -> solid; false = the body was in it (bed, deck, cabin) when they met. */
    private final Map<Integer, Boolean> met = new HashMap<>();
    private final Set<Integer> seen = new HashSet<>();
    private boolean stirred;

    void clear() {
        count = 0;
        met.clear();
    }

    /** Something here moves. */
    boolean stirred() {
        return stirred;
    }

    /** @param own velocity of the body before this tick's hits, m/s */
    void gather(Level level, Entity self, Ragdoll sim, double[] own) {
        count = 0;
        stirred = false;
        seen.clear();
        int t = Skeleton.TORSO * 3;
        double x = sim.x[t], y = sim.x[t + 1], z = sim.x[t + 2];
        AABB bounds = new AABB(x - REACH, y - REACH, z - REACH, x + REACH, y + REACH, z + REACH);
        for (Entity e : level.getEntities(self, bounds, e -> e instanceof PhysicsBody)) {
            PhysicsBody vehicle = (PhysicsBody) e;
            if (!vehicle.steppable() || vehicle.mainPiece() == null) {
                continue;
            }
            Vec3 v = e.getDeltaMovement().scale(20.0);
            int id = e.getId();
            seen.add(id);
            Boolean solid = met.get(id);
            if (solid == null) {
                double back = SWEPT / 20.0;
                solid = !inside(vehicle, x + (v.x - own[0]) * back, y + (v.y - own[1]) * back, z + (v.z - own[2]) * back);
                met.put(id, solid);
            }
            if (!solid) {
                continue;
            }
            stirred |= v.lengthSqr() > STIR * STIR;
            add(vehicle.mainPiece(), v);
            CompoundBody parts = vehicle.compound();
            for (int i = 0; i < parts.pieceCount(); i++) {
                add(parts.piece(i), v);
            }
        }
        met.keySet().retainAll(seen);
    }

    private static boolean inside(PhysicsBody vehicle, double x, double y, double z) {
        if (holds(vehicle.mainPiece().obb(), x, y, z)) {
            return true;
        }
        CompoundBody parts = vehicle.compound();
        for (int i = 0; i < parts.pieceCount(); i++) {
            if (holds(parts.piece(i).obb(), x, y, z)) {
                return true;
            }
        }
        return false;
    }

    private static boolean holds(OBB box, double x, double y, double z) {
        Vector3f p = new Vector3f((float) (x - box.centerX()), (float) (y - box.centerY()), (float) (z - box.centerZ()));
        new Quaternionf(box.rotation()).conjugate().transform(p);
        Vector3f h = box.extents();
        return Math.abs(p.x) < h.x && Math.abs(p.y) < h.y && Math.abs(p.z) < h.z;
    }

    private void add(HullPiece piece, Vec3 v) {
        int o = count * Ragdoll.World.MOVER;
        if (o == data.length) {
            data = Arrays.copyOf(data, o * 2);
        }
        OBB box = piece.obb();
        Quaternionf q = box.rotation();
        Vector3f h = box.extents();
        // Vehicles ticked already: posed at the end of the step.
        data[o] = box.centerX() - v.x * Ragdoll.DT;
        data[o + 1] = box.centerY() - v.y * Ragdoll.DT;
        data[o + 2] = box.centerZ() - v.z * Ragdoll.DT;
        data[o + 3] = q.x;
        data[o + 4] = q.y;
        data[o + 5] = q.z;
        data[o + 6] = q.w;
        data[o + 7] = h.x;
        data[o + 8] = h.y;
        data[o + 9] = h.z;
        data[o + 10] = v.x;
        data[o + 11] = v.y;
        data[o + 12] = v.z;
        count++;
    }
}
