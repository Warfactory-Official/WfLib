package com.wf.wflib.ui.api.input;

/** Pointer result of one {@link com.wf.wflib.ui.api.widget.Radial}, written every draw. */
public final class RadialPick {
    /** Hovered segment, -1 = centre deadzone / no pointer. */
    public int hovered = -1;
    public int count;
}
