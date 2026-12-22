package com.wf.wflib.colony;

import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.core.api.WFLib;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;
import com.wf.wflib.platform.ids.Ids;

/** Server's glyphid pack JSON -> client, on join and {@code /reload}; client parses it as the server did. */
public record GlyphidPackSyncPacket(Map<ResourceLocation, String> plans, Map<ResourceLocation, String> castes)
        implements CustomPacketPayload {

    public static final Type<GlyphidPackSyncPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "glyphid_pack"));

    private static final StreamCodec<ByteBuf, Map<ResourceLocation, String>> FILES =
            ByteBufCodecs.map(HashMap::new, ResourceLocation.STREAM_CODEC, ByteBufCodecs.stringUtf8(1 << 16));

    public static final StreamCodec<ByteBuf, GlyphidPackSyncPacket> STREAM_CODEC = StreamCodec.composite(
            FILES, GlyphidPackSyncPacket::plans, FILES, GlyphidPackSyncPacket::castes, GlyphidPackSyncPacket::new);

    public static GlyphidPackSyncPacket of(GlyphidCastes.Table table) {
        return new GlyphidPackSyncPacket(table.plans(), table.castes());
    }

    @Override
    public Type<GlyphidPackSyncPacket> type() {
        return TYPE;
    }
}
