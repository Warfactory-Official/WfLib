package com.wf.wflib.gas.api;

import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.bus.api.Event;

public final class GasExposureEvent extends Event implements ICancellableEvent {
   private final LivingEntity entity;
   private final GasReading.Gas gas;

   public GasExposureEvent(LivingEntity entity, GasReading.Gas gas) {
      this.entity = entity;
      this.gas = gas;
   }

   public LivingEntity getEntity() {
      return this.entity;
   }

   public GasBehavior getGas() {
      return this.gas.behavior();
   }

   public String getGasId() {
      return this.gas.name();
   }

   public float getFraction() {
      return this.gas.fraction();
   }

   public int getCelsius() {
      return this.gas.celsius();
   }
}
