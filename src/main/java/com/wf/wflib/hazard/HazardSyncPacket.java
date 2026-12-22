package com.wf.wflib.hazard;

import org.jetbrains.annotations.Nullable;
import net.minecraft.world.entity.LivingEntity;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import com.wf.wflib.hazard.api.LivingHazardProps;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

/** Owner-only hazard state, once a second (NTM HbmPlayerSyncPayload, hazard fields only). */
public record HazardSyncPacket(double radiation, double digamma, double radBuf, int asbestos, int blacklung)
        implements CustomPacketPayload {

    public static final Type<HazardSyncPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "hazard_sync"));
    public static final StreamCodec<ByteBuf, HazardSyncPacket> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.DOUBLE, HazardSyncPacket::radiation,
            ByteBufCodecs.DOUBLE, HazardSyncPacket::digamma,
            ByteBufCodecs.DOUBLE, HazardSyncPacket::radBuf,
            ByteBufCodecs.VAR_INT, HazardSyncPacket::asbestos,
            ByteBufCodecs.VAR_INT, HazardSyncPacket::blacklung,
            HazardSyncPacket::new);

    /** Radiation and digamma through the statics: a {@code RadiationProvider} may own them. */
    public static HazardSyncPacket of(LivingEntity entity, @Nullable LivingHazardProps p) {
        return new HazardSyncPacket(LivingHazardProps.getRadiation(entity), LivingHazardProps.getDigamma(entity),
                LivingHazardProps.getRadBuf(entity), p == null ? 0 : p.asbestos, p == null ? 0 : p.blacklung);
    }

    @Override
    public Type<HazardSyncPacket> type() {
        return TYPE;
    }
}
