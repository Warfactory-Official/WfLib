package com.wf.wflib.world.gen;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import com.wf.wflib.world.api.GoFmt;

/** Go validate.go: human-readable problems; empty when sane. */
public final class Validate {

    private Validate() {}

    public static List<String> config(WfConfig c) {
        List<String> p = new ArrayList<>();
        if (c.size < 2_000) {
            p.add(String.format("size %d is very small; < 2000 leaves no room for terrain", c.size));
        }
        if (c.continents < 1) {
            p.add("continents must be at least 1");
        }
        if (!(0.0 < c.landFraction && c.landFraction < 1.0)) {
            p.add(String.format("land_fraction %s must be in (0, 1)", GoFmt.g(c.landFraction)));
        }
        if (c.landFraction > 0.75) {
            p.add(String.format("land_fraction %s is high; continents may merge into one mass and the ocean rim may " +
                    "vanish", GoFmt.g(c.landFraction)));
        }
        if (c.minSeparation < 1.0 && c.continents > 1) {
            p.add(String.format("min_separation %s < 1.0 lets continents overlap", GoFmt.g(c.minSeparation)));
        }
        if (c.coastDetail > 0.45) {
            p.add(String.format("coast_detail %s is high enough to dissolve the coastline into confetti and punch " +
                    "lakes into continent interiors", GoFmt.g(c.coastDetail)));
        }
        warp(p, "warp", c.warpAmplitude, c.warpWavelength);
        warp(p, "warp2", c.warp2Amplitude, c.warp2Wavelength);
        if (c.shapeLobes < 0) {
            p.add("shape_lobes must be >= 0 (0 = one disc per continent)");
        }
        if (!(0.0 <= c.shapeElongation && c.shapeElongation <= 1.0)) {
            p.add(String.format("shape_elongation %s must be in [0, 1]", GoFmt.g(c.shapeElongation)));
        }
        nonNegative(p, "shape_gulfs", c.shapeGulfs);
        nonNegative(p, "shape_islands", c.shapeIslands);
        nonNegative(p, "coast_roughness", c.coastRoughness);
        double cr = c.continentRadius();
        if (c.coastRoughness > cr * 0.25) {
            p.add(String.format("coast_roughness %s exceeds 25%% of continent radius %s; coastline dissolves into " +
                    "confetti", GoFmt.f(c.coastRoughness, 0), GoFmt.f(cr, 0)));
        }
        if (c.coastRoughnessWavelength < 3.0 * c.coastRoughness) {
            p.add(String.format("coast_roughness_wavelength %s < 3x coast_roughness; coastline dissolves into confetti",
                    GoFmt.f(c.coastRoughnessWavelength, 0)));
        }
        if (c.warpAmplitude > cr * 0.6) {
            p.add(String.format("warp_amplitude %s exceeds 60%% of continent radius %s; continents may tear apart",
                    GoFmt.f(c.warpAmplitude, 0), GoFmt.f(cr, 0)));
        }
        if (c.naturalRelief < 0 || c.naturalRelief > 1) {
            p.add(String.format("natural_relief %s must be in [0, 1]", GoFmt.g(c.naturalRelief)));
        }
        relief(p, "mountain_amplitude", c.mountainAmplitude, 4.0);
        relief(p, "mountain_coverage", c.mountainCoverage, 2.0);
        relief(p, "cliff_amplitude", c.cliffAmplitude, 4.0);
        relief(p, "land_relief", c.landRelief, 4.0);
        if (c.oceanDepth < 0) {
            p.add(String.format("ocean_depth %s must be >= 0", GoFmt.g(c.oceanDepth)));
        }
        p.addAll(RockGen.validate(c));
        double floor = c.deepFloorY();
        if (floor < Overrides.BOTTOM_SLIDE_TOP_Y) {
            p.add(String.format("deep-ocean floor ~y%s is inside the bottom slide (below y%d) and turns solid; lower " +
                    "ocean_depth or raise sea_level", GoFmt.f(floor, 0), Overrides.BOTTOM_SLIDE_TOP_Y));
        }
        if (c.landHeight < -120.0) {
            p.add(String.format("land_height %s drops the interior more than 120 blocks; the continents will drown " +
                    "from the inside out", GoFmt.g(c.landHeight)));
        }
        if (c.roads) {
            p.addAll(roads(c));
        }
        p.addAll(bands(c));
        if (c.continents > 1) {
            double need = c.continents * Math.PI * Math.pow(cr * c.minSeparation, 2);
            double have = c.zoneArea(c.zoneRadius() * (1 - c.edgeMargin));
            if (need > have * 1.25) {
                p.add(String.format("%d continents at land_fraction %s and min_separation %s will not pack into the " +
                        "zone; lower land_fraction or min_separation", c.continents, GoFmt.g(c.landFraction),
                        GoFmt.g(c.minSeparation)));
            }
        }
        for (int i = 0; i < c.spawns().size(); i++) {
            WfConfig.SpawnArea a = c.spawns().get(i);
            if (a.radius < 1) {
                p.add(String.format("spawn area %d: radius %d must be >= 1", i, a.radius));
            }
            if (c.zoneNorm(a.x, a.z) > c.zoneRadius()) {
                p.add(String.format("spawn area %d: centre %d, %d is outside the zone", i, a.x, a.z));
            }
        }
        if (c.anomalies != null) {
            p.addAll(AnomalyRules.validate(c.anomalies));
        }
        return p;
    }

