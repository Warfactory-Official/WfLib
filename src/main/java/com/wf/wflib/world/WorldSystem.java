package com.wf.wflib.world;

import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.world.alloc.AnomalySiteDensity;
import com.wf.wflib.world.alloc.ResourceAllocation;
import com.wf.wflib.world.alloc.ResourceCommands;
import com.wf.wflib.world.api.AllocationIndexManager;
import com.wf.wflib.world.api.AllocationSystems;
import com.wf.wflib.world.api.AnomalySiteSystem;
import com.wf.wflib.world.api.Deeprock;
import com.wf.wflib.world.api.PlacedFeatures;
import com.wf.wflib.world.api.SpawnAreas;
import com.wf.wflib.world.client.WorldClientSetup;
import com.wf.wflib.world.density.WFDensityFunctions;
import com.wf.wflib.world.preview.PreviewCommands;
import com.wf.wflib.world.preview.PreviewNet;
import com.wf.wflib.world.reveal.MapReveal;
import com.wf.wflib.world.reveal.RevealConfig;
import com.wf.wflib.world.road.RoadCommands;
import com.wf.wflib.world.road.RoadFeature;
import com.wf.wflib.world.road.RoadIndexManager;
import com.wf.wflib.world.road.RoadRegistries;
import com.wf.wflib.world.road.WorldgenPackProvider;
import com.wf.wflib.world.rock.PlayerUnbreakable;
import com.wf.wflib.world.sea.SeaLevel;
import com.wf.wflib.world.site.ResourceSites;
import com.wf.wflib.world.spawn.SpawnSpots;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.ModLoader;
import net.neoforged.fml.ModLoadingIssue;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.registries.DataPackRegistryEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import com.wf.wflib.platform.ids.Ids;

/**
 * Bounded-continent worldgen: wfworld generator + editor, {@code wflib:warfactory} preset, rock layers (deeprock),
 * roads, resource allocation. Ore generators plug in through {@code world.api}.
 */
public final class WorldSystem implements WFSystem {

    public static final Logger LOGGER = LoggerFactory.getLogger("wflib/world");
    private static volatile boolean active;

    /** Mixin guard: true once this system registered. */
    public static boolean active() {
        return active;
    }

    public static ResourceLocation id(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    /** Lithostitched: worldgen modifier types + preview emulation; Lithosphere: base terrain the pack layers on. */
    private static final List<String> REQUIRED_MODS = List.of("lithostitched", "mr_lithosphere");

    @Override
    public String id() {
        return "world";
    }

    @Override
    public boolean defaultEnabled() {
        return false;
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        List<String> missing = REQUIRED_MODS.stream().filter(m -> !ModList.get().isLoaded(m)).toList();
        if (!missing.isEmpty()) {
            ModLoader.addLoadingIssue(ModLoadingIssue.error(
                    "{0}: system ''world'' needs mods {1}; install them or turn ''world'' off in {0}/systems.toml.",
                    WFLib.MODID, missing));
            return;
        }
        active = true;
        AllocationSystems.register(PlacedFeatures.SYSTEM);
        AllocationSystems.register(AnomalySiteSystem.INSTANCE);

        DeferredRegister<Block> blocks = DeferredRegister.create(Registries.BLOCK, WFLib.MODID);
        blocks.register(Deeprock.BLOCK.getId().getPath(), () -> new RotatedPillarBlock(BlockBehaviour.Properties
                .ofFullCopy(Blocks.DEEPSLATE).mapColor(MapColor.COLOR_BLUE)
                .strength(Deeprock.HARDNESS, Deeprock.RESISTANCE)));
        blocks.register(Deeprock.COBBLED.getId().getPath(), () -> new Block(BlockBehaviour.Properties
                .ofFullCopy(Blocks.COBBLED_DEEPSLATE).mapColor(MapColor.COLOR_BLUE).strength(4.5F, 6.0F)));
        blocks.register(modBus);
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        items.register(Deeprock.BLOCK.getId().getPath(), () -> new BlockItem(Deeprock.BLOCK.get(),
                new Item.Properties()));
        items.register(Deeprock.COBBLED.getId().getPath(), () -> new BlockItem(Deeprock.COBBLED.get(),
                new Item.Properties()));
        items.register(modBus);
        CreativeTabs.contribute("world", 1100, out -> {
            out.accept(Deeprock.BLOCK.get());
            out.accept(Deeprock.COBBLED.get());
        });

        DeferredRegister<Feature<?>> features = DeferredRegister.create(Registries.FEATURE, WFLib.MODID);
        features.register("road", RoadFeature::new);
        features.register(modBus);
        WFDensityFunctions.init(modBus);
        modBus.addListener(RoadRegistries::register);
        modBus.addListener(ResourceAllocation::register);
        modBus.addListener(DataPackRegistryEvent.NewRegistry.class,
                e -> e.dataPackRegistry(SpawnAreas.KEY, SpawnAreas.CODEC));
        modBus.addListener(WorldgenPackProvider::addPackFinders);
        modBus.addListener(PreviewNet::register);
        modBus.addListener(ResourceSites::register);
        modBus.addListener(SeaLevel::register);
        RevealConfig.register(container);
        modBus.addListener(MapReveal::register);
        modBus.addListener(FMLCommonSetupEvent.class, e -> e.enqueueWork(() -> {
            if (WFSystems.enabled("anomaly")) {
                AnomalySiteDensity.register();
            }
        }));

        NeoForge.EVENT_BUS.register(RoadIndexManager.INSTANCE);
        NeoForge.EVENT_BUS.register(RoadCommands.INSTANCE);
        NeoForge.EVENT_BUS.register(AllocationIndexManager.INSTANCE);
        NeoForge.EVENT_BUS.register(ResourceCommands.INSTANCE);
        NeoForge.EVENT_BUS.register(DensityDumpCommands.INSTANCE);
        NeoForge.EVENT_BUS.register(PlayerUnbreakable.INSTANCE);
        NeoForge.EVENT_BUS.register(PreviewCommands.class);
        NeoForge.EVENT_BUS.addListener(PreviewNet::onLogout);
        NeoForge.EVENT_BUS.register(MapReveal.INSTANCE);
        NeoForge.EVENT_BUS.register(ResourceSites.INSTANCE);
        NeoForge.EVENT_BUS.addListener(SeaLevel::onServerAboutToStart);
        NeoForge.EVENT_BUS.addListener(SeaLevel::onLogin);
        NeoForge.EVENT_BUS.register(SpawnSpots.INSTANCE);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        WorldClientSetup.register(modBus);
    }
}
