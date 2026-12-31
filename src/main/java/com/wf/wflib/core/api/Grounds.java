package com.wf.wflib.core.api;

import net.minecraft.world.level.Level;

import java.util.function.Function;

final class Grounds {

    static volatile Function<Level, Ground> provider = level -> Ground.FLAT;

    private Grounds() {
    }

    static Ground of(Level level) {
        return provider.apply(level);
    }
}