    private static void warp(List<String> p, String label, double amp, double wl) {
        if (wl <= 0) {
            p.add(label + "_wavelength must be > 0");
        } else if (amp / wl > 0.20) {
            p.add(String.format("%s amplitude/wavelength = %s exceeds 0.20; the warp will fold and tear the coastline " +
                    "apart (raise %s_wavelength or lower %s_amplitude)", label, GoFmt.f(amp / wl, 2), label, label));
        }
    }

    private static void nonNegative(List<String> p, String name, double v) {
        if (v < 0) {
            p.add(name + " must be >= 0");
        }
    }

    private static void relief(List<String> p, String name, double v, double hi) {
        if (v < 0) {
            p.add(String.format("%s %s must be >= 0", name, GoFmt.g(v)));
        } else if (v > hi) {
            p.add(String.format("%s %s is above %s; terrain will outrun the surface rules and generate as bare stone",
                    name, GoFmt.g(v), GoFmt.g(hi)));
        }
    }

    private static List<String> roads(WfConfig c) {
        List<String> p = new ArrayList<>();
        if (c.roadSpacing <= 0) {
            p.add("road_spacing must be > 0");
        } else if (c.roadSpacing > c.zoneRadius()) {
            p.add(String.format("road_spacing %s exceeds the zone radius %s; you will get one or two junctions and " +
                    "no network to speak of", GoFmt.comma(c.roadSpacing), GoFmt.comma(c.zoneRadius())));
        } else {
            double est = c.landFraction * c.zoneRadius() * c.zoneRadius() / (c.roadSpacing * c.roadSpacing);
            if (est > 150) {
                p.add(String.format("road_spacing %s implies roughly %s junctions; routing that many will take " +
                        "minutes. Raise road_spacing.", GoFmt.comma(c.roadSpacing), GoFmt.f(est, 0)));
            }
        }
        if (!(0.0 <= c.roadLoops && c.roadLoops <= 2.0)) {
            p.add(String.format("road_loops %s must be in [0, 2]", GoFmt.g(c.roadLoops)));
        }
        if (c.roadMaxGrade <= 0) {
            p.add("road_max_grade must be > 0");
        }
        if (c.roadGradeWeight < 0) {
            p.add("road_grade_weight must be >= 0");
        }
        if (c.roadWaterCost < 0) {
            p.add("road_water_cost must be >= 0");
        }
        if (c.roadCrossings < 1) {
            p.add(String.format("road_crossings %d must be at least 1, or the landmasses are not connected at all",
                    c.roadCrossings));
        } else if (c.roadCrossings > 6) {
            p.add(String.format("road_crossings %d is more passages than there are sensible places to put them; they " +
                    "will start doubling up on the same strait", c.roadCrossings));
        }
        if (c.roadTrackSpacing < 0) {
            p.add("road_track_spacing must be >= 0 (0 disables tracks)");
        } else if (0 < c.roadTrackSpacing && c.roadTrackSpacing < c.roadSpacing / 8.0) {
            p.add(String.format("road_track_spacing %s is very fine against road_spacing %s; growing that many tracks " +
                    "will be slow", GoFmt.comma(c.roadTrackSpacing), GoFmt.comma(c.roadSpacing)));
        }
        if (c.roadTrackGradeWeight < 0) {
            p.add("road_track_grade_weight must be >= 0");
        }
        if (c.roadCornerRadius < 0) {
            p.add("road_corner_radius must be >= 0 (0 = sharp corners)");
        } else if (c.roadCornerRadius > c.roadSpacing / 4.0) {
            p.add(String.format("road_corner_radius %s is more than a quarter of road_spacing %s; corners will be " +
                    "clamped by their own straights and the knob stops doing much", GoFmt.comma(c.roadCornerRadius),
                    GoFmt.comma(c.roadSpacing)));
        }
        if (!(2 <= c.roadCurveQuality && c.roadCurveQuality <= 16)) {
            p.add(String.format("road_curve_quality %d must be 2-16", c.roadCurveQuality));
        }
        if (!(0.0 <= c.roadWander && c.roadWander < 1.0)) {
            p.add(String.format("road_wander %s must be in [0, 1); at 1 it swamps the terrain cost and roads stop " +
                    "avoiding mountains", GoFmt.g(c.roadWander)));
        }
        if (c.roadMaxBridge < 0) {
            p.add("road_max_bridge must be >= 0 (0 = no limit)");
        }
        if (c.roadTrackMaxLength < 0) {
            p.add("road_track_max_length must be >= 0 (0 = no limit)");
        } else if (c.roadTrackSpacing > 0 && 0 < c.roadTrackMaxLength &&
                c.roadTrackMaxLength <= c.roadTrackSpacing * 1.2) {
            // Track endpoints start >= road_track_spacing from any road: a cap at or below it culls them all.
            p.add(String.format("road_track_max_length %s is not comfortably above road_track_spacing %s; every " +
                    "track starts at least one spacing from the road it leaves, so this will cull most or all of " +
                    "them", GoFmt.comma(c.roadTrackMaxLength), GoFmt.comma(c.roadTrackSpacing)));
        }
        return p;
    }

