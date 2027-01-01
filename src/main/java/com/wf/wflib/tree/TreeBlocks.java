package com.wf.wflib.tree;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.tree.api.WFWood;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/** Blocks and block items of one {@link WFWood}. */
public record TreeBlocks(Supplier<Block> log, Supplier<Block> strippedLog, Supplier<Block> planks,
                         Supplier<Block> leaves, Supplier<Block> sapling) {
    private static final Map<WFWood, TreeBlocks> ALL = new EnumMap<>(WFWood.class);

    public static TreeBlocks of(WFWood wood) {
        return ALL.get(wood);
    }

    public List<Supplier<Block>> all() {
        return List.of(log, strippedLog, planks, leaves, sapling);
    }

    static void register(IEventBus modBus) {
        DeferredRegister<Block> blocks = DeferredRegister.create(Registries.BLOCK, WFLib.MODID);
        DeferredRegister<Item> items = DeferredRegister.create(Registries.ITEM, WFLib.MODID);
        for (WFWood wood : WFWood.values()) {
            String id = wood.id();
            MapColor woodColor = woodColor(wood);
            TreeGrower grower = new TreeGrower(WFLib.MODID + ":" + id, Optional.empty(),
                    Optional.of(ResourceKey.create(Registries.CONFIGURED_FEATURE,
                            Ids.of(WFLib.MODID, "tree/" + id))),
                    Optional.empty());
            TreeBlocks set = new TreeBlocks(
                    block(blocks, items, id + "_log", () -> new FlammableLogBlock(
                            BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_LOG).mapColor(woodColor))),
                    block(blocks, items, "stripped_" + id + "_log", () -> new FlammableLogBlock(
                            BlockBehaviour.Properties.ofFullCopy(Blocks.STRIPPED_OAK_LOG).mapColor(woodColor))),
                    block(blocks, items, id + "_planks", () -> new FlammablePlanksBlock(
                            BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS).mapColor(woodColor))),
                    block(blocks, items, id + "_leaves", () -> new FlammableLeavesBlock(
                            BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_LEAVES))),
                    block(blocks, items, id + "_sapling", () -> new SaplingBlock(grower,
                            BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_SAPLING))));
            ALL.put(wood, set);
        }
        blocks.register(modBus);
        items.register(modBus);
    }

    private static Supplier<Block> block(DeferredRegister<Block> blocks, DeferredRegister<Item> items, String name,
                                         Supplier<Block> factory) {
        DeferredHolder<Block, Block> holder = blocks.register(name, factory);
        items.register(name, () -> new BlockItem(holder.get(), new Item.Properties()));
        return holder;
    }

    private static MapColor woodColor(WFWood wood) {
        return switch (wood) {
            case PINE, LARCH -> MapColor.PODZOL;
            case BEECH, HORNBEAM -> MapColor.WOOD;
            case MAPLE -> MapColor.COLOR_ORANGE;
            case POPLAR, WILLOW -> MapColor.SAND;
        };
    }
}
