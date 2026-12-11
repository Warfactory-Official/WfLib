package com.wf.wflib.colony.client;

import com.wf.wflib.colony.GlyphidDeathPacket;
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

/** Client glyphid ragdolls. Main thread; {@link #of} also from flywheel workers. */
public final class GlyphidCorpses {

    /** Lifetime, ticks; last {@link #SINK} sink into the ground. */
    static final int LIFE = 600, SINK = 40;
    /** Oldest dropped past this. */
    private static final int MAX = 64;

    private static final Map<Integer, GlyphidCorpse> BY_ENTITY = new ConcurrentHashMap<>();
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
        GlyphidCorpse corpse = new GlyphidCorpse(bug, GlyphidCaste.byType(bug.getType()), packet);
        if (LIVE.size() >= MAX) {
            GlyphidCorpse old = LIVE.remove(0);
            BY_ENTITY.remove(old.entity, old);
        }
        LIVE.add(corpse);
        BY_ENTITY.put(corpse.entity, corpse);
        snapshot = LIVE.toArray(new GlyphidCorpse[0]);
        GlyphidCorpseEffect.ensureLive(level);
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
            if (corpse.level != level || !corpse.tick() || corpse.age > LIFE) {
                LIVE.remove(i--);
                BY_ENTITY.remove(corpse.entity, corpse);
                changed = true;
            }
        }
        if (changed) {
            snapshot = LIVE.toArray(new GlyphidCorpse[0]);
        }
    }

    static void clear() {
        LIVE.clear();
        BY_ENTITY.clear();
        snapshot = new GlyphidCorpse[0];
    }
}
