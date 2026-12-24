package com.wf.wflib.platform.net;

import com.wf.wflib.platform.threading.AnyThread;
import net.minecraft.network.FriendlyByteBuf;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

@AnyThread
public final class Bufs {
    private Bufs() {
    }

    public static <T> void writeList(FriendlyByteBuf buf, List<T> list, BiConsumer<FriendlyByteBuf, T> writer) {
        buf.writeCollection(list, writer::accept);
    }

    public static <T> List<T> readList(FriendlyByteBuf buf, Function<FriendlyByteBuf, T> reader) {
        return buf.readList(reader::apply);
    }

    public static void writeFloats(FriendlyByteBuf buf, float... values) {
        for (float value : values) {
            buf.writeFloat(value);
        }
    }
}
