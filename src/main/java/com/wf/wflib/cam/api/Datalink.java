package com.wf.wflib.cam.api;

import com.wf.wflib.core.api.Ground;
import com.wf.wflib.cam.CamConfig;
import com.wf.wflib.stream.api.DetachedBodyHost;
import com.wf.wflib.recon.api.Band;
import com.wf.wflib.recon.api.Interference;
import com.wf.wflib.recon.api.ReconLink;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Operator <-> remote body link quality, 0..1: feeds, remote pilots, TV rounds. The better of straight across and
 * through a network open to the operator's side ({@link ReconLink#route}), each cut by range and RF jamming
 * ({@link Interference} RADAR areas); EMP'd body ({@link #jam}) = 0.
 */
public final class Datalink {

    /** Good enough straight across not to look for a route. */
    private static final float STRONG = 0.5f;

    private static final Map<UUID, Long> JAMMED = new HashMap<>();

    private Datalink() {
    }

    /**
     * @param operator where the operator really is ({@link #operatorAt}, monitor, eye)
     * @param side whose networks may carry it ({@link ReconOwners#owningEntity} the operator)
     */
    public static float quality(ServerLevel level, CameraSpec spec, Vec3 operator, Vec3 body, @Nullable UUID side) {
        double scale = CamConfig.get().linkRangeScale();
        float direct = spec.linkAt(Ground.of(level).distance(operator, body) / scale) * Interference.factorAt(level, Band.RADAR, operator)
                * Interference.factorAt(level, Band.RADAR, body);
        return direct >= STRONG ? direct
                : Math.max(direct, ReconLink.route(level, side, operator, body, spec.downlinkRange() * scale));
    }

    public static float quality(ServerLevel level, CameraSpec spec, Vec3 operator, Entity body, Vec3 eye,
                                @Nullable UUID side) {
        return jammed(level, body) ? 0.0f : quality(level, spec, operator, eye, side);
    }

    /** EMP: {@code body}'s link dead for {@code ticks}. */
    public static void jam(Entity body, int ticks) {
        JAMMED.merge(body.getUUID(), body.level().getGameTime() + ticks, Math::max);
    }

    public static boolean jammed(ServerLevel level, Entity body) {
        Long until = JAMMED.get(body.getUUID());
        if (until == null) {
            return false;
        }
        if (until <= level.getGameTime()) {
            JAMMED.remove(body.getUUID());
            return false;
        }
        return true;
    }

    /** Riding a remote body => the parked body's anchor. */
    public static Vec3 operatorAt(Entity operator) {
        Vec3 anchor = operator.getVehicle() instanceof DetachedBodyHost host
                ? host.getDetachedBodyAnchor(operator) : null;
        return anchor != null ? anchor : operator.position();
    }

    public static boolean usable(float quality) {
        return quality > CameraFeed.USABLE_LINK;
    }

    public static void shutdown() {
        JAMMED.clear();
    }
}
