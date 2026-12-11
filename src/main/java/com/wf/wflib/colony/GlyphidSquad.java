package com.wf.wflib.colony;

import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidObjective;
import com.wf.wflib.colony.api.capability.GlyphidOrder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** One squad between reforms: its members and objective; what {@link GlyphidTactics} queries and commands. */
public final class GlyphidSquad {

    public final GlyphidObjective objective;
    final List<EntityGlyphid> members;

    GlyphidSquad(GlyphidObjective objective, List<EntityGlyphid> members) {
        this.objective = objective;
        this.members = members;
    }

    public record Pick(EntityGlyphid bug, int slot, double readiness) {
    }

    /** Free member (no order) best placed to carry {@code order} out now, or null: nobody can. */
    public @Nullable Pick best(GlyphidOrder order) {
        Pick best = null;
        for (EntityGlyphid bug : members) {
            if (!bug.isAlive() || bug.order() != null) {
                continue;
            }
            double[] r = bug.readiness(order);
            if (r[0] >= 0 && (best == null || r[1] > best.readiness)) {
                best = new Pick(bug, (int) r[0], r[1]);
            }
        }
        return best;
    }

    /** Some member is carrying an order tagged {@code tag}. */
    public boolean busy(ResourceLocation tag) {
        return count(tag) > 0;
    }

    public int count(ResourceLocation tag) {
        int n = 0;
        for (EntityGlyphid bug : members) {
            GlyphidOrder o = bug.order();
            n += bug.isAlive() && o != null && o.tag().equals(tag) ? 1 : 0;
        }
        return n;
    }

    public boolean alive() {
        return members.stream().anyMatch(EntityGlyphid::isAlive);
    }

    /** Mean position of living members. */
    public Vec3 centre() {
        double x = 0, y = 0, z = 0;
        int n = 0;
        for (EntityGlyphid bug : members) {
            if (bug.isAlive()) {
                x += bug.getX();
                y += bug.getY();
                z += bug.getZ();
                n++;
            }
        }
        return n == 0 ? Vec3.ZERO : new Vec3(x / n, y / n, z / n);
    }
}
