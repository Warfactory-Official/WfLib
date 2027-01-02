package com.wf.wflib.nameplate;

import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.nameplate.client.NameplateVisibility;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

public final class NameplateSystem implements WFSystem {
    @Override
    public String id() {
        return "nameplate";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.SERVER, NameplateConfig.SPEC, "wflib/nameplate.toml");
    }

    @Override
    public void registerClient(IEventBus modBus) {
        if (ModList.get().isLoaded("warforge")) {
            modBus.addListener(FMLClientSetupEvent.class, event -> NameplateVisibility.installWarforgePolicy());
        }
    }
}
