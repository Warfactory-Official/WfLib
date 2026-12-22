package com.wf.wflib.drone;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import com.wf.wflib.drone.api.PdaDrones;
import com.wf.wflib.core.api.PlayerGap;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** Drones app open -> server, polled. */
public record DroneStatusRequestPacket() implements CustomPacketPayload {
    public static final DroneStatusRequestPacket INSTANCE = new DroneStatusRequestPacket();
    public static final Type<DroneStatusRequestPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "pda_drone_request"));
    public static final StreamCodec<FriendlyByteBuf, DroneStatusRequestPacket> STREAM_CODEC =
            StreamCodec.unit(INSTANCE);

    private static final PlayerGap GAP = new PlayerGap(50, 4);

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) {
            ctx.enqueueWork(() -> {
                if (GAP.allow(player)) {
                    PacketDistributor.sendToPlayer(player, new DroneStatusPacket(PdaDrones.status(player)));
                }
            });
        }
    }

    @Override
    public Type<DroneStatusRequestPacket> type() {
        return TYPE;
    }
}
