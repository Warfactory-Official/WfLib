package com.wf.wflib.gas.api;


import net.minecraft.core.registries.BuiltInRegistries;

import com.wf.wflib.platform.ids.Ids;
import com.mojang.logging.LogUtils;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

public final class GasFluids {
   private static Map<GasBehavior, Fluid> fluids = Map.of();
   private static Map<Fluid, GasBehavior> gases = Map.of();

   private GasFluids() {
   }

   public static void link() {
      Map<GasBehavior, Fluid> byGas = new IdentityHashMap<>();
      Map<Fluid, GasBehavior> byFluid = new HashMap<>();

      for (RegisteredGas gas : VolatileApi.gases()) {
         String id = gas.behavior().fluid();
         if (id != null && exists(id)) {
            Fluid fluid = BuiltInRegistries.FLUID.get(Ids.parse(id));
            byGas.put(gas.behavior(), fluid);
            GasBehavior first = byFluid.putIfAbsent(fluid, gas.behavior());
            if (first != null) {
               LogUtils.getLogger().warn("Fluid {} already belongs to another gas: {} turns into it, but not back", id, gas.name());
            }
         }
      }

      fluids = byGas;
      gases = byFluid;
   }

   static boolean exists(String id) {
      ResourceLocation name = Ids.tryParse(id);
      return name != null && BuiltInRegistries.FLUID.containsKey(name);
   }

   public static FluidStack toFluid(GasStack stack) {
      Fluid fluid = stack.isEmpty() ? null : fluids.get(stack.gas());
      return fluid == null ? FluidStack.EMPTY : new FluidStack(fluid, stack.amount());
   }

   public static GasStack toGas(FluidStack stack) {
      GasBehavior gas = stack.isEmpty() ? null : gases.get(stack.getFluid());
      return gas == null ? GasStack.EMPTY : GasStack.of(gas, stack.getAmount());
   }

   public static IFluidHandler asFluids(final GasHandler handler) {
      return new IFluidHandler() {
         private List<FluidStack> inside() {
            return handler.gases().stream().map(GasFluids::toFluid).filter(fluid -> !fluid.isEmpty()).toList();
         }

         public int getTanks() {
            return this.inside().size() + 1;
         }

         public FluidStack getFluidInTank(int tank) {
            List<FluidStack> inside = this.inside();
            return tank >= 0 && tank < inside.size() ? inside.get(tank) : FluidStack.EMPTY;
         }

         public int getTankCapacity(int tank) {
            return handler.capacity();
         }

         public boolean isFluidValid(int tank, FluidStack stack) {
            return GasFluids.gases.containsKey(stack.getFluid());
         }

         public int fill(FluidStack stack, FluidAction action) {
            return handler.insert(GasFluids.toGas(stack), action.simulate());
         }

         public FluidStack drain(FluidStack stack, FluidAction action) {
            GasStack wanted = GasFluids.toGas(stack);
            return wanted.isEmpty() ? FluidStack.EMPTY : GasFluids.toFluid(handler.extract(wanted.gas(), wanted.amount(), action.simulate()));
         }

         public FluidStack drain(int amount, FluidAction action) {
            List<FluidStack> inside = this.inside();
            return inside.isEmpty() ? FluidStack.EMPTY : this.drain(inside.get(0).copyWithAmount(amount), action);
         }
      };
   }
}
