package com.wf.wflib.knockdown.api;

import com.wf.wflib.knockdown.StaggerRun;
import net.minecraft.world.entity.player.Player;

public final class Knockdowns {

    private static volatile boolean endProne;

    private Knockdowns() {
    }

    /** Either side: taking recovery steps, legs and movement not the player's own. */
    public static boolean staggering(Player player) {
        StaggerRun run = StaggerRun.of(player.level().isClientSide).get(player.getId());
        return run != null && !run.over();
    }

    /** Mod setup: players have keys out of prone => getting up ends there. Default: on the feet. */
    public static void endProne() {
        endProne = true;
    }

    public static boolean endsProne() {
        return endProne;
    }
}
