package com.wf.wflib.fire;

import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import com.wf.wflib.fire.foam.FoamBlock;
import com.wf.wflib.fire.foam.Foam;
import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.fire.api.Melting;
import com.wf.wflib.fire.melt.MoltenMetalBlock;
import com.wf.wflib.fire.melt.SlagBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.fire.api.FireTypes;
import com.wf.wflib.fire.api.WFFireData;
import com.wf.wflib.fire.client.FireClient;
import com.wf.wflib.fire.debug.FireDebug;
import net.minecraft.core.registries.Registries;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.fire.api.FireLingeringEntity;
import com.wf.wflib.fire.api.FireSounds;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Levels;

import java.util.List;

public final class FireSystem implements WFSystem {
    private static final int SWEEP_TICKS = 100;
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(Registries.ENTITY_TYPE, WFLib.MODID);
    private static final DeferredRegister<SoundEvent> SOUND_EVENTS =
            DeferredRegister.create(Registries.SOUND_EVENT, WFLib.MODID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENT_TYPES =
            DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, WFLib.MODID);

    private static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, WFLib.MODID);
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, WFLib.MODID);

    public static final DeferredHolder<EntityType<?>, EntityType<FireLingeringEntity>> FIRE_LINGERING =
            ENTITY_TYPES.register("fire_lingering", () -> EntityType.Builder.of(FireLingeringEntity::new, MobCategory.MISC)
                    .sized(1.0F, 1.0F)
                    .clientTrackingRange(10)
                    .updateInterval(Integer.MAX_VALUE)
                    .fireImmune()
                    .noSave()
                    .noSummon()
                    .build("fire_lingering")
            );

    public static final DeferredHolder<Block, Block> MOLTEN_METAL = BLOCKS.register("molten_metal",
            () -> new MoltenMetalBlock(BlockBehaviour.Properties.of().mapColor(MapColor.FIRE).strength(100.0F)
                    .noLootTable().noOcclusion().lightLevel(MoltenMetalBlock::light).pushReaction(PushReaction.DESTROY)
                    .emissiveRendering((state, level, pos) -> true)));
    public static final DeferredHolder<Block, Block> SLAG = BLOCKS.register("slag",
            () -> new SlagBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(3.0F, 6.0F)
                    .requiresCorrectToolForDrops().sound(SoundType.BASALT)));
    private static final DeferredHolder<Item, Item> SLAG_ITEM = ITEMS.register("slag",
            () -> new BlockItem(SLAG.get(), new Item.Properties()));

    public static final DeferredHolder<Block, Block> FOAM = BLOCKS.register("fire_foam",
            () -> new FoamBlock(BlockBehaviour.Properties.of().mapColor(MapColor.SNOW).instabreak().noCollission()
                    .noLootTable().noOcclusion().replaceable().sound(SoundType.SNOW).pushReaction(PushReaction.DESTROY)));

    public static final DeferredHolder<Item, Item> EXTINGUISHER = ITEMS.register("fire_extinguisher",
            () -> new ExtinguisherItem(new Item.Properties().durability(ExtinguisherItem.CHARGE_TICKS)));

    public static final DeferredHolder<SoundEvent, SoundEvent> FIRE_DISINTEGRATION = SOUND_EVENTS.register(
            "weapon.fire.disintegration", () -> SoundEvent.createVariableRangeEvent(
                    Ids.of(WFLib.MODID, "weapon.fire.disintegration")));

    static {
        for (var sound : List.of(FireSounds.EXTINGUISHER, FireSounds.QUENCH, FireSounds.MELT)) {
            SOUND_EVENTS.register(sound.getId().getPath(), () -> SoundEvent.createVariableRangeEvent(sound.getId()));
        }
    }

    public static final DeferredHolder<AttachmentType<?>, AttachmentType<WFFireData>> FIRE_DATA =
            ATTACHMENT_TYPES.register("fire", () ->
                    AttachmentType.serializable(WFFireData::new).copyOnDeath().build());

    @Override
    public String id() {
        return "fire";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        FireTypes.bootstrap();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        ENTITY_TYPES.register(modBus);
        SOUND_EVENTS.register(modBus);
        ATTACHMENT_TYPES.register(modBus);
        modBus.addListener(FireConfig::onLoad);
        modBus.addListener(FMLCommonSetupEvent.class, event -> event.enqueueWork(Foam::register));
        container.registerConfig(ModConfig.Type.COMMON, FireConfig.SPEC, "wflib/fire.toml");
        CreativeTabs.contribute("fire", 290, out -> {
            out.accept(EXTINGUISHER.get());
            out.accept(SLAG_ITEM.get());
        });
        NeoForge.EVENT_BUS.addListener(LevelTickEvent.Post.class, event -> {
            if (event.getLevel() instanceof ServerLevel level && Levels.time(level) % SWEEP_TICKS == 0) {
                Melting.sweep(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(LevelEvent.Unload.class, event -> {
            if (event.getLevel() instanceof ServerLevel level) {
                Melting.unload(level);
            }
        });
        NeoForge.EVENT_BUS.addListener(RegisterCommandsEvent.class, FireDebug::onRegisterCommands);
    }

    @Override
    public void registerClient(IEventBus modBus) {
        FireClient.register(modBus);
    }
}
