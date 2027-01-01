package com.wf.wflib.tree.api;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

/** Wood density of logs; in neither => medium. */
public final class WoodTags {
    public static final TagKey<Block> LIGHT_LOGS = block("light_logs");
    public static final TagKey<Block> DENSE_LOGS = block("dense_logs");
    public static final TagKey<Item> LIGHT_LOG_ITEMS = item("light_logs");
    public static final TagKey<Item> DENSE_LOG_ITEMS = item("dense_logs");

    private WoodTags() {
    }

    private static TagKey<Block> block(String path) {
        return TagKey.create(Registries.BLOCK, Ids.of(WFLib.MODID, path));
    }

    private static TagKey<Item> item(String path) {
        return TagKey.create(Registries.ITEM, Ids.of(WFLib.MODID, path));
    }
}
