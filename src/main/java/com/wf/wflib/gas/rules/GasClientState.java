package com.wf.wflib.gas.rules;

/** Client view toggles. Written by config and commands, read from any thread. */
public final class GasClientState {
    private static volatile boolean showTexture = true;

    private GasClientState() {
    }

    public static boolean showTexture() {
        return showTexture;
    }

    public static void showTexture(boolean value) {
        showTexture = value;
    }
}
