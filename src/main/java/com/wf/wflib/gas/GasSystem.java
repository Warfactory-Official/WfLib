package com.wf.wflib.gas;

import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.gas.api.GasDataPacks;
import com.wf.wflib.gas.api.GasFiles;
import com.wf.wflib.gas.api.GasFluids;
import com.wf.wflib.gas.api.GasRegistrar;
import com.wf.wflib.gas.api.RegisteredGas;
import com.wf.wflib.gas.client.GasClient;
import com.wf.wflib.gas.command.GasCommand;
import com.wf.wflib.gas.compat.LivingWindCompat;
import com.wf.wflib.gas.config.EngineClientConfig;
import com.wf.wflib.gas.config.EngineConfig;
import com.wf.wflib.gas.content.EngineBlockEntities;
import com.wf.wflib.gas.content.EngineBlocks;
import com.wf.wflib.gas.content.EngineFeatures;
import com.wf.wflib.gas.content.EngineSounds;
import com.wf.wflib.gas.net.GasCheckPacket;
import com.wf.wflib.gas.net.GasNetwork;
import com.wf.wflib.gas.rules.GasExposure;
import com.wf.wflib.gas.rules.GasIgnitionEvents;
import com.wf.wflib.gas.world.GasEngineEvents;
import com.wf.wflib.gas.world.GasStore;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * Simulated gas: flows, rises, sinks, mixes, pressurises and burns. Simulation, rules and data API derived from the
 * Volatile API by Snissac (MIT).
 */
public final class GasSystem implements WFSystem {
    @Override
    public String id() {
        return "gas";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.COMMON, EngineConfig.SPEC, "wflib/gas.toml");
        container.registerConfig(ModConfig.Type.CLIENT, EngineClientConfig.SPEC, "wflib/gas-client.toml");
        modBus.addListener(ModConfigEvent.Loading.class, EngineConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, EngineConfig::onLoad);
        modBus.addListener(ModConfigEvent.Loading.class, EngineClientConfig::onLoad);
        modBus.addListener(ModConfigEvent.Reloading.class, EngineClientConfig::onLoad);
        GasFiles.useFolder(FMLPaths.CONFIGDIR.get().resolve("wflib").resolve("gases"));
        EngineBlocks.BLOCKS.register(modBus);
        EngineBlockEntities.BLOCK_ENTITIES.register(modBus);
        EngineSounds.SOUNDS.register(modBus);
        EngineFeatures.FEATURES.register(modBus);
        modBus.addListener(GasRegistrar::onRegister);
        modBus.addListener(GasNetwork::register);
        modBus.addListener(FMLCommonSetupEvent.class, event -> {
            event.enqueueWork(LivingWindCompat::init);
            event.enqueueWork(() -> {
                GasFiles.checkIds();
                GasFluids.link();
            });
        });
        CreativeTabs.contribute("gas", 655, out -> GasFiles.created().stream().filter(RegisteredGas::hasCanister)
                .forEach(gas -> out.accept(gas.canister())));
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "gas_ignition"), TickOrder.GAS_IGNITION,
                GasIgnitionEvents::tick);
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "gas"), TickOrder.GAS, level -> GasStore.of(level).tick());
        NeoForge.EVENT_BUS.register(GasEngineEvents.class);
        NeoForge.EVENT_BUS.register(GasDataPacks.class);
        NeoForge.EVENT_BUS.addListener(GasExposure::onLivingTick);
        NeoForge.EVENT_BUS.addListener(PlayerEvent.PlayerLoggedInEvent.class, event -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                PacketDistributor.sendToPlayer(player, GasCheckPacket.ours());
            }
        });
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class,
                event -> GasCommand.register(event.getDispatcher()));
    }

    @Override
    public void registerClient(IEventBus modBus) {
        GasClient.register(modBus);
    }
}
