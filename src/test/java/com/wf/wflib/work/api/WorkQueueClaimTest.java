package com.wf.wflib.work.api;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class WorkQueueClaimTest {

    private static int nearest(WorkQueue queue, Vec3 from) {
        int limit = queue.frontier() + WorkQueue.LOOKAHEAD;
        int best = -1;
        double bestScore = Double.MAX_VALUE;
        for (int id = 0; id < queue.size(); id++) {
            if (queue.statusOf(id) != WorkStatus.PENDING || queue.order(id).sequence() > limit) {
                continue;
            }
            Vec3 at = queue.order(id).at().getCenter();
            double score = from.distanceTo(at);
            for (int held : queue.claimedIds()) {
                score += Math.max(0, WorkQueue.CLAIM_SPACING - at.distanceTo(queue.order(held).at().getCenter())) * WorkQueue.CROWDING;
            }
            if (score < bestScore - 1e-9) {
                bestScore = score;
                best = id;
            }
        }
        return best;
    }

    @Test
    void claimsAreTheCheapestInReach() {
        Random random = new Random(7);
        List<WorkOrder> orders = new ArrayList<>();
        for (int i = 0; i < 1500; i++) {
            int y = random.nextInt(12);
            orders.add(new WorkOrder(0, new BlockPos(random.nextInt(60) - 30, y - 5, random.nextInt(60) - 30), y, 0));
        }
        WorkQueue queue = WorkQueue.of(orders);
        UUID[] workers = {new UUID(0, 1), new UUID(0, 2), new UUID(0, 3), new UUID(0, 4)};
        for (int turn = 0; !queue.finished(); turn++) {
            UUID worker = workers[turn % workers.length];
            for (int id : queue.claimsOf(worker)) {
                queue.complete(worker, id);
            }
            Vec3 from = new Vec3(random.nextDouble() * 80 - 40, random.nextDouble() * 20, random.nextDouble() * 80 - 40);
            int expected = nearest(queue, from);
            WorkOrder got = queue.claim(worker, from, 0.75, turn);
            assertEquals(expected, got == null ? -1 : got.id());
        }
        assertEquals(orders.size(), queue.done());
    }

    @Test
    void takesTheNearestItCanDo() {
        WorkQueue queue = WorkQueue.of(List.of(new WorkOrder(0, new BlockPos(1, 0, 0), 0, 7), new WorkOrder(0, new BlockPos(5, 0, 0), 0, 8),
                new WorkOrder(0, new BlockPos(9, 0, 0), 0, 8), new WorkOrder(0, new BlockPos(1, 50, 0), 50, 9)));
        UUID worker = new UUID(0, 1);
        assertEquals(new BlockPos(5, 0, 0), queue.claim(worker, Vec3.ZERO, 0.5, 0, data -> data == 8).at());
        assertNull(queue.claim(worker, Vec3.ZERO, 0.5, 0, data -> data == 9));
        assertEquals(1, queue.claimsOf(worker).size());
    }
}
