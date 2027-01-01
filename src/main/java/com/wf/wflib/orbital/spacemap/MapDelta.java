package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.platform.net.Bufs;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.FriendlyByteBuf;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Difference between two map snapshots: changed groups of changed entries, and the keys gone. */
public record MapDelta(List<Upsert> upserts, List<MapEntry.Key> removed) {

    /** Null group = unchanged. */
    public record Upsert(MapEntry.Key key, @Nullable MapEntry.Info info, @Nullable MapEntry.Orbit orbit,
                         @Nullable MapEntry.State state, @Nullable List<MapEntry.Verb> verbs) {
    }

    private static final int INFO = 1;
    private static final int ORBIT = 2;
    private static final int STATE = 4;
    private static final int VERBS = 8;

    public boolean isEmpty() {
        return upserts.isEmpty() && removed.isEmpty();
    }

    public static MapDelta between(Map<MapEntry.Key, MapEntry> from, Map<MapEntry.Key, MapEntry> to) {
        List<Upsert> upserts = new ArrayList<>();
        to.forEach((key, now) -> {
            MapEntry was = from.get(key);
            if (was == null) {
                upserts.add(new Upsert(key, now.info(), now.orbit(), now.state(), now.verbs()));
            } else if (!was.equals(now)) {
                upserts.add(new Upsert(key,
                        was.info().equals(now.info()) ? null : now.info(),
                        was.orbit().equals(now.orbit()) ? null : now.orbit(),
                        now.state() == null || now.state().equals(was.state()) ? null : now.state(),
                        was.verbs().equals(now.verbs()) ? null : now.verbs()));
            }
        });
        List<MapEntry.Key> removed = new ArrayList<>();
        for (MapEntry.Key key : from.keySet()) {
            if (!to.containsKey(key)) {
                removed.add(key);
            }
        }
        return new MapDelta(upserts, removed);
    }

    public void applyTo(Map<MapEntry.Key, MapEntry> entries) {
        removed.forEach(entries::remove);
        for (Upsert u : upserts) {
            MapEntry was = entries.get(u.key);
            entries.put(u.key, new MapEntry(
                    u.info != null ? u.info : was.info(),
                    u.orbit != null ? u.orbit : was.orbit(),
                    u.state != null ? u.state : was == null ? null : was.state(),
                    u.verbs != null ? u.verbs : was.verbs()));
        }
    }

    public void write(FriendlyByteBuf buf) {
        ByteBuf raw = buf;
        buf.writeVarInt(upserts.size());
        for (Upsert u : upserts) {
            writeKey(buf, u.key);
            raw.writeByte((u.info != null ? INFO : 0) | (u.orbit != null ? ORBIT : 0)
                    | (u.state != null ? STATE : 0) | (u.verbs != null ? VERBS : 0));
            if (u.info != null) {
                buf.writeUtf(u.info.name());
                buf.writeUtf(u.info.payload());
                raw.writeBoolean(u.info.root());
            }
            if (u.orbit != null) {
                writeOrbit(buf, u.orbit);
            }
            if (u.state != null) {
                writeState(buf, u.state);
            }
            if (u.verbs != null) {
                Bufs.writeList(buf, u.verbs, (b, v) -> {
                    b.writeUtf(v.name());
                    b.writeVarInt(v.arity());
                    ((ByteBuf) b).writeBoolean(v.pure());
                    ((ByteBuf) b).writeBoolean(v.aimed());
                    b.writeUtf(v.describe());
                });
            }
        }
        Bufs.writeList(buf, removed, MapDelta::writeKey);
    }

    public static MapDelta read(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        List<Upsert> upserts = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            MapEntry.Key key = readKey(buf);
            int mask = buf.readByte();
            upserts.add(new Upsert(key,
                    (mask & INFO) != 0 ? new MapEntry.Info(buf.readUtf(), buf.readUtf(), buf.readBoolean()) : null,
                    (mask & ORBIT) != 0 ? readOrbit(buf) : null,
                    (mask & STATE) != 0 ? readState(buf) : null,
                    (mask & VERBS) != 0 ? Bufs.readList(buf,
                            b -> new MapEntry.Verb(b.readUtf(), b.readVarInt(), b.readBoolean(), b.readBoolean(),
                                    b.readUtf())) : null));
        }
        List<MapEntry.Key> removed = Bufs.readList(buf, MapDelta::readKey);
        return new MapDelta(upserts, removed);
    }

    private static void writeKey(FriendlyByteBuf buf, MapEntry.Key key) {
        buf.writeEnum(key.kind());
        ((ByteBuf) buf).writeLong(key.id());
    }

    private static MapEntry.Key readKey(FriendlyByteBuf buf) {
        return new MapEntry.Key(buf.readEnum(MapEntry.Kind.class), buf.readLong());
    }

    private static void writeOrbit(FriendlyByteBuf to, MapEntry.Orbit o) {
        ByteBuf buf = to;
        buf.writeBoolean(o.parked());
        buf.writeDouble(o.parkX());
        buf.writeDouble(o.parkZ());
        to.writeVarLong(o.epoch());
        buf.writeDouble(o.altitude());
        buf.writeDouble(o.trackX());
        buf.writeDouble(o.trackZ());
        buf.writeDouble(o.heading());
        buf.writeDouble(o.phase());
        buf.writeDouble(o.period());
        buf.writeDouble(o.drift());
        to.writeVarLong(o.seen());
    }

    private static MapEntry.Orbit readOrbit(FriendlyByteBuf buf) {
        return new MapEntry.Orbit(buf.readBoolean(), buf.readDouble(), buf.readDouble(), buf.readVarLong(),
                buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readDouble(), buf.readVarLong());
    }

    private static void writeState(FriendlyByteBuf buf, MapEntry.State s) {
        ByteBuf raw = buf;
        raw.writeBoolean(s.contact());
        buf.writeVarInt(s.hops());
        raw.writeBoolean(s.jammed());
        raw.writeBoolean(s.alive());
        buf.writeVarInt(s.fuel());
        buf.writeVarInt(s.fuelCapacity());
        buf.writeVarInt(s.power());
        buf.writeVarInt(s.body());
        buf.writeVarInt(s.solar());
        raw.writeBoolean(s.dish());
        raw.writeBoolean(s.instrument());
        Bufs.writeList(buf, s.lost(), (b, name) -> b.writeUtf(name));
        raw.writeLong(s.threatSecond());
        buf.writeVarInt(s.magazine());
    }

    private static MapEntry.State readState(FriendlyByteBuf buf) {
        return new MapEntry.State(buf.readBoolean(), buf.readVarInt(), buf.readBoolean(), buf.readBoolean(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readBoolean(), Bufs.readList(buf, b -> b.readUtf()),
                buf.readLong(), buf.readVarInt());
    }
}
