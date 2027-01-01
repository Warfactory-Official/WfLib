package com.wf.wflib.spacesuit.api.client;

import com.wf.wflib.core.api.WFNetwork;
import com.wf.wflib.spacesuit.SuitBurnPacket;

/** The local wearer's thrusters, told by the space mod's flight. */
public final class SuitFuel {
    private static double burned;
    private static int ticks;

    private SuitFuel() {
    }

    /** Each tick of flight. {@code share} of full thrust worked, [0, 1]. */
    public static void burn(double share) {
        burned += Math.min(1, share) / 20;
        if (++ticks < 20) {
            return;
        }
        if (burned > 0) {
            WFNetwork.sendToServer(new SuitBurnPacket((float) burned));
        }
        burned = 0;
        ticks = 0;
    }
}
