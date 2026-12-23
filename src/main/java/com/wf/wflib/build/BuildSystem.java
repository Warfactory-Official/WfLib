package com.wf.wflib.build;

import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;
import com.wf.wflib.build.api.BlueprintFormats;
import com.wf.wflib.build.api.WorkBases;
import com.wf.wflib.core.api.WFSystem;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

import java.util.Set;
import com.wf.wflib.platform.ids.Ids;

/** Blueprint reading, construction and salvage plans, and the drone build pilot. */
public final class BuildSystem implements WFSystem {
    @Override
    public String id() {
        return "build";
    }

    @Override
    public Set<String> requires() {
        return Set.of("drone", "work");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        ServerTicks.LEVEL_POST.register(Ids.of("wflib", "build"), TickOrder.BUILD, BuildManager::tick);
        BlueprintFormats.register(LitematicaFormat.INSTANCE);
        BlueprintFormats.register(StructureNbtFormat.INSTANCE);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, BuildCommands::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> WorkBases.clear());
    }
}
