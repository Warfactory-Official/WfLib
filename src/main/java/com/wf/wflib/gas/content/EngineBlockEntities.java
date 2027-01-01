package com.wf.wflib.gas.content;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.gas.block.GasBlock;
import com.wf.wflib.gas.block.GasBlockEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class EngineBlockEntities {
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, WFLib.MODID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<GasBlockEntity>> GAS_BLOCK_ENTITY =
            BLOCK_ENTITIES.register("gas_block_entity", () -> BlockEntityType.Builder.of(GasBlockEntity::new,
                    BuiltInRegistries.BLOCK.stream().filter(block -> block instanceof GasBlock).toArray(Block[]::new))
                    .build(null));

    private EngineBlockEntities() {
    }
}
