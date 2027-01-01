package com.wf.wflib.orbital.spacemap;

import com.wf.wflib.orbital.OrbitalData;
import com.wf.wflib.platform.world.Levels;
import com.wf.wflib.orbital.api.OrbitElements;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatCondition;
import com.wf.wflib.orbital.api.SatId;
import com.wf.wflib.orbital.api.SatVerb;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.orbital.api.TrackedObject;
import com.wf.wflib.pda.api.Pda;
import com.wf.wflib.pda.api.Uplink;
import com.wf.wflib.recon.api.GridNode;
import com.wf.wflib.recon.api.ReconGrid;
import com.wf.wflib.recon.api.ReconNet;
import com.wf.wflib.recon.api.ReconNetwork;
import com.wf.wflib.recon.api.ReconOwners;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.UUID;

/**
 * Space map viewers, server end. A viewer is subscribed from open to close; every {@link #PERIOD_TICKS} it is sent
 * what changed. No viewers, no work. Visibility: a living satellite round a body (level) shows every satellite
 * there; without one, only the net's own and its stations' catalogue.
 */
public final class SpaceMapServer {
    public static final int PERIOD_TICKS = 10;
    /** Blocks from the ground station a viewer may stand. */
    static final double STATION_REACH = 8;

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    private static final class Session {
        final ServerPlayer player;
        final ResourceKey<Level> dimension;
        final long netId;
        @Nullable
        final BlockPos station;
        Map<MapEntry.Key, MapEntry> sent = Map.of();
        final Map<Long, String> replies = new HashMap<>();
        boolean linked = true;

        Session(ServerPlayer player, long netId, @Nullable BlockPos station) {
            this.player = player;
            this.dimension = player.level().dimension();
            this.netId = netId;
            this.station = station;
        }
    }

    private SpaceMapServer() {
    }

    /** From the PDA: carried, and uplinked. */
    public static boolean open(ServerPlayer player) {
        long net = ReconOwners.netOf(player);
        if (!Pda.carries(player) || !Uplink.allows(player, net)) {
            return false;
        }
        subscribe(new Session(player, net, null));
        return true;
    }

    /** At a ground station: an online root of its network, within reach, and the viewer's to use. */
    public static boolean openAtStation(ServerPlayer player, BlockPos station) {
        OptionalLong net = stationNet((ServerLevel) player.level(), station);
        if (net.isEmpty()) {
            return false;
        }
        Session session = new Session(player, net.getAsLong(), station.immutable());
        if (!allowed(session)) {
            return false;
        }
        subscribe(session);
        return true;
    }

    private static void subscribe(Session session) {
        SESSIONS.put(session.player.getUUID(), session);
        send(session, true);
    }

    public static void close(ServerPlayer player) {
        SESSIONS.remove(player.getUUID());
    }

    public static boolean subscribed(ServerPlayer player) {
        return SESSIONS.containsKey(player.getUUID());
    }

    /**
     * One order from an open map: ownership and the link are checked here, everything else (verb, arity, contact)
     * by the command bus.
     *
     * @return the reply line, or null without a subscription.
     */
    @Nullable
    public static String order(ServerPlayer player, long satId, String verb, List<String> args) {
        Session session = SESSIONS.get(player.getUUID());
        if (session == null) {
            return null;
        }
        ServerLevel level = (ServerLevel) player.level();
        Satellite sat = OrbitalData.get(level).byId(new SatId(satId));
        String reply = !allowed(session) ? "err: no uplink"
                : sat == null || sat.netId() != session.netId ? "err: no link to that satellite"
                : OrbitalNet.commandBy(level, new SatId(satId), player.getScoreboardName(), verb,
                args.toArray(String[]::new));
        if (sat != null && sat.netId() == session.netId) {
            session.replies.put(satId, sat.reply());
        }
        PacketDistributor.sendToPlayer(player, new SpaceMapUpdatePacket(false, false, session.linked,
                session.station != null, session.netId, new MapDelta(List.of(), List.of()),
                List.of(new SpaceMapUpdatePacket.Line(satId, reply))));
        return reply;
    }

    /** Net of the online root node at {@code pos}. */
    private static OptionalLong stationNet(ServerLevel level, BlockPos pos) {
        for (ReconNetwork net : ReconNet.networks(level)) {
            for (GridNode node : net.grid().nodes()) {
                if (node.root() && node.online() && node.pos().equals(pos)) {
                    return OptionalLong.of(net.netId());
                }
            }
        }
        return OptionalLong.empty();
    }

    private static boolean allowed(Session session) {
        ServerPlayer player = session.player;
        if (session.station == null) {
            return Pda.carries(player) && Uplink.allows(player, session.netId);
        }
        ServerLevel level = (ServerLevel) player.level();
        if (player.distanceToSqr(session.station.getCenter()) > STATION_REACH * STATION_REACH
                || !stationNet(level, session.station).equals(OptionalLong.of(session.netId))) {
            return false;
        }
        // Whoever holds the ground works the station; unclaimed, whoever stands at it.
        long holder = ReconOwners.netAt(level, session.station);
        return holder == ReconNet.UNAFFILIATED || holder == ReconOwners.netOf(player);
    }

    /** An open map may read its net's survey imagery, uplinked through a PDA or not. */
    public static boolean views(ServerPlayer player, long netId) {
        Session session = SESSIONS.get(player.getUUID());
        return session != null && session.netId == netId && allowed(session);
    }

    /** What the viewer may see this tick; empty without a subscription or uplink. */
    public static Map<MapEntry.Key, MapEntry> view(ServerPlayer player) {
        Session session = SESSIONS.get(player.getUUID());
        return session == null || !allowed(session) ? Map.of() : snapshot(session);
    }

