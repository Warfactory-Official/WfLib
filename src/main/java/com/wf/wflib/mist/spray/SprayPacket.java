package com.wf.wflib.mist.spray;

import com.wf.wflib.core.api.WFLib;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.ids.Ids;

/** One nozzle shot: {@code parcels} = {@code (x, y, z, vx, vy, vz)} per parcel. */
public record SprayPacket(ResourceLocation fluid, @Nullable ResourceLocation jet, int owner, boolean lit,
                          double[] parcels) implements CustomPacketPayload {

    public static final Type<SprayPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "spray"));

    public static final StreamCodec<ByteBuf, SprayPacket> STREAM_CODEC = StreamCodec.of(
            (buf, pkt) -> pkt.write(new FriendlyByteBuf(buf)), buf -> read(new FriendlyByteBuf(buf)));

    private void write(FriendlyByteBuf buf) {
        buf.writeResourceLocation(fluid);
        buf.writeNullable(jet, FriendlyByteBuf::writeResourceLocation);
        buf.writeVarInt(owner);
        buf.writeBoolean(lit);
        buf.writeVarInt(parcels.length / 6);
        for (double d : parcels) {
            buf.writeDouble(d);
        }
    }

    private static SprayPacket read(FriendlyByteBuf buf) {
        ResourceLocation fluid = buf.readResourceLocation();
        ResourceLocation jet = buf.readNullable(FriendlyByteBuf::readResourceLocation);
        int owner = buf.readVarInt();
        boolean lit = buf.readBoolean();
        double[] parcels = new double[buf.readVarInt() * 6];
        for (int i = 0; i < parcels.length; i++) {
            parcels[i] = buf.readDouble();
        }
        return new SprayPacket(fluid, jet, owner, lit, parcels);
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
