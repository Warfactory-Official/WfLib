package com.wf.wflib.drone.client;

import com.wf.gemrender.ui.Canvas;
import com.wf.wflib.cam.api.client.CameraFeedCache;
import com.wf.wflib.cam.api.client.CameraLink;
import com.wf.wflib.drone.api.DroneTask;
import com.wf.wflib.drone.DroneActionPacket;
import com.wf.wflib.drone.DroneDispatchPacket;
import com.wf.wflib.drone.DroneProgramPacket;
import com.wf.wflib.drone.api.DroneProgram;
import com.wf.wflib.drone.api.DroneStatus;
import com.wf.wflib.drone.DroneStatusRequestPacket;
import com.wf.wflib.drone.api.PdaDrones;
import com.wf.wflib.drone.api.RemoteBody;
import com.wf.wflib.map.api.Marker;
import com.wf.wflib.ui.api.Binder;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiEval;
import com.wf.wflib.ui.api.Widget;
import com.wf.wflib.ui.api.WidgetDef;
import com.mojang.blaze3d.platform.InputConstants;
import com.wf.wflib.ui.api.input.UiAction;
import com.wf.wflib.ui.api.input.TextLine;
import com.wf.wflib.ui.api.input.UiKeyboard;
import com.wf.wflib.ui.api.input.UiDrag;
import com.wf.wflib.ui.api.widget.Button;
import com.wf.wflib.ui.api.widget.Feed;
import com.wf.wflib.ui.api.widget.Point;
import com.wf.wflib.ui.api.widget.Sized;
import com.wf.wflib.ui.api.widget.TextField;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.lwjgl.glfw.GLFW;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import com.wf.wflib.map.api.client.MarkerClient;
import com.wf.wflib.map.api.client.WFMaps;
import com.wf.wflib.pda.api.client.PdaApp;
import com.wf.wflib.pda.api.client.PdaApps;
import com.wf.wflib.pda.api.client.PdaClient;
import com.wf.wflib.pda.api.client.PdaShell;
import com.wf.wflib.pda.api.client.PdaThemeState.Token;
import com.wf.wflib.pda.api.client.PdaText;
import com.wf.wflib.pda.api.client.PdaLog;
import com.wf.wflib.pda.api.client.PdaTheme;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.pda.api.client.PdaPopup;
import com.wf.wflib.pda.api.client.PdaSounds;
import com.wf.wflib.ui.api.widget.Text;
import com.wf.wflib.platform.ids.Ids;

import static com.wf.wflib.ui.api.Ui.at;
import static com.wf.wflib.ui.api.Ui.drag;
import static com.wf.wflib.ui.api.Ui.list;
import static com.wf.wflib.ui.api.Ui.place;
import static com.wf.wflib.ui.api.Ui.rect;
import static com.wf.wflib.ui.api.Ui.stack;
import static com.wf.wflib.ui.api.Ui.text;
import static com.wf.wflib.ui.api.Ui.when;

/**
 * PDA Drones app: station + every linked body (wflib drone, other mods' UAVs) left; right MAP ({@link DroneMapPane},
 * order for the recipient), CAMERA (feed, straight controls), LOG (replies, typed orders per {@link DroneCommand}).
 * Recipient = selected autonomous body, else nearest pad. Routes and the queue on every map ({@link DroneMapLayer}).
 * Server state polled while open, slower while a PDA is carried (map routes).
 */
public final class DronesApp implements PdaApp {
    private static final ResourceLocation ID = Ids.of(WFLib.MODID, "drones");
    private static final ResourceLocation MAP_APP = Ids.of(WFLib.MODID, "map");
    private static final int REFRESH_TICKS = 10;
    /** PDA carried, app closed: keeps map routes current. */
    private static final int CARRIED_REFRESH_TICKS = 40;
    /** Camera pad, per client tick while held: degrees at zoom 1, zoom steps. */
    private static final double CAM_STEP = 2.5;
    private static final double ZOOM_STEP = 0.25;
    /** Left, up, down, right, zoom out, zoom in. */
    private static final int[] PAD_KEYS = {GLFW.GLFW_KEY_LEFT, GLFW.GLFW_KEY_UP, GLFW.GLFW_KEY_DOWN, GLFW.GLFW_KEY_RIGHT,
            GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_PAGE_UP};
    /** Drag units -> degrees at zoom 1. */
    private static final double DRAG_GAIN = 0.35;

    private static final int LEFT_W = 110;
    private static final float MAP_W = PdaShell.APP_WIDTH - LEFT_W - 2;
    private static final float MAP_H = 150;
    private static final int KIND_STEP = 44;
    private static final DroneMapPane MAP_PANE = new DroneMapPane(MAP_W, MAP_H);
    private static final DronesApp INSTANCE = new DronesApp();
    static final Subject<DronesApp> APP = Subject.register("pda_drones", DronesApp.class, () -> INSTANCE);
    static final Subject<Row> ROW = Subject.register("pda_drone", Row.class);
    static final Subject<Row> SELECTED = Subject.register("pda_dronesel", Row.class, DronesApp::current);

