package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Client -> server: open the map from the PDA, or close whatever map is open. */
public record SpaceMapRequestPacket(boolean open) implements CustomPacketPayload {
    public static final Type<SpaceMapRequestPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "space_map_request"));
    public static final StreamCodec<FriendlyByteBuf, SpaceMapRequestPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SpaceMapRequestPacket::open, SpaceMapRequestPacket::new);

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) {
            ctx.enqueueWork(() -> {
                if (open) {
                    SpaceMapServer.open(player);
                } else {
                    SpaceMapServer.close(player);
                }
            });
        }
    }

    @Override
    public Type<SpaceMapRequestPacket> type() {
        return TYPE;
    }
}
