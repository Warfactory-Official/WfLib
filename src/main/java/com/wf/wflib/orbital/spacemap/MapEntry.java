package com.wf.wflib.orbital.spacemap;

import org.jetbrains.annotations.Nullable;

import java.util.List;

/** One thing on the space map, split into the groups {@link MapDelta} sends separately. */
public record MapEntry(Info info, Orbit orbit, @Nullable State state, List<Verb> verbs) {

    public enum Kind {
        /** On the viewer's net. */
        OWN,
        /** Another net's, seen because the viewer has a satellite round the same body. */
        OTHER,
        /** The viewer's stations' catalogue. */
        CATALOGUED,
        STATION
    }

    /** {@code id}: satellite id for {@link Kind#OWN}, designator for others, block position for stations. */
    public record Key(Kind kind, long id) {
    }

    /** {@code root}: the station the screen was opened at. */
    public record Info(String name, String payload, boolean root) {
    }

    /** Where it is as a function of the clock; {@code seen}: last observation of a catalogued object. */
    public record Orbit(boolean parked, double parkX, double parkZ, long epoch, double altitude, double trackX,
                        double trackZ, double heading, double phase, double period, double drift, long seen) {

        public static Orbit fixed(double x, double z) {
            return new Orbit(true, x, z, 0, 0, x, z, 0, 0, 1, 0, 0);
        }
    }

    /**
     * Own satellites only. Fractions in percent.
     *
     * @param threatSecond game second an inbound hunter arrives; -1 = none
     */
    public record State(boolean contact, int hops, boolean jammed, boolean alive, int fuel, int fuelCapacity,
                        int power, int body, int solar, boolean dish, boolean instrument, List<String> lost,
                        long threatSecond, int magazine) {
    }

    public record Verb(String name, int arity, boolean pure, boolean aimed, String describe) {
    }
}
