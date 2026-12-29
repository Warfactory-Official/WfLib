package com.wf.wflib.gas.world;

import com.wf.wflib.gas.api.GasAir;
import com.wf.wflib.gas.api.GasClimate;
import com.wf.wflib.gas.api.GasWhen;
import com.wf.wflib.gas.rules.GasProperties;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

public final class DayClimate implements GasClimate {
   public static final long DAY = 24000L;
   public static final long WARMEST = 9000L;
   private static final long COLDEST = 23000L;
   private static final float SNOW = 0.15F;
   private static final float CELSIUS_PER_UNIT = 25.0F;
   private static final float HOTTEST_MEAN = 30.0F;
   private static final int COOLING_HEIGHT = 80;
   private static final float COOLING_PER_BLOCK = 0.03F;
   private static final float NEW_DAY = 6000.0F;
   private static final double COLDEST_NIGHT = 1.4;
   private static final float USUAL_VARIATION = 5.0F;
   private static volatile DayClimate.Edit edit = new DayClimate.Edit(null, null, null);

   public static void use(List<DayClimate.Edit> edits) {
      Float swing = null;
      Float shade = null;
      Float variation = null;

      for (DayClimate.Edit next : edits) {
         swing = next.daySwing() == null ? swing : next.daySwing();
         shade = next.shadeCooling() == null ? shade : next.shadeCooling();
         variation = next.dayVariation() == null ? variation : next.dayVariation();
      }

      edit = new DayClimate.Edit(swing, shade, variation);
   }

   static float daySwing() {
      Float edited = edit.daySwing();
      return edited == null ? GasProperties.daySwing() : edited;
   }

   static float dayVariation() {
      Float edited = edit.dayVariation();
      return edited == null ? GasProperties.dayVariation() : edited;
   }

   static float cold(long worldSeed, long dayTime) {
      long day = GasWhen.day(dayTime);
      float t = Math.min(1.0F, (float)Math.floorMod(dayTime - 9000L, 24000L) / 6000.0F);
      return Mth.lerp(t * t * (3.0F - 2.0F * t), drawCold(worldSeed, day - 1L), drawCold(worldSeed, day));
   }

   private static float drawCold(long worldSeed, long day) {
      return (float)(GasWhen.random(worldSeed, day, "cold") + GasWhen.random(worldSeed, day, "colder") - 1.0);
   }

   static float swing(float cold) {
      return daySwing() * (float)Math.pow(1.4, cold * Math.min(1.0F, dayVariation() / 5.0F));
   }

   private static float shadeCooling() {
      Float edited = edit.shadeCooling();
      return edited == null ? GasProperties.shadeCooling() : edited;
   }

   @Override
   public GasAir at(Level level, BlockPos pos, float sky) {
      Biome biome = (Biome)level.getBiome(pos).value();
      boolean changes = level.dimensionType().hasSkyLight() && !level.dimensionType().hasFixedTime();
      float cold = changes && level instanceof ServerLevel server ? cold(server.getSeed(), level.getDayTime()) : 0.0F;
      float mean = dayMean(biome.getBaseTemperature(), pos.getY()) - Math.min(1.0F, 2.0F * sky) * dayVariation() * cold;
      float swing = !changes ? 0.0F : (biome.hasPrecipitation() ? swing(cold) : 2.0F * swing(cold));
      return new GasAir(mean + (changes ? change(swing * wave(level.getDayTime()), sky) : 0.0F), mean);
   }

   static float change(float open, float sky) {
      return Math.min(1.0F, 2.0F * sky) * (open - (sky < 1.0F ? shadeCooling() : 0.0F));
   }

   static float dayMean(float biomeTemperature, int y) {
      return Math.min(30.0F, (biomeTemperature - 0.15F) * 25.0F) - Math.max(0, y - 80) * 0.03F;
   }

   static float wave(long dayTime) {
      long sinceWarmest = Math.floorMod(dayTime - 9000L, 24000L);
      long cooling = 14000L;
      if (sinceWarmest < cooling) {
         return (float)Math.cos(Math.PI * sinceWarmest / cooling);
      }

      float toWarmest = (float)(24000L - sinceWarmest) / (float)(24000L - cooling);
      return 1.0F - 2.0F * toWarmest * toWarmest;
   }

   public record Edit(Float daySwing, Float shadeCooling, Float dayVariation) {
   }
}