    private static final List<Row> ROWS = new ArrayList<>();
    private static final List<PdaLog.Line> REPLIES = new ArrayList<>();
    private static final int REPLY_LINES = 40;
    private static final DroneTask.Kind[] KINDS = {DroneTask.Kind.MOVE_TO, DroneTask.Kind.LOITER,
            DroneTask.Kind.COLLECT, DroneTask.Kind.DELIVER, DroneTask.Kind.STRIKE, DroneTask.Kind.MINELAY};
    private static final String[] NAMES = {"Go to", "Patrol", "Pick up", "Deliver", "Strike", "Mines"};
    private static final String[] ORDERS = {"Fly to ", "Patrol around ", "Pick up at ", "Deliver to ", "Strike at ", "Lay mines at "};
    private static final String[] MISSING = {"", "", "cargo hook", "goods", "charges", "mines"};
    private static final int MAP = 0;
    private static final int CAMERA = 1;
    private static final int LOG = 2;
    private static final int NOTE_TICKS = 120;
    private static final boolean[] OFFERED = new boolean[KINDS.length];
    private static DroneStatus.Pad pad;
    private static String route = "";
    private static int view;
    /** Station picked although an autonomous body is selected. */
    private static boolean station;
    private static String note = "";
    private static boolean noteBad;
    private static int noteUntil;
    /** Station launches only: a body in the air has its route. */
    private static boolean indirect;
    private static int kind;
    /** Crosshair reach for LOOK, blocks. */
    private static final double LOOK_RANGE = 512;
    private static final double ALT_STEP = 10;
    /** Picked place; null = none. */
    @Nullable
    private static Vec3 custom;
    private static final TextLine INPUT = new TextLine(160, DronesApp::submit);
    /** Unsent waypoint queue; SEND flies it as one program. */
    private static final List<DroneTask> QUEUE = new ArrayList<>();
    private static String targetLabel = "";
    private static int selected;
    private static boolean open;
    private static int ticks;

    /** Strings resolved once per server update. */
    public record Row(DroneStatus.Entry entry, String name, String detail, String info, String ammo) {
        static Row of(DroneStatus.Entry e) {
            String status = plain(e.status());
            String name = Character.toUpperCase(e.name().charAt(0)) + e.name().substring(1);
            if (!e.loaded()) {
                return new Row(e, name, status, "", "");
            }
            String info = String.format(Locale.ROOT, "Link %d%%, %s %d%%, %s", Math.round(e.link() * 100),
                    e.electric() ? "charge" : "fuel", Math.round(e.fuel() * 100), distance(e.distance()));
            return new Row(e, name, (e.task().isEmpty() ? status : doing(e.task())) + ", " + distance(e.distance()),
                    info, String.join("   ", e.ammo()));
        }

        boolean live() {
            return this.entry.feedId() != 0;
        }

        boolean autonomous() {
            return !this.entry.offers().isEmpty();
        }

        boolean connectable() {
            return this.entry.refusal().isEmpty() || this.entry.status().equals("ASLEEP");
        }
    }

    private DronesApp() {
    }

    public static void register() {
        Signals.num(APP, "count", a -> ROWS.size());
        Signals.items(APP, "rows", a -> ROWS, ROW);
        Signals.num(APP, "feed", a -> feed());
        Signals.bool(APP, "picture", a -> feed() != 0 && CameraFeedCache.drawable(feed()));
        Signals.text(ROW, "name", PdaShell.TEXT_MAX, Row::name);
        Signals.text(ROW, "detail", PdaShell.TEXT_MAX, Row::detail);
        Signals.bool(ROW, "selected", r -> r == current() && !station);
        Signals.bool(ROW, "live", Row::live);
        Signals.bool(ROW, "loaded", r -> r.entry().loaded());
        Signals.num(ROW, "fuel", r -> r.entry().fuel());
        Signals.text(ROW, "charge", PdaShell.TEXT_MAX, r -> Math.round(r.entry().fuel() * 100) + "%");
        Signals.text(SELECTED, "name", PdaShell.TEXT_MAX, Row::name);
        Signals.text(SELECTED, "status", PdaShell.TEXT_MAX, r -> plain(r.entry().status()));
        Signals.text(SELECTED, "info", PdaShell.TEXT_MAX, Row::info);
        Signals.text(SELECTED, "task", PdaShell.TEXT_MAX, Row::detail);
        Signals.text(SELECTED, "ammo", PdaShell.TEXT_MAX, Row::ammo);
        Signals.text(SELECTED, "refusal", PdaShell.TEXT_MAX, r -> plain(r.entry().refusal()));
        Signals.bool(SELECTED, "live", Row::live);
        Signals.bool(SELECTED, "low", r -> r.entry().loaded() && r.entry().fuel() < 0.2f);
        Signals.bool(SELECTED, "connectable", Row::connectable);
        Signals.num(APP, "view", a -> view);
        Signals.bool(APP, "station", a -> recipientRow() == null);
        Signals.bool(APP, "pad", a -> pad != null);
        Signals.bool(APP, "padready", a -> pad != null && !pad.offers().isEmpty());
        Signals.text(APP, "paddistance", PdaShell.TEXT_MAX, a -> pad == null ? "" : distance(pad.distance()));
        Signals.bool(APP, "ready", a -> ready());
        Signals.bool(APP, "place", a -> !route.isEmpty() && custom != null);
        Signals.bool(APP, "queued", a -> !QUEUE.isEmpty());
        Signals.text(APP, "order", PdaShell.TEXT_MAX, a -> orderLine());
        Signals.text(APP, "why", PdaShell.TEXT_MAX, a -> why());
        Signals.bool(APP, "bad", a -> noted() ? noteBad : route.isEmpty() || custom != null && !OFFERED[kind]);
        Signals.bool(APP, "noted", a -> noted());
        Signals.bool(APP, "ways", a -> recipientRow() == null && pad != null && KINDS[kind] == DroneTask.Kind.DELIVER);
        Signals.bool(APP, "indirect", a -> indirect);
        Signals.text(APP, "queue", PdaShell.TEXT_MAX, a -> queueLine());
        Signals.bool(APP, "direct", a -> current() != null && current().autonomous());
        Signals.bool(APP, "fullmap", a -> WFMaps.hasFullscreen());
        for (int i = 0; i < KINDS.length; i++) {
            int k = i;
            Signals.bool(APP, "offer_" + KINDS[i].id(), a -> OFFERED[k]);
            Signals.bool(APP, "kind_" + KINDS[i].id(), a -> kind == k);
        }
        NeoForge.EVENT_BUS.addListener(DronesApp::onTick);
        PdaApps.register(INSTANCE, 960);
    }

