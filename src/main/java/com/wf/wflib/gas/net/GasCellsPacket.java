package com.wf.wflib.gas.net;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;

import com.wf.wflib.gas.client.ClientGasGrid;
import com.wf.wflib.gas.sim.GasSection;
import it.unimi.dsi.fastutil.shorts.ShortArrayList;
import java.util.Arrays;
import net.minecraft.network.FriendlyByteBuf;

public final class GasCellsPacket implements CustomPacketPayload {
   public static final CustomPacketPayload.Type<GasCellsPacket> TYPE =
         new CustomPacketPayload.Type<>(Ids.of(WFLib.MODID, "gas_cells"));
   public static final StreamCodec<FriendlyByteBuf, GasCellsPacket> STREAM_CODEC =
         StreamCodec.of((buffer, packet) -> packet.encode(buffer), GasCellsPacket::decode);

   @Override
   public CustomPacketPayload.Type<GasCellsPacket> type() {
      return TYPE;
   }
   private final int sx;
   private final int sy;
   private final int sz;
   private final short[] cells;
   private final byte[] counts;
   private final short[] values;

   private GasCellsPacket(int sx, int sy, int sz, short[] cells, byte[] counts, short[] values) {
      this.sx = sx;
      this.sy = sy;
      this.sz = sz;
      this.cells = cells;
      this.counts = counts;
      this.values = values;
   }

   private static byte collect(GasSection section, int cell, ShortArrayList values) {
      byte count = 0;

      for (int s = section.isDuct(cell) ? -1 : section.slotAt(cell); s >= 0; s = section.next[s]) {
         values.add((short)(section.gas[s] << 4 | section.shown[s]));
         count++;
      }

      return count;
   }

   public static GasCellsPacket ofDirty(GasSection section) {
      int count = section.dirty.cardinality();
      short[] cells = new short[count];
      byte[] counts = new byte[count];
      ShortArrayList values = new ShortArrayList(count);
      int i = 0;

      for (int cell = section.dirty.nextSetBit(0); cell >= 0; cell = section.dirty.nextSetBit(cell + 1)) {
         cells[i] = (short)cell;
         counts[i] = collect(section, cell, values);
         i++;
      }

      section.dirty.clear();
      return new GasCellsPacket(section.sx, section.sy, section.sz, cells, counts, values.toShortArray());
   }

   public static GasCellsPacket ofWhole(GasSection section) {
      short[] cells = new short[section.count];
      byte[] counts = new byte[section.count];
      ShortArrayList values = new ShortArrayList(section.count);
      int filled = 0;

      for (int i = 0; i < section.count; i++) {
         int cell = section.index[i] & '\uffff';
         if (section.slotAt(cell) == i) {
            cells[filled] = (short)cell;
            counts[filled] = collect(section, cell, values);
            filled++;
         }
      }

      return new GasCellsPacket(section.sx, section.sy, section.sz, Arrays.copyOf(cells, filled), Arrays.copyOf(counts, filled), values.toShortArray());
   }

   public void encode(FriendlyByteBuf buffer) {
      buffer.writeInt(this.sx);
      buffer.writeInt(this.sy);
      buffer.writeInt(this.sz);
      buffer.writeVarInt(this.cells.length);
      int value = 0;

      for (int i = 0; i < this.cells.length; i++) {
         buffer.writeShort(this.cells[i]);
         buffer.writeByte(this.counts[i]);

         for (int v = 0; v < this.counts[i]; v++) {
            buffer.writeShort(this.values[value++]);
         }
      }
   }

   public static GasCellsPacket decode(FriendlyByteBuf buffer) {
      int sx = buffer.readInt();
      int sy = buffer.readInt();
      int sz = buffer.readInt();
      int count = buffer.readVarInt();
      short[] cells = new short[count];
      byte[] counts = new byte[count];
      ShortArrayList values = new ShortArrayList(count);

      for (int i = 0; i < count; i++) {
         cells[i] = buffer.readShort();
         counts[i] = buffer.readByte();

         for (int v = 0; v < counts[i]; v++) {
            values.add(buffer.readShort());
         }
      }

      return new GasCellsPacket(sx, sy, sz, cells, counts, values.toShortArray());
   }

   public void handle(IPayloadContext context) {
      context.enqueueWork(() -> ClientGasGrid.apply(this.sx, this.sy, this.sz, this.cells, this.counts, this.values));
   }
}
