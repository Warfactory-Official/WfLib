package com.wf.wflib.knockdown;

import com.wf.ahf.hook.AhfHooks;
import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.damage.api.BodyImpulses;
import com.wf.wflib.knockdown.client.StaggerClient;
import com.wf.wflib.knockdown.debug.KnockdownCommands;
import com.wf.wflib.platform.ids.Ids;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;

/** Heavy hits, blasts and long falls stagger a player or put them on the ground, conscious. */
public final class KnockdownSystem implements WFSystem {
    @Override
    public String id() {
        return "knockdown";
    }

    @Override
    public Set<String> requires() {
        return Set.of("ragdoll");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, KnockdownConfig.SPEC, "wflib/knockdown.toml");
        AhfHooks.addFooting(StaggerRun.HOOK);
        BodyImpulses.LISTENERS.register(Ids.of(WFLib.MODID, "knockdown"), 0, KnockdownServer.LISTENER);
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "knockdown"), TickOrder.KNOCKDOWN, KnockdownServer::tick);
        ServerTicks.STOPPING.register(Ids.of(WFLib.MODID, "knockdown"), TickOrder.KNOCKDOWN_STOP,
                server -> KnockdownServer.stopped());
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingFallEvent.class, KnockdownServer::onFall);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, KnockdownCommands::register);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("knockdown-2")
                .playToClient(StaggerPacket.TYPE, StaggerPacket.STREAM_CODEC, StaggerPacket::handle)
                .playToServer(StaggerPacket.Begun.TYPE, StaggerPacket.Begun.STREAM_CODEC, StaggerPacket.Begun::handle));
    }

    @Override
    public void registerClient(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(ClientTickEvent.Pre.class, StaggerClient::onTick);
        NeoForge.EVENT_BUS.addListener(MovementInputUpdateEvent.class, StaggerClient::onInput);
        NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeCameraAngles.class, StaggerClient::onCamera);
        NeoForge.EVENT_BUS.addListener(ClientPlayerNetworkEvent.LoggingOut.class, StaggerClient::onLogout);
    }
}
