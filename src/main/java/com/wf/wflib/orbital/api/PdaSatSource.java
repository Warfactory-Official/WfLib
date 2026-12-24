package com.wf.wflib.orbital.api;

import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.orbital.SatStatusPacket;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Another mod's satellites in the PDA Satellites app. Only asked for a player who carries a PDA and has an uplink.
 * Ids must be negative ({@link OrbitalNet}'s are positive).
 */
public interface PdaSatSource {
    OrderedRegistry<PdaSatSource> SOURCES = OrderedRegistry.create("pda.sat_sources");

    List<SatStatusPacket.Sat> list(ServerPlayer player);

    /** Console words that need no selected satellite (e.g. pairing one). */
    default List<SatStatusPacket.Verb> console() {
        return List.of();
    }

    /** @return the reply to one of {@link #console()}, or null = not this source's word. */
    default @Nullable String console(ServerPlayer player, String verb, List<String> args) {
        return null;
    }

    /** @return the reply, or null = not this source's satellite. */
    @Nullable String command(ServerPlayer player, long satId, String verb, List<String> args);
}
