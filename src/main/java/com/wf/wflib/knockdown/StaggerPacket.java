package com.wf.wflib.knockdown;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.knockdown.client.StaggerClient;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Player {@code id} thrown off balance: unit direction x load.
 *
 * @param shove number the victim answers with ({@link Begun}); viewers: 0
 */
public record StaggerPacket(int id, float x, float z, int shove) implements CustomPacketPayload {
    static final Type<StaggerPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "stagger"));
    static final StreamCodec<FriendlyByteBuf, StaggerPacket> STREAM_CODEC = CustomPacketPayload.codec(
            (p, buf) -> {
                buf.writeVarInt(p.id);
                buf.writeFloat(p.x);
                buf.writeFloat(p.z);
                buf.writeVarInt(p.shove);
            },
            buf -> new StaggerPacket(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readVarInt()));

    @Override
    public Type<StaggerPacket> type() {
        return TYPE;
    }

    static void handle(StaggerPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> StaggerClient.start(packet));
    }

    /** The victim's body starts now; ordered with its moves, so the server's copy of the run starts at the same one. */
    public record Begun(int shove) implements CustomPacketPayload {
        static final Type<Begun> TYPE = new Type<>(Ids.of(WFLib.MODID, "stagger_begun"));
        static final StreamCodec<FriendlyByteBuf, Begun> STREAM_CODEC = CustomPacketPayload.codec(
                (p, buf) -> buf.writeVarInt(p.shove), buf -> new Begun(buf.readVarInt()));

        @Override
        public Type<Begun> type() {
            return TYPE;
        }

        static void handle(Begun packet, IPayloadContext context) {
            context.enqueueWork(() -> KnockdownServer.begun((ServerPlayer) context.player(), packet.shove));
        }
    }
}
