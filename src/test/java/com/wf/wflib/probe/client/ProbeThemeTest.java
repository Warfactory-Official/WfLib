package com.wf.wflib.probe.client;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProbeThemeTest {
    private static JsonObject bundled() throws IOException {
        try (Reader in = new InputStreamReader(
                ProbeThemeTest.class.getResourceAsStream("/assets/wflib/probe_theme.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        }
    }

    @Test
    void bundledIsStock() throws IOException {
        ProbeTheme theme = ProbeTheme.parse(bundled());
        assertFalse(theme.plates());
        assertEquals(0xC0101014, theme.panel());
        assertEquals(0xFFFFFF55, theme.title());
    }

    @Test
    void platesStyle() throws IOException {
        JsonObject json = bundled();
        json.addProperty("panelStyle", "plates");
        assertTrue(ProbeTheme.parse(json).plates());
    }

    @Test
    void badFilesRejected() throws IOException {
        JsonObject missing = bundled();
        missing.remove("rule");
        assertThrows(JsonParseException.class, () -> ProbeTheme.parse(missing));
        JsonObject unknown = bundled();
        unknown.addProperty("titel", "#000000");
        assertThrows(JsonParseException.class, () -> ProbeTheme.parse(unknown));
        JsonObject colour = bundled();
        colour.addProperty("panel", "35363d");
        assertThrows(JsonParseException.class, () -> ProbeTheme.parse(colour));
        JsonObject style = bundled();
        style.addProperty("panelStyle", "plate");
        assertThrows(JsonParseException.class, () -> ProbeTheme.parse(style));
    }
}
