package com.wf.wflib.spacesuit.api;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** The space mod present: where there is no air, and the flight suits limit. */
public interface SpaceEnvironment {
    /** Too little air at {@code player} to live on; either side. */
    boolean airless(Player player);

    /** Flying by thrusters; either side. */
    boolean flying(Player player);

    void stopFlying(ServerPlayer player);
}
