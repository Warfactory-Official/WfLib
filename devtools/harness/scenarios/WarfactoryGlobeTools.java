import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.golem.harness.api.*;

import java.util.List;

/** Tools on the editor's globe: turning, a spawn area, a resource zone and where it is lit up. Makes no world; run it in a client that is up. */
public class WarfactoryGlobeTools implements Scenario {

    public void run(Client c) throws Exception {
        c.markLog();
        if (c.inWorld()) c.leaveWorld(90_000);
        if (on(c, "WfEditorScreen")) {
            press(c, "Done");
            press(c, "Customize");
            for (int k = 0; k < 300 && like(c, "Globe").isEmpty(); k++) c.waitTicks(10);
        } else {
            c.waitTicks(20);
            press(c, "Singleplayer");
            c.waitTicks(40);
            if (!on(c, "CreateWorldScreen")) press(c, "Create New World");
            for (int k = 0; k < 100 && !on(c, "CreateWorldScreen"); k++) c.waitTicks(5);
            c.waitTicks(10);
            press(c, "World");
            for (int k = 0; k < 14 && !text(c, "World Type: ").equals("World Type: Warfactory Star System"); k++) press(c, text(c, "World Type: "));
            press(c, "Customize");
            for (int k = 0; k < 300 && like(c, "Globe").isEmpty(); k++) c.waitTicks(10);
        }
        c.waitTicks(60);
        if (!like(c, "Globe: off").isEmpty()) press(c, "Globe: off");
        drag(c, 440, 180, 520, 140);
        c.waitTicks(30);
        c.screenshot("turned");
        press(c, text(c, "World"));
        press(c, text(c, "Terrain"));
        press(c, text(c, "Spawn areas"));
        press(c, "Place area: off");
        drag(c, 440, 150, 470, 150);
        c.waitTicks(200);
        c.screenshot("spawn");
        press(c, "Place area: on");
        press(c, text(c, "Spawn areas"));
        press(c, "target id");
        c.type("wflib:anomaly_site_tier_1");
        press(c, "+ weight");
        press(c, "Place: off");
        drag(c, 400, 180, 440, 180);
        c.waitTicks(200);
        press(c, text(c, "Resource layers"));
        press(c, text(c, "World"));
        for (String view : List.of("real", "biomes", "classes", "terrain")) press(c, view);
        c.waitTicks(200);
        c.screenshot("density");
        for (int k = 0; k < 3; k++) c.key("right");
        c.waitTicks(20);
        c.screenshot("by_keys");
        List<String> errors = c.logSinceMark(".*(/(ERROR|FATAL)[]]|OpenGL debug message.*type=ERROR|\\[globe\\]).*").stream().filter(l -> !l.contains("VoiceDelivery")).toList();
        Expect.that(errors.isEmpty(), "no errors: " + errors);
    }

    static void drag(Client c, double x, double y, double toX, double toY) throws Exception {
        c.mouseMove(x, y);
        c.waitTicks(2);
        c.keyDown("mouse.left");
        for (int k = 1; k <= 8; k++) {
            c.mouseMove(x + (toX - x) * k / 8, y + (toY - y) * k / 8);
            c.waitTicks(1);
        }
        c.keyUp("mouse.left");
        c.waitTicks(5);
    }

    static boolean on(Client c, String screen) throws Exception {
        String shown = c.screenClass();
        return shown != null && shown.endsWith(screen);
    }

    static List<JsonObject> like(Client c, String text) throws Exception {
        return c.screen().getAsJsonArray("widgets").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(w -> w.has("message") && w.get("message").getAsString().contains(text)).toList();
    }

    static String text(Client c, String text) throws Exception {
        return like(c, text).stream().map(w -> w.get("message").getAsString()).filter(m -> m.startsWith(text) || m.endsWith(" " + text)).findFirst()
                .orElseThrow(() -> new AssertionError(text + " is not there"));
    }

    /** Scrolls the editor's panel until the button is in it. */
    static void press(Client c, String text) throws Exception {
        for (int k = 0; k < 60; k++) {
            JsonObject w = like(c, text).stream().filter(x -> x.get("message").getAsString().replaceAll("\u00a7.", "").equals(text)).findFirst()
                    .orElseThrow(() -> new AssertionError(text + " is not there: " + messages(c)));
            double y = w.get("center_y").getAsDouble();
            if (!on(c, "WfEditorScreen") || text.equals("Done") || y > 34 && y < 350) {
                c.click(w.get("center_x").getAsDouble(), y);
                c.waitTicks(5);
                return;
            }
            c.mouseMove(100, 200);
            c.scroll(y > 200 ? -2 : 2);
            c.waitTicks(1);
        }
        throw new AssertionError(text + " cannot be scrolled to");
    }

    static String messages(Client c) {
        try {
            return like(c, "").stream().map(w -> w.get("message").getAsString()).toList().toString();
        } catch (Exception e) {
            return e.toString();
        }
    }
}
