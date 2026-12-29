package com.wf.wflib.gas.content;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.world.GasFlameBlock;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class EngineBlocks {
    public static final DeferredRegister<Block> BLOCKS = DeferredRegister.create(Registries.BLOCK, WFLib.MODID);
    public static final DeferredHolder<Block, Block> GAS_FLAME = BLOCKS.register("gas_flame",
            () -> new GasFlameBlock(BlockBehaviour.Properties.of().mapColor(MapColor.FIRE).replaceable()
                    .noCollission().instabreak().lightLevel(state -> 15).noLootTable()));

    private EngineBlocks() {
    }
}
