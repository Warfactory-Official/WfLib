package com.wf.wflib.compat.gt;

import com.gregtechceu.gtceu.api.data.chemical.ChemicalHelper;
import com.gregtechceu.gtceu.api.data.chemical.material.Material;
import com.gregtechceu.gtceu.api.data.chemical.material.properties.PropertyKey;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.ItemMaterialInfo;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialEntry;
import com.gregtechceu.gtceu.api.data.chemical.material.stack.MaterialStack;
import com.wf.wflib.fire.api.Melting;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

/** Melting point of the metal a block is made of. */
public final class GregtechMelting {
    /** GTCEu gives solids without a declared melt temperature a room-temperature fluid. */
    private static final int UNDECLARED = 400;

    private GregtechMelting() {
    }

    /** K; 0 = no metal in it. Mixed blocks: their largest metal share. */
    public static int point(Block block) {
        if (block.asItem() == Items.AIR) {
            return 0;
        }
        MaterialEntry entry = ChemicalHelper.getMaterialEntry(block);
        if (entry != null && entry.material() != null && metal(entry.material())) {
            return point(entry.material());
        }
        ItemMaterialInfo info = ChemicalHelper.getMaterialInfo(block);
        MaterialStack most = null;
        if (info != null) {
            for (MaterialStack stack : info.getMaterials()) {
                if (most == null || stack.amount() > most.amount()) {
                    most = stack;
                }
            }
        }
        return most != null && metal(most.material()) ? point(most.material()) : 0;
    }

    private static boolean metal(Material material) {
        return material.hasProperty(PropertyKey.INGOT);
    }

    private static int point(Material material) {
        int blast = material.getBlastTemperature();
        if (blast > 0) {
            return blast;
        }
        int fluid = material.hasFluid() && material.getFluid() != null
                ? material.getFluid().getFluidType().getTemperature() : 0;
        return fluid > UNDECLARED ? fluid : Melting.STEEL;
    }
}