    public static void accept(DroneStatus status) {
        ROWS.clear();
        for (DroneStatus.Entry e : status.drones()) {
            ROWS.add(Row.of(e));
        }
        selected = ROWS.isEmpty() ? 0 : Math.clamp(selected, 0, ROWS.size() - 1);
        pad = status.pad().orElse(null);
        offers();
        link();
        map();
    }

    private static void map() {
        if (Minecraft.getInstance().player != null) {
            DroneMapLayer.publish(ROWS, recipientRow(), QUEUE, origin());
        }
    }

    /** Null = the order goes to the nearest pad. */
    @Nullable
    static Row recipientRow() {
        Row row = current();
        return !station && row != null && row.autonomous() ? row : null;
    }

    /** Where the next order starts from. */
    static Vec3 origin() {
        Row row = recipientRow();
        if (row != null && !row.entry().route().isEmpty()) {
            return row.entry().route().getFirst();
        }
        Vec3 at = stationAt();
        return row == null && at != null ? at : Minecraft.getInstance().player.position();
    }

    @Nullable
    static Vec3 stationAt() {
        return pad == null ? null : Vec3.atCenterOf(pad.pos());
    }

    static List<DroneTask> queue() {
        return QUEUE;
    }

    @Nullable
    static Vec3 target() {
        return custom;
    }

    static String targetName() {
        return targetLabel;
    }

    private static void offers() {
        Arrays.fill(OFFERED, false);
        Row row = recipientRow();
        List<String> offered;
        if (row != null) {
            offered = row.entry().offers();
            route = row.name();
        } else if (pad != null) {
            offered = pad.offers();
            route = "station, " + distance(pad.distance());
        } else {
            route = "";
            return;
        }
        for (int i = 0; i < KINDS.length; i++) {
            OFFERED[i] = offered.contains(KINDS[i].id());
        }
    }

    private static boolean ready() {
        return !route.isEmpty() && (custom != null ? OFFERED[kind] : !QUEUE.isEmpty());
    }

    private static boolean noted() {
        return ticks < noteUntil;
    }

    private static String orderLine() {
        if (custom != null) {
            return ORDERS[kind] + targetLabel;
        }
        return QUEUE.isEmpty() ? NAMES[kind] : stops("Fly ");
    }

    private static String stops(String before) {
        return before + QUEUE.size() + (QUEUE.size() == 1 ? " stop" : " stops");
    }

    private static String why() {
        if (noted()) {
            return note;
        }
        if (route.isEmpty()) {
            return "No station near and no linked drone";
        }
        Row row = recipientRow();
        if (custom != null && !OFFERED[kind]) {
            return row != null ? MISSING[kind].isEmpty() ? "This drone cannot do that"
                    : "This drone carries no " + MISSING[kind] : pad.offers().isEmpty()
                    ? "The station has no drone ready to fly" : "The station has no " + MISSING[kind] + " loaded";
        }
        if (custom == null && QUEUE.isEmpty()) {
            return "Click the map to pick a place";
        }
        return "From " + (row != null ? row.name() : "the station") + (QUEUE.isEmpty() || custom == null ? ""
                : stops(", ") + " on the way");
    }

    private static String doing(String task) {
        String verb = task.toLowerCase(Locale.ROOT).split("\\s", 2)[0];
        return switch (verb) {
            case "move" -> "On the way";
            case "hold" -> "Holding";
            case "loiter" -> "Patrol";
            case "deliver" -> "Delivery";
            case "collect" -> "Collecting";
            case "mine" -> "Mines";
            case "exfil" -> "Going home";
            default -> plain(verb);
        };
    }

    /** "OUT OF RANGE" -> "Out of range". */
    private static String plain(String text) {
        String low = text.toLowerCase(Locale.ROOT).replace('_', ' ');
        return low.isEmpty() ? low : Character.toUpperCase(low.charAt(0)) + low.substring(1);
    }

    public static void reply(String line) {
        REPLIES.add(new PdaLog.Line(line, line.startsWith("err") ? Token.ALERT.argb() : Token.TEXT.argb()));
        if (REPLIES.size() > REPLY_LINES) {
            REPLIES.removeFirst();
        }
        if (!line.startsWith(">")) {
            noteBad = line.startsWith("err");
            String text = noteBad ? line.substring(line.indexOf(':') + 1).trim() : line;
            note = text.isEmpty() ? text : Character.toUpperCase(text.charAt(0)) + text.substring(1);
            noteUntil = ticks + NOTE_TICKS;
        }
    }

    static String distance(int metres) {
        return metres >= 1000 ? String.format(Locale.ROOT, "%.1f km", metres / 1000.0)
                : String.format(Locale.ROOT, "%d m", metres);
    }

    /** Side markers in this dimension. */
    static List<Marker> markers() {
        Minecraft mc = Minecraft.getInstance();
        List<Marker> out = new ArrayList<>();
        if (mc.level != null) {
            for (Marker m : MarkerClient.markers()) {
                if (m.dimension().equals(mc.level.dimension().location())) {
                    out.add(m);
                }
            }
        }
        return out;
    }

