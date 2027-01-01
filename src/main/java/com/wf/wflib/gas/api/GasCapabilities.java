package com.wf.wflib.gas.api;

import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.ItemCapability;

public final class GasCapabilities {
    public static final BlockCapability<GasHandler, Direction> BLOCK =
            BlockCapability.createSided(Ids.of(WFLib.MODID, "gas"), GasHandler.class);
    public static final ItemCapability<GasHandler, Void> ITEM =
            ItemCapability.createVoid(Ids.of(WFLib.MODID, "gas"), GasHandler.class);

    private GasCapabilities() {
    }

    public static Optional<GasHandler> at(Level level, BlockPos pos, Direction side) {
        return Optional.ofNullable(level.getCapability(BLOCK, pos, side));
    }

    public static Optional<GasHandler> in(ItemStack stack) {
        return Optional.ofNullable(stack.getCapability(ITEM));
    }
}
