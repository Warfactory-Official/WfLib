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
 * Worn-gear unit weight = {@code emptyKg + contentWeight * sum(contents)}; built-in gear on a {@code GearHost} = host's
 * other-provider weight + its gear contents; priority above wfweight's nested provider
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
        if (!(stack instanceof ItemStack s)) {
            return OptionalDouble.empty();
        }
        double carried = 0;
        boolean any = false;
        int depth = WeightResolutionContext.currentDepth() + 1;
        for (WornGear gear : WornGear.values()) {
            BackpackSpec spec = gear.spec(s);
            if (spec != null) {
                any |= s.has(gear.contents.get()) || gear.fits(s);
                carried += spec.contentWeight() * contents(gear, s, depth);
            }
        }
        if (!any) {
            return OptionalDouble.empty();
        }
        if (s.getItem() instanceof BackpackItem item) {
            return OptionalDouble.of(item.spec().emptyKg() + carried);
        }
        // Built-in gear on a host: host's own weight from the other providers, contents stripped (=> not this one).
        ItemStack bare = s.copyWithCount(1);
        for (WornGear gear : WornGear.values()) {
            bare.remove(gear.contents.get());
        }
        return OptionalDouble.of(WeightViews1211.weightOf(bare) + carried);
    }

    private static double contents(WornGear gear, ItemStack s, int depth) {
        double out = 0;
        if (depth <= WeightViews1211.maxNestedDepth()) {
            for (ItemStack c : gear.contents(s)) {
                out += WeightViews1211.stackWeight(c, depth);
            }
        }
        return out;
    }

    @Override
    public int getPriority() {
        return PRIORITY;
    }
}
