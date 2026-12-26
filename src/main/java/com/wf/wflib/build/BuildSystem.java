package com.wf.wflib.build;

import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.common.NeoForge;
import com.wf.wflib.build.api.BlueprintFormats;
import com.wf.wflib.build.api.WorkBases;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.build.plan.BlueprintActionPacket;
import com.wf.wflib.build.plan.BlueprintArea;
import com.wf.wflib.build.plan.BlueprintCodePacket;
import com.wf.wflib.build.plan.BlueprintConfig;
import com.wf.wflib.build.plan.BlueprintDesk;
import com.wf.wflib.build.plan.BlueprintItem;
import com.wf.wflib.build.plan.BlueprintRef;
import com.wf.wflib.build.plan.BlueprintSpot;
import com.wf.wflib.build.plan.BlueprintViewPacket;
import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.config.ModConfig;

import java.util.Set;
import com.wf.wflib.platform.ids.Ids;

/** Blueprints, construction and salvage plans, and the drone build pilot. */
public final class BuildSystem implements WFSystem {
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
    private static final DeferredRegister<DataComponentType<?>> COMPONENTS =
            DeferredRegister.create(Registries.DATA_COMPONENT_TYPE, WFLib.MODID);

    public static final DeferredHolder<Item, Item> BLUEPRINT_ITEM =
            ITEMS.register("building_blueprint", () -> new BlueprintItem(new Item.Properties().stacksTo(1)));
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlueprintRef>> BLUEPRINT =
            COMPONENTS.register("building_blueprint", () -> DataComponentType.<BlueprintRef>builder()
                    .persistent(BlueprintRef.CODEC).networkSynchronized(BlueprintRef.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlueprintArea>> AREA =
            COMPONENTS.register("blueprint_area", () -> DataComponentType.<BlueprintArea>builder()
                    .persistent(BlueprintArea.CODEC).networkSynchronized(BlueprintArea.STREAM_CODEC).build());
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<BlueprintSpot>> SPOT =
            COMPONENTS.register("blueprint_spot", () -> DataComponentType.<BlueprintSpot>builder()
                    .persistent(BlueprintSpot.CODEC).networkSynchronized(BlueprintSpot.STREAM_CODEC).build());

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
        ITEMS.register(modBus);
        COMPONENTS.register(modBus);
        CreativeTabs.contribute("build", 370, out -> out.accept(BLUEPRINT_ITEM.get()));
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("blueprint-1")
                .playToServer(BlueprintActionPacket.TYPE, BlueprintActionPacket.STREAM_CODEC, (pkt, ctx) -> pkt.handle(ctx))
                .playToClient(BlueprintViewPacket.TYPE, BlueprintViewPacket.STREAM_CODEC,
                        (pkt, ctx) -> ctx.enqueueWork(() -> com.wf.wflib.build.plan.client.BlueprintClient.view(pkt)))
                .playToClient(BlueprintCodePacket.TYPE, BlueprintCodePacket.STREAM_CODEC,
                        (pkt, ctx) -> ctx.enqueueWork(() -> com.wf.wflib.build.plan.client.BlueprintClient.receive(pkt))));
        ServerTicks.LEVEL_POST.register(Ids.of("wflib", "build"), TickOrder.BUILD, BuildManager::tick);
        BlueprintFormats.register(LitematicaFormat.INSTANCE);
        BlueprintFormats.register(StructureNbtFormat.INSTANCE);
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, BuildCommands::onRegisterCommands);
        NeoForge.EVENT_BUS.addListener(ServerStoppingEvent.class, event -> {
            WorkBases.clear();
            BlueprintDesk.clear();
        });
        container.registerConfig(ModConfig.Type.SERVER, BlueprintConfig.SPEC, "wflib/blueprints.toml");
        modBus.addListener(BlueprintConfig::onLoad);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.class, com.wf.wflib.build.plan.client.BlueprintClient::onRenderStage);
        com.wf.wflib.build.plan.client.BlueprintSheet.register();
    }
}
