package com.wf.wflib.audio.api.client;

import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.Report;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.client.Surroundings;
import it.unimi.dsi.fastutil.ints.Int2DoubleOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Supplier;

/**
 * {@link Report} layers of a shot. Per owner and layer: retrigger floor {@link #STEP} s ({@link #TAIL_STEP} tails) and
 * {@link #CAP} voices => automatic fire holds one tail bed, last shot's tail rings out. Client thread.
 * {@code owner}: entity id, or any negative key.
 */
public final class Reports {
    static final double STEP = 0.045;
    static final double TAIL_STEP = 0.15;
    static final int CAP = 2;
    /** Live recordings per weapon ({@link #shot}). */
    static final int BODIES = 4;
    private static final int FADE_TICKS = 5;
    private static final Voices VOICES = new Voices();
    private static final Voices BODY = new Voices();
    private static final Int2DoubleOpenHashMap LAST = new Int2DoubleOpenHashMap();
    private static final RandomSource RANDOM = RandomSource.create();

    static {
        LAST.defaultReturnValue(Double.NEGATIVE_INFINITY);
    }

    private Reports() {
    }

    /** Listener's own weapon: now, no travel, source follows {@code at}. {@code tail} false => owner brings its own. */
    public static void own(int owner, Report r, Supplier<Vec3> at, boolean tail) {
        play(owner, r, null, at, SoundScheduler.now(0), tail);
    }

    /** Emitted at {@code at}, client second {@code emitted}; + travel time. */
    public static void at(int owner, Report r, Vec3 at, double emitted, boolean tail) {
        play(owner, r, at, null, emitted, tail);
    }

    /** A mounted weapon's shot: its recording + report. */
    public static void shot(int owner, @Nullable SoundSpec body, @Nullable Report report, Vec3 at, double emitted) {
        if (body != null) {
            SoundScheduler.atTime(Emitter.at(body, AudioCategory.WEAPONS, at.x, at.y, at.z, RANDOM.nextLong()),
                    emitted + body.delay(), (sound, e, due, now, d) -> BODY.started(owner, (Emitter) sound, BODIES));
        }
        if (report != null) {
            at(owner, report, at, emitted, true);
        }
    }

    private static void play(int owner, Report r, @Nullable Vec3 fixed, @Nullable Supplier<Vec3> moving, double emitted,
                             boolean tail) {
        double d = fixed == null ? 0
                : Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceTo(fixed);
        List<SoundSpec> layers = r.layers();
        for (int i = 0; i < layers.size(); i++) {
            SoundSpec s = layers.get(i);
            if (d >= s.range() || s.from() > 0 && d <= s.audibleFrom() || s.tail() && !tail) {
                continue;
            }
            int voice = owner * layers.size() + i;
            if (emitted - LAST.get(voice) < (s.tail() ? TAIL_STEP : STEP)) {
                continue;
            }
            LAST.put(voice, emitted);
            s = Surroundings.resolve(s);
            if (s == null) {
                continue;
            }
            SoundScheduler.Started started = (sound, e, due, now, dist) ->
                    VOICES.started(voice, (Emitter) sound, CAP, FADE_TICKS);
            if (fixed == null) {
                SoundScheduler.startNow(Emitter.tracking(s, AudioCategory.WEAPONS, moving, false), started);
            } else {
                SoundScheduler.schedule(Emitter.at(s, AudioCategory.WEAPONS, fixed.x, fixed.y, fixed.z,
                        RANDOM.nextLong()), emitted, d, started);
            }
        }
    }

    static void reset() {
        VOICES.clear();
        BODY.clear();
        LAST.clear();
    }
}
