package com.wf.wflib.world.api;

import com.wf.wflib.core.api.Hook;

import net.minecraft.world.level.block.state.BlockState;

import java.util.function.Predicate;

/** Blocks the road sweep removes from a finished deck besides tag {@code wflib:road_clearable}. */
public final class RoadClearing {

    public static final Hook<Predicate<BlockState>> EXTRA = Hook.of("road_clearable", s -> false);

    private RoadClearing() {}
}
