package com.wf.wflib.world.site;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.List;

class SiteDataTest {

    private static final ResourceSite OPEN = new ResourceSite(5, "test:system", "test:open", 10, -20, 40, 3, true);
    private static final ResourceSite HIDDEN = new ResourceSite(6, "test:system", "test:hidden", -10, 20, 8, 1, false);

    private static SiteData data() {
        SiteData data = new SiteData();
        data.sites(List.of(OPEN, HIDDEN));
        return data;
    }

    private static List<Integer> ids(SitesPacket packet) {
        return packet.sites().stream().map(SitesPacket.Entry::id).toList();
    }

    @Test
    void unknownSitesOnlyReachOperators() {
        SiteData data = data();
        assertEquals(List.of(5), ids(SitesPacket.of(data, false)));
        assertEquals(List.of(5, 6), ids(SitesPacket.of(data, true)));
        data.override(OPEN, false);
        data.override(HIDDEN, true);
        assertEquals(List.of(6), ids(SitesPacket.of(data, false)));
        data.override(OPEN, null);
        assertEquals(List.of(5, 6), ids(SitesPacket.of(data, false)));
    }

    @Test
    void sitesAndOverridesSurviveSaving() {
        SiteData data = data();
        data.override(OPEN, false);
        data.override(HIDDEN, true);
        SiteData loaded = SiteData.load(data.save(new CompoundTag(), null), null);
        assertTrue(loaded.scanned());
        assertEquals(data.sites(), loaded.sites());
        assertEquals(List.of(6), ids(SitesPacket.of(loaded, false)));
        loaded.override(OPEN, null);
        assertTrue(loaded.known(OPEN));
        assertTrue(loaded.overridden(HIDDEN));
    }

    @Test
    void packetRoundTrips() {
        SitesPacket sent = SitesPacket.of(data(), true);
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        SitesPacket.CODEC.encode(buffer, sent);
        assertEquals(sent, SitesPacket.CODEC.decode(buffer));
        assertEquals(0, buffer.readableBytes());
    }
}
