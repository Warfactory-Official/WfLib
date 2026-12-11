package com.wf.wflib.colony;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Living glyphid lost a part: the client hides it and throws it as its own ragdoll.
 *
 * @param part {@code GlyphidAnatomy.Part} ordinal
 * @param vx   throw, m/s world
 */
public record GlyphidSeverPacket(int entity, int part, float vx, float vy, float vz, int seed) implements CustomPacketPayload {

    public static final Type<GlyphidSeverPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "glyphid_sever"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GlyphidSeverPacket> STREAM_CODEC =
            StreamCodec.of(GlyphidSeverPacket::encode, GlyphidSeverPacket::decode);

    @Override
    public Type<GlyphidSeverPacket> type() {
        return TYPE;
    }

    private static void encode(RegistryFriendlyByteBuf buf, GlyphidSeverPacket p) {
        buf.writeVarInt(p.entity);
        buf.writeByte(p.part);
        buf.writeFloat(p.vx);
        buf.writeFloat(p.vy);
        buf.writeFloat(p.vz);
        buf.writeInt(p.seed);
    }

    private static GlyphidSeverPacket decode(RegistryFriendlyByteBuf buf) {
        return new GlyphidSeverPacket(buf.readVarInt(), buf.readByte(), buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readInt());
    }
}
