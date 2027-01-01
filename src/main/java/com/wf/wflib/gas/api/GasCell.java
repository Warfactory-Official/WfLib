package com.wf.wflib.gas.api;

import com.wf.wflib.gas.world.GasStore;

import com.wf.wflib.gas.sim.GasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import com.wf.wflib.gas.sim.GasWorld;
import com.wf.wflib.gas.rules.GasProperties;
import java.util.ArrayList;
import java.util.List;

record GasCell(GasGrid grid, GasStore world, int x, int y, int z, float maxPressure) implements GasHandler {
   boolean isOpen() {
      return GasWorld.holdsGas(this.world.kind(this.x, this.y, this.z));
   }

   @Override
   public List<GasStack> gases() {
      List<GasStack> gases = new ArrayList<>(2);
      GasSection section = this.isOpen() ? this.grid.section(this.x, this.y, this.z) : null;

      for (int s = section == null ? -1 : section.slot(this.x, this.y, this.z); s >= 0; s = section.next[s]) {
         int id = section.gas[s];
         int amount = this.grid.amountOf(this.x, this.y, this.z, id);
         if (amount > 0) {
            gases.add(this.stack(id, amount));
         }
      }

      return gases;
   }

   private GasStack stack(int id, int amount) {
      return new GasStack(GasTable.behavior(id), amount, 20 + this.grid.heatOf(this.x, this.y, this.z, id));
   }

   @Override
   public int volume() {
      return GasProperties.maxAmount();
   }

   @Override
   public int capacity() {
      return (int)Math.min(2.147483647E9, (double)this.volume() * this.maxPressure);
   }

   @Override
   public int insert(GasStack stack, boolean simulate) {
      int id = stack.isEmpty() ? 0 : GasTable.id(stack.gas());
      if (id != 0 && this.isOpen()) {
         int fits = Math.min(stack.amount(), this.capacity() - this.grid.cellTotal(this.x, this.y, this.z)
            - this.world.claimed(this.x, this.y, this.z, 0));
         if (fits <= 0) {
            return 0;
         }

         int heat = Math.max(0, Math.min(3000, stack.celsius() - 20));
         if (simulate) {
            return fits;
         }

         if (this.grid.owned()) {
            this.grid.give(this.x, this.y, this.z, id, fits, heat);
            return fits;
         }

         return this.world.giveLater(this.x, this.y, this.z, id, fits, this.capacity(), heat);
      } else {
         return 0;
      }
   }

   @Override
   public GasStack extract(GasBehavior gas, int amount, boolean simulate) {
      int id = GasTable.id(gas);
      int taken = id != 0 && this.isOpen() ? Math.min(amount, this.grid.amountOf(this.x, this.y, this.z, id)
         - this.world.claimed(this.x, this.y, this.z, id)) : 0;
      if (taken <= 0) {
         return GasStack.EMPTY;
      }

      GasStack out = this.stack(id, taken);
      if (simulate) {
         return out;
      }

      if (this.grid.owned()) {
         this.grid.take(this.x, this.y, this.z, id, taken);
         return out;
      }

      int got = this.world.takeLater(this.x, this.y, this.z, id, taken);
      return got <= 0 ? GasStack.EMPTY : new GasStack(out.gas(), got, out.celsius());
   }
}
