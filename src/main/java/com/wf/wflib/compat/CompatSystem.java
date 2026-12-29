package com.wf.wflib.compat;

import com.wf.wflib.compat.gt.gametest.GregtechEMPGameTest;
import com.wf.wflib.compat.wfweight.ArtifactWeight;
import com.wf.wflib.compat.wfweight.BackpackWeight;
import com.wf.wflib.compat.wfweight.CarryWeight;
import com.wf.wflib.compat.wfweight.ItemWeights;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.compat.spacecore.SpaceCoreClient;
import com.wf.wflib.compat.spacecore.SpaceCoreCompat;
import com.wf.wflib.compat.warforge.WarforgeVeinAllocation;
import com.wf.wflib.compat.warforge.WarforgeVeinSystem;
import com.wf.wflib.world.api.AllocationSystems;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import com.wf.wflib.compat.api.GregtechCompat;
import com.wf.wflib.compat.wfweight.ExoWeight;
import com.wf.wflib.compat.wfweight.WeightLabs;

/**
 * Faction and territory facade (inert without WarForge) and the bridges to optional mods. A bridge is wired only
 * when its mod is loaded and the system it reads is on.
 */
public final class CompatSystem implements WFSystem {
    @Override
    public String id() {
        return "compat";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public void registerClient(IEventBus modBus) {
        if (ModList.get().isLoaded("spacecore")) {
            SpaceCoreClient.init();
        }
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, CompatConfig.SPEC, "wflib/compat.toml");
        modBus.addListener(CompatConfig::onLoad);
        if (ModList.get().isLoaded("spacecore")) {
            SpaceCoreCompat.init(modBus);
        }
        if (ModList.get().isLoaded("wfweight") && WFSystems.enabled("labs") && WFSystems.enabled("armor")) {
            WeightLabs.register();
        }
        if (GregtechCompat.isActive()) {
            modBus.addListener(GregtechEMPGameTest::register);
        }
        // After every constructor: a dependent's require turns systems on late.
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(() -> {
            if (WFSystems.enabled("world")) {
                AllocationSystems.register(WarforgeVeinSystem.INSTANCE);
                if (ModList.get().isLoaded("warforge")) {
                    WarforgeVeinAllocation.install();
                }
            }
            if (!ModList.get().isLoaded("wfweight")) {
                return;
            }
            ItemWeights.register();
            if (WFSystems.enabled("artifact")) {
                ArtifactWeight.register();
            }
            if (WFSystems.enabled("armor")) {
                ExoWeight.register();
            }
            if (WFSystems.enabled("backpack")) {
                BackpackWeight.register();
            }
            if (WFSystems.enabled("carry")) {
                CarryWeight.register();
            }
        }));
    }
}
