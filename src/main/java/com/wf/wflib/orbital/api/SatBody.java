package com.wf.wflib.orbital.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * A satellite's entity near a watcher; server thread. At most one per record, never saved with its chunk: the
 * record keeps everything.
 */
public interface SatBody {

    /** Asked in priority order; none answers => {@link SatelliteEntity}. */
    OrderedRegistry<Provider> PROVIDERS = OrderedRegistry.create("orbital.sat_bodies");

    interface Provider {
        /** @return an entity that is a {@link SatBody}, not yet in the level; null = not this provider's id */
        @Nullable SatBody create(ServerLevel level, ResourceLocation body);
    }

    /**
     * @param state  opaque to the record; handed to the next body
     * @param health share of the whole satellite left, 0 = destroyed
     */
    record Report(CompoundTag state, float health, SatCondition condition) {
    }

    /** This body, as an entity. */
    Entity entity();

    /** Before it joins the level. */
    void bind(long satId);

    /** Before it joins the level: what the last body reported. Not called for a record without state. */
    default void restore(CompoundTag state) {
    }

    /**
     * This tick's place on the orbit; also before joining.
     *
     * @param health the record's share; lower than the body's own => hit without a body
     */
    void follow(Vec3 pos, Vec3 velocity, float health);

    /** @return null for a body without state; its damage goes through {@code SatBodies.hit} */
    default @Nullable Report report() {
        return null;
    }
}
