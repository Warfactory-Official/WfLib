package com.wf.wflib.orbital;

import com.wf.wflib.orbital.spacemap.SpaceMapServer;
import com.wf.wflib.orbital.survey.SurveyRasterData;
import com.wf.wflib.orbital.api.SurveyTile;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.orbital.api.SurveyTilePacket;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.pda.api.Uplink;
import com.wf.wflib.recon.api.ReconMapService;
import net.neoforged.neoforge.network.PacketDistributor;
import com.wf.wflib.platform.ids.Ids;

public record SurveyRequestPacket(long netId, int tileX, int tileZ) implements CustomPacketPayload {

    public static final Type<SurveyRequestPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "survey_request"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SurveyRequestPacket> STREAM_CODEC =
            StreamCodec.of((buf, pkt) -> {
                buf.writeLong(pkt.netId);
                buf.writeVarInt(pkt.tileX);
                buf.writeVarInt(pkt.tileZ);
            }, buf -> new SurveyRequestPacket(buf.readLong(), buf.readVarInt(), buf.readVarInt()));

    @Override
    public Type<SurveyRequestPacket> type() {
        return TYPE;
    }

    public void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player)
                    || !(player.level() instanceof ServerLevel level)) {
                return;
            }
            // Debug survey screen (operators) may name any net; everyone else: own net, uplinked, or on the space map.
            if (!Uplink.allows(player, netId)
                    && !SpaceMapServer.views(player, netId)
                    && !ReconMapService.mayChooseAnyNet(player)) {
                return;
            }
            SurveyTile tile = SurveyRasterData.get(level).existing(netId, tileX, tileZ);
            if (tile == null) {
                return;
            }
            PacketDistributor.sendToPlayer(player,
                    new SurveyTilePacket(netId, tileX, tileZ, tile.stamped(), tile.imaged(),
                            tile.material(), tile.height(), tile.changed()));
        });
    }
}
