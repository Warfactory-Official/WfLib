package com.wf.wflib.gas.api;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;

public interface GasProtection {
   boolean blocks(LivingEntity var1, GasReading.Gas var2);

   default boolean coversFace(LivingEntity entity) {
      return false;
   }

   default void onBlocked(LivingEntity entity, List<GasReading.Gas> blocked) {
   }
}
