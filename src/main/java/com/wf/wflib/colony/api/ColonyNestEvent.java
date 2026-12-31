package com.wf.wflib.colony.api;

import com.wf.wflib.colony.PendingChunkEditData;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.neoforged.bus.api.Event;

import java.util.List;

/**
 * {@code NeoForge.EVENT_BUS}, server thread: rooms of a colony's nest have just been laid, at the first build and at
 * each expansion; {@link #sites()} holds only the new rooms, less the spots their egg clutches took. Every chunk of the nest is loaded.
 */
public final class ColonyNestEvent extends Event {

    public enum Kind {
        /** Air on the floor of an upper room. The three floor kinds stay clear when the nest grows. */
        GUARD_FLOOR,
        /** Air on the floor of a lower room. */
        BROOD_FLOOR,
        /** Air on the floor of the deepest room at the time it was dug. */
        QUEEN_FLOOR,
        /** A room's spawner block, set in its floor. */
        SPAWNER
    }

    public record Site(BlockPos pos, Kind kind) {
    }

    private final ServerLevel level;
    private final Colony colony;
    private final List<Site> sites;

    public ColonyNestEvent(ServerLevel level, Colony colony, List<Site> sites) {
        this.level = level;
        this.colony = colony;
        this.sites = List.copyOf(sites);
    }

    public ServerLevel level() {
        return level;
    }

    public Colony colony() {
        return colony;
    }

    public List<Site> sites() {
        return sites;
    }

    public List<BlockPos> sites(Kind kind) {
        return sites.stream().filter(site -> site.kind() == kind).map(Site::pos).toList();
    }

    /** Default state, block entity included; deferred until the chunk loads. */
    public void place(BlockPos pos, Block block) {
        PendingChunkEditData.get(level).submit(level, pos, block);
    }
}
