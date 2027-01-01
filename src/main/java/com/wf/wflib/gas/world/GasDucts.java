package com.wf.wflib.gas.world;

import com.wf.wflib.gas.api.GasDuct;
import com.wf.wflib.gas.api.VolatileApi;
import com.wf.wflib.gas.sim.GasWorld;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

final class GasDucts {
   static final int NOT_A_DUCT = -1;
   private static final int UNKNOWN = -2;
   private static final int ALL_SIDES = 63;
   private static final Map<BlockState, Integer> KNOWN = new ConcurrentHashMap<>();

   private GasDucts() {
   }

   static void forgetKnown() {
      KNOWN.clear();
   }

   static int kind(BlockState state) {
      if (VolatileApi.ducts().isEmpty()) {
         return -1;
      }

      Integer known = KNOWN.get(state);
      if (known == null) {
         known = find(state);
         KNOWN.put(state, known);
      }

      return known;
   }

   private static int find(BlockState state) {
      List<GasDuct> ducts = VolatileApi.ducts().stream().filter(duct -> duct.blocks().has(state)).toList();
      if (!ducts.isEmpty() && state.getFluidState().isEmpty()) {
         int sides = 0;

         for (Direction side : Direction.values()) {
            if (ducts.stream().anyMatch(duct -> duct.isOpen(state, side))) {
               sides |= 1 << side.ordinal();
            }
         }

         return sides == 0 ? 2 : (sides == 63 ? 0 : GasWorld.duct(sides));
      } else {
         return -1;
      }
   }
}
