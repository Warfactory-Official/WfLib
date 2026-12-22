package com.wf.wflib.pda.terminal;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** {@link TerminalCommandPacket} output; {@code err:} prefix = refused. */
public record TerminalReplyPacket(List<String> lines) implements CustomPacketPayload {
    public static final Type<TerminalReplyPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "pda_terminal_reply"));
    public static final StreamCodec<FriendlyByteBuf, TerminalReplyPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(160).apply(ByteBufCodecs.list(256)), TerminalReplyPacket::lines,
            TerminalReplyPacket::new);

    @Override
    public Type<TerminalReplyPacket> type() {
        return TYPE;
    }
}
