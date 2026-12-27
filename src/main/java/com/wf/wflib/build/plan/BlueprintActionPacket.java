package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintLimits;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * A button of the blueprint screen. Sizes are capped by the codec, before anything is copied.
 *
 * @param arg {@link Op#RESIZE}, {@link Op#MOVE}: face ordinal * 2 + (1 = outwards), + {@link #BIG} for {@link #BIG_STEP} blocks at once
 * @param text {@link Op#SCAN}: the name
 * @param code {@link Op#PASTE}: a {@link BlueprintCode}
 */
public record BlueprintActionPacket(InteractionHand hand, Op op, int arg, String text, byte[] code)
        implements CustomPacketPayload {

    public static final int BIG = 12;
    public static final int BIG_STEP = 10;

    public enum Op { SCAN, PASTE, COPY, RESIZE, ERASE, TURN, MOVE, FETCH }

    public static final Type<BlueprintActionPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "blueprint_action"));
    public static final StreamCodec<FriendlyByteBuf, BlueprintActionPacket> STREAM_CODEC = StreamCodec.composite(
            NeoForgeStreamCodecs.enumCodec(InteractionHand.class), BlueprintActionPacket::hand,
            NeoForgeStreamCodecs.enumCodec(Op.class), BlueprintActionPacket::op,
            ByteBufCodecs.VAR_INT, BlueprintActionPacket::arg,
            ByteBufCodecs.stringUtf8(BlueprintCode.MAX_NAME), BlueprintActionPacket::text,
            ByteBufCodecs.byteArray(BlueprintLimits.CEILING.bytes()), BlueprintActionPacket::code,
            BlueprintActionPacket::new);

    public void handle(IPayloadContext ctx) {
        if (ctx.player() instanceof ServerPlayer player) {
            ctx.enqueueWork(() -> BlueprintDesk.act(player, this));
        }
    }

    @Override
    public Type<BlueprintActionPacket> type() {
        return TYPE;
    }
}
