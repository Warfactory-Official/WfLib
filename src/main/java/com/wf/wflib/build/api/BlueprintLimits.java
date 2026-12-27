package com.wf.wflib.build.api;

import com.wf.wflib.build.plan.BlueprintCode;
import com.wf.wflib.build.api.BlueprintFormat.BlueprintException;

/**
 * What one player blueprint may take.
 *
 * @param side blocks
 * @param volume cells, air included; 4 bytes of memory each while loaded
 * @param states kinds of block, each way of standing apart
 * @param bytes packed
 */
public record BlueprintLimits(int side, int volume, int states, int bytes) {

    /** Most a config may allow. {@code bytes}: a packet that does not compress, under the 2 MiB network frame. */
    public static final BlueprintLimits CEILING = new BlueprintLimits(4096, 1 << 27, 65_536, 1800 << 10);

    /** Packed data rarely shrinks further; more is a bomb. */
    private static final int RATIO = 16;

    public int inflated() {
        return bytes * RATIO;
    }

    public int text() {
        return BlueprintCode.PREFIX.length() + (int) ((bytes * 4L + 2) / 3);
    }

    public boolean fits(int x, int y, int z) {
        return x > 0 && y > 0 && z > 0 && x <= side && y <= side && z <= side && (long) x * y * z <= volume;
    }

    public void check(int x, int y, int z) throws BlueprintException {
        if (!fits(x, y, z)) {
            throw new BlueprintException(x + " x " + y + " x " + z + " is too large: at most " + side + " along a side and "
                    + volume + " blocks of space");
        }
    }
}
