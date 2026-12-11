package com.wf.wflib.colony.client;

import com.wf.gemrender.render.PoseCache;
import com.wf.wflib.colony.GlyphidDeathPacket;
import com.wf.wflib.colony.GlyphidSeverPacket;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy;
import com.wf.wflib.colony.glyphid.GlyphidSkeleton;
import net.minecraft.core.Vec3i;
import org.joml.Matrix4fc;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.fx.api.FlywheelEffectManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Client glyphid ragdolls and severed parts. Main thread; {@link #of}, {@link #seed} also from flywheel workers. */
public final class GlyphidCorpses {

    /** Lifetime, ticks; last {@link #SINK} sink into the ground. */
    static final int LIFE = 600, SINK = 40;
    /** Oldest dropped past this. */
    private static final int MAX = 64;

    /** Corpses only. */
    private static final Map<Integer, GlyphidCorpse> BY_ENTITY = new ConcurrentHashMap<>();
    /** Not yet started, by entity; arrays replaced, never mutated. */
    private static final Map<Integer, GlyphidCorpse[]> UNSTARTED = new ConcurrentHashMap<>();
    /** Oldest first. */
    private static final List<GlyphidCorpse> LIVE = new ArrayList<>();
    private static volatile GlyphidCorpse[] snapshot = new GlyphidCorpse[0];

    private GlyphidCorpses() {
    }

    public static void accept(GlyphidDeathPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !FlywheelEffectManager.isAvailable(level)
                || !(level.getEntity(packet.entity()) instanceof EntityGlyphid bug)) {
            return;
        }
        if (BY_ENTITY.containsKey(bug.getId())) {
            return;
        }
        if (!LIVE.isEmpty() && LIVE.get(0).level != level) {
            clear();
        }
        bug.markRagdolled();
        int mask = GlyphidSkeleton.ALL;
        for (GlyphidAnatomy.Part p : GlyphidAnatomy.Part.VALUES) {
            if (((packet.lost() | bug.lost()) & p.bit()) != 0) {
                mask &= ~p.bodies;
            }
        }
        GlyphidCorpse corpse = new GlyphidCorpse(bug, bug.caste(), mask, false, packet);
        add(level, corpse);
        BY_ENTITY.put(corpse.entity, corpse);
    }

    public static void accept(GlyphidSeverPacket packet) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !(level.getEntity(packet.entity()) instanceof EntityGlyphid bug)) {
            return;
        }
        GlyphidAnatomy.Part part = GlyphidAnatomy.Part.VALUES[packet.part()];
        bug.markSevered(part);
        if (!FlywheelEffectManager.isAvailable(level)) {
            return;
        }
        if (!LIVE.isEmpty() && LIVE.get(0).level != level) {
            clear();
        }
        add(level, new GlyphidCorpse(bug, bug.caste(), part.bodies, true,
                new GlyphidDeathPacket(bug.getId(), packet.vx(), packet.vy(), packet.vz(), -1, 0, 0, 0, 0, packet.seed(), 0)));
    }

    private static void add(ClientLevel level, GlyphidCorpse corpse) {
        if (LIVE.size() >= MAX) {
            GlyphidCorpse old = LIVE.remove(0);
            BY_ENTITY.remove(old.entity, old);
            unstarted(old);
        }
        LIVE.add(corpse);
        UNSTARTED.merge(corpse.entity, new GlyphidCorpse[]{corpse}, (a, b) -> {
            GlyphidCorpse[] out = java.util.Arrays.copyOf(a, a.length + 1);
            out[a.length] = b[0];
            return out;
        });
        snapshot = LIVE.toArray(new GlyphidCorpse[0]);
        GlyphidCorpseEffect.ensureLive(level);
    }

    /** Drops {@code corpse} from {@link #UNSTARTED}. */
    private static void unstarted(GlyphidCorpse corpse) {
        UNSTARTED.computeIfPresent(corpse.entity, (k, a) -> {
            GlyphidCorpse[] out = java.util.Arrays.stream(a).filter(c -> c != corpse).toArray(GlyphidCorpse[]::new);
            return out.length == 0 ? null : out;
        });
    }

    /** Entity {@code id}'s drawn pose -> its unseeded corpse / pieces. */
    static void seed(int id, Vec3i origin, Matrix4fc root, PoseCache.Pose posed) {
        GlyphidCorpse[] pending = UNSTARTED.isEmpty() ? null : UNSTARTED.get(id);
        if (pending != null) {
            for (GlyphidCorpse corpse : pending) {
                corpse.seed(origin, root, posed);
            }
        }
    }

    /** Corpse that took entity {@code id}'s body, or null. */
    @Nullable
    static GlyphidCorpse of(int id) {
        return BY_ENTITY.isEmpty() ? null : BY_ENTITY.get(id);
    }

    static GlyphidCorpse[] live() {
        return snapshot;
    }

    static boolean isEmpty() {
        return LIVE.isEmpty();
    }

    static void tick(ClientLevel level) {
        boolean changed = false;
        for (int i = 0; i < LIVE.size(); i++) {
            GlyphidCorpse corpse = LIVE.get(i);
            boolean was = corpse.started();
            if (corpse.level != level || !corpse.tick() || corpse.age > LIFE) {
                LIVE.remove(i--);
                BY_ENTITY.remove(corpse.entity, corpse);
                unstarted(corpse);
                changed = true;
            } else if (!was && corpse.started()) {
                unstarted(corpse);
            }
        }
        if (changed) {
            snapshot = LIVE.toArray(new GlyphidCorpse[0]);
        }
    }

    static void clear() {
        LIVE.clear();
        BY_ENTITY.clear();
        UNSTARTED.clear();
        snapshot = new GlyphidCorpse[0];
    }
}
