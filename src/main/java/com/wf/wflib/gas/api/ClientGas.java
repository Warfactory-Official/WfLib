package com.wf.wflib.gas.api;

import com.wf.wflib.gas.rules.GasProperties;
import com.wf.wflib.gas.sim.GasTable;

import com.wf.wflib.gas.client.ClientGasGrid;
import com.wf.wflib.gas.rules.GasClientState;
import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

/** Client: the synced gas cells, for renderers. */
public final class ClientGas {
    private ClientGas() {
    }

    /** Sections changed since last drained, as {@code SectionPos} longs; the caller removes what it handles. */
    public static LongLinkedOpenHashSet dirty() {
        return ClientGasGrid.dirty();
    }

    /**
     * @return per cell {@code (y & 15) << 8 | (z & 15) << 4 | x & 15}: strongest {@code gas << 4 | level}, 0 empty;
     * null => no gas
     */
    public static short[] section(int sx, int sy, int sz) {
        ClientGasGrid.Cells cells = ClientGasGrid.section(sx, sy, sz);
        return cells == null ? null : cells.first;
    }

    /** @return null => invisible gas */
    public static GasLook look(int gas) {
        return GasTable.behavior(gas).look();
    }

    public static float opacityScale() {
        return GasProperties.opacityScale();
    }

    public static boolean visible() {
        return GasClientState.showTexture();
    }
}
