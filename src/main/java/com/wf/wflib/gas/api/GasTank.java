package com.wf.wflib.gas.api;

import com.wf.wflib.platform.nbt.Nbt;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.CustomData;

import com.wf.wflib.gas.sim.GasTable;
import it.unimi.dsi.fastutil.ints.Int2IntLinkedOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.ints.Int2IntMap.Entry;
import it.unimi.dsi.fastutil.objects.ObjectBidirectionalIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.item.ItemStack;

public class GasTank implements GasHandler {
   private static final String ITEM_KEY = "GasTank";
   private final int volume;
   private final float maxPressure;
   private final Int2IntLinkedOpenHashMap amounts = new Int2IntLinkedOpenHashMap();
   private double heat;
   private Predicate<GasBehavior> filter = gas -> true;

   public GasTank(int volume, float maxPressure) {
      if (volume > 0 && maxPressure > 0.0F) {
         this.volume = volume;
         this.maxPressure = maxPressure;
      } else {
         throw new IllegalArgumentException("Gas tank needs a positive volume and pressure, got " + volume + " and " + maxPressure);
      }
   }

   public GasTank only(Predicate<GasBehavior> filter) {
      this.filter = filter;
      return this;
   }

   protected void onChanged() {
   }

   @Override
   public List<GasStack> gases() {
      List<GasStack> gases = new ArrayList<>(this.amounts.size());
      ObjectBidirectionalIterator var2 = this.amounts.int2IntEntrySet().iterator();

      while (var2.hasNext()) {
         Entry entry = (Entry)var2.next();
         gases.add(new GasStack(GasTable.behavior(entry.getIntKey()), entry.getIntValue(), this.celsius()));
      }

      return gases;
   }

   @Override
   public int volume() {
      return this.volume;
   }

   @Override
   public int capacity() {
      return (int)Math.min(2.147483647E9, (double)this.volume * this.maxPressure);
   }

   public int celsius() {
      int total = this.total();
      return 20 + (total == 0 ? 0 : (int)Math.round(this.heat / total));
   }

   public void setCelsius(int celsius) {
      this.heat = (double)this.total() * (celsius - 20);
      this.onChanged();
   }

   @Override
   public int total() {
      int total = 0;
      IntIterator var2 = this.amounts.values().iterator();

      while (var2.hasNext()) {
         int amount = (Integer)var2.next();
         total += amount;
      }

      return total;
   }

   @Override
   public int insert(GasStack stack, boolean simulate) {
      int id = stack.isEmpty() ? 0 : GasTable.id(stack.gas());
      if (id != 0 && this.filter.test(stack.gas())) {
         int fits = Math.min(stack.amount(), this.capacity() - this.total());
         if (fits <= 0) {
            return 0;
         }

         if (!simulate) {
            this.amounts.addTo(id, fits);
            this.heat = this.heat + (double)fits * (stack.celsius() - 20);
            this.onChanged();
         }

         return fits;
      } else {
         return 0;
      }
   }

   @Override
   public GasStack extract(GasBehavior gas, int amount, boolean simulate) {
      int id = GasTable.id(gas);
      int inside = this.amounts.get(id);
      int taken = Math.min(amount, inside);
      if (taken <= 0) {
         return GasStack.EMPTY;
      }

      GasStack out = new GasStack(gas, taken, this.celsius());
      if (!simulate) {
         int total = this.total();
         this.heat = this.heat - this.heat * taken / total;
         if (taken == inside) {
            this.amounts.remove(id);
         } else {
            this.amounts.put(id, inside - taken);
         }

         if (this.amounts.isEmpty()) {
            this.heat = 0.0;
         }

         this.onChanged();
      }

      return out;
   }

   public CompoundTag save() {
      ListTag gases = new ListTag();
      ObjectBidirectionalIterator tag = this.amounts.int2IntEntrySet().iterator();

      while (tag.hasNext()) {
         Entry entry = (Entry)tag.next();
         CompoundTag gas = new CompoundTag();
         gas.putString("Gas", GasTable.name(entry.getIntKey()));
         gas.putInt("Amount", entry.getIntValue());
         gases.add(gas);
      }

      CompoundTag tagx = new CompoundTag();
      tagx.put("Gases", gases);
      int total = this.total();
      tagx.putDouble("Celsius", 20.0 + (total == 0 ? 0.0 : this.heat / total));
      return tagx;
   }

   public void load(CompoundTag tag) {
      this.amounts.clear();
      ListTag gases = Nbt.getList(tag, "Gases", 10);

      for (int i = 0; i < gases.size(); i++) {
         CompoundTag gas = Nbt.getCompound(gases, i);
         int id = GasTable.id(Nbt.getString(gas, "Gas"));
         if (id != 0 && Nbt.getInt(gas, "Amount") > 0) {
            this.amounts.addTo(id, Nbt.getInt(gas, "Amount"));
         }
      }

      this.heat = this.total() * (Nbt.getDouble(tag, "Celsius") - 20.0);
   }

   public static GasTank inItem(final ItemStack stack, int volume, float maxPressure) {
      GasTank tank = new GasTank(volume, maxPressure) {
         @Override
         protected void onChanged() {
            if (this.total() == 0) {
               CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> Nbt.remove(tag, ITEM_KEY));
            } else {
               CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.put(ITEM_KEY, this.save()));
            }
         }
      };
      CompoundTag saved = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
      if (saved.contains(ITEM_KEY)) {
         tank.load(saved.getCompound(ITEM_KEY));
      }

      return tank;
   }
}
