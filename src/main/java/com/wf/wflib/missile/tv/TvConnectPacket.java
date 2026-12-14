package com.wf.wflib.missile.tv;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** Operator asks for a round to fly; server picks ({@link TvGuidance#connect}) and answers with a {@link TvLinkPacket}. */
public record TvConnectPacket() implements CustomPacketPayload {

    public static final Type<TvConnectPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "tv_connect"));

    public static final StreamCodec<ByteBuf, TvConnectPacket> STREAM_CODEC = StreamCodec.unit(new TvConnectPacket());

    @Override
    public Type<TvConnectPacket> type() {
        return TYPE;
    }
}
