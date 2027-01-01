package com.wf.wflib.gas.config;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.rules.GasProperties;
import java.util.StringJoiner;
import net.neoforged.neoforge.common.ModConfigSpec;
import net.neoforged.neoforge.common.ModConfigSpec.BooleanValue;
import net.neoforged.neoforge.common.ModConfigSpec.Builder;
import net.neoforged.neoforge.common.ModConfigSpec.ConfigValue;
import net.neoforged.neoforge.common.ModConfigSpec.DoubleValue;
import net.neoforged.neoforge.common.ModConfigSpec.IntValue;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.config.ModConfigEvent.Reloading;

public class EngineConfig {
   private static final Builder BUILDER = new Builder();
   private static final IntValue MAX_AMOUNT = BUILDER.comment("Gas a block holds at normal pressure")
      .defineInRange("maxAmount", GasProperties.maxAmount(), 1, Integer.MAX_VALUE);
   private static final IntValue MIN_AMOUNT = BUILDER.comment("Below this amount a block gives what is left to a neighbor and becomes air")
      .defineInRange("minAmount", GasProperties.minAmount(), 0, Integer.MAX_VALUE);
   private static final DoubleValue DIFFUSION_RATE = BUILDER.comment("How fast gas evens out between neighboring blocks")
      .defineInRange("diffusionRate", clean(GasProperties.diffusionRate()), 0.0, 5.0);
   private static final IntValue DISSIPATION_RATE = BUILDER.comment("How much very thin gas evaporates per simulation cycle")
      .defineInRange("dissipationRate", GasProperties.dissipationRate(), 0, Integer.MAX_VALUE);
   private static final IntValue TICK_INTERVAL = BUILDER.comment("Ticks between simulation cycles")
      .defineInRange("tickInterval", GasProperties.tickInterval(), 1, 200);
   private static final DoubleValue PARTICLE_INTENSITY = BUILDER.comment("Gas particles, from 0 (none) to 1")
      .defineInRange("particles", clean(GasProperties.particleIntensity()), 0.0, 1.0);
   private static final IntValue DRAIN_RANGE = BUILDER.comment("How far, in blocks, gas looks for a hole to flow into on the same level")
      .defineInRange("drainRange", GasProperties.drainSearchRange(), 0, 16);
   private static final BooleanValue STRATIFICATION = BUILDER.comment("Gases of different densities swap places: dense ones sink, light ones rise")
      .define("stratificationEnabled", GasProperties.stratificationEnabled());
   private static final BooleanValue EVEN_SPREAD = BUILDER.comment("Spreads gas evenly to every open side")
      .define("evenSpreadEnabled", GasProperties.evenSpreadEnabled());
   private static final BooleanValue PROPORTIONAL_SPREAD = BUILDER.comment("Thin gas spreads into air less often (needs evenSpreadEnabled)")
      .define("proportionalSpreadEnabled", GasProperties.proportionalSpreadEnabled());
   private static final BooleanValue MOB_EFFECTS = BUILDER.comment("Gases affect mobs, not only players")
      .define("mobEffectsEnabled", GasProperties.mobEffectsEnabled());
   private static final BooleanValue WORLD_GEN_ENABLED = BUILDER.comment("Gas pockets in new chunks: caves, sealed pockets and geodes")
      .define("worldGenEnabled", GasProperties.worldGenEnabled());
   private static final IntValue WORLD_GEN_MIN = BUILDER.comment("Least gas in an open cave pocket")
      .defineInRange("worldGenMinAmount", GasProperties.worldGenMinAmount(), 1, Integer.MAX_VALUE);
   private static final IntValue WORLD_GEN_MAX = BUILDER.comment("Most gas in an open cave pocket")
      .defineInRange("worldGenMaxAmount", GasProperties.worldGenMaxAmount(), 1, Integer.MAX_VALUE);
   private static final IntValue OPEN_POCKET_RARITY = BUILDER.comment("One in this many chunks tries to place an open cave pocket")
      .defineInRange("openPocketRarity", GasProperties.openPocketRarity(), 1, 100000);
   private static final IntValue SEALED_POCKET_RARITY = BUILDER.comment("One in this many chunks tries to place a sealed pocket")
      .defineInRange("sealedPocketRarity", GasProperties.sealedPocketRarity(), 1, 100000);
   private static final IntValue SEALED_RADIUS_MIN = BUILDER.comment("Smallest radius of a sealed pocket, in blocks")
      .defineInRange("sealedRadiusMin", GasProperties.sealedRadiusMin(), 1, 15);
   private static final IntValue SEALED_RADIUS_MAX = BUILDER.comment("Largest radius of a sealed pocket, in blocks")
      .defineInRange("sealedRadiusMax", GasProperties.sealedRadiusMax(), 1, 15);
   private static final IntValue SEALED_PRESSURE_MIN = BUILDER.comment("Least gas per block in a sealed pocket. Above maxAmount it is under pressure")
      .defineInRange("sealedPressureMin", GasProperties.sealedPressureMin(), 1, 100000);
   private static final IntValue SEALED_PRESSURE_MAX = BUILDER.comment("Most gas per block in a sealed pocket. Above maxAmount it is under pressure")
      .defineInRange("sealedPressureMax", GasProperties.sealedPressureMax(), 1, 100000);
   private static final IntValue GEODE_MIN = BUILDER.comment("Least gas in a geode")
      .defineInRange("geodeMinAmount", GasProperties.geodeMinAmount(), 1, Integer.MAX_VALUE);
   private static final IntValue GEODE_MAX = BUILDER.comment("Most gas in a geode")
      .defineInRange("geodeMaxAmount", GasProperties.geodeMaxAmount(), 1, Integer.MAX_VALUE);
   private static final BooleanValue EMISSION_ENABLED = BUILDER.comment("Gas sources release gas").define("emissionEnabled", GasProperties.emissionEnabled());
   private static final IntValue EMISSION_INTERVAL = BUILDER.comment("Ticks between checks for gas sources")
      .defineInRange("emissionInterval", GasProperties.emissionInterval(), 1, 72000);
   private static final IntValue EMISSION_SAMPLES = BUILDER.comment(
         "Random blocks checked in each 16x16x16 section every time. More makes sources release gas more often"
      )
      .defineInRange("emissionSamples", GasProperties.emissionSamples(), 0, 4096);
   private static final IntValue CHUNK_GAS_CAP = BUILDER.comment("Sources stop while there is more gas than this near them in the chunk")
      .defineInRange("chunkGasCap", GasProperties.chunkGasCap(), 0, Integer.MAX_VALUE);
   private static final IntValue AUTO_IGNITION_HEAT = BUILDER.comment("Degrees Celsius above the surroundings at which flammable gas ignites by itself")
      .defineInRange("autoIgnitionHeat", GasProperties.autoIgnitionHeat(), 1, 3000);
   private static final IntValue HEAT_COOLING_SHIFT = BUILDER.comment("How slowly hot gas cools down. Each +1 doubles the time")
      .defineInRange("heatCoolingShift", GasProperties.heatCoolingShift(), 1, 14);
   private static final IntValue MAX_FELT_HEAT = BUILDER.comment(
         "Most degrees Celsius that hot gas adds to what a player feels, for temperature mods. Thermometers still show the real temperature"
      )
      .defineInRange("maxFeltHeat", GasProperties.maxFeltHeat(), 0, 3000);
   private static final DoubleValue DAY_SWING = BUILDER.comment(
         "Degrees Celsius the air goes above the daily average in the afternoon and below it before dawn (twice that in dry biomes). A datapack can override it"
      )
      .defineInRange("daySwing", clean(GasProperties.daySwing()), 0.0, 50.0);
   private static final DoubleValue DAY_VARIATION = BUILDER.comment(
         "Most degrees Celsius a whole day can be warmer or colder than usual. Colder days also have colder nights. 0 makes every day the same. A datapack can override it"
      )
      .defineInRange("dayVariation", clean(GasProperties.dayVariation()), 0.0, 50.0);
   private static final DoubleValue SHADE_COOLING = BUILDER.comment("Degrees Celsius the air loses in the shade of trees and roofs. A datapack can override it")
      .defineInRange("shadeCooling", clean(GasProperties.shadeCooling()), 0.0, 50.0);
   private static final DoubleValue WIND_STRENGTH = BUILDER.comment(
         "How strongly the wind of a wind mod, such as Living Wind, carries gas outdoors. 0 turns it off"
      )
      .defineInRange("windStrength", clean(GasProperties.windStrength()), 0.0, 10.0);
   private static final IntValue ASPHYXIA_MIN = BUILDER.comment("Gas at eye level, in percent of maxAmount, from which unbreathable gas suffocates")
      .defineInRange("asphyxiaMinPercent", GasProperties.asphyxiaMinPercent(), 0, 100);
   private static final IntValue NAUSEA_MIN = BUILDER.comment("Gas at eye level, in percent of maxAmount, from which unbreathable gas makes players nauseous")
      .defineInRange("nauseaMinPercent", GasProperties.nauseaMinPercent(), 0, 100);
   private static final IntValue VOLATILITY = BUILDER.comment("How far, in blocks, flammable gas is ignited by a flame")
      .defineInRange("volatility", GasProperties.volatility(), 1, 6);
   private static final IntValue EXPLOSION_THRESHOLD = BUILDER.comment("Amount in a block from which explosive gas detonates instead of just burning")
      .defineInRange("explosionThreshold", GasProperties.explosionThreshold(), 0, 1000);
   public static final ModConfigSpec SPEC = BUILDER.build();
   private static final long OWN_SAVE_WINDOW_MILLIS = 3000L;
   private static volatile long lastPersist;

