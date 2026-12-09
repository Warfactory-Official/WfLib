package com.wf.wflib.backpack.api;

import org.jetbrains.annotations.Nullable;

/** Equipped armour or worn gear item with a say over other {@link WornGear}. */
public interface GearHost {
    /** Built-in gear of this kind: slots on this piece (contents in {@link WornGear#contents}); null = none. */
    @Nullable
    default BackpackSpec builtIn(WornGear gear) {
        return null;
    }

    /** Separate gear of this kind may not be worn with this piece; built-in implies it. */
    default boolean blocks(WornGear gear) {
        return builtIn(gear) != null;
    }
}
