package com.wf.wflib.flag.api;

/** Why a flag was not placed; message {@code flag_refused.wflib.<name>}. {@link #SILENT}: already told, or none due. */
public enum FlagRefusal {
    MISSED, SURFACE, UNEVEN, FULL, ROOM, CLAIM, SILENT
}
