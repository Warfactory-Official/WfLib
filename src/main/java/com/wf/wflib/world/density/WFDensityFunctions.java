package com.wf.wflib.world.density;

import com.wf.wflib.core.api.WFLib;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.DensityFunction;
import net.minecraft.world.level.levelgen.SurfaceRules;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.wf.wflib.world.rock.RockLayerCondition;
import com.wf.wflib.world.api.RockLayers;

/** Worldgen types the wfworld datapack references: density functions, surface conditions, rock layers. */
public final class WFDensityFunctions {

    public static final DeferredRegister<MapCodec<? extends DensityFunction>> TYPES = DeferredRegister.create(
            Registries.DENSITY_FUNCTION_TYPE, WFLib.MODID);

    public static final DeferredRegister<MapCodec<? extends SurfaceRules.ConditionSource>> CONDITIONS =
            DeferredRegister.create(Registries.MATERIAL_CONDITION, WFLib.MODID);

    static {
        TYPES.register("continent_skeleton", () -> ContinentSkeleton.DATA_CODEC);
        TYPES.register("distance", () -> Distance.DATA_CODEC);
        TYPES.register("planet_skeleton", () -> PlanetSkeleton.DATA_CODEC);
        TYPES.register("planet_latitude", () -> PlanetLatitude.DATA_CODEC);
        CONDITIONS.register("rock_layer", () -> RockLayerCondition.DATA_CODEC);
    }

    private WFDensityFunctions() {}

    public static void init(IEventBus modEventBus) {
        TYPES.register(modEventBus);
        CONDITIONS.register(modEventBus);
        modEventBus.addListener(RockLayers::register);
    }
}
