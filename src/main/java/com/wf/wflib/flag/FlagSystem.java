package com.wf.wflib.flag;

import com.mojang.serialization.Codec;
import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagEntity;
import com.wf.wflib.flag.client.FlagClient;
import com.wf.wflib.flag.client.FlagClientConfig;
import com.wf.wflib.flag.message.ClientFlagAsk;
import com.wf.wflib.flag.message.ClientFlagChoose;
import com.wf.wflib.flag.message.ClientFlagPlace;
import com.wf.wflib.flag.message.ServerFlagPicker;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Flags on blocks, on {@link com.wf.wflib.flag.api.FlagCarrier}s and in the hand; WarForge's poles get the same cloth. */
public final class FlagSystem implements WFSystem {
    @Override
    public String id() {
        return "flag";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        items.register("cloth_flag", () -> new FlagItem(false));
        items.register("painted_flag", () -> new FlagItem(true));
        items.register(modBus);
        DeferredRegister<DataComponentType<?>> components = DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, WFLib.MODID);
        components.register("flag_choice", () -> DataComponentType.<FlagChoice>builder().persistent(FlagChoice.CODEC)
                .networkSynchronized(FlagChoice.STREAM_CODEC).build());
        components.register("faction_flag", () -> DataComponentType.<String>builder().persistent(Codec.STRING)
                .networkSynchronized(ByteBufCodecs.STRING_UTF8).build());
        components.register(modBus);
        DeferredRegister<EntityType<?>> entities = DeferredRegister.create(Registries.ENTITY_TYPE, WFLib.MODID);
        entities.register("flag", () -> EntityType.Builder.<FlagEntity>of(FlagEntity::new, MobCategory.MISC).sized(0.5f, 0.5f)
                .clientTrackingRange(10).updateInterval(Integer.MAX_VALUE).fireImmune().build("flag"));
        entities.register(modBus);
        CreativeTabs.contribute("flag", 455, out -> {
            out.accept(FlagContent.CLOTH_FLAG.get());
            out.accept(FlagContent.PAINTED_FLAG.get());
        });
        container.registerConfig(ModConfig.Type.CLIENT, FlagClientConfig.SPEC, "wflib/flag-client.toml");
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> {
            var registrar = event.registrar("flag-1");
            registrar.playToServer(ClientFlagAsk.TYPE, ClientFlagAsk.STREAM_CODEC, ClientFlagAsk::handle);
            registrar.playToServer(ClientFlagChoose.TYPE, ClientFlagChoose.STREAM_CODEC, ClientFlagChoose::handle);
            registrar.playToServer(ClientFlagPlace.TYPE, ClientFlagPlace.STREAM_CODEC, ClientFlagPlace::handle);
            registrar.playToClient(ServerFlagPicker.TYPE, ServerFlagPicker.STREAM_CODEC, ServerFlagPicker::handle);
        });
    }

    @Override
    public void registerClient(IEventBus modBus) {
        FlagClient.register(modBus);
    }
}
