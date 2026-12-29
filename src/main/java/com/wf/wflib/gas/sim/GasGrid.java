package com.wf.wflib.gas.sim;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.SectionPos;


import com.wf.wflib.gas.api.GasLook;
import com.wf.wflib.gas.rules.GasProperties;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;

public final class GasGrid {
   private static final int[] DX = new int[]{0, 0, 0, 0, -1, 1};
   private static final int[] DY = new int[]{-1, 1, 0, 0, 0, 0};
   private static final int[] DZ = new int[]{0, 0, -1, 1, 0, 0};
   public final Long2ObjectOpenHashMap<GasGrid.Column> columns = new Long2ObjectOpenHashMap();
   public final List<GasSection> dirtySections = new ArrayList<>();
   public int tick;
   /** Expiry of the gas being written; set around a move or a release. */
   public int expiry;
   double driftX;
   double driftZ;
   GasWorld world;
   private GasSection cached;
   private int cachedX = Integer.MIN_VALUE;
   private int cachedY;
   private int cachedZ;

   public static long columnKey(int cx, int cz) {
      return cx & 4294967295L | (cz & 4294967295L) << 32;
   }

   /** Only this thread writes, and only it uses the lookup cache. */
   private Thread owner;

   public void own(Thread thread) {
      this.owner = thread;
   }

   public boolean owned() {
      return this.owner == null || Thread.currentThread() == this.owner;
   }

   public GasSection section(int x, int y, int z) {
      int sx = x >> 4;
      int sy = y >> 4;
      int sz = z >> 4;
      if (!this.owned()) {
         return this.peek(sx, sy, sz);
      }

      if (sx == this.cachedX && sy == this.cachedY && sz == this.cachedZ) {
         return this.cached;
      }

      GasGrid.Column column = (GasGrid.Column)this.columns.get(columnKey(sx, sz));
      GasSection section = column == null ? null : (GasSection)column.sections.get(sy);
      this.cached = section;
      this.cachedX = sx;
      this.cachedY = sy;
      this.cachedZ = sz;
      return section;
   }

   private void forgetCache() {
      this.cached = null;
      this.cachedX = Integer.MIN_VALUE;
   }

   public int gasAt(int x, int y, int z) {
      GasSection section = this.section(x, y, z);
      if (section == null) {
         return 0;
      }

      int best = section.slot(x, y, z);
      if (best < 0) {
         return 0;
      }

      for (int s = section.next[best]; s >= 0; s = section.next[s]) {
         if (section.amount[s] > section.amount[best]) {
            best = s;
         }
      }

      return section.gas[best];
   }

   /** Non-null => readers off the owner thread see this, never the live maps. */
   private volatile Map<Long, GasSection> published;

   /** Owner: replaces what other threads read with a copy of the present state. */
   public void publish() {
      Map<Long, GasSection> next = new HashMap<>();
      for (Column column : this.columns.values()) {
         for (GasSection section : column.sections.values()) {
            next.put(SectionPos.asLong(section.sx, section.sy, section.sz), section.copy());
         }
      }

      this.published = next;
   }

   /** Safe on any thread. */
   public GasSection peek(int sx, int sy, int sz) {
      Map<Long, GasSection> snapshot = this.published;
      if (snapshot != null && !this.owned()) {
         return snapshot.get(SectionPos.asLong(sx, sy, sz));
      }

      Column column = this.columns.get(columnKey(sx, sz));
      return column == null ? null : column.sections.get(sy);
   }

   public int amountOf(int x, int y, int z, int gasId) {
      GasSection section = this.section(x, y, z);
      if (section == null) {
         return 0;
      }

      int s = section.slotOf(GasSection.index(x, y, z), gasId);
      return s < 0 ? 0 : section.amount[s] + section.pending[s];
   }

   public int cellTotal(int x, int y, int z) {
      GasSection section = this.section(x, y, z);
      if (section == null) {
         return 0;
      }

      int total = 0;

      for (int s = section.slot(x, y, z); s >= 0; s = section.next[s]) {
         total += section.amount[s] + section.pending[s];
      }

      return total;
   }

   public static byte level(int gasId, int amount) {
      GasLook look = GasTable.behavior(gasId).look();
      float full = GasProperties.maxAmount() * (look == null ? 1.0F : look.fullAt());
      return (byte)Math.max(0, Math.min(15, Math.round(amount / full * 15.0F)));
   }

   public boolean add(int x, int y, int z, int gasId, int amount) {
      return this.add(x, y, z, gasId, amount, 0);
   }

