package com.wf.wflib.gas.client;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;
import net.minecraft.core.SectionPos;
import net.neoforged.neoforge.event.level.ChunkEvent;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.api.GasLook;
import com.wf.wflib.gas.sim.GasGrid;
import com.wf.wflib.gas.sim.GasTable;
import com.wf.wflib.gas.sim.GasSection;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;

public final class ClientGasGrid {
   private static final Long2ObjectOpenHashMap<Int2ObjectOpenHashMap<ClientGasGrid.Cells>> COLUMNS = new Long2ObjectOpenHashMap();

   private ClientGasGrid() {
   }

   public static ClientGasGrid.Cells section(int sx, int sy, int sz) {
      Int2ObjectOpenHashMap<ClientGasGrid.Cells> column = (Int2ObjectOpenHashMap<ClientGasGrid.Cells>)COLUMNS.get(GasGrid.columnKey(sx, sz));
      return column == null ? null : (ClientGasGrid.Cells)column.get(sy);
   }

   /** Sections changed since the cloud renderer last looked, as {@code SectionPos} longs. */
   private static final LongLinkedOpenHashSet DIRTY = new LongLinkedOpenHashSet();

   public static LongLinkedOpenHashSet dirty() {
      return DIRTY;
   }

   public static void redraw() {
      COLUMNS.long2ObjectEntrySet().forEach(column -> column.getValue().keySet().forEach(
            sy -> DIRTY.add(SectionPos.asLong((int)column.getLongKey(), sy, (int)(column.getLongKey() >> 32)))));
   }

   public static int cell(int x, int y, int z) {
      ClientGasGrid.Cells section = section(x >> 4, y >> 4, z >> 4);
      return section == null ? 0 : section.first[GasSection.index(x, y, z)];
   }

   public static int gasOf(int cell) {
      return cell >> 4;
   }

   public static int levelOf(int cell) {
      return cell & 15;
   }

   public static float amountOf(int cell) {
      GasLook look = GasTable.behavior(gasOf(cell)).look();
      return look == null ? levelOf(cell) : levelOf(cell) * look.fullAt();
   }

   public static void apply(int sx, int sy, int sz, short[] cells, byte[] counts, short[] values) {
      ClientGasGrid.Cells section = (ClientGasGrid.Cells)((Int2ObjectOpenHashMap)COLUMNS.computeIfAbsent(
            GasGrid.columnKey(sx, sz), key -> new Int2ObjectOpenHashMap()
         ))
         .computeIfAbsent(sy, key -> new ClientGasGrid.Cells());
      int value = 0;

      for (int i = 0; i < cells.length; i++) {
         int cell = cells[i];
         int count = counts[i];
         int strongest = value;

         for (int v = value + 1; v < value + count; v++) {
            if (amountOf(values[v]) > amountOf(values[strongest])) {
               strongest = v;
            }
         }

         section.first[cell] = count == 0 ? 0 : values[strongest];
         if (count <= 1) {
            section.others.remove(cell);
         } else {
            short[] rest = new short[count - 1];
            int filled = 0;

            for (int v = value; v < value + count; v++) {
               if (v != strongest) {
                  rest[filled++] = values[v];
               }
            }

            section.others.put(cell, rest);
         }

         value += count;
      }

      DIRTY.add(SectionPos.asLong(sx, sy, sz));
   }

   @SubscribeEvent
   public static void onChunkLoad(ChunkEvent.Load event) {
      if (event.getLevel().isClientSide() && event.getChunk() instanceof LevelChunk chunk) {
         ChunkPos pos = chunk.getPos();
         Int2ObjectOpenHashMap<ClientGasGrid.Cells> column = (Int2ObjectOpenHashMap<ClientGasGrid.Cells>)COLUMNS.get(
            GasGrid.columnKey(pos.x, pos.z)
         );
         if (column != null) {
            IntIterator var4 = column.keySet().iterator();

            while (var4.hasNext()) {
               int sy = (Integer)var4.next();
               DIRTY.add(SectionPos.asLong(pos.x, sy, pos.z));
            }
         }
      }
   }

   @SubscribeEvent
   public static void onChunkUnload(ChunkEvent.Unload event) {
      if (event.getLevel().isClientSide() && event.getChunk() instanceof LevelChunk chunk) {
         ChunkPos pos = chunk.getPos();
         Int2ObjectOpenHashMap<ClientGasGrid.Cells> column = (Int2ObjectOpenHashMap<ClientGasGrid.Cells>)COLUMNS.remove(GasGrid.columnKey(pos.x, pos.z));
         if (column != null) {
            column.keySet().forEach(sy -> DIRTY.add(SectionPos.asLong(pos.x, sy, pos.z)));
         }
      }
   }

   @SubscribeEvent
   public static void onLevelUnload(net.neoforged.neoforge.event.level.LevelEvent.Unload event) {
      if (event.getLevel().isClientSide()) {
         COLUMNS.clear();
         DIRTY.clear();
      }
   }

   public static final class Cells {
      public final short[] first = new short[4096];
      public final Int2ObjectOpenHashMap<short[]> others = new Int2ObjectOpenHashMap();
   }
}
