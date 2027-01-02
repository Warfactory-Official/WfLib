package com.wf.wflib.tutorial;

import com.google.gson.JsonParser;
import com.wf.wflib.platform.ids.Ids;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TutorialTest {
    private static Script parse(String json) {
        return ScriptParser.parse(Ids.of("t", "x"), JsonParser.parseString(json).getAsJsonObject(), id -> List.of(
                new ScriptParser.Block(0, 1, 0, "b", null), new ScriptParser.Block(0, 0, 0, "a", null)));
    }

    private static Script steps(String... actions) {
        StringBuilder out = new StringBuilder("{'title':'T','size':[4,4,4],'steps':[");
        for (int i = 0; i < actions.length; i++) {
            out.append(i == 0 ? "" : ",").append("{'title':'S").append(i).append("','actions':[").append(actions[i]).append("]}");
        }
        return parse(out.append("]}").toString().replace('\'', '"'));
    }

    @Test
    void stepEndsWithItsLongestCue() {
        Script s = steps("{'do':'text','text':'a','ticks':50},{'do':'wait','ticks':10}", "{'do':'wait','ticks':5}");
        assertEquals(50, s.steps().get(1).start());
        assertEquals(55, s.length());
        assertEquals(0, s.step(49.9));
        assertEquals(1, s.step(50));
    }

    @Test
    void waitWithoutTicksRunsToTheEndOfEverything() {
        Script s = steps("{'do':'set','from':[0,0,0],'to':[2,0,0],'block':'b','stagger':2},{'do':'wait'},{'do':'text','text':'a','ticks':10}");
        assertEquals(List.of(0, 2, 4), s.placements().stream().map(Script.Placement::time).toList());
        assertEquals(4 + Script.DROP, s.captions().getFirst().start());
    }

    @Test
    void structureBuildsBottomUp() {
        Script s = steps("{'do':'structure','id':'t:s','at':[1,1,1]}");
        assertEquals(List.of("a", "b"), s.placements().stream().map(Script.Placement::state).toList());
        assertEquals(2, s.placements().get(1).y());
    }

    @Test
    void cameraKeepsUnsetAxes() {
        Script s = steps("{'do':'camera','yaw':90,'ticks':10},{'do':'wait'},{'do':'camera','pitch':10,'ticks':10}");
        float[] v = new float[CameraTrack.SIZE];
        s.camera().at(5, v);
        assertEquals((35 + 90) / 2f, v[CameraTrack.YAW], 1e-3);
        s.camera().at(20, v);
        assertEquals(90, v[CameraTrack.YAW], 1e-3);
        assertEquals(10, v[CameraTrack.PITCH], 1e-3);
    }

    @Test
    void actorMovesFromWhereItIs() {
        Script s = steps("{'do':'item','id':'i','item':'x','at':[0,0,0]},{'do':'move','id':'i','at':[4,0,0],'ticks':20},"
                + "{'do':'wait','ticks':10},{'do':'move','id':'i','at':[2,2,0],'ticks':10},{'do':'wait'},{'do':'remove','id':'i'}");
        Script.Actor a = s.actors().getFirst();
        float[] at = new float[4];
        a.at(10, at);
        assertArrayEquals(new float[]{2, 0, 0, 0}, at, 1e-4f);
        a.at(20, at);
        assertArrayEquals(new float[]{2, 2, 0, 0}, at, 1e-4f);
        assertTrue(a.live(19));
        assertFalse(a.live(20));
    }

    @Test
    void onlyLoopedSoundsTakeTime() {
        Script s = steps("{'do':'sound','sound':'a'},{'do':'wait','ticks':5}", "{'do':'sound','sound':'b','ticks':30}");
        assertEquals(5, s.steps().get(1).start());
        assertEquals(35, s.length());
        assertFalse(s.sounds().get(0).loop());
        assertTrue(s.sounds().get(1).loop());
    }

    @Test
    void lineKeepsFractions() {
        Script s = steps("{'do':'line','from':[0.5,1,0],'to':[2,1.25,3],'color':'#FF0000','ticks':12}");
        assertEquals(12, s.length());
        assertEquals(1.25f, s.lines().getFirst().to().y);
        assertEquals(0xFF0000, s.lines().getFirst().rgb());
    }

    @Test
    void jumpsAreCounted() {
        Playback p = new Playback(steps("{'do':'wait','ticks':40}"));
        p.toggle();
        int jumps = p.jumps();
        p.advance(0.5);
        assertEquals(jumps, p.jumps());
        p.seek(30);
        assertEquals(jumps + 1, p.jumps());
        assertEquals(30, p.jumpedTo());
    }

    @Test
    void mistakesNameTheirPlace() {
        for (String bad : List.of("{'do':'wait','tick':1}", "{'do':'jump'}", "{'do':'move','id':'nobody'}", "{'do':'set','at':[0,0],'block':'b'}")) {
            String m = assertThrows(IllegalArgumentException.class, () -> steps("{'do':'wait','ticks':1}", bad)).getMessage();
            assertTrue(m.startsWith("steps[1].actions[0]: "), m);
        }
    }

    @Test
    void playback() {
        Playback p = new Playback(steps("{'do':'wait','ticks':40}", "{'do':'wait','ticks':40}"));
        assertEquals(80, p.shown());
        p.toggle();
        p.advance(1);
        assertEquals(20, p.time());
        p.step(1);
        assertEquals(40, p.time());
        p.step(-1);
        assertEquals(0, p.time());
        p.seek(70);
        p.step(-1);
        assertEquals(40, p.time());
        p.scrub(true);
        p.advance(1);
        assertEquals(40, p.time());
        p.scrub(false);
        p.advance(10);
        assertTrue(p.ended());
        assertFalse(p.playing());
        p.toggle();
        assertEquals(0, p.time());
    }

    @Test
    void projectionCentresTheFocus() {
        Script s = steps("{'do':'wait','ticks':1}");
        StageCamera camera = new StageCamera();
        camera.set(new float[]{0, 0, 1, 2, 2, 2}, s, 0.05f, 100);
        float[] out = new float[2];
        assertTrue(camera.project(2, 2, 2, out));
        assertArrayEquals(new float[]{0.5f, 0.5f}, out, 1e-4f);
        assertTrue(camera.project(3, 3, 2, out));
        assertTrue(out[0] > 0.5f && out[1] < 0.5f);
    }

    @Test
    void shippedTutorialsParse() throws IOException {
        try (Stream<Path> files = Files.walk(Path.of("src/main/resources/assets/wflib/tutorials"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".json")).toList()) {
                parse(Files.readString(p));
            }
        }
    }
}
