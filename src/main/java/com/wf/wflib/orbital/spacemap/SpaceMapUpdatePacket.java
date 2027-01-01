package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.platform.net.Bufs;
import io.netty.buffer.ByteBuf;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.List;

/**
 * Server -> viewer. {@code opened}: first of a subscription, opens the screen; {@code closed}: the server ended it.
 *
 * @param linked  false => no uplink: the delta emptied the map
 * @param station opened at a ground station
 */
public record SpaceMapUpdatePacket(boolean opened, boolean closed, boolean linked, boolean station, long netId,
                                   MapDelta delta, List<Line> lines) implements CustomPacketPayload {

    /** One console line; {@code satId} 0 = no satellite. */
    public record Line(long satId, String text) {
    }

    public static final Type<SpaceMapUpdatePacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "space_map_update"));

    public static final StreamCodec<FriendlyByteBuf, SpaceMapUpdatePacket> STREAM_CODEC = StreamCodec.of(
            (buf, p) -> {
                ByteBuf raw = buf;
                raw.writeBoolean(p.opened);
                raw.writeBoolean(p.closed);
                raw.writeBoolean(p.linked);
                raw.writeBoolean(p.station);
                raw.writeLong(p.netId);
                p.delta.write(buf);
                Bufs.writeList(buf, p.lines, (b, line) -> {
                    ((ByteBuf) b).writeLong(line.satId);
                    b.writeUtf(line.text, 512);
                });
            },
            buf -> new SpaceMapUpdatePacket(buf.readBoolean(), buf.readBoolean(), buf.readBoolean(), buf.readBoolean(),
                    buf.readLong(), MapDelta.read(buf),
                    Bufs.readList(buf, b -> new Line(b.readLong(), b.readUtf(512)))));

    @Override
    public Type<SpaceMapUpdatePacket> type() {
        return TYPE;
    }
}
