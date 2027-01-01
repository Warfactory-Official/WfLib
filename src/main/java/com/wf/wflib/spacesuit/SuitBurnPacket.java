package com.wf.wflib.spacesuit;

import com.wf.wflib.core.api.PlayerGap;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** Wearer -> server, once a second of flight: seconds of full thrust burned. */
public record SuitBurnPacket(float seconds) implements CustomPacketPayload {
    public static final Type<SuitBurnPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "suit_burn"));
    public static final StreamCodec<ByteBuf, SuitBurnPacket> STREAM_CODEC =
            ByteBufCodecs.FLOAT.map(SuitBurnPacket::new, SuitBurnPacket::seconds);
    private static final PlayerGap GAP = new PlayerGap(900, 2);

    @Override
    public Type<SuitBurnPacket> type() {
        return TYPE;
    }

    void handle(IPayloadContext ctx) {
        ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player && GAP.allow(player)) {
                SuitLife.burned(player, seconds);
            }
        });
    }
}
