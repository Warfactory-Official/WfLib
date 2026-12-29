package com.wf.wflib.gas.net;


import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.core.api.WFLib;

import com.wf.wflib.gas.client.GasEdits;
import java.util.Map;
import net.minecraft.network.FriendlyByteBuf;

public record GasEditsPacket(Map<String, String> edits) implements CustomPacketPayload {
   public static final CustomPacketPayload.Type<GasEditsPacket> TYPE =
         new CustomPacketPayload.Type<>(Ids.of(WFLib.MODID, "gas_edits"));
   public static final StreamCodec<FriendlyByteBuf, GasEditsPacket> STREAM_CODEC =
         StreamCodec.of((buffer, packet) -> packet.encode(buffer), GasEditsPacket::decode);

   @Override
   public CustomPacketPayload.Type<GasEditsPacket> type() {
      return TYPE;
   }
   public void encode(FriendlyByteBuf buffer) {
      buffer.writeMap(this.edits, (out, key) -> out.writeUtf(key), (out, value) -> out.writeUtf(value));
   }

   public static GasEditsPacket decode(FriendlyByteBuf buffer) {
      return new GasEditsPacket(buffer.readMap(in -> in.readUtf(), in -> in.readUtf()));
   }

   public void handle(IPayloadContext context) {
      context.enqueueWork(() -> GasEdits.use(this.edits));
   }
}
