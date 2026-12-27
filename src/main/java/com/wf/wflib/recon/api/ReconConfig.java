package com.wf.wflib.recon.api;

import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** {@code wflib/recon.toml}. */
public final class ReconConfig {

    /**
     * @param pdaRange blocks; 0 = the node's own
     * @param jammerFactor on radar returns and link quality
     * @param jammerDrain ticks per point of charge
     * @param empTicks remote links dead after an EMP
     */
    public record Snapshot(double hubRange, double hubMast, double stationRange, double stationMast, double hubSearch,
                           double pdaRange, int maxHops, boolean terrain, double terrainMargin,
                           double jammerRadius, float jammerFactor, int jammerDrain,
                           int empTicks) {
    }

    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.DoubleValue HUB_RANGE;
    private static final ModConfigSpec.DoubleValue HUB_MAST;
    private static final ModConfigSpec.DoubleValue STATION_RANGE;
    private static final ModConfigSpec.DoubleValue STATION_MAST;
    private static final ModConfigSpec.DoubleValue HUB_SEARCH;
    private static final ModConfigSpec.DoubleValue PDA_RANGE;
    private static final ModConfigSpec.IntValue MAX_HOPS;
    private static final ModConfigSpec.BooleanValue TERRAIN;
    private static final ModConfigSpec.DoubleValue TERRAIN_MARGIN;
    private static final ModConfigSpec.DoubleValue JAMMER_RADIUS;
    private static final ModConfigSpec.DoubleValue JAMMER_RANGE_LEFT;
    private static final ModConfigSpec.IntValue JAMMER_SECONDS;
    private static final ModConfigSpec.IntValue EMP_TICKS;

    private static volatile Snapshot snapshot = new Snapshot(4000, 24, 1500, 12, 4000, 1500, ReconGrid.MAX_HOPS, true,
            2, 32, factor(0.1), 20, 300);

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Blocks. A link is as long as its shorter end allows.").push("network");
        HUB_RANGE = b.comment("Reach of a hub").defineInRange("hubRange", 4000.0, 1.0, 1.0e6);
        HUB_MAST = b.comment("Antenna height above the hub block, for seeing over hills")
                .defineInRange("hubMast", 24.0, 0.0, 512.0);
        STATION_RANGE = b.comment("Reach of an orbital ground station, terminal or orbital jammer")
                .defineInRange("stationRange", 1500.0, 1.0, 1.0e6);
        STATION_MAST = b.comment("Antenna height above such a block").defineInRange("stationMast", 12.0, 0.0, 512.0);
        HUB_SEARCH = b.comment("How far a station with no bound network looks for a hub to belong to.",
                        "On unclaimed ground that is the nearest hub, whoever owns it.")
                .defineInRange("hubSearch", 4000.0, 1.0, 1.0e6);
        PDA_RANGE = b.comment("Reach of a PDA; 0 = as far as the node it talks to")
                .defineInRange("pdaRange", 1500.0, 0.0, 1.0e6);
        MAX_HOPS = b.comment("Links a station may sit behind a hub")
                .defineInRange("maxHops", ReconGrid.MAX_HOPS, 1, ReconGrid.MAX_HOPS);
        TERRAIN = b.comment("Hills cut links. PDAs and a drone's direct signal ignore hills either way.")
                .define("terrainBlocks", true);
        TERRAIN_MARGIN = b.comment("How far ground must rise into the line before it cuts a link")
                .defineInRange("terrainMargin", 2.0, 0.0, 512.0);
        b.pop().comment("Carried jammer").push("jammer");
        JAMMER_RADIUS = b.comment("Blocks around the carrier").defineInRange("radius", 32.0, 1.0, 4096.0);
        JAMMER_RANGE_LEFT = b.comment("Share of a radar's range at which it still sees something jammed.",
                        "Links are cut below 0.47.")
                .defineInRange("radarRangeLeft", 0.1, 0.0, 1.0);
        JAMMER_SECONDS = b.comment("Seconds a full charge lasts, to the nearest 9")
                .defineInRange("chargeSeconds", PortableJammerItem.CHARGE, 9, 72000);
        b.pop();
        EMP_TICKS = b.comment("Ticks an EMP kills the remote link of a drone or camera caught in it")
                .defineInRange("empLinkTicks", 300, 0, 72000);
        SPEC = b.build();
    }

    private ReconConfig() {
    }

    public static Snapshot get() {
        return snapshot;
    }

    /** Radar range ~ return^(1/4). */
    private static float factor(double rangeLeft) {
        return (float) (rangeLeft * rangeLeft * rangeLeft * rangeLeft);
    }

    public static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC) {
            snapshot = new Snapshot(HUB_RANGE.get(), HUB_MAST.get(), STATION_RANGE.get(), STATION_MAST.get(),
                    HUB_SEARCH.get(), PDA_RANGE.get(), MAX_HOPS.get(), TERRAIN.get(), TERRAIN_MARGIN.get(),
                    JAMMER_RADIUS.get(), factor(JAMMER_RANGE_LEFT.get()),
                    Math.max(1, Math.round(JAMMER_SECONDS.get() * 20.0f / PortableJammerItem.CHARGE)), EMP_TICKS.get());
        }
    }
}
