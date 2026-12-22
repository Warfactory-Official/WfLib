package com.wf.wflib.audio.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.wflib.platform.ids.Ids;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ReportTest {
    @Test
    void everyLayerHasItsRecordings() throws Exception {
        JsonObject sounds;
        try (var in = new InputStreamReader(ReportTest.class.getResourceAsStream("/assets/wflib/sounds.json"))) {
            sounds = JsonParser.parseReader(in).getAsJsonObject();
        }
        List<SoundSpec> all = new ArrayList<>();
        for (Report r : Report.values()) {
            all.addAll(r.layers());
        }
        // Blasts itself needs the vanilla registries
        all.add(SoundSpec.of(Ids.of("wflib", "blast.thump")));
        all.add(SoundSpec.tail(Ids.of("wflib", "blast.small.tail"), 1, 1, 0, 10));
        all.add(SoundSpec.tail(Ids.of("wflib", "blast.large.tail"), 1, 1, 0, 10));
        for (SoundSpec s : all) {
            for (String variant : s.tail() ? List.of(".open", ".forest", ".urban") : List.of("")) {
                String key = s.event().getPath() + variant;
                assertTrue(sounds.has(key), key);
                sounds.getAsJsonObject(key).getAsJsonArray("sounds").forEach(f -> assertNotNull(ReportTest.class
                        .getResource("/assets/wflib/sounds/" + f.getAsString().substring("wflib:".length()) + ".ogg"),
                        f.getAsString()));
            }
        }
    }

    @Test
    void codecs() {
        ByteBuf b = Unpooled.buffer();
        SoundSpec tail = Report.RIFLE.layers().getLast();
        assertTrue(tail.tail());
        SoundSpec.STREAM_CODEC.encode(b, tail);
        Report.STREAM_CODEC.encode(b, Report.CANNON);
        assertEquals(tail, SoundSpec.STREAM_CODEC.decode(b));
        assertEquals(Report.CANNON, Report.STREAM_CODEC.decode(b));
        assertTrue(SoundSpec.fromJson(JsonParser.parseString("{\"event\":\"a:b\",\"tail\":true}")).tail());
    }
}
