package com.wf.wflib.gas.client;


import com.wf.wflib.gas.command.GasClientCommand;
import com.wf.wflib.gas.content.EngineBlocks;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.common.NeoForge;

public final class GasClient {
    private GasClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(GasAssets::onAddPacks);
        modBus.addListener(GasFluidClient::register);
        modBus.addListener(GasSuffocationOverlay.Registration::onRegister);
        modBus.addListener(FMLClientSetupEvent.class, event -> event.enqueueWork(() ->
                ItemBlockRenderTypes.setRenderLayer(EngineBlocks.GAS_FLAME.get(), RenderType.cutout())));
        NeoForge.EVENT_BUS.register(ClientGasGrid.class);
        NeoForge.EVENT_BUS.register(GasNauseaLimiter.class);
        NeoForge.EVENT_BUS.register(GasSuffocationOverlay.Events.class);
        NeoForge.EVENT_BUS.register(GasExplosionSound.class);
        NeoForge.EVENT_BUS.register(GasFarSounds.class);
        NeoForge.EVENT_BUS.addListener(RegisterClientCommandsEvent.class,
                event -> GasClientCommand.register(event.getDispatcher()));
    }
}
