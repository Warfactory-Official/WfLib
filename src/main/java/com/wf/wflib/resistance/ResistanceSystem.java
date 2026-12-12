package com.wf.wflib.resistance;

import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.resistance.api.BlockResistances;
import com.wf.wflib.resistance.client.ResistanceTooltip;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.event.lifecycle.FMLLoadCompleteEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.util.Set;

public final class ResistanceSystem implements WFSystem {
    @Override
    public String id() {
        return "resistance";
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }

    /** Never on through a dependent's API reference: global clamp is a pack decision. */
    @Override
    public Set<String> embeddedMarkers() {
        return Set.of();
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        modBus.addListener(FMLLoadCompleteEvent.class, event -> event.enqueueWork(BlockResistances::apply));
    }

    @Override
    public void registerClient(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(ResistanceTooltip::onItemTooltip);
    }
}
