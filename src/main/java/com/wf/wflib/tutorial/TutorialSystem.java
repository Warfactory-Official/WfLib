package com.wf.wflib.tutorial;

import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.tutorial.client.TutorialClient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

/** Scripted 3D scenes played like videos inside PDA articles. Client-only. */
public final class TutorialSystem implements WFSystem {
    @Override
    public String id() {
        return "tutorial";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
    }

    @Override
    public void registerClient(IEventBus modBus) {
        TutorialClient.register(modBus);
    }
}
