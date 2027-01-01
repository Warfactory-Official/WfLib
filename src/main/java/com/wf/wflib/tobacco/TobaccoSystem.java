package com.wf.wflib.tobacco;

import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.SeededCropBlock;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.platform.ids.Ids;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.DoubleHighBlockItem;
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

/** Tobacco crop, wild plant and leaf processing items. */
public final class TobaccoSystem implements WFSystem {
    @Override
    public String id() {
        return "tobacco";
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        DeferredRegister<Block> blocks = DeferredRegister.create(Registries.BLOCK, WFLib.MODID);
        DeferredHolder<Block, SeededCropBlock> crop = blocks.register("tobacco", () -> new SeededCropBlock(
                Ids.of(WFLib.MODID, "tobacco_seeds"),
                BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).noCollission().randomTicks().instabreak()
                        .sound(SoundType.CROP).pushReaction(PushReaction.DESTROY)));
        DeferredHolder<Block, WildTobaccoBlock> wild = blocks.register("wild_tobacco", () -> new WildTobaccoBlock(
                BlockBehaviour.Properties.of().mapColor(MapColor.PLANT).replaceable().noCollission().instabreak()
                        .sound(SoundType.GRASS).offsetType(BlockBehaviour.OffsetType.XZ).ignitedByLava()
                        .pushReaction(PushReaction.DESTROY)));
        blocks.register(modBus);

        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        DeferredHolder<Item, Item> seeds = items.register("tobacco_seeds",
                () -> new ItemNameBlockItem(crop.get(), new Item.Properties()));
        DeferredHolder<Item, Item> leaf = items.register("tobacco_leaf", () -> new Item(new Item.Properties()));
        DeferredHolder<Item, Item> dried = items.register("dried_tobacco_leaf", () -> new Item(new Item.Properties()));
        DeferredHolder<Item, Item> cut = items.register("cut_tobacco", () -> new Item(new Item.Properties()));
        DeferredHolder<Item, Item> wildItem = items.register("wild_tobacco",
                () -> new DoubleHighBlockItem(wild.get(), new Item.Properties()));
        items.register(modBus);

        CreativeTabs.contribute("tobacco", 400, out -> {
            out.accept(seeds.get());
            out.accept(wildItem.get());
            out.accept(leaf.get());
            out.accept(dried.get());
            out.accept(cut.get());
        });
    }
}