    private static Map<MapEntry.Key, MapEntry> snapshot(Session session) {
        ServerLevel level = (ServerLevel) session.player.level();
        OrbitalData registry = OrbitalData.get(level);
        Map<MapEntry.Key, MapEntry> out = new LinkedHashMap<>();
        boolean all = false;
        for (Satellite sat : registry.all()) {
            all |= sat.netId() == session.netId && sat.alive();
        }
        long now = Levels.time(level);
        for (Satellite sat : registry.all()) {
            if (sat.netId() == session.netId) {
                out.put(new MapEntry.Key(MapEntry.Kind.OWN, sat.rawId()), own(level, sat, now));
            } else if (all) {
                out.put(new MapEntry.Key(MapEntry.Kind.OTHER, OrbitalData.designator(sat)), new MapEntry(
                        new MapEntry.Info("", sat.payloadId().getPath(), false),
                        orbit(sat.elements(), sat.parked(), sat.parkX(), sat.parkZ(), 0), null, List.of()));
            }
        }
        if (!all) {
            for (TrackedObject object : registry.catalogue(session.netId)) {
                out.put(new MapEntry.Key(MapEntry.Kind.CATALOGUED, object.designator()), new MapEntry(
                        new MapEntry.Info("", "", false),
                        orbit(object.estimate(), object.parked(), object.parkX(), object.parkZ(),
                                object.lastSeen() / 100 * 100), null, List.of()));
            }
        }
        ReconGrid grid = ReconNet.grid(level, session.netId);
        if (grid != null) {
            for (GridNode node : grid.nodes()) {
                if (node.root() && node.online()) {
                    BlockPos pos = node.pos();
                    out.put(new MapEntry.Key(MapEntry.Kind.STATION, pos.asLong()), new MapEntry(
                            new MapEntry.Info("", "", pos.equals(session.station)),
                            MapEntry.Orbit.fixed(pos.getX() + 0.5, pos.getZ() + 0.5), null, List.of()));
                }
            }
        }
        return out;
    }

    private static MapEntry.Orbit orbit(OrbitElements e, boolean parked, double parkX, double parkZ, long seen) {
        return new MapEntry.Orbit(parked, parkX, parkZ, e.epoch(), e.altitude(), e.trackX(), e.trackZ(), e.heading(),
                e.phase(), e.periodTicks(), e.driftPerPass(), seen);
    }

    private static MapEntry own(ServerLevel level, Satellite sat, long now) {
        SatCondition c = sat.condition();
        List<MapEntry.Verb> verbs = new ArrayList<>();
        for (SatVerb v : sat.alive() ? OrbitalNet.verbs(level, sat.satId()) : List.<SatVerb>of()) {
            verbs.add(new MapEntry.Verb(v.name(), v.arity(), v.pure(), v.aimed(), v.describe()));
        }
        return new MapEntry(
                new MapEntry.Info(sat.callsign(), sat.payloadId().getPath(), false),
                orbit(sat.elements(), sat.parked(), sat.parkX(), sat.parkZ(), 0),
                new MapEntry.State(sat.inContact(), sat.contactHops(), sat.jammed(), sat.alive(),
                        percent(sat.fuel(), sat.fuelCapacity()), (int) sat.fuelCapacity(),
                        percent(sat.power(), sat.powerCapacity()), percent(sat.health(), Satellite.MAX_HEALTH),
                        Math.round(c.solar() * 100), c.dish(), c.instrument(), c.lost(),
                        sat.threatTicks() < 0 ? -1 : (now + sat.threatTicks()) / 20, sat.magazine()),
                verbs);
    }

    private static int percent(double value, double of) {
        return of <= 0 ? 0 : (int) Math.ceil(Math.min(1, value / of) * 100);
    }

    private static void send(Session session, boolean opened) {
        boolean linked = allowed(session);
        Map<MapEntry.Key, MapEntry> now = linked ? snapshot(session) : Map.of();
        MapDelta delta = MapDelta.between(session.sent, now);
        List<SpaceMapUpdatePacket.Line> lines = new ArrayList<>();
        now.forEach((key, entry) -> {
            if (key.kind() != MapEntry.Kind.OWN) {
                return;
            }
            Satellite sat = OrbitalData.get((ServerLevel) session.player.level()).byId(new SatId(key.id()));
            String was = session.replies.put(key.id(), sat.reply());
            if (was != null && !was.equals(sat.reply()) && !sat.reply().isEmpty()) {
                lines.add(new SpaceMapUpdatePacket.Line(key.id(), sat.reply()));
            }
        });
        boolean changed = linked != session.linked;
        session.sent = now;
        session.linked = linked;
        if (opened || changed || !delta.isEmpty() || !lines.isEmpty()) {
            PacketDistributor.sendToPlayer(session.player, new SpaceMapUpdatePacket(opened, false, linked,
                    session.station != null, session.netId, delta, lines));
        }
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (SESSIONS.isEmpty() || event.getServer().getTickCount() % PERIOD_TICKS != 0) {
            return;
        }
        for (Iterator<Session> it = SESSIONS.values().iterator(); it.hasNext(); ) {
            Session session = it.next();
            ServerPlayer player = session.player;
            boolean gone = player.isRemoved() || player.hasDisconnected()
                    || !player.level().dimension().equals(session.dimension)
                    || session.station != null && !allowed(session);
            if (gone) {
                it.remove();
                if (!player.hasDisconnected()) {
                    PacketDistributor.sendToPlayer(player, new SpaceMapUpdatePacket(false, true, false,
                            session.station != null, session.netId, new MapDelta(List.of(), List.of()), List.of()));
                }
            } else {
                send(session, false);
            }
        }
    }

    @SubscribeEvent
    public static void onStopped(ServerStoppedEvent event) {
        SESSIONS.clear();
    }
}
