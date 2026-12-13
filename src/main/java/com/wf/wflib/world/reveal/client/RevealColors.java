package com.wf.wflib.world.reveal.client;

import com.wf.wflib.world.client.BiomeColors;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;
import net.neoforged.neoforge.common.Tags;

import java.util.List;

/** Per-palette map colours (0xRRGGBB) from the client's synced biome registry; surface = dominant top block. */
final class RevealColors {

    static final int SNOW = 0xEEF2F5;
    static final int SAND = 0xD9CB94;
    static final int RED_SAND = 0xB0623A;
    static final int STONE = 0x8F8F8F;
    static final int MYCELIUM = 0x7A6A78;
    static final int UNKNOWN = 0x7F7F7F;
    /** Top-texture mean / tint: grass block ~0.75, leaves ~0.55. */
    static final double GRASS = 0.75;
    static final double LEAVES = 0.55;

    final int[] surface;
    final int[] water;
    final int[] biome;

    RevealColors(RegistryAccess registries, List<ResourceLocation> palette) {
        BiomeColors map = new BiomeColors(registries);
        var biomes = registries.registryOrThrow(Registries.BIOME);
        surface = new int[palette.size()];
        water = new int[palette.size()];
        biome = new int[palette.size()];
        for (int k = 0; k < palette.size(); k++) {
            ResourceLocation id = palette.get(k);
            biome[k] = map.color(id);
            Holder<Biome> h = biomes.getHolder(ResourceKey.create(Registries.BIOME, id)).orElse(null);
            if (h == null) {
                surface[k] = UNKNOWN;
                water[k] = 0x3F76E4;
                continue;
            }
            water[k] = h.value().getWaterColor() & 0xFFFFFF;
            surface[k] = surface(h);
        }
    }

    private static int surface(Holder<Biome> h) {
        Biome b = h.value();
        if (h.is(Tags.Biomes.IS_SNOWY) || h.is(Tags.Biomes.IS_ICY) || b.getBaseTemperature() < 0.15F) {
            return SNOW;
        }
        if (h.is(Tags.Biomes.IS_BADLANDS)) {
            return RED_SAND;
        }
        if (h.is(Tags.Biomes.IS_DESERT) || h.is(Tags.Biomes.IS_BEACH) || h.is(Tags.Biomes.IS_SANDY)) {
            return SAND;
        }
        if (h.is(Tags.Biomes.IS_MOUNTAIN_PEAK) || h.is(Tags.Biomes.IS_STONY_SHORES)) {
            return STONE;
        }
        if (h.is(Tags.Biomes.IS_MUSHROOM)) {
            return MYCELIUM;
        }
        double t = Math.clamp(b.getBaseTemperature(), 0.0F, 1.0F);
        double d = Math.clamp(b.getModifiedClimateSettings().downfall(), 0.0F, 1.0F);
        var effects = b.getSpecialEffects();
        if (h.is(Tags.Biomes.IS_FOREST) || h.is(Tags.Biomes.IS_JUNGLE) || h.is(Tags.Biomes.IS_TAIGA)
                || h.is(Tags.Biomes.IS_DENSE_VEGETATION)) {
            return RevealPainter.scale(effects.getFoliageColorOverride().orElse(FoliageColor.get(t, d)), LEAVES);
        }
        return RevealPainter.scale(effects.getGrassColorOverride().orElse(GrassColor.get(t, d)), GRASS);
    }
}
