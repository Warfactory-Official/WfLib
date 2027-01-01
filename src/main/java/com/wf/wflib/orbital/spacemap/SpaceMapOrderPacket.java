package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.core.api.PlayerGap;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.List;

/** Client -> server: one command bus line from the open map, for an own-net satellite. */
public record SpaceMapOrderPacket(long satId, String verb, List<String> args) implements CustomPacketPayload {
    public static final Type<SpaceMapOrderPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "space_map_order"));
    public static final StreamCodec<FriendlyByteBuf, SpaceMapOrderPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_LONG, SpaceMapOrderPacket::satId,
            ByteBufCodecs.stringUtf8(32), SpaceMapOrderPacket::verb,
            ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(8)), SpaceMapOrderPacket::args,
            SpaceMapOrderPacket::new);

    private static final PlayerGap GAP = new PlayerGap(50);

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) {
            ctx.enqueueWork(() -> {
                if (GAP.allow(player)) {
                    SpaceMapServer.order(player, satId, verb, args);
                }
            });
        }
    }

    @Override
    public Type<SpaceMapOrderPacket> type() {
        return TYPE;
    }
}
