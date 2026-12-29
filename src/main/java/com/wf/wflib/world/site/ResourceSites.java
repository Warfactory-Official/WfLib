package com.wf.wflib.world.site;

import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.world.WorldSystem;
import com.wf.wflib.world.api.AllocationIndex;
import com.wf.wflib.world.api.AllocationIndexManager;
import com.wf.wflib.world.reveal.MapSnapshot;
import com.wf.wflib.world.site.client.SiteMapLayer;

import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.player.PermissionsChangedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** Server: scans a new world's sites on a background thread and keeps every player's list current. */
public final class ResourceSites {

    public static final ResourceSites INSTANCE = new ResourceSites();
    /** Permission level that sees unknown sites. */
    public static final int OPERATOR = 2;

    /** Per server session. */
    private volatile AtomicBoolean session = new AtomicBoolean();

    private ResourceSites() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("sites-1").optional().playToClient(SitesPacket.TYPE, SitesPacket.CODEC,
                (p, c) -> c.enqueueWork(() -> SiteMapLayer.accept(p)));
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        MinecraftServer server = event.getServer();
        AtomicBoolean stopped = new AtomicBoolean();
        session = stopped;
        if (SiteData.get(server).scanned()) {
            return;
        }
        AllocationIndex index = AllocationIndexManager.get(server.overworld());
        if (index.siteSystems().isEmpty()) {
            return;
        }
        var zone = MapSnapshot.zone(server.registryAccess(),
                PlanetShapes.of(server.overworld().getChunkSource().getGenerator()));
        if (zone.isEmpty()) {
            WorldSystem.LOGGER.warn("resource sites: rules carry 'known' but no zone_distance density function "
                    + "gives the world size; no sites");
            return;
        }
        var z = zone.get();
        int minX = (int) Math.floor(z.x() - z.halfX()) >> 4;
        int minZ = (int) Math.floor(z.z() - z.halfZ()) >> 4;
        int maxX = (int) Math.ceil(z.x() + z.halfX()) >> 4;
        int maxZ = (int) Math.ceil(z.z() + z.halfZ()) >> 4;
        long seed = server.overworld().getSeed();
        Thread worker = new Thread(() -> {
            long started = System.nanoTime();
            List<ResourceSite> found = SiteScan.scan(index, seed, minX, minZ, maxX, maxZ, stopped::get);
            if (found == null) {
                return;
            }
            WorldSystem.LOGGER.info("resource sites: {} ({} known) in {} ms", found.size(),
                    found.stream().filter(ResourceSite::rolled).count(), (System.nanoTime() - started) / 1_000_000L);
            server.execute(() -> {
                if (!stopped.get()) {
                    SiteData.get(server).sites(found);
                    broadcast(server);
                }
            });
        }, WFLib.MODID + "-resource-sites");
        worker.setDaemon(true);
        worker.setPriority(Thread.NORM_PRIORITY - 1);
        worker.setUncaughtExceptionHandler((t, e) -> WorldSystem.LOGGER.error("resource sites: scan failed", e));
        worker.start();
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        session.set(true);
    }

    @SubscribeEvent
    public void onLogin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            send(player, player.hasPermissions(OPERATOR));
        }
    }

    /** Fires before the op list changes => the event's level, not the player's. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public void onPermissions(PermissionsChangedEvent event) {
        boolean now = event.getNewLevel() >= OPERATOR;
        if (event.getEntity() instanceof ServerPlayer player && now != event.getOldLevel() >= OPERATOR) {
            send(player, now);
        }
    }

    public static void broadcast(MinecraftServer server) {
        server.getPlayerList().getPlayers().forEach(p -> send(p, p.hasPermissions(OPERATOR)));
    }

    private static void send(ServerPlayer player, boolean operator) {
        if (player.connection.hasChannel(SitesPacket.TYPE)) {
            PacketDistributor.sendToPlayer(player, SitesPacket.of(SiteData.get(player.server), operator));
        }
    }
}