    /** {@code label} null = coordinates. */
    static void pick(Vec3 at, @Nullable String label) {
        custom = at;
        targetLabel = label != null ? label : (int) Math.floor(at.x) + " " + (int) Math.floor(at.z);
        noteUntil = 0;
    }

    static Vec3 centre(Marker m) {
        return new Vec3(m.pos().getX() + 0.5, m.pos().getY(), m.pos().getZ() + 0.5);
    }

    /** Typed names, against the local player; only used while one exists. */
    private static final DroneCommand.Places PLACES = new DroneCommand.Places() {
        @Override
        public Vec3 self() {
            return Minecraft.getInstance().player.position();
        }

        @Nullable
        @Override
        public Vec3 look() {
            HitResult hit = Minecraft.getInstance().player.pick(LOOK_RANGE, 1.0f, false);
            return hit.getType() == HitResult.Type.MISS ? null : hit.getLocation();
        }

        @Nullable
        @Override
        public Vec3 marker(String name) {
            List<Marker> markers = markers();
            if (name.matches("#\\d{1,3}")) {
                int i = Integer.parseInt(name.substring(1)) - 1;
                return i < markers.size() ? centre(markers.get(i)) : null;
            }
            for (Marker m : markers) {
                if (m.label().equalsIgnoreCase(name)) {
                    return centre(m);
                }
            }
            return null;
        }

        @Override
        public Vec3 picked() {
            return custom != null ? custom : self();
        }
    };

    /** Stops first, then the picked mission at the picked place. */
    private static void send() {
        if (!ready()) {
            return;
        }
        List<DroneTask> tasks = new ArrayList<>(QUEUE);
        if (custom != null) {
            tasks.add(KINDS[kind].at(custom));
        }
        reply("> " + String.join("  >  ", tasks.stream().map(DronesApp::step).toList()));
        if (program(tasks)) {
            QUEUE.clear();
            custom = null;
            map();
        }
    }

    private static void addStop() {
        if (custom == null) {
            return;
        }
        if (QUEUE.size() >= DroneTask.MAX_STEPS - 1) {
            reply("err: no room for more stops");
            return;
        }
        enqueue((KINDS[kind] == DroneTask.Kind.COLLECT ? DroneTask.Kind.COLLECT : DroneTask.Kind.MOVE_TO).at(custom));
        custom = null;
        noteUntil = 0;
    }

    private static void enqueue(DroneTask task) {
        if (QUEUE.size() >= DroneTask.MAX_STEPS) {
            reply("err: queue full (" + DroneTask.MAX_STEPS + ")");
            return;
        }
        QUEUE.add(task);
        reply("queued " + QUEUE.size() + ": " + step(task));
        map();
    }

    static void sendQueue() {
        if (QUEUE.isEmpty()) {
            reply("err: queue empty");
            return;
        }
        reply("> send " + QUEUE.size() + " steps");
        if (program(List.copyOf(QUEUE))) {
            QUEUE.clear();
            map();
        }
    }

    static void clearQueue() {
        QUEUE.clear();
        map();
    }

    static int queued() {
        return QUEUE.size();
    }

    /** "Go to 100 200", "Hold 300 400", "Go home". */
    private static String step(DroneTask task) {
        Vec3 at = task.at();
        int k = List.of(KINDS).indexOf(task.kind());
        String what = task instanceof DroneTask.Exfil ? "Go home" : task instanceof DroneTask.Loiter l && l.stationary()
                ? "Hold" : k >= 0 ? NAMES[k] : plain(task.kind().id());
        return at == null ? what : String.format(Locale.ROOT, "%s %d %d", what, (int) Math.floor(at.x),
                (int) Math.floor(at.z));
    }

    private static String queueLine() {
        if (QUEUE.isEmpty()) {
            return "No stops yet";
        }
        List<String> steps = new ArrayList<>(QUEUE.size());
        for (int i = 0; i < QUEUE.size(); i++) {
            steps.add((i + 1) + " " + step(QUEUE.get(i)));
        }
        return String.join("  >  ", steps);
    }

    /** Control row: a linked body's own position stands in for the unused target. */
    private static void control(String verb, double arg, String echo) {
        if (Minecraft.getInstance().player != null) {
            reply("> " + echo);
            order(verb, PLACES.self(), arg);
        }
    }

    private static Optional<UUID> recipientId() {
        Row row = current();
        return row != null && row.autonomous() ? Optional.of(row.entry().id()) : Optional.empty();
    }

    /** Selected autonomous body or pad in reach. */
    static boolean orderable() {
        return !route.isEmpty();
    }

    static String recipient() {
        return route.isEmpty() ? "none" : route;
    }

    private static void order(String verb, Vec3 at, double arg) {
        if (route.isEmpty()) {
            reply("err: no autonomous drone or pad");
            return;
        }
        PacketDistributor.sendToServer(new DroneDispatchPacket(verb, at.x, at.y, at.z, arg, recipientId()));
    }

    /** @return false = nothing to send it to */
    private static boolean program(List<DroneTask> tasks) {
        if (route.isEmpty()) {
            reply("err: no autonomous drone or pad");
            return false;
        }
        PacketDistributor.sendToServer(new DroneProgramPacket(DroneProgram.of(tasks), recipientId(), indirect && recipientId().isEmpty()));
        return true;
    }

