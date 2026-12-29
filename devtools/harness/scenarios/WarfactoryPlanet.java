import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.golem.harness.api.*;

import java.util.List;

/**
 * A new "Warfactory Star System" world from the title screen on: the wfworld editor on a planet, the star system editor from there and
 * back, applied and created; then the ground by day, a road over a cube edge from both sides, and the planet from above.
 * Run: {@code java -jar golem-harness.jar --config devtools/harness/harness.json run WarfactoryPlanet.java --echo}.
 */
public class WarfactoryPlanet implements Scenario {

    public void run(Client c) throws Exception {
        String name = "Planet " + System.currentTimeMillis() / 1000 % 1_000_000;
        c.markLog();
        if (c.inWorld()) c.leaveWorld(90_000);
        c.waitTicks(20);
        fresh(c, name);
        for (int k = 0; k < 14 && !message(c, "World Type: ").equals("World Type: Warfactory Star System"); k++) press(c, message(c, "World Type: "));
        Expect.equal("World Type: Warfactory Star System", message(c, "World Type: "), "the world type is offered");
        press(c, "Customize");
        await(c, "WfEditorScreen", 200);
        for (int k = 0; k < 200 && c.logSinceMark(".*Worldgen preview new world.*compiled.*").isEmpty(); k++) c.waitTicks(10);
        c.waitTicks(400);
        c.screenshot("editor");
        press(c, "Star system...");
        await(c, "SystemEditorScreen", 100);
        c.waitTicks(60);
        c.screenshot("star_system");
        for (int k = 0; k < 6 && !on(c, "WfEditorScreen"); k++) {
            c.key("escape");
            c.waitTicks(10);
        }
        Expect.that(on(c, "WfEditorScreen"), "the star system editor goes back to the world editor, not to " + c.screenClass());
        c.waitTicks(60);
        c.screenshot("editor_again");
        for (int k = 0; k < 20 && !has(c, "Apply to new world"); k++) {
            c.mouseMove(100, 200);
            c.scroll(-10);
            c.waitTicks(4);
        }
        pressLike(c, "Apply to new world");
        await(c, "CreateWorldScreen", 400);
        c.waitTicks(40);
        press(c, "Create New World");
        for (int k = 0; k < 900 && !c.inWorld(); k++) {
            Expect.that(!on(c, "ConfirmScreen"), "no warning of anything experimental");
            c.waitTicks(4);
        }
        c.waitInWorld(180_000);
        c.waitTicks(200);
        System.out.println("[WarfactoryPlanet] " + c.status());
        c.cmd("gamemode spectator");
        c.cmd("gamerule doDaylightCycle false");
        c.cmd("time set 6000");
        c.waitTicks(200);
        c.screenshot("spawn");
        String save = c.currentWorld();
        c.leaveWorld(90_000);
        c.joinWorld(save, 120_000);
        c.waitTicks(60);
        Expect.that(c.screenClass() == null, "it opens again with no question asked");
        c.logSinceMark(".*(\\[preview\\]|Server universe|map reveal|Can't keep up).*").forEach(System.out::println);
        System.out.println("[WarfactoryPlanet] world " + c.currentWorld());
        // The voice download needs a network and files of its own.
        List<String> errors = c.logSinceMark(".*(/(ERROR|FATAL)[]]|OpenGL debug message.*type=ERROR).*").stream().filter(l -> !l.contains("VoiceDelivery")).toList();
        Expect.that(errors.isEmpty(), "no errors: " + errors);
    }

    static void fresh(Client c, String name) throws Exception {
        press(c, "Singleplayer");
        c.waitTicks(40);
        if (!on(c, "CreateWorldScreen")) press(c, "Create New World");
        await(c, "CreateWorldScreen", 200);
        c.waitTicks(20);
        for (JsonElement w : c.screen().getAsJsonArray("widgets")) {
            if (!w.getAsJsonObject().has("value")) continue;
            click(c, w.getAsJsonObject());
            JsonObject p = new JsonObject();
            p.addProperty("key", "a");
            p.addProperty("hold_ticks", 1);
            p.addProperty("mods", 2);
            c.send("key", p);
            c.waitTicks(5);
            c.type(name);
            break;
        }
        for (int k = 0; k < 3 && !message(c, "Game Mode: ").equals("Game Mode: Creative"); k++) press(c, message(c, "Game Mode: "));
        press(c, "World");
    }

    static void await(Client c, String screen, int tries) throws Exception {
        for (int k = 0; k < tries && !on(c, screen); k++) c.waitTicks(5);
        Expect.that(on(c, screen), screen + " opens; there is " + c.screenClass());
        c.waitTicks(10);
    }

    static boolean on(Client c, String screen) throws Exception {
        String shown = c.screenClass();
        return shown != null && shown.endsWith(screen);
    }

    static List<JsonObject> like(Client c, String text) throws Exception {
        return c.screen().getAsJsonArray("widgets").asList().stream().map(JsonElement::getAsJsonObject)
                .filter(w -> w.has("message") && w.get("message").getAsString().contains(text)).toList();
    }

    static boolean has(Client c, String text) throws Exception {
        return like(c, text).stream().anyMatch(w -> w.get("center_y").getAsDouble() > 30 && w.get("center_y").getAsDouble() < 350
                && (!w.has("visible") || w.get("visible").getAsBoolean()));
    }

    static void pressLike(Client c, String text) throws Exception {
        List<JsonObject> there = like(c, text);
        Expect.that(!there.isEmpty(), text + " is on " + c.screenClass());
        click(c, there.get(0));
    }

    static void press(Client c, String text) throws Exception {
        for (JsonObject w : like(c, text)) {
            if (!w.get("message").getAsString().equals(text)) continue;
            click(c, w);
            return;
        }
        throw new AssertionError(text + " is not on " + c.screenClass() + ": " + c.screen());
    }

    static void click(Client c, JsonObject w) throws Exception {
        c.click(w.get("center_x").getAsDouble(), w.get("center_y").getAsDouble());
        c.waitTicks(5);
    }

    static String message(Client c, String begins) throws Exception {
        for (JsonObject w : like(c, begins)) if (w.get("message").getAsString().startsWith(begins)) return w.get("message").getAsString();
        throw new AssertionError("nothing that begins with " + begins + " on " + c.screenClass());
    }
}
