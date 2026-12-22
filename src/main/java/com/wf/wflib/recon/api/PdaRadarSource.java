package com.wf.wflib.recon.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;

/**
 * Another mod's radar contacts in the PDA Radar app, listed beside the net's picture. Only asked for a player who
 * carries a PDA and has an uplink.
 */
public interface PdaRadarSource {
    OrderedRegistry<PdaRadarSource> SOURCES = OrderedRegistry.create("pda.radar_sources");

    /** @param name translation key, or a literal such as a player name. */
    record Contact(String name, float x, float y, float z) {
    }

    List<Contact> contacts(ServerPlayer player);
}
