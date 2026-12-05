package com.wf.wflib.core.api.client;

import com.wf.wflib.core.api.command.CommandGates;

/** Debug overlays that reveal hidden state: dev run, own integrated server, or op on a remote server. */
public final class DebugGate {

    private DebugGate() {
    }

    public static boolean allowed() {
        return CommandGates.devClient();
    }
}
