package com.wf.wflib.geom.api;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.List;

/** A point fixed to an entity: to box {@code part} of an {@link OBBEntity}, or to its position and yaw at {@code part} -1. */
public final class HostFrame {
    private HostFrame() {
    }

    /** null = no such box. */
    @Nullable
    public static Vector3f toLocal(Entity host, int part, Vec3 at) {
        if (part >= 0 && host instanceof OBBEntity obb) {
            List<OBB> boxes = obb.getOBBs();
            if (part >= boxes.size()) {
                return null;
            }
            OBB box = boxes.get(part);
            return box.worldToLocal(at.x, at.y, at.z, box.getAxes(), new Vector3f());
        }
        return at.subtract(host.position()).yRot(yawOf(host) * Mth.DEG_TO_RAD).toVector3f();
    }

    /** null = no such box. */
    @Nullable
    public static Vec3 toWorld(Entity host, int part, Vector3f local) {
        if (part >= 0 && host instanceof OBBEntity obb) {
            List<OBB> boxes = obb.getOBBs();
            if (part >= boxes.size()) {
                return null;
            }
            OBB box = boxes.get(part);
            double[] out = new double[3];
            box.localToWorld(local, box.getAxes(), out);
            return new Vec3(out[0], out[1], out[2]);
        }
        return host.position().add(new Vec3(local.x, local.y, local.z).yRot(-yawOf(host) * Mth.DEG_TO_RAD));
    }

    private static float yawOf(Entity host) {
        return host instanceof LivingEntity living ? living.yBodyRot : host.getYRot();
    }
}
