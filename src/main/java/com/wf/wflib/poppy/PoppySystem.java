package com.wf.wflib.poppy;

import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.SeededCropBlock;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemNameBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Opium poppy crop and its pods. */
public final class PoppySystem implements WFSystem {
    @Override
    public String id() {
        return "poppy";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        DeferredRegister<Block> blocks = DeferredRegister.create(Registries.BLOCK, WFLib.MODID);
        DeferredHolder<Block, SeededCropBlock> crop = blocks.register("opium_poppy", () -> new SeededCropBlock(
                Ids.of(WFLib.MODID, "opium_poppy_seeds"),
                BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).noCollission().randomTicks().instabreak()
                        .sound(SoundType.CROP).pushReaction(PushReaction.DESTROY)));
        blocks.register(modBus);

        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        DeferredHolder<Item, Item> seeds = items.register("opium_poppy_seeds",
                () -> new ItemNameBlockItem(crop.get(), new Item.Properties()));
        DeferredHolder<Item, Item> pod = items.register("poppy_pod", () -> new Item(new Item.Properties()));
        items.register(modBus);

        CreativeTabs.contribute("poppy", 400, out -> {
            out.accept(seeds.get());
            out.accept(pod.get());
        });
    }
}
