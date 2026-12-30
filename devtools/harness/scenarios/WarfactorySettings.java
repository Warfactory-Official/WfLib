import com.google.gson.*;
import dev.golem.harness.api.*;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.*;

/** Sliders of the editor ({@code OF=Land height,Coast detail TO=0.6}): how long until the globe shows each, and how much of it changes. Makes no world. */
public class WarfactorySettings implements Scenario {
    public void run(Client c) throws Exception {
        List<String> of = List.of(System.getenv("OF").split(","));
        double to = Double.parseDouble(System.getenv("TO"));
        if (!on(c, "WfEditorScreen")) open(c);
        BufferedImage was = done(c, "0_before");
        for (String s : of) {
            JsonObject w = find(c, s + "  ");
            String before = w.get("message").getAsString();
            c.click(w.get("x").getAsDouble() + w.get("width").getAsDouble() * to, w.get("center_y").getAsDouble());
            long t = System.nanoTime();
            c.waitTicks(3);
            String after = find(c, s + "  ").get("message").getAsString();
            c.mouseMove(300, 10);
            BufferedImage first = was;
            for (int k = 0; k < 200 && differ(was, first) < 0.5; k++) {
                c.waitTicks(5);
                first = ImageIO.read(c.screenshot("first").toFile());
            }
            double seen = (System.nanoTime() - t) / 1e9;
            BufferedImage now = done(c, s.replace(' ', '_'));
            System.out.printf("[set] %-26s -> %-26s %4.1f s until seen, %4.1f s until applied, %.1f%% of the globe changed%n", before, after, seen, took(t), differ(was, now));
            was = now;
        }
    }

    static long applied;

    static double took(long since) {
        return (applied - since) / 1e9;
    }

    /** The picture once "updating..." has gone, and the globe stands still. */
    static BufferedImage done(Client c, String name) throws Exception {
        for (int k = 0; k < 200; k++) {
            BufferedImage i = ImageIO.read(c.screenshot(name).toFile());
            int yellow = 0;
            for (int y = 560; y < 715; y++) for (int x = 478; x < 580; x++) {
                int p = i.getRGB(x, y);
                if ((p >> 16 & 255) > 240 && (p >> 8 & 255) > 240 && (p & 255) < 110) yellow++;
            }
            if (yellow < 40) break;
            c.waitTicks(15);
        }
        applied = System.nanoTime();
        return still(c, name);
    }

    static void open(Client c) throws Exception {
        if (c.inWorld()) c.leaveWorld(90_000);
        c.waitTicks(20);
        press(c, "Singleplayer");
        c.waitTicks(40);
        if (!on(c, "CreateWorldScreen")) press(c, "Create New World");
        for (int k = 0; k < 100 && !on(c, "CreateWorldScreen"); k++) c.waitTicks(5);
        c.waitTicks(10);
        press(c, "World");
        for (int k = 0; k < 14 && !find(c, "World Type: ").get("message").getAsString().endsWith("Warfactory Star System"); k++) press(c, find(c, "World Type: ").get("message").getAsString());
        press(c, "Customize");
        for (int k = 0; k < 300 && all(c).stream().noneMatch(w -> w.get("message").getAsString().contains("Globe")); k++) c.waitTicks(10);
        c.waitTicks(40);
    }

    /** The globe once it stands still and is no finer than a moment ago. */
    static BufferedImage still(Client c, String name) throws Exception {
        BufferedImage last = null;
        for (int k = 0; k < 14; k++) {
            c.waitTicks(20);
            Path p = c.screenshot(name);
            BufferedImage now = ImageIO.read(p.toFile());
            if (last != null && k > 2 && differ(last, now) < 0.05) return now;
            last = now;
        }
        return last;
    }

    static double differ(BufferedImage a, BufferedImage b) {
        int n = 0, d = 0;
        for (int y = 80; y < 520; y += 2) for (int x = 560; x < 1190; x += 2) {
            int p = a.getRGB(x, y), q = b.getRGB(x, y);
            n++;
            if (Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255)) > 30) d++;
        }
        return 100.0 * d / n;
    }

    static boolean on(Client c, String screen) throws Exception {
        String shown = c.screenClass();
        return shown != null && shown.endsWith(screen);
    }

    static List<JsonObject> all(Client c) throws Exception {
        return c.screen().getAsJsonArray("widgets").asList().stream().map(JsonElement::getAsJsonObject).filter(w -> w.has("message")).toList();
    }

    /** The widget whose text begins so, scrolled into the panel. */
    static JsonObject find(Client c, String text) throws Exception {
        for (int k = 0; k < 80; k++) {
            JsonObject w = all(c).stream().filter(x -> x.get("message").getAsString().startsWith(text)).findFirst().orElseThrow(() -> new AssertionError(text + " is not there"));
            double y = w.get("center_y").getAsDouble();
            if (!on(c, "WfEditorScreen") || y > 34 && y < 350) return w;
            c.mouseMove(100, 200);
            c.scroll(y > 200 ? -2 : 2);
            c.waitTicks(1);
        }
        throw new AssertionError(text + " cannot be scrolled to");
    }

    static void press(Client c, String text) throws Exception {
        JsonObject w = all(c).stream().filter(x -> x.get("message").getAsString().equals(text)).findFirst().orElseThrow(() -> new AssertionError(text + " is not there"));
        c.click(w.get("center_x").getAsDouble(), w.get("center_y").getAsDouble());
        c.waitTicks(5);
    }
}
