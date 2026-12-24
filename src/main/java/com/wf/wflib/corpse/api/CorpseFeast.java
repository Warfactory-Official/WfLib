package com.wf.wflib.corpse.api;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

/** Mobs eating one body, each on its own bearing around it. Server thread; not saved. */
public final class CorpseFeast {
    public static final int SEATS = 8;

    private final CorpseEntity corpse;
    private final Mob[] seats = new Mob[SEATS];

    CorpseFeast(CorpseEntity corpse) {
        this.corpse = corpse;
    }

    private boolean free(int seat) {
        Mob m = seats[seat];
        return m == null || !m.isAlive() || m.isRemoved();
    }

    public boolean full() {
        for (int i = 0; i < SEATS; i++) {
            if (free(i)) {
                return false;
            }
        }
        return true;
    }

    /** Free seat nearest to {@code mob}'s bearing; false when full. */
    public boolean join(Mob mob) {
        double at = Math.atan2(mob.getZ() - corpse.getZ(), mob.getX() - corpse.getX()) / (2 * Math.PI) * SEATS;
        int best = -1;
        double bestOff = Double.MAX_VALUE;
        for (int i = 0; i < SEATS; i++) {
            double off = Math.abs(Math.IEEEremainder(at - i, SEATS));
            if (free(i) && off < bestOff) {
                best = i;
                bestOff = off;
            }
        }
        if (best < 0) {
            return false;
        }
        seats[best] = mob;
        return true;
    }

    public void leave(Mob mob) {
        for (int i = 0; i < SEATS; i++) {
            if (seats[i] == mob) {
                seats[i] = null;
            }
        }
    }

    /** Where {@code mob} stands, {@code radius} from the body. */
    public Vec3 seat(Mob mob, double radius) {
        for (int i = 0; i < SEATS; i++) {
            if (seats[i] == mob) {
                double a = i * 2 * Math.PI / SEATS;
                return corpse.position().add(Math.cos(a) * radius, 0, Math.sin(a) * radius);
            }
        }
        throw new IllegalStateException(mob + " has no seat at " + corpse);
    }
}
