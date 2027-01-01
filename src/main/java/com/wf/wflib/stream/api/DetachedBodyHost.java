package com.wf.wflib.stream.api;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;

/**
 * An entity ridden from afar: an operator is its passenger while their body stays at an anchor.
 * Server: {@code com.wf.wflib.stream.DetachedBodyStream} moves the operator's view and terrain onto it.
 * The host positions an anchored rider at the anchor and syncs anchors to clients.
 */
public interface DetachedBodyHost {

    boolean isDetachedBodyActive();

    @Nullable
    Vec3 getDetachedBodyAnchor(Entity operator);

    void setDetachedBodyAnchor(Entity operator, @Nullable Vec3 anchor);

    void clearDetachedBodyAnchors();

    Collection<Entity> getDetachedOperators();

    /** Chunk radius of terrain a rider needs around the host now, 0 = none; less than {@code view} => the host keeps itself ticking. Server. */
    default int terrainRadius(int view) {
        return view;
    }
}
