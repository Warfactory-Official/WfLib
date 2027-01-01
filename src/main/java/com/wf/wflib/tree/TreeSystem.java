package com.wf.wflib.tree;

import com.wf.wflib.compat.api.DynamicTrees;
import com.wf.wflib.core.api.CreativeTabs;
import com.wf.wflib.core.api.WFSystem;
import com.wf.wflib.tree.api.WFWood;
import com.wf.wflib.tree.client.TreeClient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;

/**
 * Seven woods; with Dynamic Trees they grow and generate from the {@code trees/} treepack. Mandatory: the treepack
 * loads with the jar and names these blocks.
 */
public final class TreeSystem implements WFSystem {
    @Override
    public String id() {
        return "tree";
    }

    @Override
    public boolean mandatory() {
        return true;
    }

    @Override
    public void register(IEventBus modBus, ModContainer container) {
        CreativeTabs.contribute("tree", 300, out -> {
            for (WFWood wood : WFWood.values()) {
                TreeBlocks.of(wood).all().forEach(block -> out.accept(block.get()));
            }
        });
        TreeBlocks.register(modBus);
        if (DynamicTrees.loaded()) {
            TreeDynamic.register(modBus);
        }
    }

    @Override
    public void registerClient(IEventBus modBus) {
        TreeClient.register(modBus);
    }
}
