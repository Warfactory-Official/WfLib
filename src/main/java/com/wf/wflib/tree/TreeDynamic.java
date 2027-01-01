package com.wf.wflib.tree;

import com.dtteam.dynamictrees.registry.NeoForgeRegistryHandler;
import com.wf.wflib.core.api.WFLib;
import net.neoforged.bus.api.IEventBus;

/** Loaded only with Dynamic Trees present. */
final class TreeDynamic {
    private TreeDynamic() {
    }

    static void register(IEventBus modBus) {
        NeoForgeRegistryHandler.setup(WFLib.MODID, modBus);
    }
}
