package com.wf.wflib.gas.net;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;

import com.wf.wflib.gas.api.GasType;
import com.wf.wflib.gas.client.GasCheckMessage;
import com.wf.wflib.gas.sim.GasTable;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.network.FriendlyByteBuf;

public record GasCheckPacket(Map<String, Integer> gases) implements CustomPacketPayload {
   public static final CustomPacketPayload.Type<GasCheckPacket> TYPE =
         new CustomPacketPayload.Type<>(Ids.of(WFLib.MODID, "gas_check"));
   public static final StreamCodec<FriendlyByteBuf, GasCheckPacket> STREAM_CODEC =
         StreamCodec.of((buffer, packet) -> packet.encode(buffer), GasCheckPacket::decode);

   @Override
   public CustomPacketPayload.Type<GasCheckPacket> type() {
      return TYPE;
   }
   public static GasCheckPacket ours() {
      Map<String, Integer> gases = new TreeMap<>();

      for (int id = 1; id < GasTable.count(); id++) {
         if (GasTable.behavior(id) instanceof GasType type) {
            gases.put(GasTable.name(id), type.fingerprint());
         }
      }

      return new GasCheckPacket(gases);
   }

   public List<String> different(GasCheckPacket other) {
      List<String> names = new ArrayList<>();
      this.gases.forEach((name, fingerprint) -> {
         if (!fingerprint.equals(other.gases.get(name))) {
            names.add(name);
         }
      });
      return names;
   }

   public void encode(FriendlyByteBuf buffer) {
      buffer.writeMap(this.gases, FriendlyByteBuf::writeUtf, FriendlyByteBuf::writeInt);
   }

   public static GasCheckPacket decode(FriendlyByteBuf buffer) {
      return new GasCheckPacket(buffer.readMap(FriendlyByteBuf::readUtf, FriendlyByteBuf::readInt));
   }

   public void handle(IPayloadContext context) {
      context.enqueueWork(() -> {
         List<String> different = this.different(ours());
         if (!different.isEmpty()) {
            GasCheckMessage.show(different);
         }
      });
   }
}
