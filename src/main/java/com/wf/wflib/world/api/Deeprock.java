package com.wf.wflib.world.api;

import com.wf.wflib.core.api.WFLib;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.neoforged.neoforge.registries.DeferredHolder;

/** Rock below deepslate (rock layers' deeprock top); survival players cannot break it, only cobbled drops. */
public final class Deeprock {

    /** Shared with ores hosted in deeprock: machines see one hardness. Resistance 9 => TNT-class blasts break it. */
    public static final float HARDNESS = 6.0F;
    public static final float RESISTANCE = 9.0F;

    public static final DeferredHolder<Block, RotatedPillarBlock> BLOCK = DeferredHolder.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "deeprock"));
    public static final DeferredHolder<Block, Block> COBBLED = DeferredHolder.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "cobbled_deeprock"));

    /** Refused to non-creative, non-fake players; explosions and machines still break it. */
    public static final TagKey<Block> PLAYER_UNBREAKABLE = TagKey.create(Registries.BLOCK,
            ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "player_unbreakable"));

    private Deeprock() {}
}
