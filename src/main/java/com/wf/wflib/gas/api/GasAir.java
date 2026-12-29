package com.wf.wflib.gas.api;

public record GasAir(float celsius, float dayMean) {
   public float cooledBy() {
      return this.dayMean - this.celsius;
   }
}
