package com.wf.wflib.mist;

import java.util.Set;
import com.wf.wflib.core.api.ServerTicks;
import com.wf.wflib.core.api.TickOrder;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.mist.api.MistReleases;

import com.wf.wflib.mist.api.MistGases;

import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.mist.api.WFFluids;
import com.wf.wflib.mist.api.MistEffects;
import com.wf.wflib.mist.client.MistClient;
import com.wf.wflib.mist.debug.MistDebug;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.mist.client.MistClientConfig;
import com.wf.wflib.mist.lab.MistHazards;
import com.wf.wflib.mist.api.spray.BuiltinSprayPayloads;
import com.wf.wflib.mist.api.spray.SprayCurtainEntity;
import com.wf.wflib.mist.spray.SprayPacket;
import com.wf.wflib.mist.spray.SprayParcels;
import com.wf.wflib.mist.spray.client.ClientSprays;
import com.wf.wflib.sim.api.SimKinds;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.fml.config.ModConfig;

public final class MistSystem implements WFSystem {
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, WFLib.MODID);

    /** Falling liquid curtain ({@code Sprays}). */
    public static final DeferredHolder<EntityType<?>, EntityType<SprayCurtainEntity>> SPRAY_CURTAIN =
            ENTITY_TYPES.register("spray_curtain", () -> EntityType.Builder
                    .<SprayCurtainEntity>of(SprayCurtainEntity::new,
                            MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(10)
                    .updateInterval(20)
                    .noSummon()
                    .build("spray_curtain")
            );

    @Override
    public String id() {
        return "mist";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public Set<String> requires() {
        return Set.of("gas");
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        CreativeTabs.contribute("mist", 650, out -> { out.accept(WFFluids.KEROSENE_BUCKET.get()); out.accept(WFFluids.AGENT_ORANGE_BUCKET.get()); out.accept(WFFluids.NAPALM_BUCKET.get()); });
        container.registerConfig(ModConfig.Type.CLIENT, MistClientConfig.SPEC, "wflib/mist-client.toml");
        ENTITY_TYPES.register(modBus);
        WFFluids.register(modBus);
        MistEffects.register(WFFluids.PHOSGENE.getId(), new PhosgeneMistEffect());
        MistEffects.register(WFFluids.MUSTARD_GAS.getId(), new MustardGasMistEffect());
        MistEffects.register(WFFluids.TEAR_GAS.getId(), new TearGasMistEffect());
        MistEffects.register(WFFluids.SARIN.getId(), new SarinMistEffect());
        MistGases.register();
        ServerTicks.LEVEL_POST.register(Ids.of(WFLib.MODID, "mist_releases"), TickOrder.GAS, MistReleases::tick);
        BuiltinSprayPayloads.register();
        SimKinds.register(SprayParcels.KIND);
        modBus.addListener(RegisterPayloadHandlersEvent.class, event -> event.registrar("spray-1")
                .playToClient(SprayPacket.TYPE, SprayPacket.STREAM_CODEC,
                        (pkt, ctx) -> ctx.enqueueWork(() -> ClientSprays.accept(pkt))));
        if (WFSystems.enabled("labs")) {
            MistHazards.register();
        }
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, MistDebug::onRegisterCommands);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        MistClient.register(modBus);
    }
}
