package com.wf.wflib.gas.api;


import net.minecraft.core.registries.Registries;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import com.wf.wflib.gas.block.GasBlock;
import com.wf.wflib.gas.block.GasCanisterItem;
import com.wf.wflib.gas.sim.GasTable;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentSkipListMap;
import net.minecraft.world.item.Item.Properties;
import net.neoforged.neoforge.fluids.FluidType;
import net.neoforged.neoforge.registries.RegisterEvent;

public final class GasRegistrar {
   private static final Map<String, RegisteredGas> GASES = new ConcurrentSkipListMap<>();
   private static final Map<String, FluidType> FLUID_TYPES = new HashMap<>();
   private static volatile List<RegisteredGas> all = List.of();

   private GasRegistrar() {
   }

   static RegisteredGas add(String name, GasBehavior behavior, boolean canister) {
      GasTable.register(name, behavior);
      RegisteredGas gas = new RegisteredGas(name, behavior, canister);
      GASES.put(name, gas);
      return gas;
   }

   public static void onRegister(RegisterEvent event) {
      if (!GasTable.isFrozen()) {
         GasFiles.apply();
         GasTable.freeze();
         all = List.copyOf(GASES.values());

         for (RegisteredGas gas : all) {
            if (gas.behavior() instanceof GasType type) {
               type.rememberLaunch();
            }
         }
      }

      event.register(Registries.BLOCK, helper -> all.forEach(gasx -> helper.register(gasx.blockId(), GasBlock.create(gasx.behavior()))));
      event.register(
         Registries.ITEM,
         helper -> all.stream()
            .filter(RegisteredGas::hasCanister)
            .forEach(gasx -> helper.register(gasx.canisterId(), new GasCanisterItem(new Properties(), gasx::block)))
      );
      event.register(
         NeoForgeRegistries.Keys.FLUID_TYPES, helper -> all.stream().filter(RegisteredGas::hasOwnFluid).forEach(gasx -> helper.register(gasx.blockId(), fluidType(gasx)))
      );
      event.register(
         Registries.FLUID, helper -> all.stream().filter(RegisteredGas::hasOwnFluid).forEach(gasx -> helper.register(gasx.blockId(), new GasFluid(fluidType(gasx))))
      );
   }

   private static FluidType fluidType(RegisteredGas gas) {
      return FLUID_TYPES.computeIfAbsent(gas.name(), name -> GasFluid.type(gas));
   }

   static List<RegisteredGas> all() {
      return all;
   }
}
