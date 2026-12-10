package com.wf.wflib.armor.api;

import com.wf.wflib.backpack.BackpackSystem;
import com.wf.wflib.backpack.api.WornGear;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * First-person screen texture of a worn helmet / mask, by condition: first stage with {@code condition >= minCondition}
 * (stages sorted descending); none => nothing drawn.
 */
public record ViewOverlay(List<Stage> stages) {

    public ViewOverlay {
        if (stages.isEmpty()) {
            throw new IllegalArgumentException("view overlay without stages");
        }
        stages = stages.stream().sorted(Comparator.comparingDouble(Stage::minCondition).reversed()).toList();
    }

    public static ViewOverlay of(ResourceLocation texture) {
        return new ViewOverlay(List.of(new Stage(texture, 0)));
    }

    /** @param minCondition [0, 1] */
    public record Stage(ResourceLocation texture, double minCondition) {
        public Stage {
            if (minCondition < 0 || minCondition > 1) {
                throw new IllegalArgumentException("minCondition " + minCondition);
            }
        }
    }

    /** Item with an overlay while worn as helmet / mask. */
    public interface Source {
        @Nullable
        ViewOverlay viewOverlay(ItemStack stack);
    }

    @Nullable
    public ResourceLocation at(double condition) {
        for (Stage s : stages) {
            if (condition >= s.minCondition) {
                return s.texture;
            }
        }
        return null;
    }

    /** Armour condition fraction; else durability left; else 1. */
    public static double condition(ItemStack stack) {
        if (ArmorProfiles.specFor(stack) != null) {
            return ArmorStacks.conditionFraction(stack);
        }
        return stack.isDamageableItem() ? 1 - (double) stack.getDamageValue() / stack.getMaxDamage() : 1;
    }

    /** Texture shown to {@code wearer}: mask source ({@link WornGear#MASK}, worn or built in) first, else helmet. */
    @Nullable
    public static ResourceLocation shown(LivingEntity wearer) {
        if (BackpackSystem.active()) {
            ResourceLocation mask = texture(WornGear.MASK.source(wearer));
            if (mask != null) {
                return mask;
            }
        }
        return texture(wearer.getItemBySlot(EquipmentSlot.HEAD));
    }

    @Nullable
    private static ResourceLocation texture(ItemStack stack) {
        ViewOverlay o = stack.getItem() instanceof Source s ? s.viewOverlay(stack) : null;
        return o == null ? null : o.at(condition(stack));
    }
}
