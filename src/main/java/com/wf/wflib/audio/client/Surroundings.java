package com.wf.wflib.audio.client;

import com.wf.wflib.audio.api.SoundSpec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/**
 * What the listener stands in, from {@link #RAYS} block clips around the camera; refreshed on demand, at most every
 * {@link #MAX_AGE} ticks. Client thread; {@link #current} readable from any.
 */
public final class Surroundings {
    public enum Kind {
        OPEN("open"), FOREST("forest"), URBAN("urban");

        final String key;

        Kind(String key) {
            this.key = key;
        }
    }

    /** {@code enclosed} 0 outdoors .. 1 room; {@code size}: mean blocks to the solids around. */
    public record Sample(Kind kind, float enclosed, float size) {
        static final Sample OUTDOORS = new Sample(Kind.OPEN, 0, REACH);
    }

    static final int REACH = 40;
    static final int MAX_AGE = 10;
    private static final int AZIMUTHS = 8;
    /** Degrees; the last counts as roof with straight up. */
    private static final float[] ELEVATIONS = {5, 40, 78};
    static final int RAYS = AZIMUTHS * ELEVATIONS.length + 1;
    private static final Vec3[] DIRS = new Vec3[RAYS];

    static {
        for (int e = 0; e < ELEVATIONS.length; e++) {
            for (int a = 0; a < AZIMUTHS; a++) {
                DIRS[e * AZIMUTHS + a] = Vec3.directionFromRotation(-ELEVATIONS[e], (a + 0.5F * (e & 1)) * 360F / AZIMUTHS);
            }
        }
        DIRS[RAYS - 1] = new Vec3(0, 1, 0);
    }

    private static volatile Sample current = Sample.OUTDOORS;
    @Nullable
    private static ClientLevel level;
    private static long sampled;
    /** Harness: samples taken, ns spent. */
    private static volatile int samples;
    private static volatile long nanos;

    private Surroundings() {
    }

    public static Sample current() {
        return current;
    }

    public static int samples() {
        return samples;
    }

    public static long nanos() {
        return nanos;
    }

    public static Sample refresh() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return Sample.OUTDOORS;
        }
        long now = mc.level.getGameTime();
        if (mc.level != level || Math.abs(now - sampled) >= MAX_AGE) {
            long t = System.nanoTime();
            level = mc.level;
            sampled = now;
            current = sample(mc);
            samples++;
            nanos += System.nanoTime() - t;
        }
        return current;
    }

    /** Tail => its variant here, volume x outdoors; null => none (indoors). Other specs unchanged. */
    @Nullable
    public static SoundSpec resolve(SoundSpec s) {
        if (!s.tail()) {
            return s;
        }
        Sample here = refresh();
        float outdoors = 1 - here.enclosed;
        return outdoors < 0.05F ? null
                : s.withEvent(s.event().withSuffix("." + here.kind.key)).withVolume(s.volume() * outdoors);
    }

    private static Sample sample(Minecraft mc) {
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        int walls = 0, wallsLow = 0, foliage = 0, roof = 0, hits = 0;
        double sum = 0;
        for (int i = 0; i < RAYS; i++) {
            BlockHitResult h = level.clip(new ClipContext(ear, ear.add(DIRS[i].scale(REACH)), ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            if (h.getType() == HitResult.Type.MISS) {
                continue;
            }
            BlockState b = level.getBlockState(h.getBlockPos());
            boolean side = i < 2 * AZIMUTHS;
            if (b.is(BlockTags.LEAVES) || b.is(BlockTags.LOGS)) {
                foliage += side ? 1 : 0;
                continue;
            }
            hits++;
            sum += h.getLocation().distanceTo(ear);
            walls += side ? 1 : 0;
            wallsLow += i < AZIMUTHS ? 1 : 0;
            roof += side ? 0 : 1;
        }
        return classify(walls / (2F * AZIMUTHS), wallsLow / (float) AZIMUTHS, foliage / (2F * AZIMUTHS),
                roof / (AZIMUTHS + 1F), hits == 0 ? REACH : (float) (sum / hits));
    }

    /** Ray fractions: solids to the sides, at eye height, foliage to the sides, solids overhead. */
    static Sample classify(float walls, float wallsLow, float foliage, float roof, float size) {
        float enclosed = ramp(roof, 0.55F, 0.95F) * ramp(wallsLow, 0.2F, 0.7F);
        Kind kind = foliage >= 0.3F && foliage >= walls ? Kind.FOREST : walls >= 0.3F ? Kind.URBAN : Kind.OPEN;
        return new Sample(kind, enclosed, size);
    }

    private static float ramp(float x, float lo, float hi) {
        return Math.clamp((x - lo) / (hi - lo), 0, 1);
    }
}
