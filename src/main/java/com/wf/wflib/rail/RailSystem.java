package com.wf.wflib.rail;

import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.rail.client.RailClient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.Set;
import com.wf.wflib.platform.ids.Ids;

/** Track alignments, right of way, tunnelling and vanilla track laying. */
public final class RailSystem implements WFSystem {

    @Override
    public String id() {
        return "rail";
    }

    @Override
    public Set<String> requires() {
        return Set.of();
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, RailConfig.SPEC, "wflib/rail.toml");
        modBus.addListener(RegisterPayloadHandlersEvent.class, RailNetwork::register);
        NeoForge.EVENT_BUS.register(RailNetwork.class);
        NeoForge.EVENT_BUS.register(RailCommands.class);
        NeoForge.EVENT_BUS.register(TrackReporter.class);
        NeoForge.EVENT_BUS.register(RailFeatures.class);
        ServerTicks.LEVEL_POST.register(Ids.of("wflib", "rail"), TickOrder.RAIL,
                RailFeatures::tick);
        ServerTicks.STOPPING.register(Ids.of("wflib", "rail"), TickOrder.RAIL_STOP,
                server -> RailFeatures.shutdown());
    }

    @Override
    public void registerClient(IEventBus modBus) {
        RailClient.register(modBus);
    }
}
