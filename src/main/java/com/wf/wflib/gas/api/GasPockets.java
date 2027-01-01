package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.IdList;
import javax.annotation.Nullable;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;

public record GasPockets(
   int sealed,
   int open,
   int minY,
   int maxY,
   IdList biomes,
   @Nullable GasPockets.Range radius,
   @Nullable GasPockets.Range pressure,
   @Nullable GasPockets.Range volume
) {
   public static final GasPockets NONE = of(0, 0);

   public static GasPockets of(int sealed, int open) {
      return new GasPockets(sealed, open, Integer.MIN_VALUE, Integer.MAX_VALUE, IdList.ANY, null, null, null);
   }

   public GasPockets weights(int sealed, int open) {
      return new GasPockets(sealed, open, this.minY, this.maxY, this.biomes, this.radius, this.pressure, this.volume);
   }

   public GasPockets minY(int y) {
      return new GasPockets(this.sealed, this.open, y, this.maxY, this.biomes, this.radius, this.pressure, this.volume);
   }

   public GasPockets maxY(int y) {
      return new GasPockets(this.sealed, this.open, this.minY, y, this.biomes, this.radius, this.pressure, this.volume);
   }

   public GasPockets biomes(String... biomes) {
      return this.biomes(IdList.of(biomes));
   }

   GasPockets biomes(IdList biomes) {
      return new GasPockets(this.sealed, this.open, this.minY, this.maxY, biomes, this.radius, this.pressure, this.volume);
   }

   public GasPockets radius(int min, int max) {
      return this.radius(new GasPockets.Range(min, max));
   }

   GasPockets radius(GasPockets.Range radius) {
      return new GasPockets(this.sealed, this.open, this.minY, this.maxY, this.biomes, radius, this.pressure, this.volume);
   }

   public GasPockets pressure(int min, int max) {
      return this.pressure(new GasPockets.Range(min, max));
   }

   GasPockets pressure(GasPockets.Range pressure) {
      return new GasPockets(this.sealed, this.open, this.minY, this.maxY, this.biomes, this.radius, pressure, this.volume);
   }

   public GasPockets volume(int min, int max) {
      return this.volume(new GasPockets.Range(min, max));
   }

   GasPockets volume(GasPockets.Range volume) {
      return new GasPockets(this.sealed, this.open, this.minY, this.maxY, this.biomes, this.radius, this.pressure, volume);
   }

   public int weight(boolean isSealed, int y, Holder<Biome> biome) {
      int weight = isSealed ? this.sealed : this.open;
      return weight <= 0 || y < this.minY || y > this.maxY || this.biomes != IdList.ANY && !this.biomes.has(biome, Registries.BIOME) ? 0 : weight;
   }

   public record Range(int min, int max) {
      public Range(int min, int max) {
         if (min >= 1 && max >= min) {
            this.min = min;
            this.max = max;
         } else {
            throw new IllegalArgumentException("A range goes from the smaller to the larger, from 1 up: " + min + ", " + max);
         }
      }

      public int pick(RandomSource random) {
         return this.min + random.nextInt(this.max - this.min + 1);
      }
   }
}
