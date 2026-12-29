package com.wf.wflib.world.road;

import com.google.gson.JsonParser;

import com.mojang.serialization.JsonOps;

import com.wf.wflib.compat.spacecore.SpaceCoreShape;
import com.wf.wflib.world.api.PlanetShape;
import com.wf.wflib.world.api.PlanetShapes;
import com.wf.wflib.world.gen.PlanetRoads;
import com.wf.wflib.world.gen.RoadRouter;
import com.wf.wflib.world.gen.WfConfig;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Roads of a small planet over hills and seas that know nothing of its cube. */
class PlanetRoadsTest {

    private static final int FACE = 12_000;
    private static final int SEA = 62;

    private static WfConfig config;
    private static PlanetShape planet;
    private static RoadRouter.Network routed;
    private static RoadNetwork network;

    private static double height(double[] d) {
        double h = Math.sin(d[0] * 3.1 + 0.4) + Math.sin(d[1] * 2.7 + 1.1) + Math.sin(d[2] * 3.3 + 2.0);
        return 74 + 16 * h + 6 * Math.sin(d[0] * 21) * Math.sin(d[1] * 19 + 1) + 3 * Math.sin(d[2] * 55);
    }

    private static final RoadProfile.Terrain TERRAIN = (x, z) -> {
        int y = (int) Math.round(height(planet.direction(x, z)));
        return (long) y << 32 | Math.max(y, SEA);
    };

    @BeforeAll
    static void route() {
        PlanetShapes.install(SpaceCoreShape.PROVIDER);
        config = WfConfig.planetDefaults().reseed(5);
        config.planetFace = FACE;
        config.roadSpacing = 2_500;
        planet = config.planet();
        PlanetRoads.Lattice g = new PlanetRoads.Lattice(planet);
        double[] height = new double[g.x.length];
        boolean[] land = new boolean[height.length];
        for (int i = 0; i < height.length; i++) {
            height[i] = height(planet.direction(g.x[i], g.z[i]));
            land[i] = height[i] > SEA;
        }
        routed = PlanetRoads.build(config, g, height, land);
        var json = JsonParser.parseString(WfConfig.GSON.toJson(routed.datapackJson("minecraft:overworld", 63)));
        network = RoadNetwork.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
    }

    private static List<RoadNetwork.Link> seams() {
        return network.links().stream().filter(l -> l.seam().isPresent()).toList();
    }

    @Test
    void oneNetworkOverStraightAndTurnedEdges() {
        assertEquals(1, routed.components, String.join("\n", routed.summary()));
        long turned = seams().stream().filter(l -> l.seam().get().a() != 1).count();
        assertTrue(turned >= 3 && seams().size() - turned >= 3, seams().size() + " seams, " + turned + " turned");
    }

    @Test
    void ordinaryPiecesStayOnOneFace() {
        for (RoadNetwork.Link l : network.links()) {
            if (l.seam().isPresent()) {
                continue;
            }
            double[][] s = RoadCurve.stations(l);
            for (int i = 0; i < s[0].length; i++) {
                assertTrue(planet.onFace((int) Math.floor(s[0][i]), (int) Math.floor(s[1][i])),
                        l.kind() + " leaves its face at " + s[0][i] + ", " + s[1][i]);
            }
        }
    }

    @Test
    void seamPiecesEndAtTheirJunctionsOnBothFaces() {
        for (RoadNetwork.Link l : seams()) {
            RoadNetwork.Junction from = network.junctions().get(l.from().getAsInt());
            RoadNetwork.Junction to = network.junctions().get(l.to().getAsInt());
            assertEquals(List.of(from.x(), from.z()), l.points().subList(0, 2));
            int x = l.x(1), z = l.z(1);
            assertEquals(to.x(), l.seam().get().x(x, z));
            assertEquals(to.z(), l.seam().get().z(x, z));
            double[] real = planet.real(x + 0.5, z + 0.5);
            assertTrue(Math.hypot(real[0] - l.seam().get().x(x + 0.5, z + 0.5),
                    real[1] - l.seam().get().z(x + 0.5, z + 0.5)) < 1e-3, "past the edge it is the next face's ground");
            assertTrue(planet.distance(from.x(), from.z(), to.x(), to.z()) < 2.2 * 120 * 1.5);
        }
    }

    @Test
    void bothFacesGetTheSameRoadAndTheRestMeetsIt() {
        List<RoadIndex.Source> sources = new ArrayList<>();
        for (RoadNetwork.Link l : network.links()) {
            sources.add(RoadIndex.Source.of(0, l, l.kind().equals("track") ? RoadWorld.track() : RoadWorld.road(), 0));
        }
        RoadIndex index = RoadIndex.build(TERRAIN, sources, List.of(), 1L, null);
        Map<Long, Set<Integer>> decks = new HashMap<>();
        int copies = 0;
        for (int i = 0; i < index.linkCount(); i++) {
            RoadTopology.Piece p = index.piece(i);
            RoadIndex.LinkGeometry g = index.link(i);
            int last = g.stationCount() - 1;
            if (p.origin.seam() != null) {
                assertEquals(p.origin.xs().length, g.stationCount(), "cut");
                assertTrue(p.crossings.isEmpty());
            }
            if (p.copyOf >= 0) {
                copies++;
                RoadIndex.LinkGeometry o = index.link(p.copyOf);
                short[][] a = new short[2][last + 1], b = new short[2][last + 1];
                for (int s = 0; s <= last; s++) {
                    a[0][s] = (short) g.deck(s);
                    b[0][s] = (short) o.deck(s);
                    a[1][s] = g.mode(s);
                    b[1][s] = o.mode(s);
                }
                assertArrayEquals(b, a);
            }
            if (p.startJunction >= 0) {
                decks.computeIfAbsent(p.startJunction, k -> new HashSet<>()).add(g.deck(0));
            }
            if (p.endJunction >= 0) {
                decks.computeIfAbsent(p.endJunction, k -> new HashSet<>()).add(g.deck(last));
            }
        }
        assertEquals(seams().size(), copies);
        decks.forEach((junction, at) -> assertEquals(1, at.size(), "heights at junction " + junction + ": " + at));
    }

    @Test
    void sameSeedSameRoads() {
        PlanetRoads.Lattice g = new PlanetRoads.Lattice(planet);
        double[] height = new double[g.x.length];
        boolean[] land = new boolean[height.length];
        for (int i = 0; i < height.length; i++) {
            height[i] = height(planet.direction(g.x[i], g.z[i]));
            land[i] = height[i] > SEA;
        }
        assertEquals(routed.datapackJson("a:b", 63), PlanetRoads.build(config, g, height, land).datapackJson("a:b", 63));
    }
}
