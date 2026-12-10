package com.wf.wflib.armor.api.exo;

import com.wf.wflib.armor.api.ArmorPieceItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.IEnergyStorage;

/** Charge-only FE capability of a garment with an {@link ExoSpec.Cell}; spec read per query (content reload). */
public record ExoCellStorage(ItemStack garment, ExoSpec.Cell cell) implements IEnergyStorage {

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        Item[] pieces = BuiltInRegistries.ITEM.stream().filter(i -> i instanceof ArmorPieceItem).toArray(Item[]::new);
        if (pieces.length == 0) {
            return;
        }
        event.registerItem(Capabilities.EnergyStorage.ITEM, (stack, ctx) -> {
            ExoSpec spec = ExoProfiles.of(stack);
            return spec == null || spec.cell() == null ? null : new ExoCellStorage(stack, spec.cell());
        }, pieces);
    }

    @Override
    public int receiveEnergy(int toReceive, boolean simulate) {
        long stored = ExoStacks.charge(garment, cell);
        int taken = (int) Math.max(0, Math.min(toReceive, Math.min(cell.chargeRate(), cell.capacity() - stored)));
        if (!simulate && taken > 0) {
            ExoStacks.setCharge(garment, cell, stored + taken);
        }
        return taken;
    }

    @Override
    public int extractEnergy(int toExtract, boolean simulate) {
        return 0;
    }

    @Override
    public int getEnergyStored() {
        return (int) Math.min(Integer.MAX_VALUE, ExoStacks.charge(garment, cell));
    }

    @Override
    public int getMaxEnergyStored() {
        return (int) Math.min(Integer.MAX_VALUE, cell.capacity());
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean canReceive() {
        return cell.chargeRate() > 0;
    }
}
