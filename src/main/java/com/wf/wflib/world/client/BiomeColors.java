package com.wf.wflib.world.client;

import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BiomeTags;
import net.minecraft.world.level.GrassColor;
import net.minecraft.world.level.biome.Biome;

import java.util.HashMap;
import java.util.Map;

/** Map colours (0xRRGGBB): Amidst-style table for vanilla, tags + grass colormap for the rest. */
public final class BiomeColors {

    private static final Map<String, Integer> VANILLA = new HashMap<>();

    static {
        Object[][] table = { { "ocean", 0x000070 }, { "deep_ocean", 0x000030 }, { "warm_ocean", 0x0000AC },
                { "lukewarm_ocean", 0x000090 }, { "deep_lukewarm_ocean", 0x000040 }, { "cold_ocean", 0x202070 },
                { "deep_cold_ocean", 0x202038 }, { "frozen_ocean", 0x7070D6 }, { "deep_frozen_ocean", 0x404090 },
                { "plains", 0x8DB360 }, { "sunflower_plains", 0xB5DB88 }, { "snowy_plains", 0xF0F8FF },
                { "ice_spikes", 0xB4DCDC }, { "desert", 0xFA9418 }, { "swamp", 0x07B282 },
                { "mangrove_swamp", 0x2CCC8E }, { "forest", 0x056621 }, { "flower_forest", 0x2D8E49 },
                { "birch_forest", 0x307444 }, { "dark_forest", 0x40511A }, { "old_growth_birch_forest", 0x589C6C },
                { "old_growth_pine_taiga", 0x596651 }, { "old_growth_spruce_taiga", 0x818E79 },
                { "taiga", 0x0B6659 }, { "snowy_taiga", 0x31554A }, { "savanna", 0xBDB25F },
                { "savanna_plateau", 0xA79D64 }, { "windswept_hills", 0x606060 },
                { "windswept_gravelly_hills", 0x888888 }, { "windswept_forest", 0x507050 },
                { "windswept_savanna", 0xE5DA87 }, { "jungle", 0x537B09 }, { "sparse_jungle", 0x628B17 },
                { "bamboo_jungle", 0x768E14 }, { "badlands", 0xD94515 }, { "eroded_badlands", 0xFF6D3D },
                { "wooded_badlands", 0xB09765 }, { "meadow", 0x60A445 }, { "cherry_grove", 0xE8A5C9 },
                { "grove", 0x47726C }, { "snowy_slopes", 0xC4C4C4 }, { "frozen_peaks", 0xA0A0FF },
                { "jagged_peaks", 0xDCDCC8 }, { "stony_peaks", 0x7B8F74 }, { "river", 0x0000FF },
                { "frozen_river", 0xA0A0FF }, { "beach", 0xFADE55 }, { "snowy_beach", 0xFAF0C0 },
                { "stony_shore", 0xA2A284 }, { "mushroom_fields", 0xFF00FF }, { "dripstone_caves", 0x7B6A4C },
                { "lush_caves", 0x5C8A3A }, { "deep_dark", 0x0F2530 }, { "nether_wastes", 0xBF3B3B },
                { "soul_sand_valley", 0x5E3830 }, { "crimson_forest", 0xDD0808 }, { "warped_forest", 0x49907B },
                { "basalt_deltas", 0x403636 }, { "the_end", 0x8080FF }, { "end_highlands", 0xB5B5FF },
                { "end_midlands", 0x9C9CE6 }, { "small_end_islands", 0x4B4BAB }, { "end_barrens", 0x7070C8 },
                { "the_void", 0x000000 } };
        for (Object[] row : table) {
            VANILLA.put((String) row[0], (Integer) row[1]);
        }
    }

    private final RegistryAccess registries;
    private final Map<ResourceLocation, Integer> cache = new HashMap<>();

    public BiomeColors(RegistryAccess registries) {
        this.registries = registries;
    }

    public int color(ResourceLocation id) {
        return cache.computeIfAbsent(id, this::compute);
    }

    private int compute(ResourceLocation id) {
        if (id.getNamespace().equals("minecraft") && VANILLA.containsKey(id.getPath())) {
            return VANILLA.get(id.getPath());
        }
        int jitter = (id.hashCode() * 0x9E3779B1) >>> 26;
        Holder<Biome> holder = registries.registry(Registries.BIOME)
                .flatMap(r -> r.getHolder(ResourceKey.create(Registries.BIOME, id))).orElse(null);
        if (holder == null) {
            return 0x808080 ^ (jitter * 0x010101);
        }
        int base;
        if (holder.is(BiomeTags.IS_DEEP_OCEAN)) {
            base = 0x000038;
        } else if (holder.is(BiomeTags.IS_OCEAN)) {
            base = 0x000078;
        } else if (holder.is(BiomeTags.IS_RIVER)) {
            base = 0x1010F0;
        } else if (holder.is(BiomeTags.IS_BEACH)) {
            base = 0xF0D860;
        } else if (holder.is(BiomeTags.IS_BADLANDS)) {
            base = 0xD05020;
        } else if (holder.value().getBaseTemperature() < 0.15F) {
            base = 0xE0E8F0;
        } else if (holder.is(BiomeTags.IS_MOUNTAIN)) {
            base = 0x7A7A70;
        } else {
            Biome b = holder.value();
            double t = Math.clamp(b.getBaseTemperature(), 0.0F, 1.0F);
            double d = Math.clamp(b.getModifiedClimateSettings().downfall(), 0.0F, 1.0F);
            base = b.getSpecialEffects().getGrassColorOverride().orElse(GrassColor.get(t, d)) & 0xFFFFFF;
        }
        return shift(base, jitter - 32);
    }

    private static int shift(int rgb, int d) {
        int r = Math.clamp(((rgb >> 16) & 0xFF) + d, 0, 255);
        int g = Math.clamp(((rgb >> 8) & 0xFF) + d / 2, 0, 255);
        int b = Math.clamp((rgb & 0xFF) - d / 2, 0, 255);
        return (r << 16) | (g << 8) | b;
    }
}
