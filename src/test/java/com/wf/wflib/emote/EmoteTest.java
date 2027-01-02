package com.wf.wflib.emote;

import com.wf.ahf.pose.PoseClip;
import com.wf.ahf.rig.HumanoidRig;
import com.wf.wflib.packs.api.PackException;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EmoteTest {
    private static final ResourceLocation PUMP = Ids.of("wflib", "knee_pump"), KICKS = Ids.of("wflib", "squat_kicks"),
            HOPS = Ids.of("wflib", "bangarang"),
            BOUNCE = Ids.of("wflib", "dickys_hoppin");
    private static final int BONES = PoseClip.LEFT_LEG + 1;
    private static Map<ResourceLocation, Emote> emotes;

    @TempDir
    Path dir;

    @BeforeAll
    static void load() {
        emotes = ServerEmotes.read(scanned(Path.of(System.getProperty("user.dir")), true), id -> true);
    }

    private static PackHost scanned(Path dir, boolean builtin) {
        Path jar = dir;
        while (builtin && !Files.isDirectory(jar.resolve("src/main/resources/wflib_emotes"))) {
            jar = jar.getParent();
        }
        PackHost host = PackHost.detached(EmoteSystem.SPEC, builtin
                ? List.of(new PackHost.Provider("wflib", jar.resolve("src/main/resources/wflib_emotes"))) : List.of(),
                builtin ? jar.resolve("build/no_emotes") : dir);
        host.rescan();
        return host;
    }

    private static EmoteRun begin(ResourceLocation id, double now, EmoteRun before) {
        Emote e = emotes.get(id);
        return EmoteRun.begin(e.clip(), now, e.fadeIn(), e.fadeOut(), before);
    }

    /** What is drawn: the run over a standing body, as AHF blends it. */
    private static double[][] drawn(EmoteRun run, double now) {
        double[][] out = new double[BONES][PoseClip.CHANNELS];
        double w = run.pose(now, 0, 0, out);
        for (int b = 0; b < BONES; b++) {
            for (int ch = 0; ch < 3; ch++) {
                out[b][ch] = PoseClip.base(b, ch) * (1 - w) + out[b][ch] * w;
            }
            Quaterniond q = new Quaterniond().slerp(turn(out[b]), w);
            System.arraycopy(HumanoidRig.zyx(new Matrix3d().set(q)), 0, out[b], 3, 3);
            out[b][PoseClip.BEND] *= w;
        }
        return out;
    }

    private static Quaterniond turn(double[] v) {
        return new Quaterniond().rotationZYX(v[5], v[4], v[3]);
    }

    private static double step(double[][] a, double[][] b) {
        double worst = 0;
        for (int i = 0; i < BONES; i++) {
            worst = Math.max(worst, Math.toDegrees(turn(a[i]).difference(turn(b[i])).angle() % (2 * Math.PI)));
        }
        return Math.min(worst, 360 - worst);
    }

    /** Lowest point of both soles, px below the floor. */
    private static double sunk(double[][] pose) {
        double low = -99;
        for (int leg : new int[]{PoseClip.RIGHT_LEG, PoseClip.LEFT_LEG}) {
            double[] v = pose[leg];
            Quaterniond knee = new Quaterniond().rotationAxis(v[PoseClip.BEND], Math.cos(v[PoseClip.BEND_AXIS]), 0,
                    Math.sin(v[PoseClip.BEND_AXIS]));
            for (int c = 0; c < 4; c++) {
                Vector3d p = knee.transform(new Vector3d((c & 1) * 4 - 2, 6, (c & 2) * 2 - 2)).add(0, 6, 0);
                low = Math.max(low, turn(v).transform(p).y + v[1] - 24);
            }
        }
        return low;
    }

    private static double worstStep(EmoteRun run, double from, double to) {
        double worst = 0;
        double[][] last = drawn(run, from);
        for (double t = from + 0.25; t <= to; t += 0.25) {
            double[][] next = drawn(run, t);
            worst = Math.max(worst, step(last, next));
            last = next;
        }
        return worst;
    }

    @Test
    void theDancesShip() {
        assertEquals(Set.of(PUMP, KICKS, HOPS, BOUNCE, Ids.of("wflib", "zombie_fold"), Ids.of("wflib", "mateo"), Ids.of("wflib", "bunny_party"), Ids.of("wflib", "marine")), emotes.keySet());
        emotes.values().forEach(e -> assertTrue(e.clip().looped && e.glb().length < 256 * 1024, e.id().toString()));
    }

    @Test
    void weightRampsFromAndToTheNormalPose() {
        EmoteRun run = begin(PUMP, 10, null);
        assertEquals(0, run.weight(10));
        assertEquals(1, run.weight(18));
        EmoteRun stopped = run.stopped(50);
        assertEquals(1, stopped.weight(50));
        assertTrue(stopped.over(50 + 40));
        assertEquals(0, stopped.weight(90));
    }

    @Test
    void nothingJumpsWhenStartedStoppedOrSwitched() {
        for (ResourceLocation id : emotes.keySet()) {
            ResourceLocation other = id.equals(KICKS) ? PUMP : KICKS;
            for (int at = 0; at < 300; at++) {
                EmoteRun run = begin(id, 0, null);
                assertEquals(0, step(drawn(run, at), drawn(run.stopped(at), at)), 1e-3, id + " stop at " + at);
                EmoteRun next = begin(other, at, run);
                assertEquals(0, step(drawn(run, at), drawn(next, at)), 1e-3, id + " switch at " + at);
                EmoteRun half = run.stopped(at);
                assertEquals(0, step(drawn(half, at + 4), drawn(begin(other, at + 4, half), at + 4)), 1e-3, id + " restart");
                assertTrue(worstStep(run.stopped(at), at, at + 30) < 15, id + " out from " + at + ": "
                        + worstStep(run.stopped(at), at, at + 30));
                for (ResourceLocation to : emotes.keySet()) {
                    double worst = worstStep(begin(to, at, run), at, at + 30);
                    assertTrue(worst < 20, id + " -> " + to + " at " + at + ": " + worst);
                }
            }
        }
    }

    @Test
    void feetStayOnTheFloor() {
        for (ResourceLocation id : emotes.keySet()) {
            EmoteRun run = begin(id, 0, null);
            double deepest = -99, highest = 99;
            double air = id.equals(BOUNCE) ? 18 : id.equals(HOPS) ? 2.2 : 0.7;
            for (double t = 8; t < 620; t += 0.25) {
                double s = sunk(drawn(run, t));
                deepest = Math.max(deepest, s);
                highest = Math.min(highest, s);
            }
            System.out.printf("%s: soles %.2f px under, %.2f px over the floor%n", id, deepest, -highest);
            assertTrue(deepest < 0.6 && highest > -Math.max(air, 1.5), id + ": " + deepest + " / " + highest);
            for (double t = 0; t < 8; t += 0.25) {
                double s = sunk(drawn(run, t));
                assertTrue(s < 0.7 && s > -(id.equals(BOUNCE) ? air : 0.7), id + " blending in at " + t + ": " + s);
            }
            for (int at = 10; at < 300; at += 5) {
                for (double t = at; t < at + 30; t += 0.5) {
                    double s = sunk(drawn(run.stopped(at), t));
                    assertTrue(s < 0.7 && s > -air, id + " blending out from " + at + " at " + t + ": " + s);
                }
            }
        }
    }

    @Test
    void hopsSurvive() {
        assertEquals(22, hops(HOPS, 0.8));
        assertEquals(7, hops(BOUNCE, 10));
    }

    private static int hops(ResourceLocation id, double high) {
        EmoteRun run = begin(id, 0, null);
        int hops = 0;
        boolean up = false;
        for (double t = 8; t < 8 + emotes.get(id).clip().endTick; t += 0.25) {
            double lift = -sunk(drawn(run, t));
            hops += lift > high && !up ? 1 : 0;
            up = lift > high || up && lift > high / 2;
        }
        return hops;
    }

    @Test
    void oneBadEmoteFailsTheScanByName() throws IOException {
        Path emote = dir.resolve("mine/emotes/me/emote");
        Files.createDirectories(emote);
        Files.writeString(dir.resolve("mine/pack.mcmeta"),
                "{\"pack\":{\"pack_format\":48,\"description\":\"d\"},\"emotes\":{\"id\":\"mine\"}}");
        Files.writeString(emote.resolve("wave.json"), "{\"name\":\"Wave\",\"fade_in\":0}");
        Files.write(emote.resolve("wave.glb"), emotes.get(PUMP).glb());
        PackHost host = scanned(dir, false);
        PackException e = assertThrows(PackException.class, () -> ServerEmotes.read(host, id -> true));
        assertTrue(e.problems().getFirst().contains("me:wave") && e.problems().getFirst().contains("fade_in"), e.problems().toString());
        Files.writeString(emote.resolve("wave.json"), "{\"name\":\"Wave\"}");
        host.rescan();
        assertEquals(Set.of(Ids.of("me", "wave")), ServerEmotes.read(host, id -> true).keySet());
    }
}