   public static String values() {
      StringJoiner text = new StringJoiner(" ");
      SPEC.getValues().valueMap().forEach((name, value) -> text.add(name + "=" + ((ConfigValue)value).get()));
      return text.toString();
   }

   static double clean(float value) {
      return Double.parseDouble(Float.toString(value));
   }

   public static void onLoad(ModConfigEvent event) {
      if (event.getConfig().getSpec() == SPEC) {
         if (event instanceof Reloading && System.currentTimeMillis() - lastPersist < 3000L) {
            return;
         }

         apply();
      }
   }

   private static void apply() {
      GasProperties.maxAmount((Integer)MAX_AMOUNT.get());
      GasProperties.minAmount((Integer)MIN_AMOUNT.get());
      GasProperties.diffusionRate(((Double)DIFFUSION_RATE.get()).floatValue());
      GasProperties.dissipationRate((Integer)DISSIPATION_RATE.get());
      GasProperties.tickInterval((Integer)TICK_INTERVAL.get());
      GasProperties.particleIntensity(((Double)PARTICLE_INTENSITY.get()).floatValue());
      GasProperties.drainSearchRange((Integer)DRAIN_RANGE.get());
      GasProperties.stratificationEnabled((Boolean)STRATIFICATION.get());
      GasProperties.evenSpreadEnabled((Boolean)EVEN_SPREAD.get());
      GasProperties.proportionalSpreadEnabled((Boolean)PROPORTIONAL_SPREAD.get());
      GasProperties.mobEffectsEnabled((Boolean)MOB_EFFECTS.get());
      GasProperties.worldGenEnabled((Boolean)WORLD_GEN_ENABLED.get());
      GasProperties.worldGenMinAmount((Integer)WORLD_GEN_MIN.get());
      GasProperties.worldGenMaxAmount((Integer)WORLD_GEN_MAX.get());
      GasProperties.openPocketRarity((Integer)OPEN_POCKET_RARITY.get());
      GasProperties.sealedPocketRarity((Integer)SEALED_POCKET_RARITY.get());
      GasProperties.sealedRadiusMin((Integer)SEALED_RADIUS_MIN.get());
      GasProperties.sealedRadiusMax((Integer)SEALED_RADIUS_MAX.get());
      GasProperties.sealedPressureMin((Integer)SEALED_PRESSURE_MIN.get());
      GasProperties.sealedPressureMax((Integer)SEALED_PRESSURE_MAX.get());
      GasProperties.geodeMinAmount((Integer)GEODE_MIN.get());
      GasProperties.geodeMaxAmount((Integer)GEODE_MAX.get());
      GasProperties.emissionEnabled((Boolean)EMISSION_ENABLED.get());
      GasProperties.emissionInterval((Integer)EMISSION_INTERVAL.get());
      GasProperties.emissionSamples((Integer)EMISSION_SAMPLES.get());
      GasProperties.chunkGasCap((Integer)CHUNK_GAS_CAP.get());
      GasProperties.autoIgnitionHeat((Integer)AUTO_IGNITION_HEAT.get());
      GasProperties.heatCoolingShift((Integer)HEAT_COOLING_SHIFT.get());
      GasProperties.maxFeltHeat((Integer)MAX_FELT_HEAT.get());
      GasProperties.daySwing(((Double)DAY_SWING.get()).floatValue());
      GasProperties.dayVariation(((Double)DAY_VARIATION.get()).floatValue());
      GasProperties.shadeCooling(((Double)SHADE_COOLING.get()).floatValue());
      GasProperties.windStrength(((Double)WIND_STRENGTH.get()).floatValue());
      GasProperties.asphyxiaMinPercent((Integer)ASPHYXIA_MIN.get());
      GasProperties.nauseaMinPercent((Integer)NAUSEA_MIN.get());
      GasProperties.volatility((Integer)VOLATILITY.get());
      GasProperties.explosionThreshold((Integer)EXPLOSION_THRESHOLD.get());
   }

