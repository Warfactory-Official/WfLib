package com.wf.wflib.fire.api.event;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;

/** Server, {@code NeoForge.EVENT_BUS}: a dousing spray wetted a non-living entity at {@link #at}; at most once a tick per nozzle. */
public class FireDouseEvent extends Event {
    private final Entity target;
    private final Vec3 at;
    private final boolean smothers;

    public FireDouseEvent(Entity target, Vec3 at, boolean smothers) {
        this.target = target;
        this.at = at;
        this.smothers = smothers;
    }

    public Entity target() {
        return target;
    }

    /** Foam: cuts the air off, thermite too. */
    public boolean smothers() {
        return smothers;
    }

    public Vec3 at() {
        return at;
    }
}
