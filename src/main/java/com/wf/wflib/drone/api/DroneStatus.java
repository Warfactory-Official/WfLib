package com.wf.wflib.drone.api;

import com.wf.wflib.radio.api.RadioCarrier;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Drones app: the held PDA's linked bodies, in channel order; nearest permitted dispatcher. */
public record DroneStatus(List<Entry> drones, Optional<Pad> pad) {
    /** Above {@link #STREAM_CODEC}: its initialiser loads {@link Pad}, which reads this. */
    private static final StreamCodec<ByteBuf, List<String>> KINDS =
            ByteBufCodecs.stringUtf8(16).apply(ByteBufCodecs.list(16));
    public static final StreamCodec<FriendlyByteBuf, DroneStatus> STREAM_CODEC = StreamCodec.composite(
            Entry.STREAM_CODEC.apply(ByteBufCodecs.list(PdaDrones.CAP)), DroneStatus::drones,
            ByteBufCodecs.optional(Pad.STREAM_CODEC), DroneStatus::pad, DroneStatus::new);

    /** @param offers {@code DroneTask.Kind} ids */
    public record Pad(BlockPos pos, int distance, List<String> offers) {
        public static final StreamCodec<FriendlyByteBuf, Pad> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Pad::pos, ByteBufCodecs.VAR_INT, Pad::distance, KINDS, Pad::offers, Pad::new);
    }

    /**
     * @param feedId 0 = no camera feed
     * @param name callsign; unknown => UUID prefix
     * @param status short state: flight state, ONLINE, ASLEEP, NO LINK, ...
     * @param task current program step label; empty = none
     * @param fuel 0..1
     * @param link 0..1 datalink quality at this distance
     * @param distance blocks from the player; -1 = not loaded (nothing below status)
     * @param refusal empty = CONNECT allowed, else why not
     * @param offers {@code DroneTask.Kind} ids this body flies on its own; empty = manual only
     * @param radio carries a {@code RadioCarrier} set now
     * @param station tuned station; "" = off
     * @param route where it is, then each step still to fly; empty = no program or not loaded
     */
    public record Entry(UUID id, int feedId, String name, String status, String task, float fuel, boolean electric,
                        float link, List<RemoteBody.Cell> cells, List<String> ammo, int distance, String refusal,
                        List<String> offers, boolean radio, String station, List<Vec3> route) {
        private static final StreamCodec<ByteBuf, List<Vec3>> ROUTE = StreamCodec.<ByteBuf, Vec3, Double, Double, Double>composite(
                ByteBufCodecs.DOUBLE, Vec3::x, ByteBufCodecs.DOUBLE, Vec3::y, ByteBufCodecs.DOUBLE, Vec3::z, Vec3::new)
                .apply(ByteBufCodecs.list(DroneTask.MAX_STEPS + 2));
        private static final StreamCodec<FriendlyByteBuf, RemoteBody.Cell> CELL = StreamCodec.composite(
                ByteBufCodecs.stringUtf8(24), RemoteBody.Cell::label, ByteBufCodecs.FLOAT, RemoteBody.Cell::ratio,
                RemoteBody.Cell::new);
        public static final StreamCodec<FriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.of((buf, e) -> {
            buf.writeUUID(e.id);
            buf.writeVarInt(e.feedId);
            buf.writeUtf(e.name, 64);
            buf.writeUtf(e.status, 24);
            buf.writeUtf(e.task, 96);
            buf.writeFloat(e.fuel);
            buf.writeBoolean(e.electric);
            buf.writeFloat(e.link);
            CELL.apply(ByteBufCodecs.list(24)).encode(buf, e.cells);
            ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(8)).encode(buf, e.ammo);
            buf.writeVarInt(e.distance);
            buf.writeUtf(e.refusal, 64);
            KINDS.encode(buf, e.offers);
            buf.writeBoolean(e.radio);
            buf.writeUtf(e.station, RadioCarrier.MAX_STATION);
            ROUTE.encode(buf, e.route);
        }, buf -> new Entry(buf.readUUID(), buf.readVarInt(), buf.readUtf(64), buf.readUtf(24), buf.readUtf(96),
                buf.readFloat(), buf.readBoolean(), buf.readFloat(), CELL.apply(ByteBufCodecs.list(24)).decode(buf),
                ByteBufCodecs.stringUtf8(64).apply(ByteBufCodecs.list(8)).decode(buf), buf.readVarInt(),
                buf.readUtf(64), KINDS.decode(buf), buf.readBoolean(), buf.readUtf(RadioCarrier.MAX_STATION),
                ROUTE.decode(buf)));

        public boolean loaded() {
            return distance >= 0;
        }
    }
}