    /** Map right-click: {@code verb} at {@code at}, now or onto the queue. */
    static void mapOrder(String verb, Vec3 at, boolean queue) {
        DroneTask task = DroneCommand.task(new DroneCommand.Order(verb, at, 0));
        if (queue) {
            enqueue(task);
        } else {
            reply("> " + step(task) + " (map)");
            program(List.of(task));
        }
    }

    static void mapTarget(Vec3 at) {
        pick(at, null);
    }

    /** Command line under the log. */
    private static void submit(String line) {
        String cmd = line.trim();
        if (cmd.isEmpty() || Minecraft.getInstance().player == null) {
            return;
        }
        reply("> " + cmd);
        String[] w = cmd.toLowerCase(Locale.ROOT).split("\\s+");
        switch (w[0]) {
            case "help", "?" -> DroneCommand.HELP.forEach(DronesApp::reply);
            case "clear" -> REPLIES.clear();
            case "send" -> sendQueue();
            case "cancel" -> {
                clearQueue();
                reply("queue cleared");
            }
            case "undo" -> {
                if (QUEUE.isEmpty()) {
                    reply("err: queue empty");
                } else {
                    reply("removed " + step(QUEUE.removeLast()));
                    map();
                }
            }
            case "queue" -> reply(queueLine());
            case "connect" -> {
                Row row = current();
                if (row == null || !row.connectable()) {
                    reply("err: " + (row == null ? "no drone selected" : row.entry().refusal()));
                } else {
                    act(PdaDrones.Action.CONNECT);
                    PdaClient.lower();
                }
            }
            case "select" -> {
                Row row = w.length == 2 ? rowNamed(w[1]) : null;
                if (row == null) {
                    reply("err: select <#n|name>");
                } else {
                    select(row);
                    reply(row.name() + " selected");
                }
            }
            default -> {
                try {
                    boolean add = w[0].equals("add");
                    List<DroneCommand.Order> orders = DroneCommand.parseAll(add ? cmd.substring(3) : cmd, PLACES);
                    DroneCommand.Order first = orders.getFirst();
                    if (orders.size() == 1 && first.verb().equals("target")) {
                        pick(first.at(), null);
                    } else if (!add && orders.size() == 1 && PdaDrones.CONTROLS.contains(first.verb())) {
                        order(first.verb(), first.at(), first.arg());
                    } else {
                        List<DroneTask> tasks = new ArrayList<>(orders.size());
                        for (DroneCommand.Order o : orders) {
                            tasks.add(DroneCommand.task(o));
                        }
                        if (add) {
                            tasks.forEach(DronesApp::enqueue);
                        } else {
                            program(tasks);
                        }
                    }
                } catch (IllegalArgumentException e) {
                    reply("err: " + e.getMessage());
                }
            }
        }
    }

    /** {@code #n} / {@code n} = list position, else callsign. */
    @Nullable
    private static Row rowNamed(String ref) {
        String digits = ref.startsWith("#") ? ref.substring(1) : ref;
        if (digits.matches("\\d{1,3}")) {
            int i = Integer.parseInt(digits) - 1;
            return i >= 0 && i < ROWS.size() ? ROWS.get(i) : null;
        }
        for (Row row : ROWS) {
            if (row.name().equalsIgnoreCase(ref)) {
                return row;
            }
        }
        return null;
    }

    /** Linked bodies, last server status. */
    public static List<Row> rows() {
        return ROWS;
    }

    private static Row current() {
        return selected < ROWS.size() ? ROWS.get(selected) : null;
    }

    /** Selected body's feed while it holds {@link CameraLink}; else 0. */
    private static int feed() {
        Row row = current();
        return row != null && row.live() && CameraLink.active() && CameraLink.feedId() == row.entry().feedId()
                ? row.entry().feedId() : 0;
    }

    /** Open app => {@link CameraLink} follows the selected live body. */
    private static void link() {
        if (!open) {
            return;
        }
        Row row = current();
        int wanted = row == null || view != CAMERA ? 0 : row.entry().feedId();
        if (wanted != 0 && !(CameraLink.active() && CameraLink.feedId() == wanted)) {
            CameraLink.open(wanted);
        } else if (wanted == 0 && CameraLink.active() && owned()) {
            CameraLink.close();
        }
    }

    private static boolean owned() {
        for (Row row : ROWS) {
            if (row.live() && row.entry().feedId() == CameraLink.feedId()) {
                return true;
            }
        }
        return false;
    }

    private static void select(Object item) {
        int index = ROWS.indexOf(item);
        if (index < 0) {
            return;
        }
        station = false;
        if (index != selected) {
            selected = index;
            PacketDistributor.sendToServer(new DroneActionPacket(PdaDrones.Action.SELECT, index));
        }
        offers();
        link();
    }

    @Nullable
    private static Row rowOf(int feedId) {
        for (Row row : ROWS) {
            if (row.live() && row.entry().feedId() == feedId) {
                return row;
            }
        }
        return null;
    }

    /** Linked body's name; null = no Drones row shows {@code feedId}. */
    @Nullable
    public static String name(int feedId) {
        Row row = rowOf(feedId);
        return row == null ? null : row.name();
    }

    public static boolean controllable(int feedId) {
        Row row = rowOf(feedId);
        return row != null && row.connectable();
    }

    /** CONNECT the body behind {@code feedId}; PDA lowered. */
    public static void control(int feedId) {
        Row row = rowOf(feedId);
        if (row != null && row.connectable()) {
            select(row);
            PacketDistributor.sendToServer(new DroneActionPacket(PdaDrones.Action.CONNECT, ROWS.indexOf(row)));
            PdaClient.lower();
        }
    }

