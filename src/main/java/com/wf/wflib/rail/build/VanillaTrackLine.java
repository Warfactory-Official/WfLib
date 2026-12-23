package com.wf.wflib.rail.build;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/**
 * The vanilla rail of one route, laid a piece at a time. Chainage is along the corridor, not the surveyed
 * centreline: their lengths differ.
 */
public final class VanillaTrackLine {

    private final RailPath rails;
    private final int floorY;
    private final BlockState bed;
    private final int boostSpacing;

    private int cursor;
    /** Cells taken as already built, so a resumed route does not claim to have laid them again. */
    private int skipped;
    private TrackLayer.Laid laid = TrackLayer.Laid.NOTHING;

    public VanillaTrackLine(RailPath rails, int floorY, BlockState bed, int boostSpacing) {
        this.rails = rails;
        this.floorY = floorY;
        this.bed = bed;
        this.boostSpacing = boostSpacing;
    }

    public int layTo(ServerLevel level, double chainage) {
        List<RailPath.Cell> cells = this.rails.cells();
        int done = 0;
        while (this.cursor < cells.size() && cells.get(this.cursor).chainage() <= chainage) {
            boolean boost = this.boostSpacing > 0 && this.cursor % this.boostSpacing == 0;
            TrackLayer.Laid one = TrackLayer.lay(level, this.rails, this.cursor, this.floorY, boost,
                    this.bed);
            if (!one.any()) {
                // Its chunk went away under us. The same piece is tried again next call rather than
                // leaving a gap in the line that nothing would ever come back for.
                break;
            }
            this.laid = this.laid.plus(one);
            this.cursor++;
            done++;
        }
        return done;
    }

    public int skipTo(double chainage) {
        List<RailPath.Cell> cells = this.rails.cells();
        int was = this.cursor;
        while (this.cursor < cells.size() && cells.get(this.cursor).chainage() <= chainage) {
            this.cursor++;
        }
        this.skipped += this.cursor - was;
        return this.cursor - was;
    }

    public int laid() {
        return this.cursor;
    }

    public int total() {
        return this.rails.cells().size();
    }

    public String kind() {
        return "vanilla rail";
    }

    public BlockPos railhead() {
        List<RailPath.Cell> cells = this.rails.cells();
        if (cells.isEmpty()) {
            return BlockPos.ZERO;
        }
        RailPath.Cell cell = cells.get(Math.max(0, Math.min(this.cursor, cells.size() - 1)));
        return new BlockPos(cell.x(), this.floorY, cell.z());
    }

    public String describe() {
        return String.format(Locale.ROOT, "%d rail + %d booster(s)%s", this.laid.rails(),
                this.laid.boosters(), this.skipped > 0 ? " (" + this.skipped + " already there)" : "");
    }
}
