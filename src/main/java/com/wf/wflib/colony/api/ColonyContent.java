package com.wf.wflib.colony.api;

import com.wf.wflib.colony.glyphid.EntityGlyphidBomb;
import com.wf.wflib.colony.debug.EntityDebugDummy;
import java.util.function.Supplier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import com.wf.wflib.colony.GlyphidClutchBlockEntity;
import com.wf.wflib.colony.GlyphidSpawnerBlockEntity;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.world.entity.Entity;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Actors;
import net.minecraft.server.level.ServerLevel;
import org.jetbrains.annotations.Nullable;

/** Holders registered by {@code ColonySystem}: the glyphid castes, their ordnance, nest blocks. */
public final class ColonyContent {
    public static final DeferredHolder<EntityType<?>, EntityType<EntityGlyphid>> GLYPHID = entity("glyphid");
    public static final DeferredHolder<EntityType<?>, EntityType<EntityGlyphidBomb>> GLYPHID_BOMB = entity("glyphid_bomb");
    public static final DeferredHolder<EntityType<?>, EntityType<GlyphidWaypoint>> GLYPHID_WAYPOINT = entity("glyphid_waypoint");
    public static final DeferredHolder<EntityType<?>, EntityType<EntityDebugDummy>> DEBUG_DUMMY = entity("debug_dummy");

    /** Unadded, caste unset. */
    public static @Nullable EntityGlyphid newGlyphid(ServerLevel level) {
        return Actors.create(GLYPHID.get(), level);
    }

    public static final DeferredHolder<Block, Block> GLYPHID_NEST = block("glyphid_nest");
    public static final DeferredHolder<Item, Item> GLYPHID_NEST_ITEM = item("glyphid_nest");
    public static final DeferredHolder<Block, Block> GLYPHID_NEST_REINFORCED = block("glyphid_nest_reinforced");
    public static final DeferredHolder<Item, Item> GLYPHID_NEST_REINFORCED_ITEM = item("glyphid_nest_reinforced");
    public static final DeferredHolder<Block, Block> GLYPHID_SPAWNER = block("glyphid_spawner");
    public static final DeferredHolder<Item, Item> GLYPHID_SPAWNER_ITEM = item("glyphid_spawner");
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GlyphidSpawnerBlockEntity>> GLYPHID_SPAWNER_BE =
            DeferredHolder.create(Registries.BLOCK_ENTITY_TYPE, id("glyphid_spawner"));

    /** Eggs in a wild nest; one taken per use. */
    public static final Supplier<Block> GLYPHID_CLUTCH = block("glyphid_clutch");
    public static final Supplier<BlockEntityType<GlyphidClutchBlockEntity>> GLYPHID_CLUTCH_BE =
            DeferredHolder.create(Registries.BLOCK_ENTITY_TYPE, id("glyphid_clutch"));
    /** Contents: {@link GlyphidEggs}. */
    public static final Supplier<Item> GLYPHID_EGG = item("glyphid_egg");

    /** Voice of a wound, over {@link #GLYPHID_SPLAT}. */
    public static final Supplier<SoundEvent> GLYPHID_HURT = sound("hurt");
    public static final Supplier<SoundEvent> GLYPHID_SPLAT = sound("splat");
    /** Hit the plates stopped; plate knocked off. */
    public static final Supplier<SoundEvent> GLYPHID_PLATE = sound("plate");
    public static final Supplier<SoundEvent> GLYPHID_SEVER = sound("sever");
    public static final Supplier<SoundEvent> GLYPHID_DEATH = sound("death");
    public static final Supplier<SoundEvent> GLYPHID_WINGS = sound("wings");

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

    private static Supplier<SoundEvent> sound(String name) {
        return DeferredHolder.create(Registries.SOUND_EVENT, id("glyphid." + name));
    }
}
