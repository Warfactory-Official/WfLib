package com.wf.wflib.gas.api;

public record GasEvaporation(boolean byCooling, float limit, float windLimit, float seconds) {
   public static GasEvaporation above(float celsius, float seconds) {
      return new GasEvaporation(false, celsius, Float.POSITIVE_INFINITY, seconds);
   }

   public static GasEvaporation whenCooledLessThan(float degrees, float seconds) {
      return new GasEvaporation(true, degrees, Float.POSITIVE_INFINITY, seconds);
   }

   public static GasEvaporation inWindAbove(float speed, float seconds) {
      return new GasEvaporation(false, Float.POSITIVE_INFINITY, speed, seconds);
   }

   public GasEvaporation orInWindAbove(float speed) {
      return new GasEvaporation(this.byCooling, this.limit, speed, this.seconds);
   }

   public float lost(float celsius, float cooledBy, float wind, float elapsed) {
      float over = Math.max(0.0F, this.byCooling ? this.limit - cooledBy : celsius - this.limit) + Math.max(0.0F, wind - this.windLimit);
      return over <= 0.0F ? 0.0F : 1.0F - (float)Math.pow(0.5, over * elapsed / this.seconds);
   }
}
