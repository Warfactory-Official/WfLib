package com.wf.wflib.platform.gfx;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

import java.util.function.ToIntFunction;

public final class Tints {
    private Tints() {
    }

    /** 0xRRGGBB from the block entity, on chunk mesh workers. */
    public static <T extends BlockEntity> void block(RegisterColorHandlersEvent.Block event, Block block, Class<T> type, ToIntFunction<T> color) {
        event.register((state, level, pos, layer) -> level != null && pos != null && type.isInstance(level.getBlockEntity(pos))
                ? color.applyAsInt(type.cast(level.getBlockEntity(pos))) : -1, block);
    }
}
