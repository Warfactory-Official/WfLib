package com.wf.wflib.rail.api;

import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;

public final class RailTags {

    /** Track of any kind: never dug through or lined over, and counted as built when it lies on a route. */
    public static final TagKey<Block> RAILWAY = TagKey.create(Registries.BLOCK, Ids.of("wflib", "railway"));

    private RailTags() {
    }
}
