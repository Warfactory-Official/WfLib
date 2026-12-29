package com.wf.wflib.world.site;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import java.util.ArrayList;
import java.util.List;

/** The recipient's whole site list; replaces what it held. */
public record SitesPacket(List<Entry> sites) implements CustomPacketPayload {

    public static final Type<SitesPacket> TYPE = new Type<>(Ids.of(WFLib.MODID, "resource_sites"));

    /** {@code known} false only in an operator's packet. */
    public record Entry(int id, String system, String target, int x, int z, int radius, int cells, boolean known) {}

    public static final StreamCodec<FriendlyByteBuf, SitesPacket> CODEC = StreamCodec.of((b, p) -> {
        b.writeVarInt(p.sites.size());
        for (Entry e : p.sites) {
            b.writeVarInt(e.id);
            b.writeUtf(e.system);
            b.writeUtf(e.target);
            b.writeInt(e.x);
            b.writeInt(e.z);
            b.writeVarInt(e.radius);
            b.writeVarInt(e.cells);
            b.writeBoolean(e.known);
        }
    }, b -> {
        int n = b.readVarInt();
        List<Entry> out = new ArrayList<>(Math.min(n, 4096));
        for (int i = 0; i < n; i++) {
            out.add(new Entry(b.readVarInt(), b.readUtf(), b.readUtf(), b.readInt(), b.readInt(), b.readVarInt(),
                    b.readVarInt(), b.readBoolean()));
        }
        return new SitesPacket(out);
    });

    /** {@code operator} false => unknown sites absent. */
    public static SitesPacket of(SiteData data, boolean operator) {
        List<Entry> out = new ArrayList<>();
        for (ResourceSite s : data.sites()) {
            boolean known = data.known(s);
            if (known || operator) {
                out.add(new Entry(s.id(), s.system(), s.target(), s.x(), s.z(), s.radius(), s.cells(), known));
            }
        }
        return new SitesPacket(out);
    }

    @Override
    public Type<SitesPacket> type() {
        return TYPE;
    }
}
