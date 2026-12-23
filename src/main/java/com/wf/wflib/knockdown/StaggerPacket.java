package com.wf.wflib.knockdown;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.knockdown.client.StaggerClient;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Thrown off balance along {@code (x, z)}: no control for {@code ticks}. */
public record StaggerPacket(float x, float z, float load, int ticks) implements CustomPacketPayload {
    static final Type<StaggerPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "stagger"));
    static final StreamCodec<FriendlyByteBuf, StaggerPacket> STREAM_CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeFloat(p.x);
                buf.writeFloat(p.z);
                buf.writeFloat(p.load);
                buf.writeVarInt(p.ticks);
            },
            buf -> new StaggerPacket(buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt()));

    @Override
    public Type<StaggerPacket> type() {
        return TYPE;
    }

    static void handle(StaggerPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> StaggerClient.start(packet));
    }
}
