package com.wf.wflib.missile;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.missile.api.MissileEntity;
import com.wf.wflib.missile.api.MissileContent;
import com.wf.wflib.missile.api.SimMissile;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;
import com.wf.wflib.core.api.WFNetwork;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;


public record MissileFlightAudioPacket(UUID id, double x, double y, double z,
                                       float vx, float vy, float vz,
                                       ResourceLocation sound, float range,
                                       float basePitch, float speedPitch) implements CustomPacketPayload {

    /** Ticks between position/audio heartbeats for one missile. */
    public static final int UPDATE_INTERVAL = 3;
    /** Ticks without a heartbeat before the client stops a loop (must exceed {@link #UPDATE_INTERVAL}). */
    public static final int CLIENT_TIMEOUT = 8;

    public static final Type<MissileFlightAudioPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "missile_flight_audio"));

    public static final StreamCodec<RegistryFriendlyByteBuf, MissileFlightAudioPacket> STREAM_CODEC =
            StreamCodec.of(MissileFlightAudioPacket::encode, MissileFlightAudioPacket::decode);

    @Override
    public Type<MissileFlightAudioPacket> type() {
        return TYPE;
    }

    private static void encode(RegistryFriendlyByteBuf buf, MissileFlightAudioPacket p) {
        buf.writeUUID(p.id);
        buf.writeDouble(p.x);
        buf.writeDouble(p.y);
        buf.writeDouble(p.z);
        buf.writeFloat(p.vx);
        buf.writeFloat(p.vy);
        buf.writeFloat(p.vz);
        buf.writeResourceLocation(p.sound);
        buf.writeFloat(p.range);
        buf.writeFloat(p.basePitch);
        buf.writeFloat(p.speedPitch);
    }

    private static MissileFlightAudioPacket decode(RegistryFriendlyByteBuf buf) {
        return new MissileFlightAudioPacket(buf.readUUID(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readFloat(), buf.readFloat(), buf.readFloat(),
                buf.readResourceLocation(), buf.readFloat(), buf.readFloat(), buf.readFloat());
    }

    private MissileFlightAudioPacket seen(Turn t) {
        return t.isNone() ? this : new MissileFlightAudioPacket(id, t.x(x, z), y, t.z(x, z),
                (float) t.directionX(vx, vz), vy, (float) t.directionZ(vx, vz), sound, range, basePitch, speedPitch);
    }

    /** Broadcast a live missile entity's flight audio to players within its range. Server only. */
    public static void broadcastEntity(MissileEntity m) {
        if (m.level().isClientSide) {
            return;
        }
        SoundEvent sound = m.getFlightSound();
        double range = m.getFlightSoundRange();
        Vec3 v = m.getDeltaMovement();
        MissileFlightAudioPacket p = new MissileFlightAudioPacket(m.getUUID(),
                m.getX(), m.getY(), m.getZ(),
                (float) v.x, (float) v.y, (float) v.z,
                sound.getLocation(), (float) range,
                m.getFlightSoundBasePitch(), (float) m.getFlightSoundSpeedPitch());
        WFNetwork.sendToAllSeeing(m.level(), m.getX(), m.getY(), m.getZ(), range, p::seen);
    }

    /** Broadcast an off-world simulated missile's flight audio to players within its range. {@code vel} is
     *  the missile's per-tick velocity (blocks/tick), used for Doppler + engine-rev on the client. */
    public static void broadcastSim(ServerLevel level, SimMissile sm, Vec3 vel) {
        ResourceLocation sound = sm.flightSoundId != null ? sm.flightSoundId : MissileContent.MISSILE_FLIGHT.getId();
        MissileFlightAudioPacket p = new MissileFlightAudioPacket(sm.id,
                sm.pos.x, sm.pos.y, sm.pos.z,
                (float) vel.x, (float) vel.y, (float) vel.z,
                sound, (float) sm.flightSoundRange,
                sm.flightSoundBasePitch, (float) sm.flightSoundSpeedPitch);
        WFNetwork.sendToAllSeeing(level, sm.pos.x, sm.pos.y, sm.pos.z, sm.flightSoundRange, p::seen);
    }
}
