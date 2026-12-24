package com.wf.wflib.platform.event;

import com.wf.wflib.platform.threading.AnyThread;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

/** Client only. */
@AnyThread
public final class MoveInput {
    private MoveInput() {
    }

    public static float left(MovementInputUpdateEvent event) {
        return event.getInput().leftImpulse;
    }

    public static float forward(MovementInputUpdateEvent event) {
        return event.getInput().forwardImpulse;
    }
}
