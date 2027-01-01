package com.wf.wflib.gas.rules;

import com.wf.wflib.platform.world.Levels;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.gas.sim.GasTable;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

public class GasIgnitionEvents {
   public static void tick(ServerLevel level) {
      if (Levels.time(level) % GasProperties.tickInterval() == 0L) {
         List<Entity> burning = new ArrayList<>();

         for (Entity entity : level.getAllEntities()) {
            if (entity.isOnFire()) {
               burning.add(entity);
            }
         }

         if (!burning.isEmpty()) {
            GasStore store = GasStore.of(level);
            int range = Math.max(1, GasProperties.volatility());

            for (Entity entity : burning) {
               if (!entity.isRemoved()) {
                  AABB box = entity.getBoundingBox().inflate(range);

                  for (BlockPos pos : BlockPos.betweenClosed(
                     Mth.floor(box.minX),
                     Mth.floor(box.minY),
                     Mth.floor(box.minZ),
                     Mth.floor(box.maxX),
                     Mth.floor(box.maxY),
                     Mth.floor(box.maxZ)
                  )) {
                     int gas = store.grid.gasAt(pos.getX(), pos.getY(), pos.getZ());
                     if (gas != 0 && GasTable.behavior(gas).flammable() && store.sim.igniteAt(pos.getX(), pos.getY(), pos.getZ())) {
                        break;
                     }
                  }
               }
            }
         }
      }
   }

   private GasIgnitionEvents() {
   }
}
