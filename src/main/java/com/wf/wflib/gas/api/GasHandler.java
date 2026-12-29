package com.wf.wflib.gas.api;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

public interface GasHandler {
   List<GasStack> gases();

   int volume();

   int capacity();

   int insert(GasStack var1, boolean var2);

   GasStack extract(GasBehavior var1, int var2, boolean var3);

   default List<GasStack> extract(int amount, boolean simulate) {
      List<GasStack> out = new ArrayList<>();

      for (GasStack share : share(this.gases(), amount)) {
         GasStack taken = this.extract(share.gas(), share.amount(), simulate);
         if (!taken.isEmpty()) {
            out.add(taken);
         }
      }

      return out;
   }

   default int total() {
      long total = 0L;

      for (GasStack stack : this.gases()) {
         total += stack.amount();
      }

      return (int)Math.min(2147483647L, total);
   }

   default float pressure() {
      return (float)this.total() / this.volume();
   }

   static int move(GasHandler from, GasHandler to, int amount) {
      return move(from, to, amount, gas -> true);
   }

   static int move(GasHandler from, GasHandler to, int amount, Predicate<GasBehavior> filter) {
      List<GasStack> wanted = new ArrayList<>();

      for (GasStack stack : from.gases()) {
         if (filter.test(stack.gas()) && to.insert(stack, true) > 0) {
            wanted.add(stack);
         }
      }

      int moved = 0;

      for (GasStack share : share(wanted, amount)) {
         int fits = to.insert(from.extract(share.gas(), share.amount(), true), true);
         if (fits > 0) {
            moved += to.insert(from.extract(share.gas(), fits, false), false);
         }
      }

      return moved;
   }

   private static List<GasStack> share(List<GasStack> gases, int amount) {
      long rest = 0L;

      for (GasStack stack : gases) {
         rest += stack.amount();
      }

      long left = Math.max(0L, Math.min(amount, rest));
      List<GasStack> out = new ArrayList<>(gases.size());

      for (GasStack stack : gases) {
         int part = rest == 0L ? 0 : (int)(left * stack.amount() / rest);
         left -= part;
         rest -= stack.amount();
         if (part > 0) {
            out.add(stack.withAmount(part));
         }
      }

      return out;
   }
}
