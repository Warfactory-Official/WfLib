package com.wf.wflib.flag.message;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.flag.client.ServedFlags;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Slice of a PNG, in order. */
public record ServerFlagPart(ResourceLocation id, int index, int total, byte[] data) implements CustomPacketPayload {
    public static final int SIZE = 30_000;
    public static final Type<ServerFlagPart> TYPE = new Type<>(Ids.of(WFLib.MODID, "server_flag_part"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ServerFlagPart> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, ServerFlagPart::id, ByteBufCodecs.VAR_INT, ServerFlagPart::index,
            ByteBufCodecs.VAR_INT, ServerFlagPart::total, ByteBufCodecs.byteArray(SIZE), ServerFlagPart::data, ServerFlagPart::new);

    public static void handle(ServerFlagPart message, IPayloadContext ctx) {
        ServedFlags.receive(message);
    }

    @Override
    public Type<ServerFlagPart> type() {
        return TYPE;
    }
}
