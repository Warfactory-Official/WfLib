package com.wf.wflib.pda.api.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.wf.wflib.pda.music.BackgroundImage;
import com.wf.wflib.pda.music.BackgroundListPacket;
import com.wf.wflib.pda.music.MusicListRequestPacket;
import com.wf.wflib.pda.music.client.MusicNet;
import com.wf.wflib.pda.api.client.PdaThemeState.Token;
import com.wf.wflib.ui.api.Signals;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.network.PacketDistributor;
import org.slf4j.Logger;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import com.wf.wflib.pda.client.PdaBackground;

/**
 * PDA-wide player preferences: panel opacity and a server background image, persisted in
 * {@code resources/wflib/pda.json}. Signals {@code pda.th_*} and the accessors follow the active theme
 * ({@link com.wf.wflib.ui.api.theme.PdaTheme}); opacity applies to every theme.
 */
public final class PdaTheme {
    static final float MIN_OPACITY = 0.05F;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final long SAVE_DELAY_MS = 700;

    /** {@code background} = server file name, "" = none. */
    private static final class Data {
        float opacity = 1;
        String background = "";
    }

    /** One background list line; {@code name} "" = none. */
    public record Choice(String name, String label) {
    }

    private static Data data;
    private static long dirtyAt;

    private static List<Choice> choices = List.of(new Choice("", "NONE"));
    private static boolean listing;
    private static String status = "";
    private static boolean loading;
    private static int requested;
    private static boolean restored;

    private PdaTheme() {
    }

    public static void register() {
        var pda = PdaShell.PDA;
        Signals.num(pda, "th_accent", s -> argb(accent()));
        Signals.num(pda, "th_text", s -> argb(text()));
        Signals.num(pda, "th_dim", s -> argb(dim()));
        Signals.num(pda, "th_panel", s -> argb(faded(Token.PANEL.argb())));
        Signals.num(pda, "th_back", s -> argb(Token.BACK.argb()));
        Signals.num(pda, "th_bar", s -> argb(faded(Token.BAR.argb())));
        Signals.num(pda, "th_edge", s -> argb(Token.EDGE.argb()));
        Signals.num(pda, "th_hover", s -> argb(Token.HOVER.argb()));
        Signals.num(pda, "th_press", s -> argb(Token.PRESS.argb()));
        Signals.num(pda, "th_button", s -> argb(Token.PANEL.argb()));
        Signals.bool(pda, "has_bg", s -> PdaBackground.present());
    }

    private static double argb(int argb) {
        return argb & 0xFFFFFFFFL;
    }

    /** Theme colour with its alpha scaled by the panel opacity. */
    private static int faded(int argb) {
        return Math.round((argb >>> 24) * opacity()) << 24 | argb & 0xFFFFFF;
    }

    private static Path file() {
        return FMLPaths.GAMEDIR.get().resolve("resources/wflib/pda.json");
    }

    private static Data data() {
        if (data == null) {
            data = new Data();
            try {
                Path f = file();
                if (Files.isRegularFile(f) && Files.size(f) < (64 << 10)) {
                    Data read = GSON.fromJson(Files.readString(f, StandardCharsets.UTF_8), Data.class);
                    if (read != null) {
                        data.opacity = Float.isNaN(read.opacity) ? 1 : Math.clamp(read.opacity, MIN_OPACITY, 1);
                        data.background = read.background != null && BackgroundImage.validName(read.background)
                                ? read.background : "";
                    }
                }
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("PDA preferences unreadable, using defaults: {}", e.toString());
            }
        }
        return data;
    }

    /** Debounced save of {@link #setOpacity}. Every colour accessor polls. */
    private static void poll() {
        if (dirtyAt != 0 && Util.getMillis() - dirtyAt > SAVE_DELAY_MS) {
            flush();
        }
    }

    private static void flush() {
        dirtyAt = 0;
        String json = GSON.toJson(data());
        Util.ioPool().execute(() -> {
            try {
                Path f = file();
                Files.createDirectories(f.getParent());
                Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
                Files.writeString(tmp, json, StandardCharsets.UTF_8);
                Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException e) {
                LOGGER.warn("PDA preferences not saved: {}", e.toString());
            }
        });
    }

    /** ARGB for canvas drawing, of the active theme. */
    public static int accent() {
        poll();
        return Token.ACCENT.argb();
    }

    public static int text() {
        return Token.TEXT.argb();
    }

    public static int dim() {
        return Token.DIM.argb();
    }

    /** The active theme; never null. */
    public static com.wf.wflib.ui.api.theme.PdaTheme current() {
        return PdaThemeState.theme();
    }

    public static float opacity() {
        return data().opacity;
    }

    public static void setOpacity(float v) {
        data().opacity = Math.clamp(v, MIN_OPACITY, 1);
        dirtyAt = Util.getMillis();
    }

    public static void reset() {
        data().opacity = 1;
        dirtyAt = Util.getMillis();
        select("");
    }

    // ---- background -------------------------------------------------------------------------------------

    static boolean hasBackground() {
        return PdaBackground.present();
    }

    public static String background() {
        return data().background;
    }

    public static List<Choice> choices() {
        return choices;
    }

    public static boolean listing() {
        return listing;
    }

    public static String status() {
        return status;
    }

    public static void refresh() {
        listing = true;
        PacketDistributor.sendToServer(MusicListRequestPacket.BACKGROUNDS);
    }

    public static void accept(BackgroundListPacket packet) {
        List<Choice> out = new ArrayList<>(packet.names().size() + 1);
        out.add(new Choice("", "NONE"));
        for (String name : packet.names()) {
            if (BackgroundImage.validName(name)) {
                out.add(new Choice(name, name.substring(0, name.lastIndexOf('.'))));
            }
        }
        choices = List.copyOf(out);
        listing = false;
        String saved = background();
        if (!saved.isEmpty() && !PdaBackground.present() && !loading) {
            if (choices.stream().anyMatch(c -> c.name().equals(saved))) {
                load(saved);
            } else {
                status = "BACKGROUND GONE FROM SERVER";
            }
        }
    }

    /** Once per world join: ask for the saved background. */
    public static void restore() {
        poll();
        if (Minecraft.getInstance().level == null) {
            restored = false;
        } else if (!restored && !background().isEmpty()) {
            restored = true;
            refresh();
        }
    }

    public static void select(String name) {
        data().background = name;
        flush();
        if (name.isEmpty()) {
            MusicNet.BACKGROUND.cancel();
            loading = false;
            requested++;
            status = "";
            PdaBackground.show(null);
        } else {
            load(name);
        }
    }

    private static void load(String name) {
        int mine = ++requested;
        loading = true;
        status = "LOADING...";
        MusicNet.BACKGROUND.fetch(name).whenComplete((bytes, error) -> {
            if (error instanceof CancellationException) {
                return;
            }
            if (error != null || bytes == null) {
                Minecraft.getInstance().execute(() -> {
                    if (mine == requested) {
                        loading = false;
                        status = "SERVER REFUSED THE IMAGE";
                    }
                });
                return;
            }
            Util.backgroundExecutor().execute(() -> {
                NativeImage image = PdaBackground.prepare(bytes);
                Minecraft.getInstance().execute(() -> {
                    if (mine != requested) {
                        if (image != null) {
                            image.close();
                        }
                        return;
                    }
                    loading = false;
                    if (image == null) {
                        status = "NOT A VALID IMAGE";
                        return;
                    }
                    status = "";
                    PdaBackground.show(image);
                });
            });
        });
    }
}
