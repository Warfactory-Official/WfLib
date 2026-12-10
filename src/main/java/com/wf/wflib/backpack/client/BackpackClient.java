package com.wf.wflib.backpack.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.wf.wflib.backpack.BackpackPackets;
import com.wf.wflib.backpack.api.Backpacks;
import com.wf.wflib.backpack.api.WornGear;
import com.wf.wflib.backpack.api.client.BackpackLayer;
import com.wf.wflib.probe.api.ProbeAction;
import com.wf.wflib.probe.api.ProbeContext;
import com.wf.wflib.probe.api.ProbeNode;
import com.wf.wflib.probe.api.ProbeProviders;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import java.util.Arrays;
import java.util.List;
import org.joml.Vector3f;
import java.util.Map;
import java.util.WeakHashMap;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystems;

public final class BackpackClient {
    private static final int NODE = 0xFF9ACD60;
    private static final int LOCKED = 0xFFE0B040;
    /** Per {@link WornGear}: last drawn gear centre. */
    private static final List<Map<Entity, Drawn>> DRAWN = Arrays.stream(WornGear.values())
            .map(g -> (Map<Entity, Drawn>) new WeakHashMap<Entity, Drawn>()).toList();

    /** Tap: held gear on. Held {@link #HOLD} ticks: {@link GearWheel}. */
    public static final KeyMapping WEAR = new KeyMapping("key.wflib.backpack", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.wflib");
    private static final int HOLD = 6;
    private static int held;

    private BackpackClient() {
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(WEAR);
    }

    @SubscribeEvent
    public static void screens(RegisterMenuScreensEvent e) {
        e.register(Backpacks.MENU.get(), BackpackScreen::new);
    }

    @SubscribeEvent
    public static void layers(EntityRenderersEvent.AddLayers e) {
        for (PlayerSkin.Model skin : e.getSkins()) {
            if (e.getSkin(skin) instanceof LivingEntityRenderer<?, ?> r) {
                addLayer(r);
            }
        }
        if (e.getRenderer(EntityType.ARMOR_STAND) instanceof LivingEntityRenderer<?, ?> r) {
            addLayer(r);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void addLayer(LivingEntityRenderer r) {
        for (WornGear gear : WornGear.values()) {
            Map<Entity, Drawn> drawn = DRAWN.get(gear.ordinal());
            r.addLayer(new BackpackLayer<>(r, p -> gear.worn((LivingEntity) p), slot(gear), anchor(gear),
                    p -> p instanceof Player pl && gear.container(pl).slots() > 0,
                    (p, at) -> drawn.put((Entity) p, new Drawn((Vec3) at, ((Entity) p).level().getGameTime()))));
        }
    }

    public static EquipmentSlot slot(WornGear gear) {
        return gear == WornGear.MASK ? EquipmentSlot.HEAD : EquipmentSlot.CHEST;
    }

    public static Vector3f anchor(WornGear gear) {
        return switch (gear) {
            case BACKPACK -> BackpackLayer.BACK;
            case CARRIER -> BackpackLayer.FRONT;
            case MASK -> BackpackLayer.FACE;
        };
    }

    /** Release before {@link #HOLD} = tap; opening the wheel releases every key mapping (setScreen). */
    private static void wearKey() {
        boolean clicked = false;
        while (WEAR.consumeClick()) {
            clicked = true;
        }
        if (WEAR.isDown()) {
            if (++held == HOLD) {
                GearWheel.open();
            }
            return;
        }
        // Press + release within one tick: never seen down, only the click.
        if (held > 0 ? held < HOLD : clicked) {
            PacketDistributor.sendToServer(new BackpackPackets.Action(BackpackPackets.Action.Kind.WEAR, WornGear.BACKPACK));
        }
        held = 0;
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        Backpacks.PANEL_SHOWN.set(WFLib.MODID, BackpackPanel::shown);
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post t) -> wearKey());
        NeoForge.EVENT_BUS.addListener(BackpackPanel::background);
        NeoForge.EVENT_BUS.addListener(BackpackPanel::foreground);
        NeoForge.EVENT_BUS.addListener(BackpackPanel::scrolled);
        NeoForge.EVENT_BUS.addListener(BackpackPanel::pressed);
        NeoForge.EVENT_BUS.addListener(BackpackPanel::dragged);
        NeoForge.EVENT_BUS.addListener(BackpackPanel::released);
        if (WFSystems.enabled("probe")) {
            for (WornGear gear : WornGear.values()) {
                ProbeProviders.addEntityNodes(ResourceLocation.fromNamespaceAndPath(WFLib.MODID, gear.key),
                        entity -> entity instanceof Player p && gear.container(p).slots() > 0,
                        (out, ctx, entity) -> node(out, ctx, entity, gear), ProbeProviders.CAPABILITY_PRIORITY);
            }
        }
    }

    /** Node on the drawn gear (last {@link BackpackLayer} draw); not drawn lately => none. */
    private static void node(List<ProbeNode> out, ProbeContext ctx, Entity entity, WornGear gear) {
        Drawn at = DRAWN.get(gear.ordinal()).get(entity);
        if (entity == ctx.player() || at == null || ctx.level().getGameTime() - at.tick > 2) {
            return;
        }
        ItemStack worn = gear.source((Player) entity);
        out.add(new ProbeNode(gear.key, at.pos, info -> {
            info.title(worn.getHoverName());
            ProbeAction open = ProbeAction.of(gear.open,
                    Component.translatable("wflib.backpack.open", worn.getHoverName()));
            info.action(Backpacks.locked(worn)
                    ? open.unavailable(Component.translatable("wflib." + gear.key + ".locked")) : open);
        }).colour(Backpacks.locked(worn) ? LOCKED : NODE).reach(Backpacks.VIEW_RANGE + 1).radius(0.25));
    }

    private record Drawn(Vec3 pos, long tick) {
    }
}
