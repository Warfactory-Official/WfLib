package com.wf.wflib.backpack;

import com.wf.wflib.probe.api.ProbeActions;
import com.wf.wflib.backpack.api.WornGear;

/** Probe action {@link WornGear#open} on a player: another player's worn gear, unless locked. */
final class BackpackProbe {
    private BackpackProbe() {
    }

    static void registerServer() {
        for (WornGear gear : WornGear.values()) {
            ProbeActions.registerEntity(gear.open, (player, entity, arg) -> BackpackServer.open(player, entity, gear));
        }
    }
}
