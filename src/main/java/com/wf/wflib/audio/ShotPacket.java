package com.wf.wflib.audio;

import com.wf.wflib.audio.api.Report;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.Optional;

/** S2C: one shot of a mounted weapon. {@code owner}: voice key, one per weapon. */
public record ShotPacket(int owner, Optional<SoundSpec> body, Optional<Report> report, double x, double y, double z)
        implements CustomPacketPayload {
    public static final Type<ShotPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "shot"));

    public static final StreamCodec<ByteBuf, ShotPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, ShotPacket::owner,
            ByteBufCodecs.optional(SoundSpec.STREAM_CODEC), ShotPacket::body,
            ByteBufCodecs.optional(Report.STREAM_CODEC), ShotPacket::report,
            ByteBufCodecs.DOUBLE, ShotPacket::x,
            ByteBufCodecs.DOUBLE, ShotPacket::y,
            ByteBufCodecs.DOUBLE, ShotPacket::z,
            ShotPacket::new);

    @Override
    public Type<ShotPacket> type() {
        return TYPE;
    }
}
