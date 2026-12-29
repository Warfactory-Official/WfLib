package com.wf.wflib.gas.api;

import java.util.List;

public record GasReading(List<GasReading.Gas> gases, float pressure, int celsius) {
   public static final int AMBIENT_CELSIUS = 20;
   public static final GasReading CLEAN = new GasReading(List.of(), 1.0F, 20);

   public boolean isClean() {
      return this.gases.isEmpty();
   }

   public float fractionOf(GasBehavior behavior) {
      for (GasReading.Gas gas : this.gases) {
         if (gas.behavior() == behavior) {
            return gas.fraction();
         }
      }

      return 0.0F;
   }

   public record Gas(int id, String name, GasBehavior behavior, float fraction, int celsius) {
   }
}
