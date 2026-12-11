package com.wf.wflib.colony;

import com.wf.wflib.core.api.WFLib;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Glyphid died: the client turns it into a ragdoll. Velocities m/s, world.
 *
 * @param kick  whole body
 * @param body  struck body ({@code GlyphidSkeleton}), -1 none
 * @param push  extra on {@code body}
 * @param cuts  severed joints, bit per {@code GlyphidSkeleton} joint
 * @param seed  shared spin / gore randomness
 * @param lost  {@code GlyphidAnatomy.Part} bits severed before death; synced entity data may trail this packet
 */
public record GlyphidDeathPacket(int entity, float kickX, float kickY, float kickZ, int body, float pushX, float pushY,
                                 float pushZ, int cuts, int seed, int lost) implements CustomPacketPayload {

    public static final Type<GlyphidDeathPacket> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, "glyphid_death"));

    public static final StreamCodec<RegistryFriendlyByteBuf, GlyphidDeathPacket> STREAM_CODEC =
            StreamCodec.of(GlyphidDeathPacket::encode, GlyphidDeathPacket::decode);

    @Override
    public Type<GlyphidDeathPacket> type() {
        return TYPE;
    }

    private static void encode(RegistryFriendlyByteBuf buf, GlyphidDeathPacket p) {
        buf.writeVarInt(p.entity);
        buf.writeFloat(p.kickX);
        buf.writeFloat(p.kickY);
        buf.writeFloat(p.kickZ);
        buf.writeByte(p.body);
        buf.writeFloat(p.pushX);
        buf.writeFloat(p.pushY);
        buf.writeFloat(p.pushZ);
        buf.writeVarInt(p.cuts);
        buf.writeInt(p.seed);
        buf.writeVarInt(p.lost);
    }

    private static GlyphidDeathPacket decode(RegistryFriendlyByteBuf buf) {
        return new GlyphidDeathPacket(buf.readVarInt(), buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readByte(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readVarInt(), buf.readInt(), buf.readVarInt());
    }
}
