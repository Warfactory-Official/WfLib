package com.wf.wflib.fire.api.event;

import com.wf.wflib.fire.api.FireType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import org.jetbrains.annotations.Nullable;

/** Server, {@code NeoForge.EVENT_BUS}: fire touched a non-living entity for {@link #ticks} ticks at {@link #at}. */
public class FireContactEvent extends Event {
    private final Entity target;
    private final FireType type;
    private final Vec3 at;
    private final int ticks;
    @Nullable
    private final Entity source;

    public FireContactEvent(Entity target, FireType type, Vec3 at, int ticks, @Nullable Entity source) {
        this.target = target;
        this.type = type;
        this.at = at;
        this.ticks = ticks;
        this.source = source;
    }

    public Entity target() {
        return target;
    }

    public FireType type() {
        return type;
    }

    /** World point of the flame. */
    public Vec3 at() {
        return at;
    }

    public int ticks() {
        return ticks;
    }

    /** Who lit it; null = unknown. */
    @Nullable
    public Entity source() {
        return source;
    }
}
