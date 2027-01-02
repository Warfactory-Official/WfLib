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

import java.util.List;

/** Flags this server offers; its own pictures follow as {@link ServerFlagPart}s. */
public record ServerFlagList(List<ResourceLocation> ids) implements CustomPacketPayload {
    public static final Type<ServerFlagList> TYPE = new Type<>(Ids.of(WFLib.MODID, "server_flag_list"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ServerFlagList> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC.apply(ByteBufCodecs.list()), ServerFlagList::ids, ServerFlagList::new);

    public static void handle(ServerFlagList message, IPayloadContext ctx) {
        ServedFlags.offer(message.ids);
    }

    @Override
    public Type<ServerFlagList> type() {
        return TYPE;
    }
}
