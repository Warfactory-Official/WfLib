package com.wf.wflib.pda.client.theme;

import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.wf.wflib.ui.api.theme.PdaTheme;
import com.wf.wflib.ui.api.theme.ThemeSkin;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class PdaThemesTest {
    private static final String BASE = """
            {"name":"T","colors":{"back":"#000000","bar":"#000000","panel":"#000000","hover":"#000000","press":"#000000",
            "edge":"#000000","hi":"#000000","text":"#FFFFFF","dim":"#888888","accent":"#FF0000","alert":"#FF0000",
            "field":"#000000","caret":"#FFFFFF","select":"#66FF0000"}%s}""";

    private static PdaThemeJson.Entry parse(String extra) {
        return PdaThemeJson.parse("t", JsonParser.parseString(BASE.formatted(extra.isEmpty() ? "" : "," + extra)).getAsJsonObject());
    }

    @Test
    void bundledFallbackIsPresentBeforeAnyReload() {
        PdaTheme wf2 = PdaThemes.get(PdaThemes.FALLBACK);
        assertEquals("wf2", wf2.id());
        assertSame(wf2, PdaThemes.get("missing-resource-pack"));
        assertEquals(0xFFA4281D, wf2.accent());
        assertEquals(0xFFE0E0E0, wf2.text());
        assertEquals("wflib:wf2", wf2.font().toString());
        assertEquals(ThemeSkin.Shape.ANGLED, wf2.skin().button().shape());
        assertEquals(ThemeSkin.Border.OUTLINE, wf2.skin().button().border());
        assertEquals(ThemeSkin.Border.INSET, wf2.skin().panel().border());
        assertTrue(wf2.ore().getAsJsonObject("tones").has("red"));
    }

    @Test
    void effectsStayWithinCaps() {
        PdaTheme t = PdaThemes.get(PdaThemes.FALLBACK);
        assertTrue(t.scanlines() >= 0 && t.scanlines() <= PdaTheme.MAX_SCANLINES);
        assertTrue(t.vignette() >= 0 && t.vignette() <= PdaTheme.MAX_VIGNETTE);
        assertTrue(t.noise() >= 0 && t.noise() <= PdaTheme.MAX_NOISE);
        assertTrue(t.flicker() >= 0 && t.flicker() <= PdaTheme.MAX_FLICKER);
        assertTrue(t.gleam() >= 0 && t.gleam() <= PdaTheme.MAX_GLEAM);
    }

    @Test
    void installReplacesRegistryAndRequiresFallback() {
        PdaTheme before = PdaThemes.get(PdaThemes.FALLBACK);
        assertThrows(IllegalStateException.class, () -> PdaThemes.install(List.of(parse(""))));
        assertSame(before, PdaThemes.get(PdaThemes.FALLBACK));
        var pack = PdaThemeJson.parse("wf2", JsonParser.parseString(BASE.formatted("")).getAsJsonObject());
        PdaThemes.install(List.of(pack));
        try {
            assertEquals(0xFFFF0000, PdaThemes.get("wf2").accent());
            assertSame(PdaThemes.get("wf2"), PdaThemes.get("t"));
        } finally {
            PdaThemes.install(List.of(new PdaThemeJson.Entry(0, before)));
        }
    }

    @Test
    void platesParseAndRejectBadInput() {
        var skin = parse("\"skin\":{\"button\":{\"shape\":\"angled\",\"cut\":3,\"border\":\"outline\",\"hover\":\"fill\","
                + "\"selectedEdge\":\"#A4281D\"}}").theme().skin();
        assertEquals(ThemeSkin.Hover.FILL, skin.button().hover());
        assertEquals(0xFFA4281D, skin.button().selectedEdge());
        assertNull(skin.panel());
        assertEquals(PdaThemeJson.DEFAULT_ORDER, parse("").order());
        assertTrue(parse("").theme().ore().isEmpty());
        assertThrows(JsonParseException.class, () -> parse("\"skin\":{\"button\":{\"shape\":\"round\"}}"));
        assertThrows(JsonParseException.class, () -> parse("\"scanlines\":0.9"));
        assertThrows(JsonParseException.class, () -> parse("\"skin\":{\"controls\":{\"nope\":\"#000000\"}}"));
        assertThrows(JsonParseException.class, () -> PdaThemeJson.parse("t",
                JsonParser.parseString("{\"name\":\"T\",\"colors\":{}}").getAsJsonObject()));
    }

    @Test
    void argbExpressionsPreserveAllUnsignedColourBits() {
        assertEquals(4294967295d, PdaTheme.unsigned(0xFFFFFFFF));
        assertEquals(0d, PdaTheme.unsigned(0));
    }
}
