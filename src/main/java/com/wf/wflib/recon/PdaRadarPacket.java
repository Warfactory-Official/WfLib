package com.wf.wflib.recon;

import com.wf.wflib.recon.api.PdaRadarSource;
import java.util.List;
import com.wf.wflib.pda.api.Uplink;
import com.wf.wflib.recon.api.ScopeFrame;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.net.Bufs;

/** Radar app picture: {@code frame} null <=> no uplink (or no net). */
public record PdaRadarPacket(boolean hasNet, Uplink.Link link, @Nullable ScopeFrame frame,
                             List<PdaRadarSource.Contact> extras) implements CustomPacketPayload {
    public static final Type<PdaRadarPacket> TYPE =
            new Type<>(Ids.of(WFLib.MODID, "pda_radar"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PdaRadarPacket> STREAM_CODEC =
            StreamCodec.of(PdaRadarPacket::write, PdaRadarPacket::read);

    @Override
    public Type<PdaRadarPacket> type() {
        return TYPE;
    }

    private static void write(RegistryFriendlyByteBuf buf, PdaRadarPacket pkt) {
        buf.writeBoolean(pkt.hasNet);
        buf.writeEnum(pkt.link);
        buf.writeBoolean(pkt.frame != null);
        if (pkt.frame != null) {
            ScopeFrame.STREAM_CODEC.encode(buf, pkt.frame);
        }
        Bufs.writeList(buf, pkt.extras, (b, c) -> {
            b.writeUtf(c.name());
            Bufs.writeFloats(b, c.x(), c.y(), c.z());
        });
    }

    private static PdaRadarPacket read(RegistryFriendlyByteBuf buf) {
        boolean hasNet = buf.readBoolean();
        Uplink.Link link = buf.readEnum(Uplink.Link.class);
        ScopeFrame frame = buf.readBoolean() ? ScopeFrame.STREAM_CODEC.decode(buf) : null;
        return new PdaRadarPacket(hasNet, link, frame, Bufs.readList(buf,
                b -> new PdaRadarSource.Contact(b.readUtf(), b.readFloat(), b.readFloat(), b.readFloat())));
    }
}
