package com.wf.wflib.round.api.client;

import com.wf.wflib.audio.api.Acoustics;
import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.client.Emitter;
import com.wf.wflib.audio.api.client.SoundScheduler;
import com.wf.wflib.audio.api.client.Voices;
import com.wf.wflib.core.api.Hook;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.round.api.RoundEnd;
import com.wf.wflib.round.api.Rounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.List;
import java.util.function.Function;

/**
 * Sonic crack of every round passing the camera within {@link #REACH} blocks faster than {@link Acoustics#C}, once
 * per shot (pellets fold), from the point and at the time its shock front reaches the ear. Shock emitted before the
 * muzzle => none. {@code near} and {@code far} recordings cross-fade over the slant distance.
 */
public final class RoundCracks implements RoundObserver {
    static final double REACH = 60;
    private static final float NEAR_RANGE = 26;
    private static final float FAR_FROM = 12;
    /** Calibre class bounds, mm. */
    static final float SMALL_BELOW = 6.5F;
    static final float MEDIUM_BELOW = 10;
    private static final int VOICES_MAX = 10;
    private static final List<SoundSpec> SMALL = layers("small", REACH);
    private static final List<SoundSpec> MEDIUM = layers("medium", REACH * 1.2);
    private static final List<SoundSpec> LARGE = layers("large", REACH * 1.6);

    /** A round's own crack in place of the built-in one; empty => built-in. */
    public static final Hook<Function<ClientRounds.Round, List<SoundSpec>>> OVERRIDE =
            Hook.of("round crack", r -> List.of());

    private static final RoundPasses.Fold HEARD = new RoundPasses.Fold();
    private static final Voices VOICES = new Voices();
    private static final RandomSource RANDOM = RandomSource.create();
    private static final double[] C = new double[2];
    /** Harness: cracks scheduled. */
    private static volatile int cracks;

    private RoundCracks() {
    }

    public static int cracks() {
        return cracks;
    }

    private static List<SoundSpec> layers(String size, double range) {
        String event = "crack." + size;
        return List.of(
                new SoundSpec(Ids.of(WFLib.MODID, event + ".near"), 1, 0.95F, 0.1F, NEAR_RANGE, 0),
                new SoundSpec(Ids.of(WFLib.MODID, event + ".far"), 0.8F, 0.95F, 0.1F, (float) range, 0, FAR_FROM));
    }

    static List<SoundSpec> builtIn(float caliberMm) {
        return caliberMm < SMALL_BELOW ? SMALL : caliberMm < MEDIUM_BELOW ? MEDIUM : LARGE;
    }

    public static void register() {
        ClientRounds.OBSERVERS.register(Ids.of(WFLib.MODID, "crack"), 0, new RoundCracks());
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut e) -> {
            HEARD.clear();
            VOICES.clear();
        });
    }

    @Override
    public void tick(ClientRounds.Round r) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        double speed = r.velocity().length() * 20;
        if (self == null || r.resting() || speed <= Acoustics.C || r.shooterId() == self.getId()
                || r.shooterId() == self.getRootVehicle().getId()) {
            return;
        }
        Vec3 a = r.previous();
        Vec3 b = r.position();
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        Acoustics.closest(a.x, a.y, a.z, b.x, b.y, b.z, ear.x, ear.y, ear.z, C);
        double f = C[0];
        double d = C[1];
        long key = RoundPasses.shotKey(r);
        if (f < 0 || f >= 1 || d > REACH || HEARD.heard(key)) {
            return;
        }
        Vec3 dir = b.subtract(a).normalize();
        Vec3 from = a.lerp(b, f).subtract(dir.scale(Acoustics.emissionBack(d, speed)));
        if (from.subtract(r.origin()).dot(dir) < 0) {
            return;
        }
        HEARD.pass(key, r.seq() == Rounds.NO_SEQ ? 1 : ClientRounds.byShot(r.shooterId(), r.seq()).size());
        List<SoundSpec> own = OVERRIDE.get().apply(r);
        double travel = from.distanceTo(ear);
        double emitted = SoundScheduler.now(0) + f / 20 + Acoustics.crackAfterClosest(d, speed) - Acoustics.delay(travel);
        for (SoundSpec s : own.isEmpty() ? builtIn(r.preset().caliberMm()) : own) {
            if (travel < s.range() && (s.from() == 0 || travel > s.audibleFrom())) {
                SoundScheduler.schedule(Emitter.at(s, AudioCategory.WEAPONS, from.x, from.y, from.z, RANDOM.nextLong()),
                        emitted, travel, (sound, e, due, now, dist) -> VOICES.started(0, (Emitter) sound, VOICES_MAX));
            }
        }
        cracks++;
    }

    @Override
    public void ended(ClientRounds.Round r, Vec3 at, RoundEnd reason) {
        long key = RoundPasses.shotKey(r);
        if (HEARD.heard(key)) {
            HEARD.ended(key);
        }
    }
}
