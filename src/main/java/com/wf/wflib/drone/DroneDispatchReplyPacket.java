package com.wf.wflib.drone;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** {@link DroneDispatchPacket} outcome; {@code err:} prefix = refused. */
public record DroneDispatchReplyPacket(String line) implements CustomPacketPayload {
    public static final Type<DroneDispatchReplyPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "pda_drone_dispatch_reply"));
    public static final StreamCodec<FriendlyByteBuf, DroneDispatchReplyPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(160), DroneDispatchReplyPacket::line, DroneDispatchReplyPacket::new);

    @Override
    public Type<DroneDispatchReplyPacket> type() {
        return TYPE;
    }
}
