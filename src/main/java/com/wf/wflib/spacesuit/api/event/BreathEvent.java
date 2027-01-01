package com.wf.wflib.spacesuit.api.event;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.Event;

/**
 * Once a second per player in a place without air, server thread. {@link #supplied()} = air from elsewhere than the
 * suit; starts true for riders: a vehicle whose cabin leaks or is open sets it false, a sealed room sets it true.
 */
public final class BreathEvent extends Event {
    private final ServerPlayer player;
    private boolean supplied;

    public BreathEvent(ServerPlayer player) {
        this.player = player;
        this.supplied = player.isPassenger();
    }

    public ServerPlayer player() {
        return player;
    }

    public boolean supplied() {
        return supplied;
    }

    public void setSupplied(boolean supplied) {
        this.supplied = supplied;
    }
}
