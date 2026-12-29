package com.wf.wflib.gas.api;

import com.wf.wflib.gas.client.ClientGasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;

public final class GasClientApi {
   private GasClientApi() {
   }

   public static List<VisibleGas> gasesAt(BlockPos pos) {
      return gasesAt(pos.getX(), pos.getY(), pos.getZ());
   }

   public static Optional<VisibleGas.Hit> nearestGas(BlockPos center, int radius, Predicate<VisibleGas.Hit> condition) {
      VolatileApi.checkRadius(radius);
      return Optional.ofNullable(
         CellSearch.nearest(
            center.getX(),
            center.getY(),
            center.getZ(),
            radius,
            (sx, sy, sz) -> ClientGasGrid.section(sx, sy, sz) != null,
            (x, y, z, distance) -> {
               for (VisibleGas gas : gasesAt(x, y, z)) {
                  VisibleGas.Hit hit = new VisibleGas.Hit(new BlockPos(x, y, z), distance, gas);
                  if (condition.test(hit)) {
                     return hit;
                  }
               }

               return null;
            }
         )
      );
   }

   private static List<VisibleGas> gasesAt(int x, int y, int z) {
      ClientGasGrid.Cells section = ClientGasGrid.section(x >> 4, y >> 4, z >> 4);
      int cell = GasSection.index(x, y, z);
      if (section != null && section.first[cell] != 0) {
         short[] others = (short[])section.others.get(cell);
         if (others == null) {
            return List.of(gas(section.first[cell]));
         }

         List<VisibleGas> gases = new ArrayList<>(1 + others.length);
         gases.add(gas(section.first[cell]));

         for (short other : others) {
            gases.add(gas(other));
         }

         return List.copyOf(gases);
      } else {
         return List.of();
      }
   }

   private static VisibleGas gas(int value) {
      int id = ClientGasGrid.gasOf(value);
      return new VisibleGas(id, GasTable.name(id), GasTable.behavior(id), Math.round(ClientGasGrid.amountOf(value)));
   }
}
