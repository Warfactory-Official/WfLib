package com.wf.wflib.resistance.api;

import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.resistance.FixedResistance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.fml.ModList;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * System {@code resistance}: at load complete every block and fluid not owned by wflib or a mod depending on it is
 * fixed at {@link #GLOBAL}, except air and unbreakable ({@code defaultDestroyTime < 0}); then {@link #set} overrides.
 * Overrides staged while the system is off are never applied.
 */
public final class BlockResistances {
    private static final Logger LOGGER = LogUtils.getLogger();

    /** Vanilla TNT, 1-block pocket: 15 => ~7 blocks broken, >=16.5 => 0. */
    public static final float GLOBAL = 15.0F;

    private static final Map<ResourceLocation, Float> OVERRIDES = new LinkedHashMap<>();

    private BlockResistances() {}

    public static synchronized void set(ResourceLocation blockId, float resistance) {
        OVERRIDES.put(blockId, resistance);
    }

    public static synchronized boolean hasOverrides() {
        return !OVERRIDES.isEmpty();
    }

    public static synchronized void apply() {
        Map<String, Boolean> owned = new HashMap<>();
        int blocks = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            if (block.defaultDestroyTime() < 0.0F || block.defaultBlockState().isAir()
                    || owned.computeIfAbsent(BuiltInRegistries.BLOCK.getKey(block).getNamespace(), BlockResistances::owned)) {
                continue;
            }
            ((FixedResistance) block).wflib$fix(GLOBAL);
            blocks++;
        }
        int fluids = 0;
        for (Fluid fluid : BuiltInRegistries.FLUID) {
            if (fluid.defaultFluidState().isEmpty()
                    || owned.computeIfAbsent(BuiltInRegistries.FLUID.getKey(fluid).getNamespace(), BlockResistances::owned)) {
                continue;
            }
            ((FixedResistance) fluid).wflib$fix(GLOBAL);
            fluids++;
        }
        int overridden = 0;
        for (Map.Entry<ResourceLocation, Float> e : OVERRIDES.entrySet()) {
            // BLOCK is defaulted: get() of an unknown id yields air.
            Block block = BuiltInRegistries.BLOCK.getOptional(e.getKey()).orElse(null);
            if (block == null) {
                LOGGER.warn("Resistance override: no block '{}'", e.getKey());
                continue;
            }
            ((FixedResistance) block).wflib$fix(e.getValue());
            overridden++;
        }
        LOGGER.info("Resistance: {} block(s), {} fluid(s) fixed at {}; {} override(s)", blocks, fluids, GLOBAL, overridden);
    }

    private static boolean owned(String namespace) {
        return namespace.equals(WFLib.MODID) || ModList.get().getModContainerById(namespace)
                .map(c -> c.getModInfo().getDependencies().stream().anyMatch(d -> d.getModId().equals(WFLib.MODID)))
                .orElse(false);
    }
}
