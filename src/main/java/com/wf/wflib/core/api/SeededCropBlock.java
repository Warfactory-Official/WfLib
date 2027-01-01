package com.wf.wflib.core.api;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.CropBlock;

/** Wheat-like crop, ages 0-7, planted by the item {@code seed}. */
public final class SeededCropBlock extends CropBlock {
    public static final MapCodec<SeededCropBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance
            .group(ResourceLocation.CODEC.fieldOf("seed").forGetter((SeededCropBlock block) -> block.seed),
                    propertiesCodec())
            .apply(instance, SeededCropBlock::new));

    private final ResourceLocation seed;

    public SeededCropBlock(ResourceLocation seed, Properties properties) {
        super(properties);
        this.seed = seed;
    }

    @Override
    public MapCodec<SeededCropBlock> codec() {
        return CODEC;
    }

    @Override
    protected ItemLike getBaseSeedId() {
        return BuiltInRegistries.ITEM.get(seed);
    }
}
