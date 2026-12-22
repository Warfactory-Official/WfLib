package com.wf.wflib.missile.client;

import com.wf.wflib.cam.api.client.CameraFeedCache;
import com.wf.wflib.cam.api.client.CameraTarget;
import com.wf.wflib.cam.api.CameraFeed;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.UiLayouts;
import com.wf.wflib.ui.api.widget.Feed;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Sized;
import net.minecraft.client.Minecraft;
import net.minecraft.locale.Language;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.network.chat.Component;
import com.wf.wflib.platform.ids.Ids;

import static com.wf.wflib.ui.api.Ui.*;

/**
 * The seeker picture on the HUD, layout {@code wflib:tv}: full view letterboxed, or picture-in-picture top
 * right (34% of the width). Subject {@code tv} exists while a TV round is linked.
 */
public final class TvHud {
    public static final ResourceLocation LAYOUT = Ids.of(WFLib.MODID, "tv");
    public static final Subject<TvHud> TV = Subject.register("tv", TvHud.class, TvHud::active);

    private static final TvHud INSTANCE = new TvHud();
    private static final String TEXT = "#ff6bff7d";
    private static final String DIM = "#ff4a6a55";
    private static final String ALERT = "#ffaa2222";

    private static UiInstance instance;
    private static String hint = "";
    private static long hintAt;
    private static Component hintLink;
    private static Component hintView;
    private static Language hintLanguage;

    private TvHud() {
    }

    private static TvHud active() {
        return TvClient.missileId() == 0 ? null : INSTANCE;
    }

    /** Key names re-read once a second; text rebuilt only when a key or the language changed. */
    private static String hint() {
        long now = System.currentTimeMillis();
        if (now - hintAt > 1000) {
            hintAt = now;
            Component link = TvKeys.LINK.getTranslatedKeyMessage();
            Component view = TvKeys.VIEW.getTranslatedKeyMessage();
            Language language = Language.getInstance();
            if (language != hintLanguage || !link.equals(hintLink) || !view.equals(hintView)) {
                hintLink = link;
                hintView = view;
                hintLanguage = language;
                hint = Component.translatable("wflib.tv.hint", link, view).getString();
            }
        }
        return hint;
    }

    private static String reason() {
        int id = TvClient.missileId();
        CameraFeed feed = CameraFeedCache.feed(id);
        String key = TvClient.lost() ? "wflib.tv.lost" : feed == null ? "wflib.tv.linking"
                : !feed.usable() ? "wflib.tv.range" : "wflib.tv.terrain";
        return Language.getInstance().getOrDefault(key);
    }

    public static void register() {
        Signals.num(TV, "missile", t -> TvClient.missileId());
        Signals.bool(TV, "full", t -> TvClient.full());
        Signals.bool(TV, "lost", t -> TvClient.lost());
        Signals.bool(TV, "picture", t -> !TvClient.lost() && CameraFeedCache.texture(TvClient.missileId()) != null
                && CameraFeedCache.drawable(TvClient.missileId()));
        Signals.num(TV, "ax", t -> TvClient.markerX());
        Signals.num(TV, "ay", t -> TvClient.markerY());
        Signals.num(TV, "sx", t -> TvClient.stickX());
        Signals.num(TV, "sy", t -> TvClient.stickY());
        Signals.text(TV, "reason", 64, t -> reason());
        Signals.text(TV, "hint", 96, t -> hint());
        double aspect = CameraTarget.ASPECT;
        String w = "(tv.full ? min(ui.width, round(ui.height * " + aspect + ")) : round(ui.width * 0.34))";
        String h = "round(" + w + " / " + aspect + ")";
        String ringR = "(" + h + ") * 0.06";
        String ringX = "(" + w + ") / 2 + tv.ax * (" + w + ") / 2";
        String ringY = "(" + h + ") / 2 - tv.ay * (" + h + ") / 2";
        String x = "(tv.full ? floor((ui.width - " + w + ") / 2) : ui.width - " + w + " - 6)";
        String y = "(tv.full ? floor((ui.height - " + h + ") / 2) : 6)";
        UiLayouts.register(layout(LAYOUT, when("tv.present", stack(
                when("tv.full", rect("ui.width", "ui.height", "#ff000000"),
                        at(x + " - 1", y + " - 1", rect("(" + w + ") + 2", "(" + h + ") + 2", "#ff101418"))),
                at(x, y, new Sized(w, h, Point.TOP_LEFT, false, stack(
                        when("!tv.picture", stack(rect(w, h, "#ff05080a"),
                                place("floor((" + w + ") / 2)", "(" + h + ") / 2 - 4", Point.TOP,
                                        shadowed("{tv.reason}", "tv.lost ? " + ALERT + " : " + TEXT)))),
                        new Feed("tv.lost ? 0 : tv.missile", w, h),
                        when("tv.picture", stack(
                                arc(ringX, ringY, ringR, "1.5", "0", "360", TEXT),
                                arc(ringX + " + tv.sx * (" + ringR + " - 2)", ringY + " + tv.sy * (" + ringR + " - 2)",
                                        "2", "0", "0", "360", TEXT)))))),
                when("tv.full", at(x + " + 8", y + " + (" + h + ") - 12", text("{tv.hint}", DIM)),
                        place(x + " + (" + w + ")", y + " + (" + h + ") + 3", Point.TOP_RIGHT, text("{tv.hint}", DIM)))))));
        UiHud.addSource(UiHud.Layer.MAIN, Ids.of(WFLib.MODID, "tv"), 0, out -> {
            if (TvClient.missileId() == 0 || Minecraft.getInstance().player == null) {
                return;
            }
            if (instance == null || !instance.current()) {
                instance = UiLayouts.get(LAYOUT).instantiate();
            }
            out.add(instance);
        });
    }
}
