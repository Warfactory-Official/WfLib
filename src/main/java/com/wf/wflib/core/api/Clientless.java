package com.wf.wflib.core.api;

/** Server player nobody plays: moved on the server, answers no packet. */
public interface Clientless {

    /** Movement keys let go for its next tick. */
    void letGo();
}
