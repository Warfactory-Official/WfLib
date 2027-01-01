package com.wf.wflib.gas.sim;


import java.util.Arrays;
import java.util.BitSet;

public final class GasSection {
   public static final byte BURNING = 1;
   public static final int MAX_HEAT = 3000;
   public final int sx;
   public final int sy;
   public final int sz;
   public int count;
   public short[] index = new short[16];
   public short[] gas = new short[16];
   public int[] amount = new int[16];
   public int[] pending = new int[16];
   public short[] heat = new short[16];
   public long[] pendingHeat = new long[16];
   public byte[] streak = new byte[16];
   public byte[] flags = new byte[16];
   public byte[] shown = new byte[16];
   public int[] born = new int[16];
   /** Grid tick the gas is gone at; 0 never. Travels with the gas. */
   public int[] expires = new int[16];
   public short[] next = new short[16];
   private final short[] firstOf = new short[4096];
   public final BitSet dirty = new BitSet(4096);
   public boolean queued;
   public int leakSoundTick = -1073741824;
   public boolean decompressed;
   public int burstTick = -1073741824;
   double driftX;
   double driftZ;
   int downwind;
   private short[] ducts;

   public GasSection(int sx, int sy, int sz) {
      this.sx = sx;
      this.sy = sy;
      this.sz = sz;
      Arrays.fill(this.firstOf, (short)-1);
   }

   /** Detached copy for readers off the owner thread. */
   GasSection copy() {
      GasSection copy = new GasSection(this.sx, this.sy, this.sz);
      copy.count = this.count;
      copy.index = this.index.clone();
      copy.gas = this.gas.clone();
      copy.amount = this.amount.clone();
      copy.pending = this.pending.clone();
      copy.heat = this.heat.clone();
      copy.pendingHeat = this.pendingHeat.clone();
      copy.streak = this.streak.clone();
      copy.flags = this.flags.clone();
      copy.shown = this.shown.clone();
      copy.born = this.born.clone();
      copy.expires = this.expires.clone();
      copy.next = this.next.clone();
      System.arraycopy(this.firstOf, 0, copy.firstOf, 0, this.firstOf.length);
      copy.ducts = this.ducts == null ? null : this.ducts.clone();
      return copy;
   }

   public static int index(int x, int y, int z) {
      return (y & 15) << 8 | (z & 15) << 4 | x & 15;
   }

   public int slot(int x, int y, int z) {
      return this.firstOf[index(x, y, z)];
   }

   public int slotAt(int index) {
      return this.firstOf[index];
   }

   public int slotOf(int cell, int gasId) {
      for (int s = this.firstOf[cell]; s >= 0; s = this.next[s]) {
         if (this.gas[s] == gasId) {
            return s;
         }
      }

      return -1;
   }

   boolean setKind(int cell, int kind) {
      boolean duct = GasWorld.isDuct(kind);
      if (duct && this.ducts == null) {
         this.ducts = new short[4096];
      }

      if (this.ducts == null) {
         return false;
      }

      boolean changed = duct != this.isDuct(cell);
      this.ducts[cell] = (short)(duct ? kind : 0);
      return changed;
   }

   public boolean isDuct(int cell) {
      return this.ducts != null && this.ducts[cell] != 0;
   }

   boolean opens(int cell, int dir) {
      return this.ducts == null || GasWorld.opens(this.ducts[cell], dir);
   }

   long energy(int s) {
      return (long)(this.amount[s] + Math.min(0, this.pending[s])) * this.heat[s] + this.pendingHeat[s];
   }

   /** Merging keeps the later end; permanent gas stays permanent. */
   void merge(int slot, int expiry) {
      if (this.expires[slot] != 0) {
         this.expires[slot] = expiry == 0 ? 0 : Math.max(this.expires[slot], expiry);
      }
   }

   int add(int cell, int gasId, int volume, byte level, int tick) {
      if (this.count == this.index.length) {
         int size = this.count * 2;
         this.index = Arrays.copyOf(this.index, size);
         this.gas = Arrays.copyOf(this.gas, size);
         this.amount = Arrays.copyOf(this.amount, size);
         this.pending = Arrays.copyOf(this.pending, size);
         this.heat = Arrays.copyOf(this.heat, size);
         this.pendingHeat = Arrays.copyOf(this.pendingHeat, size);
         this.streak = Arrays.copyOf(this.streak, size);
         this.flags = Arrays.copyOf(this.flags, size);
         this.shown = Arrays.copyOf(this.shown, size);
         this.born = Arrays.copyOf(this.born, size);
         this.expires = Arrays.copyOf(this.expires, size);
         this.next = Arrays.copyOf(this.next, size);
      }

      int slot = this.count++;
      this.index[slot] = (short)cell;
      this.gas[slot] = (short)gasId;
      this.amount[slot] = volume;
      this.pending[slot] = 0;
      this.heat[slot] = 0;
      this.pendingHeat[slot] = 0L;
      this.streak[slot] = 0;
      this.flags[slot] = 0;
      this.shown[slot] = level;
      this.born[slot] = tick;
      this.expires[slot] = 0;
      this.next[slot] = this.firstOf[cell];
      this.firstOf[cell] = (short)slot;
      return slot;
   }

   void remove(int slot) {
      this.unlink(slot);
      int last = --this.count;
      if (slot != last) {
         int cell = this.index[last] & '\uffff';
         if (this.firstOf[cell] == last) {
            this.firstOf[cell] = (short)slot;
         } else {
            int s = this.firstOf[cell];

            while (this.next[s] != last) {
               s = this.next[s];
            }

            this.next[s] = (short)slot;
         }

         this.index[slot] = this.index[last];
         this.gas[slot] = this.gas[last];
         this.amount[slot] = this.amount[last];
         this.pending[slot] = this.pending[last];
         this.heat[slot] = this.heat[last];
         this.pendingHeat[slot] = this.pendingHeat[last];
         this.streak[slot] = this.streak[last];
         this.flags[slot] = this.flags[last];
         this.shown[slot] = this.shown[last];
         this.born[slot] = this.born[last];
         this.expires[slot] = this.expires[last];
         this.next[slot] = this.next[last];
      }
   }

   private void unlink(int slot) {
      int cell = this.index[slot] & '\uffff';
      if (this.firstOf[cell] == slot) {
         this.firstOf[cell] = this.next[slot];
      } else {
         int s = this.firstOf[cell];

         while (this.next[s] != slot) {
            s = this.next[s];
         }

         this.next[s] = this.next[slot];
      }
   }
}
