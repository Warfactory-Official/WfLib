package com.wf.wflib.emote.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.wf.ahf.pose.PoseClip;
import com.wf.wflib.core.api.WFNetwork;
import com.wf.wflib.core.api.client.KeyClaims;
import com.wf.wflib.core.api.client.KeyContext;
import com.wf.wflib.emote.EmotePackets;
import com.wf.wflib.emote.EmotePlayback;
import com.wf.wflib.platform.event.Events;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Render thread. */
public final class EmoteClient {
    private static final Logger LOGGER = LogUtils.getLogger();
    static final KeyMapping WHEEL = new KeyMapping("key.wflib.emote", KeyContext.HANDS, InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_COMMA, "key.categories.wflib");

    record Offered(ResourceLocation id, String name, ItemStack icon, int fadeIn, int fadeOut, boolean locked, PoseClip clip) {
    }

    private static final Map<ResourceLocation, Offered> OFFERED = new LinkedHashMap<>();
    /** Third person was switched on for the emote. */
    private static boolean switched;

    private EmoteClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(WHEEL));
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(EmoteWheel::register));
        EmoteView.register();
        Events.listen(ClientTickEvent.Pre.class, event -> tick());
        Events.listen(EntityLeaveLevelEvent.class, event -> {
            if (event.getLevel().isClientSide) {
                EmotePlayback.CLIENT.drop(event.getEntity().getId());
            }
        });
        Events.listen(ClientPlayerNetworkEvent.LoggingOut.class, event -> {
            reset();
            firstPersonAgain();
        });
    }

    static List<Offered> offered() {
        return List.copyOf(OFFERED.values());
    }

    public static void reset() {
        OFFERED.clear();
        EmotePlayback.CLIENT.clear();
        EmoteView.lock(false);
    }

    public static void offer(EmotePackets.Offer offer) {
        try {
            PoseClip clip = PoseClip.read(offer.glb()).values().iterator().next();
            OFFERED.put(offer.id(), new Offered(offer.id(), Component.translatable(offer.name()).getString(),
                    new ItemStack(BuiltInRegistries.ITEM.get(offer.icon())),
                    offer.fadeIn(), offer.fadeOut(), offer.locked(), clip));
        } catch (RuntimeException e) {
            LOGGER.error("Emote {} from the server", offer.id(), e);
        }
    }

    public static void state(EmotePackets.State state) {
        Offered emote = state.emote().map(OFFERED::get).orElse(null);
        LocalPlayer self = Minecraft.getInstance().player;
        boolean own = self != null && self.getId() == state.entity();
        if (own) {
            EmoteView.lock(emote != null && emote.locked);
        }
        if (emote == null) {
            EmotePlayback.CLIENT.stop(state.entity());
            return;
        }
        EmotePlayback.CLIENT.play(state.entity(), emote.clip, emote.fadeIn, emote.fadeOut, state.age());
        Minecraft mc = Minecraft.getInstance();
        if (own && mc.options.getCameraType().isFirstPerson()) {
            mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
            switched = true;
        }
    }

    static void ask(ResourceLocation id) {
        WFNetwork.sendToServer(new EmotePackets.Ask(Optional.of(id)));
    }

    private static void tick() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer self = mc.player;
        if (self == null || mc.level == null || mc.isPaused()) {
            return;
        }
        EmotePlayback.CLIENT.tick();
        if (EmotePlayback.CLIENT.playing(self.getId()) && acts(mc, self)) {
            EmotePlayback.CLIENT.stop(self.getId());
            EmoteView.lock(false);
            WFNetwork.sendToServer(new EmotePackets.Ask(Optional.empty()));
        }
        if (!EmotePlayback.CLIENT.active(self.getId())) {
            firstPersonAgain();
        }
        if (mc.screen == null && WHEEL.consumeClick() && !KeyClaims.taken(WHEEL) && !OFFERED.isEmpty()) {
            EmoteWheel.open(0);
        }
    }

    private static boolean acts(Minecraft mc, LocalPlayer self) {
        Input in = self.input;
        return in.forwardImpulse != 0 || in.leftImpulse != 0 || in.jumping || in.shiftKeyDown
                || mc.options.keyAttack.isDown() || mc.options.keyUse.isDown();
    }

    private static void firstPersonAgain() {
        Minecraft mc = Minecraft.getInstance();
        if (switched && mc.options.getCameraType() == CameraType.THIRD_PERSON_BACK) {
            mc.options.setCameraType(CameraType.FIRST_PERSON);
        }
        switched = false;
    }
}
