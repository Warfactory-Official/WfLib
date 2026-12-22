package com.wf.wflib.pda.client.theme;

import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.pda.api.client.PdaThemeState;
import com.wf.wflib.ui.api.theme.PdaTheme;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.profiling.ProfilerFiller;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Installed themes by id, in {@code order} then id. Source: {@code assets/<ns>/pda_themes/<path>.json}; id =
 * {@code <path>} in {@code wflib}, else {@code <ns>:<path>}. Per id the highest pack whose file parses wins.
 * The jar's {@link #FALLBACK} is installed at class load, so lookups never see an empty registry; every resource
 * reload replaces the registry and must still contain {@link #FALLBACK}.
 */
@EventBusSubscriber(modid = WFLib.MODID, value = Dist.CLIENT)
public final class PdaThemes {
    public static final String FALLBACK = "wf2";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final FileToIdConverter FILES = FileToIdConverter.json("pda_themes");

    private static volatile Map<String, PdaTheme> themes = bundled();

    private PdaThemes() {
    }

    private static Map<String, PdaTheme> bundled() {
        String path = "/assets/" + WFLib.MODID + "/pda_themes/" + FALLBACK + ".json";
        try (var in = PdaThemes.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing from jar: " + path);
            }
            PdaTheme theme = PdaThemeJson.parse(FALLBACK,
                    JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject()).theme();
            return Map.of(FALLBACK, theme);
        } catch (IOException e) {
            throw new IllegalStateException(path, e);
        }
    }

    @SubscribeEvent
    static void onRegisterListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new SimplePreparableReloadListener<List<PdaThemeJson.Entry>>() {
            @Override
            protected List<PdaThemeJson.Entry> prepare(ResourceManager manager, ProfilerFiller profiler) {
                return read(manager);
            }

            @Override
            protected void apply(List<PdaThemeJson.Entry> entries, ResourceManager manager, ProfilerFiller profiler) {
                install(entries);
                PdaThemeState.reload();
            }
        });
    }

    private static List<PdaThemeJson.Entry> read(ResourceManager manager) {
        List<PdaThemeJson.Entry> out = new ArrayList<>();
        for (ResourceLocation file : FILES.listMatchingResources(manager).keySet()) {
            ResourceLocation named = FILES.fileToId(file);
            String id = WFLib.MODID.equals(named.getNamespace()) ? named.getPath() : named.toString();
            List<Resource> stack = manager.getResourceStack(file);
            for (int i = stack.size() - 1; i >= 0; i--) {
                Resource pack = stack.get(i);
                try (Reader in = pack.openAsReader()) {
                    out.add(PdaThemeJson.parse(id, JsonParser.parseReader(in).getAsJsonObject()));
                    break;
                } catch (Exception e) {
                    LOGGER.error("PDA theme {} from {} rejected: {}", file, pack.sourcePackId(), e.toString());
                }
            }
        }
        return out;
    }

    /** Fails if {@link #FALLBACK} is absent. */
    public static void install(List<PdaThemeJson.Entry> entries) {
        Map<String, PdaTheme> next = new LinkedHashMap<>();
        entries.stream()
                .sorted(Comparator.<PdaThemeJson.Entry>comparingInt(PdaThemeJson.Entry::order)
                        .thenComparing(e -> e.theme().id()))
                .forEach(e -> next.put(e.theme().id(), e.theme()));
        if (!next.containsKey(FALLBACK)) {
            throw new IllegalStateException("pda_themes/" + FALLBACK + ".json missing or invalid");
        }
        themes = Collections.unmodifiableMap(next);
    }

    /** The theme {@code id}, else {@link #FALLBACK}. */
    public static PdaTheme get(String id) {
        PdaTheme theme = themes.get(id);
        return theme != null ? theme : themes.get(FALLBACK);
    }
}
