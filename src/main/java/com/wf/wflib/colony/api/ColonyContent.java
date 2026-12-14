package com.wf.wflib.colony.api;

import com.wf.wflib.colony.glyphid.EntityGlyphidBomb;
import com.wf.wflib.colony.debug.EntityDebugDummy;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import com.wf.wflib.colony.GlyphidSpawnerBlockEntity;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.world.entity.Entity;
import com.wf.wflib.platform.ids.Ids;

/** Holders registered by {@code ColonySystem}: the glyphid castes, their ordnance, nest blocks. */
public final class ColonyContent {
    public static final DeferredHolder<EntityType<?>, EntityType<EntityGlyphid>> GLYPHID = entity("glyphid");
    public static final DeferredHolder<EntityType<?>, EntityType<EntityGlyphidBomb>> GLYPHID_BOMB = entity("glyphid_bomb");
    public static final DeferredHolder<EntityType<?>, EntityType<GlyphidWaypoint>> GLYPHID_WAYPOINT = entity("glyphid_waypoint");
    public static final DeferredHolder<EntityType<?>, EntityType<EntityDebugDummy>> DEBUG_DUMMY = entity("debug_dummy");

    public static final DeferredHolder<Block, Block> GLYPHID_NEST = block("glyphid_nest");
    public static final DeferredHolder<Item, Item> GLYPHID_NEST_ITEM = item("glyphid_nest");
    public static final DeferredHolder<Block, Block> GLYPHID_NEST_REINFORCED = block("glyphid_nest_reinforced");
    public static final DeferredHolder<Item, Item> GLYPHID_NEST_REINFORCED_ITEM = item("glyphid_nest_reinforced");
    public static final DeferredHolder<Block, Block> GLYPHID_SPAWNER = block("glyphid_spawner");
    public static final DeferredHolder<Item, Item> GLYPHID_SPAWNER_ITEM = item("glyphid_spawner");
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GlyphidSpawnerBlockEntity>> GLYPHID_SPAWNER_BE =
            DeferredHolder.create(Registries.BLOCK_ENTITY_TYPE, id("glyphid_spawner"));

    private ColonyContent() {
    }

    private static ResourceLocation id(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    private static <T extends Entity> DeferredHolder<EntityType<?>, EntityType<T>> entity(String path) {
        return DeferredHolder.create(Registries.ENTITY_TYPE, id(path));
    }

    private static DeferredHolder<Block, Block> block(String path) {
        return DeferredHolder.create(Registries.BLOCK, id(path));
    }

    private static DeferredHolder<Item, Item> item(String path) {
        return DeferredHolder.create(Registries.ITEM, id(path));
    }
}
