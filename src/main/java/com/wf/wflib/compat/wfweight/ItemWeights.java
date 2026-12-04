package com.wf.wflib.compat.wfweight;

import com.wf.wflib.core.api.WFSystems;
import com.warfactory.ultimateweight.api.IWeightCompatProvider;
import com.warfactory.ultimateweight.api.WeightCompatRegistry;
import com.warfactory.ultimateweight.core.WeightResolutionContext;
import com.warfactory.ultimateweight.v1211.WeightViews1211;
import com.wf.wflib.ammo.api.Ammo;
import com.wf.wflib.armor.api.ArmorPieceItem;
import com.wf.wflib.armor.api.ArmorStacks;
import com.wf.wflib.armor.api.exo.ExoStacks;
import com.wf.wflib.barrel.api.BarrelTypes;
import com.wf.wflib.barrel.api.Barrels;
import com.wf.wflib.barrel.api.SpareBarrel;
import com.wf.wflib.compat.ItemMasses;
import com.wf.wflib.magazine.api.MagFill;
import com.wf.wflib.magazine.api.MagazineItem;
import com.wf.wflib.magazine.api.MagazineItems;
import com.wf.wflib.magazine.api.PodItem;
import com.wf.wflib.magazine.api.PodTubes;
import net.minecraft.world.item.ItemStack;

import java.util.OptionalDouble;

/**
 * {@link ItemMasses} (spare barrel: its type's {@code spareKg}) plus contents (rounds, pod tubes, armour inserts).
 * Priority above wfweight nested (100).
 */
public final class ItemWeights implements IWeightCompatProvider {
    static final int PRIORITY = 150;

    private ItemWeights() {
    }

    public static void register() {
        WeightCompatRegistry.register(new ItemWeights());
    }

    @Override
    public OptionalDouble getUnitWeight(Object stack) {
        if (!(stack instanceof ItemStack s) || s.isEmpty()) {
            return OptionalDouble.empty();
        }
        int depth = WeightResolutionContext.currentDepth() + 1;
        SpareBarrel spare = WFSystems.enabled("barrel") ? Barrels.spareOf(s) : null;
        double kg = spare != null ? BarrelTypes.spec(spare.type()).spareKg() : ItemMasses.unit(s.getItem());
        if (kg > 0) {
            kg += switch (s.getItem()) {
                case MagazineItem m when WFSystems.enabled("magazine") -> rounds(m, s);
                case PodItem p -> tubes(s, depth);
                case ArmorPieceItem a when WFSystems.enabled("armor") -> inserts(s, depth);
                default -> 0;
            };
        }
        return kg > 0 ? OptionalDouble.of(kg) : OptionalDouble.empty();
    }

    private static double rounds(MagazineItem m, ItemStack s) {
        var calibre = Ammo.calibre(m.calibre());
        return calibre == null ? 0 : MagFill.contents(s).total() * (double) calibre.massKg();
    }

    private static double tubes(ItemStack s, int depth) {
        PodTubes tubes = s.get(MagazineItems.POD_TUBES.get());
        double kg = 0;
        if (tubes != null && depth <= WeightViews1211.maxNestedDepth()) {
            for (ItemStack t : tubes.tubes()) {
                kg += WeightViews1211.stackWeight(t, depth);
            }
        }
        return kg;
    }

    private static double inserts(ItemStack s, int depth) {
        double kg = 0;
        if (depth <= WeightViews1211.maxNestedDepth()) {
            for (ItemStack i : ArmorStacks.inserts(s)) {
                kg += WeightViews1211.stackWeight(i, depth);
            }
            kg += WeightViews1211.stackWeight(ExoStacks.battery(s), depth);
            kg += WeightViews1211.stackWeight(ExoStacks.belt(s), depth);
        }
        return kg;
    }

    @Override
    public int getPriority() {
        return PRIORITY;
    }
}
