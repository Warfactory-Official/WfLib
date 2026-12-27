package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintLimits;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** What a held blueprint contains, for its preview. */
public record BlueprintCodePacket(String hash, byte[] code) implements CustomPacketPayload {

    public static final Type<BlueprintCodePacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "blueprint_code"));
    public static final StreamCodec<FriendlyByteBuf, BlueprintCodePacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.stringUtf8(64), BlueprintCodePacket::hash,
            ByteBufCodecs.byteArray(BlueprintLimits.CEILING.bytes()), BlueprintCodePacket::code,
            BlueprintCodePacket::new);

    @Override
    public Type<BlueprintCodePacket> type() {
        return TYPE;
    }
}
