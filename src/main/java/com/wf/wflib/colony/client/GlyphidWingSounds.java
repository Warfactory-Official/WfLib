package com.wf.wflib.colony.client;

import com.wf.wflib.audio.api.client.SoundScheduler;
import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.ColonyContent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Wing drone of the nearest flyers: a swarm must not fill the sound channels. Client thread. */
final class GlyphidWingSounds {

    private static final int VOICES = 6, SEARCH_TICKS = 5;
    private static final double RANGE = 32;

    private static final List<Loop> LIVE = new ArrayList<>();
    private static int clock;

    private GlyphidWingSounds() {
    }

    static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LIVE.removeIf(AbstractTickableSoundInstance::isStopped);
        if (mc.level == null || mc.getCameraEntity() == null || mc.isPaused() || ++clock % SEARCH_TICKS != 0) {
            return;
        }
        Vec3 ear = mc.getCameraEntity().position();
        List<EntityGlyphid> flyers = new ArrayList<>();
        for (Entity e : mc.level.entitiesForRendering()) {
            if (e instanceof EntityGlyphid bug && beating(bug) && bug.distanceToSqr(ear) < RANGE * RANGE) {
                flyers.add(bug);
            }
        }
        flyers.sort(Comparator.comparingDouble(b -> b.distanceToSqr(ear)));
        List<EntityGlyphid> heard = flyers.subList(0, Math.min(VOICES, flyers.size()));
        for (Loop loop : LIVE) {
            loop.wanted = heard.contains(loop.bug);
        }
        for (EntityGlyphid bug : heard) {
            if (LIVE.stream().noneMatch(l -> l.bug == bug)) {
                Loop loop = new Loop(bug);
                LIVE.add(loop);
                SoundScheduler.startNow(loop, null);
            }
        }
    }

    private static boolean beating(EntityGlyphid bug) {
        return bug.isAlive() && (bug.isAirborne() || bug.crashing());
    }

    private static final class Loop extends AbstractTickableSoundInstance {

        private static final float FADE = 0.12f, VOLUME = 0.7f;

        private final EntityGlyphid bug;
        private final float base;
        private boolean wanted = true;
        private float level;

        private Loop(EntityGlyphid bug) {
            super(ColonyContent.GLYPHID_WINGS.get(), SoundSource.HOSTILE, RandomSource.create());
            this.bug = bug;
            looping = true;
            delay = 0;
            base = bug.pitchOfSize() * (0.94f + 0.12f * random.nextFloat());
            follow();
        }

        @Override
        public boolean canStartSilent() {
            return true;
        }

        @Override
        public void tick() {
            boolean on = wanted && !bug.isRemoved() && beating(bug);
            level = Math.clamp(level + (on ? FADE : -FADE), 0, 1);
            if (level == 0 && !on) {
                stop();
                return;
            }
            follow();
        }

        /** Labours when climbing, sputters on one wing. */
        private void follow() {
            Vec3 v = bug.getDeltaMovement();
            float effort = (float) Math.clamp(v.length() * 0.25 + v.y * 0.4, -0.12, 0.2);
            boolean falling = bug.crashing();
            volume = VOLUME * level * (falling ? 0.6f + 0.4f * random.nextFloat() : 1);
            pitch = base * (1 + effort) * (falling ? 0.75f : 1);
            x = bug.getX();
            y = bug.getY() + 0.8 * bug.getGlyphidScale();
            z = bug.getZ();
        }
    }
}
