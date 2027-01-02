package com.wf.wflib.armor.api;

import net.minecraft.core.Holder;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;

import java.util.List;
import com.wf.wflib.armor.api.exo.ExoProfiles;
import com.wf.wflib.armor.api.exo.ExoSpec;
import com.wf.wflib.armor.api.exo.ExoStacks;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.nvg.api.NvgBattery;
import com.wf.wflib.nvg.api.NvgItem;
import com.wf.wflib.nvg.api.NvgMount;
import com.wf.wflib.nvg.api.NvgWorn;

/** A garment: what it protects against comes from its {@link ArmorPreset}, not from vanilla armour points. */
public class ArmorPieceItem extends ArmorItem {

    /** A piece that needs a helper is thrown out, never equipped. */
    private static final DispenseItemBehavior DISPENSE = new DefaultDispenseItemBehavior() {
        @Override
        protected ItemStack execute(BlockSource source, ItemStack stack) {
            return !Dress.needsHelp(stack) && dispenseArmor(source, stack) ? stack : super.execute(source, stack);
        }
    };

    private final ArmorPreset preset;

    public ArmorPieceItem(ArmorPreset preset, Holder<ArmorMaterial> material, Properties properties) {
        super(material, preset.type(), properties);
        this.preset = preset;
        DispenserBlock.registerBehavior(this, DISPENSE);
    }

    public ArmorPreset preset() {
        return preset;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        return ArmorStacks.blocked(player, getEquipmentSlot(), stack) || !Dress.selfAllowed(player, stack)
                ? InteractionResultHolder.fail(stack)
                : super.use(level, player, hand);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        ArmorTooltip.append(stack, tooltip, flag);
        if (WFSystems.enabled("nvg")) {
            ItemStack nvg = NvgWorn.isGoggle(stack) ? stack : NvgWorn.mounted(stack);
            if (!nvg.isEmpty()) {
                NvgBattery.appendTooltip(nvg, tooltip);
            }
        }
        super.appendHoverText(stack, context, tooltip, flag);
    }

    /** Right-click insert onto garment = fit; right-click garment with empty cursor = pop last insert, none => goggle battery out. Battery = goggle battery swap. Any click with an NVG = mount. Bundle-style gesture, no screen; menu click handling is already server-authoritative. */
    @Override
    public boolean overrideOtherStackedOnMe(ItemStack stack, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess access) {
        if (other.getItem() instanceof NvgItem && WFSystems.enabled("nvg")) {
            return NvgMount.fit(preset, stack, other, slot, player);
        }
        ExoSpec exo = ExoProfiles.of(stack);
        if (exo != null && stack.getCount() == 1 && slot.allowModification(player)
                && ExoStacks.repairWith(stack, exo, other)) {
            return true;
        }
        if (action != ClickAction.SECONDARY || stack.getCount() != 1 || !slot.allowModification(player)) {
            return false;
        }
        if (WFSystems.enabled("nvg") && !(other.isEmpty() && !ArmorStacks.inserts(stack).isEmpty())
                && NvgBattery.click(stack, other, slot, player, access)) {
            return true;
        }
        ArmorSpec spec = ArmorProfiles.specFor(stack);
        if (spec == null || spec.insertSlots() <= 0) {
            return false;
        }
        List<ItemStack> inserts = ArmorStacks.inserts(stack);
        if (other.isEmpty()) {
            if (inserts.isEmpty()) {
                return false;
            }
            ItemStack removed = inserts.remove(inserts.size() - 1);
            ArmorStacks.setInserts(stack, inserts);
            access.set(removed);
            return true;
        }
        if (!ArmorStacks.canInsert(stack, other)) {
            return false;
        }
        inserts.add(other.split(1));
        ArmorStacks.setInserts(stack, inserts);
        return true;
    }
}
