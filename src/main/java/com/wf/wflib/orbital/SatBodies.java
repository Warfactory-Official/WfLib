package com.wf.wflib.orbital;

import com.wf.wflib.orbital.api.OrbitalContent;
import com.wf.wflib.orbital.api.OrbitalNet;
import com.wf.wflib.orbital.api.SatBody;
import com.wf.wflib.orbital.api.SatId;
import com.wf.wflib.orbital.api.SatelliteEntity;
import com.wf.wflib.orbital.api.Satellite;
import com.wf.wflib.sim.api.WorldInbox;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** The satellites' entities: at most one per record, only near a watcher, never saved. */
public final class SatBodies {

    /** High half of a body's UUID; low half = satellite id => the level refuses a second body. */
    private static final long UUID_HIGH = 0x5A7E_11E0_0000_0000L;

    private static final Map<ResourceKey<Level>, Map<Long, SatBody>> BODIES = new HashMap<>();
    /** Non-player entities tagged {@code wflib:satellite_watchers}, live. */
    private static final Map<Level, Set<Entity>> WATCHERS = new ConcurrentHashMap<>();
    private static final WorldInbox<Hit> HITS = new WorldInbox<>();

    private static final WorldInbox<Reported> REPORTS = new WorldInbox<>();

    private record Hit(ServerLevel level, long satId, float amount) {
    }

    private record Reported(ServerLevel level, long satId, SatBody.Report report) {
    }

    private SatBodies() {
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        Entity entity = event.getEntity();
        if (!event.getLevel().isClientSide() && entity.getType().is(SatelliteEntity.WATCHERS)) {
            WATCHERS.computeIfAbsent(event.getLevel(), k -> ConcurrentHashMap.newKeySet()).add(entity);
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        Set<Entity> set = WATCHERS.get(event.getLevel());
        if (set != null) {
            set.remove(event.getEntity());
        }
    }

    static void watchers(ServerLevel level, List<Vec3> out) {
        for (ServerPlayer player : level.players()) {
            if (!player.isSpectator()) {
                out.add(player.position());
            }
        }
        for (Entity entity : WATCHERS.getOrDefault(level, Set.of())) {
            if (!entity.isRemoved()) {
                out.add(entity.position());
            }
        }
    }

    /** Damage from the body; any thread that ticks it. */
    public static void hit(ServerLevel level, long satId, float amount) {
        if (WorldInbox.offWorld()) {
            HITS.post(new Hit(level, satId, amount));
        } else {
            OrbitalNet.damage(level, SatId.of(satId), amount);
        }
    }

    /** A body's changed condition; any thread that ticks it. */
    public static void report(ServerLevel level, long satId, SatBody.Report report) {
        if (WorldInbox.offWorld()) {
            REPORTS.post(new Reported(level, satId, report));
        } else {
            write(level, satId, report);
        }
    }

    private static void write(ServerLevel level, long satId, @Nullable SatBody.Report report) {
        OrbitalData registry = OrbitalData.get(level);
        Satellite sat = registry.byId(SatId.of(satId));
        if (sat != null && report != null) {
            sat.report(level.getGameTime(), report);
            registry.setDirty();
        }
    }

    static void update(ServerLevel level, OrbitalData registry, List<SatPass.Near> near) {
        HITS.drain(hit -> OrbitalNet.damage(hit.level(), SatId.of(hit.satId()), hit.amount()));
        REPORTS.drain(r -> write(r.level(), r.satId(), r.report()));
        Map<Long, SatBody> bodies = BODIES.computeIfAbsent(level.dimension(), k -> new HashMap<>());
        Set<Long> kept = new HashSet<>();
        for (SatPass.Near at : near) {
            Satellite sat = at.sat();
            if (registry.byId(sat.satId()) != sat || !level.isPositionEntityTicking(BlockPos.containing(at.pos()))) {
                continue;
            }
            float health = sat.health() / Satellite.MAX_HEALTH;
            SatBody body = bodies.get(sat.rawId());
            if (body == null || body.entity().isRemoved()) {
                body = create(level, sat);
                body.follow(at.pos(), at.velocity(), health);
                if (!level.addFreshEntity(body.entity())) {
                    continue;
                }
                bodies.put(sat.rawId(), body);
            } else {
                body.follow(at.pos(), at.velocity(), health);
            }
            kept.add(sat.rawId());
        }
        bodies.entrySet().removeIf(entry -> {
            if (kept.contains(entry.getKey())) {
                return false;
            }
            write(level, entry.getKey(), entry.getValue().report());
            entry.getValue().entity().discard();
            return true;
        });
    }

    private static SatBody create(ServerLevel level, Satellite sat) {
        SatBody body = null;
        ResourceLocation id = sat.bodyId();
        if (id != null) {
            for (SatBody.Provider provider : SatBody.PROVIDERS.values()) {
                body = provider.create(level, id);
                if (body != null) {
                    break;
                }
            }
        }
        if (body == null) {
            body = new SatelliteEntity(OrbitalContent.SATELLITE.get(), level);
        }
        body.entity().setUUID(new UUID(UUID_HIGH, sat.rawId()));
        body.bind(sat.rawId());
        if (!sat.bodyState().isEmpty()) {
            body.restore(sat.bodyState().copy());
        }
        return body;
    }

    public static void drop(ServerLevel level, long satId) {
        Map<Long, SatBody> bodies = BODIES.get(level.dimension());
        SatBody body = bodies == null ? null : bodies.remove(satId);
        if (body != null) {
            body.entity().discard();
        }
    }

    public static void shutdown() {
        BODIES.clear();
        WATCHERS.clear();
        HITS.clear();
        REPORTS.clear();
    }
}
