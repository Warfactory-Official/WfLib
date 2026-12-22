package com.wf.wflib.platform.nbt;

import com.mojang.serialization.Codec;
import com.wf.wflib.platform.threading.AnyThread;

import java.util.List;

@AnyThread
public final class Codecs {
    private Codecs() {
    }

    public static <T> Codec<List<T>> list(Codec<T> element) {
        return element.listOf();
    }
}
