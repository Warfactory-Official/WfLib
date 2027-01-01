package com.wf.wflib.tree.client;

import com.wf.wflib.tree.TreeBlocks;
import com.wf.wflib.tree.api.WFWood;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.world.level.FoliageColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;

/** Leaf tints. */
public final class TreeClient {
    private TreeClient() {
    }

    public static void register(IEventBus modBus) {
        modBus.addListener(RegisterColorHandlersEvent.Block.class, event -> {
            for (WFWood wood : WFWood.values()) {
                event.register((state, level, pos, layer) -> {
                    if (wood.fixedTint()) {
                        return 0xFF000000 | wood.tint();
                    }
                    return level == null || pos == null
                            ? FoliageColor.getDefaultColor()
                            : BiomeColors.getAverageFoliageColor(level, pos);
                }, TreeBlocks.of(wood).leaves().get());
            }
        });
        modBus.addListener(RegisterColorHandlersEvent.Item.class, event -> {
            for (WFWood wood : WFWood.values()) {
                int color = 0xFF000000 | (wood.fixedTint() ? wood.tint() : FoliageColor.getDefaultColor());
                event.register((stack, layer) -> color, TreeBlocks.of(wood).leaves().get());
            }
        });
    }
}
