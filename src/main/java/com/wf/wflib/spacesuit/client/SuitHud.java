package com.wf.wflib.spacesuit.client;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.spacesuit.api.SpaceEnvironment;
import com.wf.wflib.spacesuit.api.SpaceSuit;
import com.wf.wflib.spacesuit.api.SpaceSuits;
import com.wf.wflib.spacesuit.api.SuitFeed;
import com.wf.wflib.ui.api.Signals;
import com.wf.wflib.ui.api.Subject;
import com.wf.wflib.ui.api.UiHud;
import com.wf.wflib.ui.api.UiInstance;
import com.wf.wflib.ui.api.UiLayouts;
import com.wf.wflib.ui.api.WidgetDef;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

import static com.wf.wflib.ui.api.Ui.at;
import static com.wf.wflib.ui.api.Ui.layout;
import static com.wf.wflib.ui.api.Ui.rect;
import static com.wf.wflib.ui.api.Ui.shadowed;
import static com.wf.wflib.ui.api.Ui.sized;
import static com.wf.wflib.ui.api.Ui.stack;
import static com.wf.wflib.ui.api.Ui.when;

/** Air and thrust left in the worn suit + pack, where there is no air or in flight. */
public final class SuitHud {
    private static final ResourceLocation LAYOUT = Ids.of(WFLib.MODID, "spacesuit");
    private static final int WIDTH = 96;
    /** Below Space Core's lines. */
    private static final int TOP = 70;

    private static final SuitHud INSTANCE = new SuitHud();
    private static final Subject<SuitHud> SUIT = Subject.register("spacesuit", SuitHud.class, SuitHud::visible);
    private static UiInstance instance;

    private SuitHud() {
    }

    private static SuitHud visible() {
        LocalPlayer player = Minecraft.getInstance().player;
        SpaceEnvironment env = SpaceSuits.environment();
        return player == null || env == null || SpaceSuits.of(SpaceSuits.worn(player)) == null
                || !env.airless(player) && !env.flying(player) ? null : INSTANCE;
    }

    private static double air() {
        LocalPlayer player = Minecraft.getInstance().player;
        var stack = SpaceSuits.worn(player);
        SpaceSuit suit = SpaceSuits.of(stack);
        SuitFeed pack = SuitFeed.of(player);
        double left = SpaceSuits.airLeft(stack, suit), full = suit.air();
        return pack == null ? left / full
                : (left + pack.airSeconds()) / (full + pack.supply().airFull() / pack.supply().breath());
    }

    /** -1: no thrusters. */
    private static double fuel() {
        SuitFeed pack = SuitFeed.of(Minecraft.getInstance().player);
        return pack == null ? -1 : pack.thrustSeconds() * pack.supply().burn() / pack.supply().fuelFull();
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterGuiLayersEvent.class, e -> UiHud.layer(e, LAYOUT, UiHud.Position.ABOVE_ALL, null, out -> {
            if (visible() == null) {
                return;
            }
            if (instance == null || !instance.current()) {
                instance = UiLayouts.get(LAYOUT).instantiate();
            }
            out.add(instance);
        }));
        modBus.addListener(FMLClientSetupEvent.class, e -> e.enqueueWork(SuitHud::registerUi));
    }

    private static void registerUi() {
        Signals.num(SUIT, "air", s -> air());
        Signals.num(SUIT, "fuel", s -> fuel());
        Signals.text(SUIT, "air_label", 32, s -> Component.translatable("wflib.spacesuit.air", Math.round(100 * air())).getString());
        Signals.text(SUIT, "fuel_label", 32, s -> Component.translatable("wflib.spacesuit.fuel", Math.round(100 * fuel())).getString());
        UiLayouts.register(layout(LAYOUT, when("spacesuit.present", at("6", Integer.toString(TOP), sized(WIDTH, 32, stack(
                gauge("air", 0),
                when("spacesuit.fuel >= 0", gauge("fuel", 16))))))).absolute());
    }

    private static WidgetDef gauge(String what, int y) {
        String level = "spacesuit." + what;
        String color = level + " <= 0.1 ? #FFFF5040 : #FFC8E4F0";
        return stack(
                at("0", Integer.toString(y), shadowed("{spacesuit." + what + "_label}", color)),
                at("0", Integer.toString(y + 10), rect(WIDTH, 2, "#80101418")),
                at("0", Integer.toString(y + 10), rect("round(" + WIDTH + " * max(0, " + level + "))", "2", color)));
    }
}
