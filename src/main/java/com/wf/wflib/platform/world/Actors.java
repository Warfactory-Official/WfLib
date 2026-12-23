package com.wf.wflib.platform.world;

import com.wf.wflib.platform.threading.AnyThread;
import com.wf.wflib.platform.threading.RegionOwned;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

public final class Actors {

    private Actors() {
    }

    /** Operator level 2: cheats, command blocks. */
    @AnyThread
    public static boolean gameMaster(CommandSourceStack source) {
        return source.hasPermission(2);
    }

    /** Blocks per tick; for a player what the client last reported, their server-side motion being near zero. */
    @RegionOwned
    public static Vec3 movement(Entity entity) {
        return entity.getKnownMovement();
    }
}
