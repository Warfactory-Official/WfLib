package com.wf.wflib.laser;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.joml.Vector3f;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** One tick of beam, world space. {@code rgb}: visible beam colour; {@link #INFRARED} => near-IR (NVG only). */
public record LaserBeamPacket(Vector3f from, Vector3f to, int rgb) implements CustomPacketPayload {
    public static final int INFRARED = -1;
    public static final Type<LaserBeamPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "laser_beam"));
    public static final StreamCodec<FriendlyByteBuf, LaserBeamPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VECTOR3F, LaserBeamPacket::from, ByteBufCodecs.VECTOR3F, LaserBeamPacket::to,
            ByteBufCodecs.INT, LaserBeamPacket::rgb, LaserBeamPacket::new);

    @Override
    public Type<LaserBeamPacket> type() {
        return TYPE;
    }
}