   public boolean add(int x, int y, int z, int gasId, int amount, int heat) {
      GasSection section = this.section(x, y, z);
      if (section == null) {
         int sx = x >> 4;
         int sy = y >> 4;
         int sz = z >> 4;
         GasGrid.Column column = (GasGrid.Column)this.columns.computeIfAbsent(columnKey(sx, sz), key -> new GasGrid.Column(sx, sz));
         section = (GasSection)column.sections.get(sy);
         if (section == null) {
            section = new GasSection(sx, sy, sz);
            section.driftX = this.driftX;
            section.driftZ = this.driftZ;
            column.sections.put(sy, section);
         }

         this.forgetCache();
      }

      int cell = GasSection.index(x, y, z);
      if (section.slotOf(cell, gasId) >= 0) {
         return false;
      }

      int slot = section.add(cell, gasId, amount, level(gasId, amount), this.tick);
      section.heat[slot] = (short)heat;
      section.expires[slot] = this.expiry;
      if (this.world != null) {
         section.setKind(cell, this.world.kind(x, y, z));
      }

      this.markDirty(section, cell);
      this.wake(x, y, z);
      this.wakeAround(x, y, z);
      this.markChanged(section);
      return true;
   }

   public void give(int x, int y, int z, int gasId, int amount, int heat) {
      GasSection section = this.section(x, y, z);
      int slot = section == null ? -1 : section.slotOf(GasSection.index(x, y, z), gasId);
      if (slot < 0) {
         this.add(x, y, z, gasId, amount, heat);
      } else {
         section.merge(slot, this.expiry);
         section.pending[slot] = section.pending[slot] + amount;
         section.pendingHeat[slot] = section.pendingHeat[slot] + (long)amount * heat;
         this.wake(x, y, z);
         this.markChanged(section);
      }
   }

   public int take(int x, int y, int z, int gasId, int amount) {
      int total = this.amountOf(x, y, z, gasId);
      int taken = Math.min(amount, total);
      if (taken <= 0) {
         return 0;
      }

      GasSection section = this.section(x, y, z);
      int s = section.slotOf(GasSection.index(x, y, z), gasId);
      long energy = section.energy(s);
      section.pending[s] = section.pending[s] - taken;
      section.pendingHeat[s] = section.pendingHeat[s] + (energy - energy * taken / total - section.energy(s));
      this.wake(x, y, z);
      this.wakeAround(x, y, z);
      this.markChanged(section);
      return taken;
   }

   public int heatOf(int x, int y, int z, int gasId) {
      int total = this.amountOf(x, y, z, gasId);
      if (total <= 0) {
         return 0;
      }

      GasSection section = this.section(x, y, z);
      long energy = section.energy(section.slotOf(GasSection.index(x, y, z), gasId));
      return (int)Math.max(0L, Math.min(3000L, energy / total));
   }

   public void remove(GasSection section, int slot, int x, int y, int z) {
      int cell = section.index[slot] & '\uffff';
      section.remove(slot);
      this.markDirty(section, cell);
      this.wakeAround(x, y, z);
      this.markChanged(section);
      if (section.count == 0) {
         GasGrid.Column column = (GasGrid.Column)this.columns.get(columnKey(section.sx, section.sz));
         if (column != null) {
            column.sections.remove(section.sy);
         }

         this.forgetCache();
      }
   }

   public void markDirty(GasSection section, int cell) {
      section.dirty.set(cell);
      if (!section.queued) {
         section.queued = true;
         this.dirtySections.add(section);
      }
   }

   public void markChanged(GasSection section) {
      GasGrid.Column column = (GasGrid.Column)this.columns.get(columnKey(section.sx, section.sz));
      if (column != null) {
         column.changed = true;
      }
   }

   public void wake(int x, int y, int z) {
      GasSection section = this.section(x, y, z);
      if (section != null) {
         int total = 0;

         for (int s = section.slot(x, y, z); s >= 0; s = section.next[s]) {
            section.streak[s] = 0;
            total += section.amount[s] + section.pending[s];
         }

         if (total > GasProperties.maxAmount()) {
            GasGrid.Column column = (GasGrid.Column)this.columns.get(columnKey(section.sx, section.sz));
            if (column != null) {
               column.pressureActive = true;
            }
         }
      }
   }

   public void wakeAround(int x, int y, int z) {
      for (int d = 0; d < 6; d++) {
         this.wake(x + DX[d], y + DY[d], z + DZ[d]);
      }
   }

   public static final class Column {
      public final int cx;
      public final int cz;
      public final Int2ObjectOpenHashMap<GasSection> sections = new Int2ObjectOpenHashMap();
      public boolean changed;
      public boolean unloading;
      public boolean pressureActive;

      Column(int cx, int cz) {
         this.cx = cx;
         this.cz = cz;
      }
   }
}