    private static void show(int next) {
        view = next;
        link();
    }

    private static void act(PdaDrones.Action action) {
        if (current() != null) {
            PacketDistributor.sendToServer(new DroneActionPacket(action, selected));
        }
    }

    private static void onTick(ClientTickEvent.Post event) {
        ticks++;
        MAP_PANE.show(open && view == MAP);
        padTick();
        boolean carried = PdaClient.carried() && Minecraft.getInstance().getConnection() != null;
        if (open ? ticks % REFRESH_TICKS == 0 : carried && ticks % CARRIED_REFRESH_TICKS == 0) {
            PacketDistributor.sendToServer(DroneStatusRequestPacket.INSTANCE);
        } else if (!carried && !ROWS.isEmpty() && !open) {
            ROWS.clear();
            DroneMapLayer.clear();
        }
    }

    /** Arrows / Page keys move the linked feed's camera: PDA in hand, no text field focused. */
    private static void padTick() {
        if (CameraLink.active() && PdaClient.held() && UiKeyboard.focused() == null
                && Minecraft.getInstance().screen == null) {
            long window = Minecraft.getInstance().getWindow().getWindow();
            for (int i = 0; i < PAD_KEYS.length; i++) {
                if (InputConstants.isKeyDown(window, PAD_KEYS[i])) {
                    pad(i);
                }
            }
        }
    }

