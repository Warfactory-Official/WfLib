package com.wf.wflib.knockdown.api;

/** Knockdown policy other mods set. */
public final class Knockdowns {

    private static volatile boolean endProne;

    private Knockdowns() {
    }

    /** Mod setup: players have keys out of prone => getting up ends there. Default: on the feet. */
    public static void endProne() {
        endProne = true;
    }

    public static boolean endsProne() {
        return endProne;
    }
}
