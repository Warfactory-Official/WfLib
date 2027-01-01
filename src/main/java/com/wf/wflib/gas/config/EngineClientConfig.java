package com.wf.wflib.gas.config;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.rules.GasProperties;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.fml.event.config.ModConfigEvent;

public class EngineClientConfig {
   private static final Builder BUILDER = new Builder();
   private static final DoubleValue FOG_DISTANCE = BUILDER.comment("View distance, in blocks, right at the surface of the gas")
      .defineInRange("fogDistance", EngineConfig.clean(GasProperties.fogDistance()), 2.0, 128.0);
   private static final DoubleValue FOG_DISTANCE_MIN = BUILDER.comment("View distance after going down fogDepthRange blocks into the gas")
      .defineInRange("fogDistanceMin", EngineConfig.clean(GasProperties.fogDistanceMin()), 2.0, 128.0);
   private static final DoubleValue FOG_DEPTH_RANGE = BUILDER.comment("Blocks down into the gas until the view distance reaches fogDistanceMin")
      .defineInRange("fogDepthRange", EngineConfig.clean(GasProperties.fogDepthRange()), 1.0, 128.0);
   private static final BooleanValue FOG_DISTANCE_ENABLED = BUILDER.comment(
         "Gas shortens the view distance while the camera is inside it (needs cameraEffectsEnabled)"
      )
      .define("fogDistanceEnabled", GasProperties.fogDistanceEnabled());
   private static final BooleanValue CAMERA_EFFECTS_ENABLED = BUILDER.comment("Fog and screen tint while the camera is inside gas")
      .define("cameraEffectsEnabled", GasProperties.cameraEffectsEnabled());
   private static final DoubleValue NAUSEA_STRENGTH = BUILDER.comment("How much nausea from gas can warp the screen, from 0 to 1 (1 = like vanilla)")
      .defineInRange("nauseaStrength", EngineConfig.clean(GasProperties.nauseaStrength()), 0.0, 1.0);
   private static final DoubleValue OPACITY_SCALE = BUILDER.comment("Multiplies the opacity of every gas on screen")
      .defineInRange("opacityScale", EngineConfig.clean(GasProperties.opacityScale()), 0.0, 4.0);
   public static final ModConfigSpec SPEC = BUILDER.build();

   public static void onLoad(ModConfigEvent event) {
      if (event.getConfig().getSpec() == SPEC) {
         GasProperties.fogDistance(((Double)FOG_DISTANCE.get()).floatValue());
         GasProperties.fogDistanceMin(((Double)FOG_DISTANCE_MIN.get()).floatValue());
         GasProperties.fogDepthRange(((Double)FOG_DEPTH_RANGE.get()).floatValue());
         GasProperties.fogDistanceEnabled((Boolean)FOG_DISTANCE_ENABLED.get());
         GasProperties.cameraEffectsEnabled((Boolean)CAMERA_EFFECTS_ENABLED.get());
         GasProperties.nauseaStrength(((Double)NAUSEA_STRENGTH.get()).floatValue());
         GasProperties.opacityScale(((Double)OPACITY_SCALE.get()).floatValue());
      }
   }

   public static void persist() {
      if (SPEC.isLoaded()) {
         FOG_DISTANCE.set(EngineConfig.clean(GasProperties.fogDistance()));
         FOG_DISTANCE_MIN.set(EngineConfig.clean(GasProperties.fogDistanceMin()));
         FOG_DEPTH_RANGE.set(EngineConfig.clean(GasProperties.fogDepthRange()));
         FOG_DISTANCE_ENABLED.set(GasProperties.fogDistanceEnabled());
         CAMERA_EFFECTS_ENABLED.set(GasProperties.cameraEffectsEnabled());
         NAUSEA_STRENGTH.set(EngineConfig.clean(GasProperties.nauseaStrength()));
         OPACITY_SCALE.set(EngineConfig.clean(GasProperties.opacityScale()));
         SPEC.save();
      }
   }
}
