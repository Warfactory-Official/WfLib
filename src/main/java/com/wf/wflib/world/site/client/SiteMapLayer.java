package com.wf.wflib.world.site.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.map.api.client.MapPoint;
import com.wf.wflib.map.api.client.MapShape;
import com.wf.wflib.map.api.client.MapStyle;
import com.wf.wflib.map.api.client.WFMaps;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.world.site.ResourceSite;
import com.wf.wflib.world.site.SitesPacket;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.ArrayList;
import java.util.List;

/** Resource sites on every map host: icon and faint area; names only zoomed in. */
public final class SiteMapLayer {

    private static final String LAYER = "wflib:resource_sites";
    private static final String GROUP = "WF Resource Sites";
    private static final String GROUP_UNKNOWN = "WF Resource Sites (unknown)";
    private static final ResourceLocation ICON = Ids.of(WFLib.MODID, "textures/map/resource_site.png");
    private static final int CIRCLE_POINTS = 24;
    private static final float SIZE = 9;
    /** Blocks per GUI px past which names / areas are left off. */
    private static final double NAMES_UP_TO = 4;
    private static final double AREAS_UP_TO = 32;
    /** Surface unknown: hosts only need a plausible height. */
    private static final int Y = 64;
    private static final int UNKNOWN_EDGE = 0xB0B0B0;

    private SiteMapLayer() {}

    public static void accept(SitesPacket packet) {
        List<MapShape> shapes = new ArrayList<>(packet.sites().size() * 3);
        for (SitesPacket.Entry site : packet.sites()) {
            add(shapes, site);
        }
        WFMaps.publish(LAYER, Level.OVERWORLD, shapes);
    }

    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        WFMaps.clear(LAYER);
    }

    private static void add(List<MapShape> shapes, SitesPacket.Entry site) {
        int colour = colour(site.target());
        String group = site.known() ? GROUP : GROUP_UNKNOWN;
        String name = ResourceSite.name(site.target()).getString();
        if (!site.known()) {
            name = "? " + name;
        }
        String title = String.format("%s%n%s%n%d %d, radius %d", name,
                site.known() ? "Known site" : "Unknown site (operators only)", site.x(), site.z(), site.radius());
        MapPoint centre = new MapPoint(site.x(), site.z());
        int edge = site.known() ? colour : UNKNOWN_EDGE;
        shapes.add(new MapShape.Area(circle(site), Y,
                new MapStyle(edge, 0.45f, 1.0f, colour, site.known() ? 0.08f : 0.0f),
                new MapShape.Look(group, title, "", 1, colour, false, 0.0, AREAS_UP_TO, null)));
        float opacity = site.known() ? 1.0f : 0.55f;
        shapes.add(new MapShape.Icon(centre, Y, ICON, 16, SIZE, 0, colour, opacity,
                MapShape.Look.of(group, 2).title(title)));
        shapes.add(new MapShape.Icon(centre, Y, ICON, 16, SIZE, 0, colour, opacity,
                new MapShape.Look(group, title, name, 3, colour, true, 0.0, NAMES_UP_TO, null)));
    }

    /** Stable per resource; bright enough on terrain. */
    static int colour(String target) {
        float hue = (target.hashCode() * 0x9E3779B9 >>> 8) / (float) (1 << 24);
        return Mth.hsvToRgb(hue, 0.65f, 1.0f);
    }

    private static List<MapPoint> circle(SitesPacket.Entry site) {
        List<MapPoint> points = new ArrayList<>(CIRCLE_POINTS);
        for (int i = 0; i < CIRCLE_POINTS; i++) {
            double angle = -2.0 * Math.PI * i / CIRCLE_POINTS;
            points.add(new MapPoint(site.x() + site.radius() * Math.cos(angle),
                    site.z() + site.radius() * Math.sin(angle)));
        }
        return points;
    }
}
