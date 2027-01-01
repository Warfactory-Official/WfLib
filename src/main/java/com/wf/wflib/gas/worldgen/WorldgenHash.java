package com.wf.wflib.gas.worldgen;

public final class WorldgenHash {
   public static long mix64(long z) {
      z = (z ^ z >>> 30) * -4658895280553007687L;
      z = (z ^ z >>> 27) * -7723592293110705685L;
      return z ^ z >>> 31;
   }

   public static float unitFloat(long seed, long key) {
      return (float)(mix64(seed ^ mix64(key)) >>> 40) / 1.6777216E7F;
   }

   private WorldgenHash() {
   }
}