    private static void pad(int key) {
        double step = CAM_STEP / Math.max(1.0, CameraLink.zoom());
        switch (key) {
            case 0 -> CameraLink.pan(-step, 0);
            case 1 -> CameraLink.pan(0, -step);
            case 2 -> CameraLink.pan(0, step);
            case 3 -> CameraLink.pan(step, 0);
            case 4 -> CameraLink.zoomBy(-ZOOM_STEP);
            default -> CameraLink.zoomBy(ZOOM_STEP);
        }
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public Component title() {
        return Component.translatable("wflib.pda.app.drones");
    }

    @Override
    public boolean visible(LocalPlayer player) {
        return PdaClient.held();
    }

    @Override
    public void opened() {
        open = true;
        ticks = 0;
        PacketDistributor.sendToServer(DroneStatusRequestPacket.INSTANCE);
        link();
    }

    @Override
    public void closed() {
        open = false;
        MAP_PANE.show(false);
        if (feed() != 0) {
            CameraLink.close();
        }
    }

    @Override
    public WidgetDef build() {
        int leftW = LEFT_W;
        float mapW = MAP_W;
        float mapH = MAP_H;
        int x = leftW + 2;
        float h = PdaShell.APP_HEIGHT;
        float cardW = leftW - 8;
        String low = "#fff08a7d";
        String good = "#ff6cc277";
        String warn = "#ffe9a94f";
        UiDrag pan = new UiDrag() {
            @Override
            public void drag(Object item, float dx, float dy) {
                if (feed() != 0) {
                    double gain = DRAG_GAIN / Math.max(1.0, CameraLink.zoom());
                    CameraLink.pan(dx * gain, dy * gain);
                }
            }

            @Override
            public boolean wheel(Object item, float amount) {
                if (feed() == 0) {
                    return false;
                }
                CameraLink.zoomBy(amount);
                return true;
            }
        };

        String charge = "pda_drone.fuel < 0.2 ? " + low + " : pda_drone.fuel < 0.7 ? " + warn + " : " + good;
        WidgetDef row = card(DronesApp::select, "pda_drone.selected", cardW, 31, stack(
                pos(5, 3, label("{pda_drone.name}", PdaShell.TEXT, cardW - 34, 1)),
                when("pda_drone.loaded", stack(
                        place(num(cardW - 5), "3", Point.TOP_RIGHT, text("{pda_drone.charge}", charge)),
                        pos(5, 25, rect(num(cardW - 10), "2", PdaShell.EDGE)),
                        pos(5, 25, rect("pda_drone.fuel * " + num(cardW - 10), "2", charge)))),
                pos(5, 14, label("{pda_drone.detail}", PdaShell.DIM, cardW - 10, 0.85f))));
        WidgetDef port = card(item -> {
            station = true;
            offers();
            show(MAP);
            if (pad != null) {
                DroneMapPane.centre(stationAt());
            }
        }, "pda_drones.station", cardW, 26, stack(
                pos(5, 3, label("Station", PdaShell.TEXT, cardW - 44, 1)),
                place(num(cardW - 5), "3", Point.TOP_RIGHT, label("{pda_drones.paddistance}", PdaShell.DIM, 36, 0.85f)),
                pos(5, 14, when("pda_drones.padready", label("Ready to launch", good, cardW - 10, 0.85f),
                        when("pda_drones.pad", label("No drone ready", low, cardW - 10, 0.85f),
                                label("None near you", PdaShell.DIM, cardW - 10, 0.85f))))));
        WidgetDef left = stack(
                pos(4, 4, tab("Map", MAP, 28)), pos(34, 4, tab("Camera", CAMERA, 42)), pos(78, 4, tab("Log", LOG, 28)),
                pos(4, 23, port),
                pos(5, 54, label("Linked drones", PdaShell.DIM, cardW, 0.85f)),
                pos(4, 65, list("pda_drones.rows", 31, 3, num(cardW), num(h - 69), PdaShell.EDGE, row)),
                when("pda_drones.count == 0", pos(5, 68, PdaShell.wrap(
                        "None yet. Sneak and use the PDA on a drone, or send one from a station.", PdaShell.DIM,
                        cardW - 4, 6))));

        WidgetDef[] kinds = new WidgetDef[KINDS.length];
        for (int i = 0; i < KINDS.length; i++) {
            int k = i;
            String id = KINDS[i].id();
            kinds[i] = pos(x + 4 + i * KIND_STEP, mapH + 5, key(NAMES[i], "true", "pda_drones.kind_" + id,
                    "pda_drones.offer_" + id + " ? " + PdaShell.TEXT + " : " + PdaShell.DIM, KIND_STEP - 2, 14, () -> kind = k));
        }
        float right = PdaShell.APP_WIDTH - 4;
        WidgetDef mapView = stack(
                pos(x + 8, mapH / 2f - 10, when("!pda_drones.fullmap", PdaShell.wrap("No map mod installed. Type orders on the Log tab.",
                        PdaShell.DIM, mapW - 16, 2))),
                pos(x, 0, MAP_PANE),
                pos(right - 14, 4, key("+", 14, 13, () -> MAP_PANE.zoom(1))),
                pos(right - 14, 19, key("-", 14, 13, () -> MAP_PANE.zoom(-1))),
                pos(right - 30, 34, key("Me", 30, 13, DroneMapPane::centre)),
                when("pda_drones.fullmap", pos(right - 44, mapH - 17, key("Full map", 44, 13,
                        () -> PdaClient.open(PdaApps.get(MAP_APP))))),
                stack(kinds),
                when("pda_drones.ways", stack(
                        pos(x + 4, mapH + 25, label("Route", PdaShell.DIM, 28, 0.85f)),
                        pos(x + 32, mapH + 22, key("Direct", "true", "!pda_drones.indirect", PdaShell.TEXT, 40, 13,
                                () -> indirect = false)),
                        pos(x + 74, mapH + 22, key("Indirect", "true", "pda_drones.indirect", PdaShell.TEXT, 44, 13,
                                () -> indirect = true)),
                        pos(x + 122, mapH + 25, when("pda_drones.indirect",
                                label("Detour, hidden, not tracked", PdaShell.DIM, 146, 0.85f),
                                label("Straight there and back", PdaShell.DIM, 146, 0.85f)))),
                        when("pda_drones.queued", pos(x + 4, mapH + 25, label("{pda_drones.queue}", PdaShell.DIM,
                                mapW - 8, 0.85f)))),
                pos(x + 4, mapH + 42, label("{pda_drones.order}", PdaShell.TEXT, 130, 1)),
                pos(x + 4, mapH + 58, label("{pda_drones.why}", "pda_drones.bad ? " + low + " : pda_drones.noted ? "
                        + good + " : " + PdaShell.DIM, mapW - 8, 0.85f)),
                when("pda_drones.queued", pos(right - 130, mapH + 38, key("Undo", 32, 16, () -> submit("undo")))),
                pos(right - 96, mapH + 38, key("Add stop", "pda_drones.place", 48, 16, DronesApp::addStop)),
                pos(right - 46, mapH + 38, key("Send", "pda_drones.ready", "pda_drones.ready", "pda_drones.ready ? "
                        + PdaShell.TEXT + " : " + PdaShell.DIM, 46, 16, DronesApp::send)));

        String has = "pda_dronesel.present";
        String straight = "pda_drones.direct";
        WidgetDef cameraView = stack(
                pos(x, 0, feed(mapW, mapH, pan)),
                when(has, stack(
                        pos(x + 4, 4, rect("104", "12", "#e0101214")),
                        pos(x + 8, 6, label("{pda_dronesel.name}", "#ffffffff", 96, 1)),
                        pos(right - 144, 4, rect("144", "12", "#e0101214")),
                        place(num(right - 4), "6", Point.TOP_RIGHT, label("{pda_dronesel.info}", "pda_dronesel.low ? "
                                + low + " : #ffffffff", 160, 0.85f)),
                        pos(x + 4, mapH - 14, new Cells(mapW - 8)),
                        pos(x + 4, mapH + 6, label("{pda_dronesel.task}", PdaShell.TEXT, 150, 1)),
                        pos(x + 4, mapH + 18, when("pda_dronesel.connectable", label("{pda_dronesel.ammo}",
                                PdaShell.DIM, 176, 0.85f), label("{pda_dronesel.refusal}", low, 176, 0.85f)))),
                        pos(x + 4, mapH + 6, label("Pick a drone on the left", PdaShell.DIM, 150, 1))),
                pos(right - 82, mapH + 6, key("Take control", has + " && pda_dronesel.connectable",
                        has + " && pda_dronesel.connectable", PdaShell.TEXT, 82, 18, () -> {
                            act(PdaDrones.Action.CONNECT);
                            PdaClient.lower();
                        })),
                pos(x + 4, mapH + 31, key("Hold here", straight, 64, 15, () -> control("stop", 0, "hold"))),
                pos(x + 71, mapH + 31, key("Go home", straight, 64, 15, () -> control("rtb", 0, "rtb"))),
                pos(x + 138, mapH + 31, key("Land", straight, 40, 15, () -> control("land", 0, "land"))),
                pos(x + 181, mapH + 31, key("Lower", straight, 42, 15,
                        () -> control("climb", -ALT_STEP, "alt -" + (int) ALT_STEP))),
                pos(x + 226, mapH + 31, key("Higher", straight, 42, 15,
                        () -> control("climb", ALT_STEP, "alt +" + (int) ALT_STEP))),
                pos(x + 4, mapH + 51, key("View", "pda_drones.feed != 0", 40, 15, CameraLink::cycleMode)),
                pos(x + 47, mapH + 51, key("Full screen", "pda_drones.feed != 0", 62, 15,
                        () -> PdaClient.fullscreen(feed()))),
                pos(x + 112, mapH + 51, key("Unlink", has, 42, 15, () -> act(PdaDrones.Action.REMOVE))),
                pos(x + 160, mapH + 55, when("pda_drones.noted", label("{pda_drones.why}", "pda_drones.bad ? " + low
                        + " : " + good, 108, 0.85f))));

        WidgetDef logView = stack(
                pos(x + 4, 5, label("{pda_drones.queue}", PdaShell.DIM, mapW - 60, 0.85f)),
                pos(right - 50, 3, key("Clear", "pda_drones.queued", 50, 13, () -> submit("cancel"))),
                pos(x + 4, 20, new PdaLog(REPLIES, mapW - 8, h - 40)),
                pos(x + 4, h - 17, new TextField(INPUT, "> ", mapW - 8, 13, 0xFF101210, 0xFF787F76,
                        PdaTheme.accent(), PdaTheme.text(), PdaTheme.accent())));
        return stack(PdaShell.panel(leftW, h), pos(x - 2, 0, rect("2", num(h), PdaShell.EDGE)),
                pos(x, 0, PdaShell.panel(mapW, h)), left,
                when("pda_drones.view == " + MAP, mapView, when("pda_drones.view == " + CAMERA, cameraView, logView)));
    }

    private static String num(float v) {
        return Float.toString(v);
    }

    private static WidgetDef pos(float x, float y, WidgetDef child) {
        return at(num(x), num(y), child);
    }

    private static WidgetDef label(String value, String colour, float w, float scale) {
        return new Text(value, colour, false, num(scale), num(w));
    }

    /** Selected body's feed, {@code w} x {@code h}: drag pans, wheel zooms; status text while no picture. */
    private static WidgetDef feed(float w, float h, UiDrag pan) {
        return drag(num(w), num(h), pan, stack(
                rect(num(w), num(h), "#ff101210"),
                new Feed("pda_drones.feed", num(w), num(h)),
                when("!pda_drones.picture && pda_dronesel.present", place(num(w / 2), num(h / 2 - 4), Point.TOP,
                        label("{pda_dronesel.status}", PdaShell.DIM, w - 12, 1)))));
    }

    private static WidgetDef card(UiAction action, String on, float w, float h, WidgetDef child) {
        return new Button(action, "true", on + " ? " + PdaShell.PRESS + " : " + PdaShell.PANEL, PdaShell.HOVER,
                PdaShell.PRESS, on + " ? " + PdaShell.TEXT + " : " + PdaShell.EDGE, 1, 0, 0, 0, w, h, Point.TOP_LEFT,
                new Sized(num(w), num(h), Point.TOP_LEFT, false, child));
    }

    private static WidgetDef key(String label, float w, float h, Runnable action) {
        return key(label, "true", w, h, action);
    }

    private static WidgetDef key(String label, String enabled, float w, float h, Runnable action) {
        return key(label, enabled, "false", enabled + " ? " + PdaShell.TEXT + " : " + PdaShell.DIM, w, h, action);
    }

    private static WidgetDef key(String label, String enabled, String on, String colour, float w, float h,
                                 Runnable action) {
        return new Button(item -> action.run(), enabled, on + " ? " + PdaShell.PRESS + " : " + PdaShell.PANEL,
                PdaShell.HOVER, PdaShell.PRESS, on + " ? " + PdaShell.TEXT + " : " + PdaShell.EDGE, 1, 0, 0, 0, w, h,
                Point.CENTER, label(label, colour, w - 4, 0.9f));
    }

    private static WidgetDef tab(String label, int index, float w) {
        return key(label, "true", "pda_drones.view == " + index, PdaShell.TEXT, w, 14, () -> {
            PdaSounds.tab();
            show(index);
        });
    }

    /** Selected body's system cells, wrapped to {@code w}: green >= 75 %, amber >= 40 %, orange > 0, red. */
    private record Cells(float w) implements WidgetDef {
        private static final float CELL_H = 10;
        private static final float GAP = 2;

        private static int colour(float ratio) {
            return ratio >= 0.75f ? 0xFF6CC24A : ratio >= 0.4f ? 0xFFE0C040 : ratio > 0 ? 0xFFE07830 : 0xFFC03030;
        }

        @Override
        public Widget create(Binder binder) {
            return new Widget() {
                @Override
                public void measure(UiEval ev) {
                    width = w;
                    height = CELL_H;
                }

                @Override
                public void draw(UiEval ev, float x, float y, float bw, float bh) {
                    Row row = current();
                    if (row == null) {
                        return;
                    }
                    Canvas canvas = ev.canvas;
                    float cx = x;
                    for (RemoteBody.Cell cell : row.entry().cells()) {
                        float cw = Math.min(w, canvas.width(cell.label()) + 6);
                        if (cx + cw > x + w) {
                            break;
                        }
                        canvas.fill(cx, y, cx + cw, y + CELL_H, colour(cell.ratio()));
                        PdaText.line(ev, cell.label(), cx + 3, y + 1, cw - 6, cell.ratio() <= 0 ? 0xFFFFFFFF : 0xFF202020);
                        cx += cw + GAP;
                    }
                    if (ev.input != null && ev.input.over(x, y, x + w, y + CELL_H))
                        PdaPopup.show("SYSTEMS", "", String.join("; ",
                                row.entry().cells().stream().map(cell -> cell.label() + " " + Math.round(cell.ratio() * 100) + "%").toList()));
                }
            };
        }
    }
}