    private static List<String> bands(WfConfig c) {
        List<String> p = new ArrayList<>();
        if (c.bands.isEmpty()) {
            p.add("bands must contain at least one entry");
        }
        Set<String> seen = new HashSet<>();
        boolean allKnown = true;
        for (int i = 0; i < c.bands.size(); i++) {
            WfConfig.Band b = c.bands.get(i);
            if (!Climate.TEMPERATURE_BANDS.containsKey(b.temperature)) {
                allKnown = false;
                p.add(String.format("band %d (%s): unknown temperature band %s; expected one of %s", i, b.name,
                        GoFmt.q(b.temperature), GoFmt.list(Climate.BAND_ORDER)));
            }
            if (b.width <= 0) {
                p.add(String.format("band %d (%s): width %s must be > 0", i, b.name, GoFmt.g(b.width)));
            }
            if (b.moisture < -1 || b.moisture > 1) {
                p.add(String.format("band %d (%s): moisture %s is outside [-1, 1]", i, b.name, GoFmt.g(b.moisture)));
            }
            if (!seen.add(b.name)) {
                p.add(String.format("duplicate band name %s", GoFmt.q(b.name)));
            }
        }
        if (!c.bands.isEmpty()) {
            double[] edges = Climate.bandEdges(c.bands);
            for (int i = 0; i < c.bands.size(); i++) {
                double span = (edges[i + 1] - edges[i]) * c.zoneRadius();
                if (span < c.ditherWavelength) {
                    p.add(String.format("band %d (%s) is only %s blocks wide, narrower than the %s-block climate " +
                            "dither; it will break into patches rather than read as a belt", i, c.bands.get(i).name,
                            GoFmt.comma(span), GoFmt.comma(c.ditherWavelength)));
                }
            }
        }
        for (int i = 1; i < c.bands.size(); i++) {
            WfConfig.Band a = c.bands.get(i - 1), b = c.bands.get(i);
            int ia = Climate.bandIndex(a.temperature), ib = Climate.bandIndex(b.temperature);
            if (ia < 0 || ib < 0) {
                continue;
            }
            int gap = Math.abs(ia - ib);
            if (gap == 0) {
                p.add(String.format("bands %s and %s are both %s and adjacent; merge them or give one a different " +
                        "temperature band", GoFmt.q(a.name), GoFmt.q(b.name), GoFmt.q(a.temperature)));
            } else if (gap > 1) {
                p.add(String.format("bands %s (%s) and %s (%s) are not neighbours; the bands between them will still " +
                        "appear, as thin slivers", GoFmt.q(a.name), a.temperature, GoFmt.q(b.name), b.temperature));
            }
        }
        if (!allKnown || c.bands.isEmpty()) {
            return p;
        }
        profile(p, "temperature", c.temperatureKnots());
        profile(p, "moisture", c.moistureKnots());
        return p;
    }

    private static void profile(List<String> p, String name, List<double[]> knots) {
        if (knots.size() < 2) {
            p.add(name + " profile needs at least 2 knots");
            return;
        }
        for (int i = 1; i < knots.size(); i++) {
            if (knots.get(i)[0] < knots.get(i - 1)[0]) {
                p.add(name + " profile latitudes must be ascending");
                break;
            }
        }
        if (!(Math.abs(knots.getFirst()[0]) < 1e-9 && Math.abs(knots.getLast()[0] - 1.0) < 1e-9)) {
            p.add(name + " profile must span latitude 0.0 to 1.0");
        }
    }
}
