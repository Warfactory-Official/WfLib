package com.wf.wflib.gas.content;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.api.GasSealedPocketFeature;
import com.wf.wflib.gas.worldgen.GasGeodeFeature;
import com.wf.wflib.gas.worldgen.GasPocketFeature;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredHolder;

public class EngineFeatures {
   public static final DeferredRegister<Feature<?>> FEATURES = DeferredRegister.create(Registries.FEATURE, WFLib.MODID);
   public static final DeferredHolder<Feature<?>, Feature<NoneFeatureConfiguration>> GAS_POCKET = FEATURES.register(
      "gas_pocket", () -> new GasPocketFeature(NoneFeatureConfiguration.CODEC)
   );
   public static final DeferredHolder<Feature<?>, Feature<NoneFeatureConfiguration>> GAS_GEODE_FILL = FEATURES.register(
      "gas_geode_fill", () -> new GasGeodeFeature(NoneFeatureConfiguration.CODEC)
   );
   public static final DeferredHolder<Feature<?>, Feature<NoneFeatureConfiguration>> GAS_SEALED_POCKET = FEATURES.register(
      "gas_sealed_pocket", () -> new GasSealedPocketFeature(NoneFeatureConfiguration.CODEC)
   );

   private EngineFeatures() {
   }
}
