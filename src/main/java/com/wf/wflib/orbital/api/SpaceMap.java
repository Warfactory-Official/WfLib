package com.wf.wflib.orbital.api;

import com.wf.wflib.orbital.spacemap.SpaceMapServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/** Opening the space map screen from the server. */
public final class SpaceMap {

    private SpaceMap() {
    }

    /**
     * Open the player's map through their PDA.
     *
     * @return false without a carried PDA or an uplink.
     */
    public static boolean open(ServerPlayer player) {
        return SpaceMapServer.open(player);
    }

    /**
     * Open the map at a ground station: {@code station} is an online root node of a recon network
     * ({@code ReconNet.registerNode(.., root = true, ..)}), the player within 8 blocks of it and, on claimed
     * ground, of the holder's network. The map shows the station's network. Closes by itself once that stops
     * holding.
     *
     * @return false if refused.
     */
    public static boolean openAtStation(ServerPlayer player, BlockPos station) {
        return SpaceMapServer.openAtStation(player, station);
    }
}
