package com.wf.wflib.nvg.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.wf.gemrender.direct.ArmorAppearances;
import com.wf.wflib.core.client.WearerScope;
import com.wf.wflib.nvg.NvgCurios;
import com.wf.wflib.nvg.api.NvgItem;
import com.wf.wflib.nvg.api.NvgWorn;
import com.wf.wflib.nvg.api.client.NvgItemClient;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;

/**
 * Goggles worn in the Curios head slot: the harness band and the goggle on it (the head armour layer draws the others).
 * Drawn from inside the armour layer ({@code MixinHumanoidArmorLayerNvg}), where the jointed wearer body is live.
 */
public final class NvgCuriosLayer {
    private NvgCuriosLayer() {
    }

    public static void draw(PoseStack pose, int light, AbstractClientPlayer player, HumanoidModel<?> parent) {
        ItemStack head = player.getItemBySlot(EquipmentSlot.HEAD);
        if (head.getItem() instanceof NvgItem || com.wf.wflib.nvg.api.NvgBuiltIn.optics(head.getItem()) != null
                || !NvgWorn.mounted(head).isEmpty()) return;
        ItemStack nvg = NvgCurios.stack(player);
        if (nvg.isEmpty()) return;
        WearerScope.begin(parent);
        try {
            ArmorAppearances.draw(player, parent, nvg, EquipmentSlot.HEAD, NvgItemClient.HARNESS, pose, light,
                    OverlayTexture.NO_OVERLAY);
        } finally {
            WearerScope.end();
        }
    }
}
