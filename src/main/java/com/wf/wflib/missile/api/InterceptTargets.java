package com.wf.wflib.missile.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.world.entity.Entity;
import org.jetbrains.annotations.Nullable;

/** Air targets from other mods' entity classes: interceptors and batteries engage what an adapter answers for. */
public final class InterceptTargets {

    private InterceptTargets() {
    }

    @FunctionalInterface
    public interface Adapter {
        /** {@code entity} as an air target, or null if this adapter does not cover it. */
        @Nullable
        InterceptTarget adapt(Entity entity);
    }

    public static final OrderedRegistry<Adapter> ADAPTERS = OrderedRegistry.create("missile", "intercept targets");

    /** {@code entity} itself if it is an {@link InterceptTarget}, else the first adapter's answer. */
    @Nullable
    public static InterceptTarget of(@Nullable Entity entity) {
        if (entity instanceof InterceptTarget t) {
            return t;
        }
        return entity == null ? null : adapted(entity);
    }

    /** Only the adapters' answer: null for native {@link InterceptTarget}s. */
    @Nullable
    public static InterceptTarget adapted(Entity entity) {
        if (entity instanceof InterceptTarget) {
            return null;
        }
        for (Adapter adapter : ADAPTERS.values()) {
            InterceptTarget t = adapter.adapt(entity);
            if (t != null) {
                return t;
            }
        }
        return null;
    }
}
