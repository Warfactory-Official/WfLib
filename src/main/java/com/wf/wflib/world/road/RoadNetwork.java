package com.wf.wflib.world.road;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Function;

/**
 * The road plan, as resolved by {@code worldgen-workspace} and written into the datapack at
 * {@code data/<ns>/wflib/road_network/<id>.json}. Pure XZ geometry: junctions, and links whose {@code points} are
 * the filleted centreline the router produced. Nothing here knows about height or blocks — the elevation profile
 * is solved in {@link RoadProfile} against the real terrain this world generates, and the block composition comes
 * from whichever {@link RoadType} claims each link.
 *
 * <p>{@code points} is a flat {@code [x, z, x, z, ...]} array rather than a list of pairs: a full network runs to
 * tens of thousands of vertices, and the flat form halves both the file and the parse.
 */
public record RoadNetwork(ResourceKey<Level> dimension, int seaLevel, List<Junction> junctions, List<Link> links) {

    public static final Codec<RoadNetwork> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceKey.codec(Registries.DIMENSION).optionalFieldOf("dimension", Level.OVERWORLD)
                    .forGetter(RoadNetwork::dimension),
            Codec.INT.optionalFieldOf("sea_level", 63).forGetter(RoadNetwork::seaLevel),
            Junction.CODEC.listOf().optionalFieldOf("junctions", List.of()).forGetter(RoadNetwork::junctions),
            Link.CODEC.listOf().fieldOf("links").forGetter(RoadNetwork::links))
            .apply(i, RoadNetwork::new));

    /** Quarter turn + shift that takes the points of one face's frame to the next face's: x' = a x + b z + dx, z' = c x + d z + dz. */
    public record Seam(int a, int b, int c, int d, int dx, int dz) {

        public static final Codec<Seam> CODEC = Codec.INT.listOf(6, 6).xmap(l -> new Seam(l.get(0), l.get(1), l.get(2),
                l.get(3), l.get(4), l.get(5)), s -> List.of(s.a, s.b, s.c, s.d, s.dx, s.dz));

        public double x(double x, double z) {
            return a * x + b * z + dx;
        }

        public double z(double x, double z) {
            return c * x + d * z + dz;
        }
    }

    /** A node of the network. Its array position is the index links refer to. */
    public record Junction(int x, int z, int landmass) {

        public static final Codec<Junction> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.INT.fieldOf("x").forGetter(Junction::x),
                Codec.INT.fieldOf("z").forGetter(Junction::z),
                Codec.INT.optionalFieldOf("landmass", 0).forGetter(Junction::landmass))
                .apply(i, Junction::new));
    }

    /**
     * One routed road. {@code from} / {@code to} are junction indices where the link is a planned connection;
     * dendritic tracks carry only a {@code from}, because their far end is a dead end and their near end attaches
     * to an arbitrary point on whatever was already grown rather than to a junction.
     *
     * <p>{@code seam}: planet only, the piece over a cube edge. {@code from} lies on the face it is drawn on,
     * {@code to} on the next one. {@code routeLength}: of the whole road a piece was cut from, which types match by.
     */
    public record Link(String kind, OptionalInt from, OptionalInt to, boolean loop, boolean seaPassage,
            List<Integer> points, Optional<Seam> seam, OptionalInt routeLength) {

        public Link(String kind, OptionalInt from, OptionalInt to, boolean loop, boolean seaPassage,
                List<Integer> points) {
            this(kind, from, to, loop, seaPassage, points, Optional.empty(), OptionalInt.empty());
        }

        private static final Codec<List<Integer>> POINTS = Codec.INT.listOf().validate(list -> {
            if (list.size() < 4 || list.size() % 2 != 0) {
                return DataResult.error(() -> "points must be an even-length [x, z, ...] array of at least 2 points");
            }
            return DataResult.success(list);
        });

        public static final Codec<Link> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.fieldOf("kind").forGetter(Link::kind),
                intOptional("from", Link::from),
                intOptional("to", Link::to),
                Codec.BOOL.optionalFieldOf("loop", false).forGetter(Link::loop),
                Codec.BOOL.optionalFieldOf("sea_passage", false).forGetter(Link::seaPassage),
                POINTS.fieldOf("points").forGetter(Link::points),
                Seam.CODEC.optionalFieldOf("seam").forGetter(Link::seam),
                intOptional("route_length", Link::routeLength))
                .apply(i, Link::new));

        private static RecordCodecBuilder<Link, OptionalInt> intOptional(String name,
                Function<Link, OptionalInt> getter) {
            return Codec.INT.optionalFieldOf(name)
                    .xmap(o -> o.map(OptionalInt::of).orElse(OptionalInt.empty()),
                            o -> o.isPresent() ? Optional.of(o.getAsInt()) : Optional.empty())
                    .forGetter(getter);
        }

        public int pointCount() {
            return points.size() / 2;
        }

        public int x(int index) {
            return points.get(index * 2);
        }

        public int z(int index) {
            return points.get(index * 2 + 1);
        }
    }
}
