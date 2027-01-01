package com.wf.wflib.gas.api;

import com.wf.wflib.gas.sim.GasTable;

public record GasStack(GasBehavior gas, int amount, int celsius) {
   public static final GasStack EMPTY = new GasStack(null, 0, 20);

   public GasStack {
      if (amount < 0) {
         throw new IllegalArgumentException("Gas amount cannot be negative: " + amount);
      }
   }

   public static GasStack of(GasBehavior gas, int amount) {
      return new GasStack(gas, amount, 20);
   }

   public static GasStack of(String gas, int amount) {
      GasBehavior behavior = GasTable.find(gas);
      if (behavior == null) {
         throw new IllegalArgumentException("There is no gas \"" + gas + "\"");
      } else {
         return of(behavior, amount);
      }
   }

   public String id() {
      return GasTable.name(GasTable.id(this.gas));
   }

   public GasStack withAmount(int amount) {
      return new GasStack(this.gas, amount, this.celsius);
   }

   public boolean isEmpty() {
      return this.gas == null || this.amount == 0;
   }
}