   public static void persist() {
      if (SPEC.isLoaded()) {
         lastPersist = System.currentTimeMillis();
         MAX_AMOUNT.set(GasProperties.maxAmount());
         MIN_AMOUNT.set(GasProperties.minAmount());
         DIFFUSION_RATE.set(clean(GasProperties.diffusionRate()));
         DISSIPATION_RATE.set(GasProperties.dissipationRate());
         TICK_INTERVAL.set(GasProperties.tickInterval());
         PARTICLE_INTENSITY.set(clean(GasProperties.particleIntensity()));
         DRAIN_RANGE.set(GasProperties.drainSearchRange());
         STRATIFICATION.set(GasProperties.stratificationEnabled());
         EVEN_SPREAD.set(GasProperties.evenSpreadEnabled());
         PROPORTIONAL_SPREAD.set(GasProperties.proportionalSpreadEnabled());
         MOB_EFFECTS.set(GasProperties.mobEffectsEnabled());
         WORLD_GEN_ENABLED.set(GasProperties.worldGenEnabled());
         WORLD_GEN_MIN.set(GasProperties.worldGenMinAmount());
         WORLD_GEN_MAX.set(GasProperties.worldGenMaxAmount());
         OPEN_POCKET_RARITY.set(GasProperties.openPocketRarity());
         SEALED_POCKET_RARITY.set(GasProperties.sealedPocketRarity());
         SEALED_RADIUS_MIN.set(GasProperties.sealedRadiusMin());
         SEALED_RADIUS_MAX.set(GasProperties.sealedRadiusMax());
         SEALED_PRESSURE_MIN.set(GasProperties.sealedPressureMin());
         SEALED_PRESSURE_MAX.set(GasProperties.sealedPressureMax());
         GEODE_MIN.set(GasProperties.geodeMinAmount());
         GEODE_MAX.set(GasProperties.geodeMaxAmount());
         EMISSION_ENABLED.set(GasProperties.emissionEnabled());
         EMISSION_INTERVAL.set(GasProperties.emissionInterval());
         EMISSION_SAMPLES.set(GasProperties.emissionSamples());
         CHUNK_GAS_CAP.set(GasProperties.chunkGasCap());
         AUTO_IGNITION_HEAT.set(GasProperties.autoIgnitionHeat());
         HEAT_COOLING_SHIFT.set(GasProperties.heatCoolingShift());
         MAX_FELT_HEAT.set(GasProperties.maxFeltHeat());
         DAY_SWING.set(clean(GasProperties.daySwing()));
         DAY_VARIATION.set(clean(GasProperties.dayVariation()));
         SHADE_COOLING.set(clean(GasProperties.shadeCooling()));
         WIND_STRENGTH.set(clean(GasProperties.windStrength()));
         ASPHYXIA_MIN.set(GasProperties.asphyxiaMinPercent());
         NAUSEA_MIN.set(GasProperties.nauseaMinPercent());
         VOLATILITY.set(GasProperties.volatility());
         EXPLOSION_THRESHOLD.set(GasProperties.explosionThreshold());
         SPEC.save();
      }
   }
}
