package com.wf.wflib.compat.wfweight;

import com.wf.wfweight.api.IWeightCompatProvider;
import com.wf.wfweight.api.WeightCompatRegistry;
import com.wf.wfweight.core.WeightResolutionContext;
import com.wf.wfweight.v1211.WeightViews1211;
import com.wf.wflib.backpack.api.BackpackItem;
import com.wf.wflib.backpack.api.BackpackSpec;
import com.wf.wflib.backpack.api.Backpacks;
import com.wf.wflib.backpack.api.WornGear;
import com.wf.wflib.core.api.WFLib;
import net.minecraft.world.item.ItemStack;

import java.util.OptionalDouble;

/**
 * Worn-gear unit weight = {@code emptyKg + contentWeight * sum(contents)}; priority above wfweight's nested provider
 * (100) and item providers (200). Worn slots counted as inventory sources.
 */
public final class BackpackWeight implements IWeightCompatProvider {
    static final int PRIORITY = 300;

    private BackpackWeight() {
    }

    public static void register() {
        WeightCompatRegistry.register(new BackpackWeight());
        WeightViews1211.registerInventorySource((player, out) -> {
            for (WornGear gear : WornGear.values()) {
                ItemStack worn = gear.worn(player);
                if (!worn.isEmpty()) {
                    out.add(worn);
                }
            }
        });
        Backpacks.WEIGHER.set(WFLib.MODID, WeightViews1211::weightOf);
    }

    @Override
    public OptionalDouble getUnitWeight(Object stack) {
        if (!(stack instanceof ItemStack s) || !(s.getItem() instanceof BackpackItem item)) {
            return OptionalDouble.empty();
        }
        BackpackSpec spec = item.spec();
        int depth = WeightResolutionContext.currentDepth() + 1;
        double contents = 0;
        if (depth <= WeightViews1211.maxNestedDepth()) {
            for (ItemStack c : Backpacks.contents(s)) {
                contents += WeightViews1211.stackWeight(c, depth);
            }
        }
        return OptionalDouble.of(spec.emptyKg() + spec.contentWeight() * contents);
    }

    @Override
    public int getPriority() {
        return PRIORITY;
    }
}
