package com.wf.wflib.radio.api;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import com.wf.wflib.platform.ids.Ids;

/**
 * Entity carrying a radio set. Station = {@code <ns>:<folder>} under {@code assets/<ns>/radio/}; "" = off.
 * Synced to clients by the implementor.
 */
public interface RadioCarrier {
    int MAX_STATION = 64;

    /**
     * Station id gate: "" or {@code <ns>:<folder>}, one path segment, no dots, <= {@link #MAX_STATION}.
     * An id is only ever a catalogue key: never a file path.
     */
    static boolean validStation(String id) {
        if (id.isEmpty()) {
            return true;
        }
        ResourceLocation rl = id.length() <= MAX_STATION ? Ids.tryParse(id) : null;
        return rl != null && rl.getPath().matches("[a-z0-9_-]+");
    }

    /** Null = no set fitted now. */
    @Nullable
    RadioVoice radioVoice();

    String radioStation();

    /** Server; only after {@link RadioTuning} checks; {@code station} passes {@link #validStation}. */
    void tuneRadio(String station);
}
