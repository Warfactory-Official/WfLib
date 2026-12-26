package com.wf.wflib.build;

import com.wf.wflib.work.api.WorkOrder;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import com.wf.wflib.build.api.Blueprint;
import com.wf.wflib.build.api.WorkPlan;

/** Turns a {@link Blueprint} into work, ordered so nothing is asked for before whatever holds it up exists. */
public final class ConstructionPlan {

    private ConstructionPlan() {
    }

    /** Of {@link #of}, without its orders. */
    public static Map<Item, Integer> bill(Blueprint blueprint) {
        int[] counts = new int[blueprint.palette().size()];
        for (int cell : blueprint.cells()) {
            counts[cell]++;
        }
        WorkPlan.Bill bill = new WorkPlan.Bill();
        for (int i = 1; i < counts.length; i++) {
            BlockState state = blueprint.palette().get(i);
            Item item = Placement.derived(state) ? null : WorkPlan.itemFor(state);
            if (item != null && counts[i] > 0) {
                bill.add(item, counts[i] * Placement.cost(state));
            }
        }
        return bill.build();
    }

    /** {@code origin}: where the blueprint's minimum corner lands. */
    public static WorkPlan of(Blueprint blueprint, BlockPos origin) {
        List<WorkOrder> orders = new ArrayList<>();
        WorkPlan.Bill bill = new WorkPlan.Bill();
        int skipped = 0;
        int unbuildable = 0;

        for (int y = 0; y < blueprint.size().getY(); y++) {
            for (int z = 0; z < blueprint.size().getZ(); z++) {
                for (int x = 0; x < blueprint.size().getX(); x++) {
                    int cell = blueprint.cells()[blueprint.index(x, y, z)];
                    if (cell == 0) {
                        continue;
                    }
                    BlockState state = blueprint.palette().get(cell);
                    if (Placement.derived(state)) {
                        skipped++;
                        continue;
                    }
                    Item item = WorkPlan.itemFor(state);
                    if (item == null) {
                        unbuildable++;
                        continue;
                    }
                    bill.add(item, Placement.cost(state));
                    orders.add(new WorkOrder(0, origin.offset(x, y, z),
                            Placement.buildSequence(y, state), cell));
                }
            }
        }

        BoundingBox bounds = new BoundingBox(origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + blueprint.size().getX() - 1,
                origin.getY() + blueprint.size().getY() - 1,
                origin.getZ() + blueprint.size().getZ() - 1);
        return new WorkPlan(orders, bill.build(), bounds, skipped, unbuildable);
    }
}
