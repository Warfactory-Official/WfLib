package com.wf.wflib.grenade;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** S2C flashbang at a point; {@code flash}/{@code deaf} 0..1 already scaled for the receiving player. */
public record FlashPacket(double x, double y, double z, float flash, float deaf) implements CustomPacketPayload {

    public static final Type<FlashPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "flashbang"));

    public static final StreamCodec<ByteBuf, FlashPacket> STREAM_CODEC = StreamCodec.of((b, p) -> {
        b.writeDouble(p.x);
        b.writeDouble(p.y);
        b.writeDouble(p.z);
        b.writeFloat(p.flash);
        b.writeFloat(p.deaf);
    }, b -> new FlashPacket(b.readDouble(), b.readDouble(), b.readDouble(), b.readFloat(), b.readFloat()));

    @Override
    public Type<FlashPacket> type() {
        return TYPE;
    }
}
