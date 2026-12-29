import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.golem.harness.api.*;

import java.util.List;

/** The world editor's preview of a planet: Space Core's globe in each view, near to and turned, the flat map, and after the star system editor. Makes no world. */
public class WarfactoryGlobe implements Scenario {

    public void run(Client c) throws Exception {
        c.markLog();
        if (c.inWorld()) c.leaveWorld(90_000);
        c.waitTicks(20);
        press(c, "Singleplayer");
        c.waitTicks(40);
        if (!on(c, "CreateWorldScreen")) press(c, "Create New World");
        for (int k = 0; k < 100 && !on(c, "CreateWorldScreen"); k++) c.waitTicks(5);
        c.waitTicks(10);
        press(c, "World");
        for (int k = 0; k < 14 && !begins(c, "World Type: ").equals("World Type: Warfactory Star System"); k++) press(c, begins(c, "World Type: "));
        press(c, "Customize");
        for (int k = 0; k < 300 && like(c, "Globe").isEmpty(); k++) c.waitTicks(10);
        Expect.that(!like(c, "Globe").isEmpty(), "there is a globe");
        for (int k = 0; k < 5; k++) {
            c.waitTicks(30);
            c.screenshot("real_" + k);
        }
        c.waitTicks(500);
        c.screenshot("real_done");
        c.mouseMove(440, 200);
        for (int k = 0; k < 9; k++) c.scroll(1);
        c.waitTicks(500);
        c.screenshot("near");
        for (int k = 0; k < 9; k++) c.scroll(-1);
        c.waitTicks(60);
        press(c, "real");
        c.waitTicks(200);
        c.screenshot("biomes");
        press(c, "Star system...");
        for (int k = 0; k < 100 && !on(c, "SystemEditorScreen"); k++) c.waitTicks(5);
        c.waitTicks(30);
        for (int k = 0; k < 6 && !on(c, "WfEditorScreen"); k++) {
            c.key("escape");
            c.waitTicks(10);
        }
        c.waitTicks(100);
        c.screenshot("after_star_system");
        pressLike(c, "Globe");
        c.waitTicks(100);
        c.screenshot("flat");
        List<String> errors = c.logSinceMark(".*(/(ERROR|FATAL)[]]|OpenGL debug message.*type=ERROR|\\[globe\\]).*").stream().filter(l -> !l.contains("VoiceDelivery")).toList();
        Expect.that(errors.isEmpty(), "no errors: " + errors);
    }

    static boolean on(Client c, String screen) throws Exception {
        String shown = c.screenClass();
        return shown != null && shown.endsWith(screen);
    }

    static List<JsonObject> like(Client c, String text) throws Exception {
        return c.screen().getAsJsonArray("widgets").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(w -> w.has("message") && w.get("message").getAsString().contains(text)).toList();
    }

    static String begins(Client c, String text) throws Exception {
        return like(c, text).stream().map(w -> w.get("message").getAsString()).filter(m -> m.startsWith(text)).findFirst().orElseThrow();
    }

    static void pressLike(Client c, String text) throws Exception {
        JsonObject w = like(c, text).get(0);
        c.click(w.get("center_x").getAsDouble(), w.get("center_y").getAsDouble());
        c.waitTicks(5);
    }

    static void press(Client c, String text) throws Exception {
        JsonObject w = like(c, text).stream().filter(x -> x.get("message").getAsString().equals(text)).findFirst().orElseThrow(() -> new AssertionError(text + " is not there"));
        c.click(w.get("center_x").getAsDouble(), w.get("center_y").getAsDouble());
        c.waitTicks(5);
    }
}
