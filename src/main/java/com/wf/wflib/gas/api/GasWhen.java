package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.IdList;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;

public final class GasWhen {
   public static final int VALLEY_RADIUS = 32;
   public static final int MAX_VALLEY_RADIUS = 48;
   static final GasWhen ALWAYS = new GasWhen();
   private float colderThan = Float.POSITIVE_INFINITY;
   private float warmerThan = Float.NEGATIVE_INFINITY;
   private float cooledBy = Float.NEGATIVE_INFINITY;
   private float fullAfter = 2.0F;
   private float maxStrength = 2.0F;
   private DoubleSupplier dayChance = () -> 1.0;
   private float rainBoost = 1.0F;
   private float fromHour;
   private float toHour = 24.0F;
   private float windFrom = Float.POSITIVE_INFINITY;
   private float windTo = Float.POSITIVE_INFINITY;
   private boolean openSky;
   private int minY = Integer.MIN_VALUE;
   private int maxY = Integer.MAX_VALUE;
   private float valleyFrom = Float.POSITIVE_INFINITY;
   private float valleyTo = Float.POSITIVE_INFINITY;
   private int valleyRadius = 32;
   private IdList biomes = IdList.ANY;

   private GasWhen() {
   }

   public static GasWhen always() {
      return ALWAYS;
   }

   private GasWhen with(Consumer<GasWhen> change) {
      GasWhen copy = new GasWhen();
      copy.colderThan = this.colderThan;
      copy.warmerThan = this.warmerThan;
      copy.cooledBy = this.cooledBy;
      copy.fullAfter = this.fullAfter;
      copy.maxStrength = this.maxStrength;
      copy.dayChance = this.dayChance;
      copy.rainBoost = this.rainBoost;
      copy.fromHour = this.fromHour;
      copy.toHour = this.toHour;
      copy.windFrom = this.windFrom;
      copy.windTo = this.windTo;
      copy.openSky = this.openSky;
      copy.minY = this.minY;
      copy.maxY = this.maxY;
      copy.valleyFrom = this.valleyFrom;
      copy.valleyTo = this.valleyTo;
      copy.valleyRadius = this.valleyRadius;
      copy.biomes = this.biomes;
      change.accept(copy);
      return copy;
   }

   public GasWhen colderThan(float celsius) {
      return this.with(when -> when.colderThan = celsius);
   }

   public GasWhen warmerThan(float celsius) {
      return this.with(when -> when.warmerThan = celsius);
   }

   public GasWhen cooledBy(float degrees) {
      return this.with(when -> when.cooledBy = degrees);
   }

   public GasWhen fullAfter(float degrees) {
      if (!(degrees > 0.0F)) {
         throw new IllegalArgumentException("fullAfter must be above 0: " + degrees);
      } else {
         return this.with(when -> when.fullAfter = degrees);
      }
   }

   public GasWhen maxStrength(float times) {
      if (!(times >= 1.0F)) {
         throw new IllegalArgumentException("maxStrength must be 1 or more: " + times);
      } else {
         return this.with(when -> when.maxStrength = times);
      }
   }

   public GasWhen dayChance(float chance) {
      return this.dayChance(() -> chance);
   }

   public GasWhen dayChance(DoubleSupplier chance) {
      return this.with(when -> when.dayChance = chance);
   }

   public GasWhen rainBoost(float times) {
      return this.with(when -> when.rainBoost = times);
   }

   public GasWhen hours(float from, float to) {
      return this.with(when -> {
         when.fromHour = from;
         when.toHour = to;
      });
   }

   public GasWhen wind(float from, float to) {
      if (from >= 0.0F && to >= from) {
         return this.with(when -> {
            when.windFrom = from;
            when.windTo = to;
         });
      } else {
         throw new IllegalArgumentException("wind must go from the weaker to the stronger: " + from + ", " + to);
      }
   }

   public GasWhen openSky() {
      return this.with(when -> when.openSky = true);
   }

   public GasWhen minY(int y) {
      return this.with(when -> when.minY = y);
   }

   public GasWhen maxY(int y) {
      return this.with(when -> when.maxY = y);
   }

   public GasWhen valley(float from, float to) {
      return this.valley(from, to, 32);
   }

   public GasWhen valley(float from, float to, int radius) {
      if (!(from >= 0.0F) || !(to >= from)) {
         throw new IllegalArgumentException("valley must go from the lower to the higher: " + from + ", " + to);
      } else if (radius >= 1 && radius <= 48) {
         return this.with(when -> {
            when.valleyFrom = from;
            when.valleyTo = to;
            when.valleyRadius = radius;
         });
      } else {
         throw new IllegalArgumentException("valley radius must be from 1 to 48: " + radius);
      }
   }

   public GasWhen biomes(String... biomes) {
      return this.biomes(IdList.of(biomes));
   }

   GasWhen biomes(IdList biomes) {
      return this.with(when -> when.biomes = biomes);
   }

   public boolean needsOpenSky() {
      return this.openSky;
   }

   public IdList biomes() {
      return this.biomes;
   }

   public boolean isDay(long worldSeed, long dayTime, String gas) {
      return this.draw(worldSeed, dayTime, gas, false) >= 0.0;
   }

   double draw(long worldSeed, long dayTime, String gas, boolean afterRain) {
      float hour = (float)Math.floorMod(dayTime + 6000L, 24000L) / 1000.0F;
      if (this.fromHour <= this.toHour ? !(hour < this.fromHour) && !(hour > this.toHour) : !(hour < this.fromHour) || !(hour > this.toHour)) {
         double chance = Math.min(1.0, this.dayChance.getAsDouble() * (afterRain ? this.rainBoost : 1.0F));
         double drawn = random(worldSeed, day(dayTime), gas);
         return drawn < chance ? drawn / chance : -1.0;
      } else {
         return -1.0;
      }
   }

   public static long day(long dayTime) {
      return Math.floorDiv(dayTime - 9000L, 24000L);
   }

   public static double random(long worldSeed, long day, String gas) {
      long mixed = worldSeed + day * -7046029254386353131L + gas.hashCode() * -2960836687051489901L;
      mixed = (mixed ^ mixed >>> 30) * -4658895280553007687L;
      mixed = (mixed ^ mixed >>> 27) * -7723592293110705685L;
      return ((mixed ^ mixed >>> 31) >>> 11) * 1.110223E-16F;
   }

   public float strength(float celsius, float cooled) {
      if (!this.readsAir()) {
         return 1.0F;
      }

      float past = Math.min(Math.min(this.colderThan - celsius, celsius - this.warmerThan), cooled - this.cooledBy);
      return Math.max(0.0F, Math.min(this.maxStrength, past / this.fullAfter));
   }

   public float calm(float wind) {
      return fade(wind, this.windFrom, this.windTo);
   }

   public float lowness(float rise) {
      return fade(rise, this.valleyFrom, this.valleyTo);
   }

   private static float fade(float value, float from, float to) {
      return value <= from ? 1.0F : (value >= to ? 0.0F : (to - value) / (to - from));
   }

   public boolean isHeight(int y) {
      return y >= this.minY && y <= this.maxY;
   }

   public boolean readsGround() {
      return this.valleyTo != Float.POSITIVE_INFINITY;
   }

   public int valleyRadius() {
      return this.valleyRadius;
   }

   public boolean readsWind() {
      return this.windTo != Float.POSITIVE_INFINITY;
   }

   public boolean readsAir() {
      return this.colderThan != Float.POSITIVE_INFINITY || this.warmerThan != Float.NEGATIVE_INFINITY || this.cooledBy != Float.NEGATIVE_INFINITY;
   }
}
