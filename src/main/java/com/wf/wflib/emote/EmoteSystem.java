package com.wf.wflib.emote;

import com.wf.ahf.hook.AhfHooks;
import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.emote.api.Emotes;
import com.wf.wflib.emote.client.EmoteClient;
import com.wf.wflib.packs.api.PackHost;
import com.wf.wflib.packs.api.PackHosts;
import com.wf.wflib.packs.api.PackSpec;
import com.wf.wflib.platform.event.Events;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Actors;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;

/** Emotes from the server's packs, picked on a wheel, drawn and hit-tested as {@link AhfHooks.RigPose}. */
public final class EmoteSystem implements WFSystem {
    static final PackSpec SPEC = PackSpec.builder("wflib_emotes", "Emote").jarDir("wflib_emotes").manifestKey("emotes")
            .holdArchives().createGameDir().build();

    @Override
    public String id() {
        return "emote";
    }

    @Override
    public Set<String> requires() {
        return Set.of("ui", "packs", "ragdoll");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        PackHost host = PackHosts.served(SPEC, "resources/wflib/emotes");
        AhfHooks.addRigPose(EmotePlayback.HOOK);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> EmotePackets.register(event.registrar("emote-1")));
        ServerTicks.STARTING.register(Ids.of(WFLib.MODID, "emote"), TickOrder.EMOTE_START, server -> ServerEmotes.load(host));
        ServerTicks.STOPPING.register(Ids.of(WFLib.MODID, "emote"), TickOrder.EMOTE_STOP, server -> ServerEmotes.clear());
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "emote"), TickOrder.EMOTE, level -> {
            if (level.dimension() == Level.OVERWORLD) {
                ServerEmotes.tick(level.getServer());
            }
        });
        Events.listen(PlayerEvent.StartTracking.class, event -> ServerEmotes.track((ServerPlayer) event.getEntity(), event.getTarget()));
        Events.listen(PlayerEvent.PlayerLoggedOutEvent.class, event -> ServerEmotes.forget((ServerPlayer) event.getEntity()));
        // A player joining, or null: /reload.
        Events.listen(OnDatapackSyncEvent.class, event -> {
            if (event.getPlayer() != null) {
                ServerEmotes.sync(event.getPlayer());
                return;
            }
            ServerEmotes.clear();
            ServerEmotes.load(host);
            event.getPlayerList().getPlayers().forEach(ServerEmotes::sync);
        });
        Events.listen(RegisterCommandsEvent.class, EmoteSystem::commands);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        EmoteClient.register(modBus);
    }

    private static void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("wflib").then(Commands.literal("emote").requires(Actors::gameMaster)
                .then(Commands.argument("player", EntityArgument.player())
                        .then(Commands.literal("stop").executes(c -> {
                            Emotes.stop(EntityArgument.getPlayer(c, "player"));
                            return 1;
                        }))
                        .then(Commands.literal("play").then(Commands.argument("emote", ResourceLocationArgument.id()).executes(c ->
                                Emotes.play(EntityArgument.getPlayer(c, "player"), ResourceLocationArgument.getId(c, "emote")) ? 1 : 0))))));
    }
}
