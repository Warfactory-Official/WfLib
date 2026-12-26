package com.wf.wflib.ammo.api;

import java.util.Arrays;
import java.util.stream.Collectors;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * How a round in flight is drawn. {@code model} null => procedural {@code shape} from {@code lengthMm} x
 * {@code diameterMm}; else glTF, nose +Z, 1 unit = 1 block, drawn as authored. Colours rgb; {@code tip} -1 = body.
 * {@code spinRps}: drawn roll rate (not the rifling's). {@code trail}: smoke trail (GemRender particles);
 * {@code flame}: emissive cone at the nozzle while the motor burns (motor only). {@code sparks}: dense glowing
 * magnesium sparks along the flight and a burst where it ends (GemRender particles).
 */
public record ProjectileLook(boolean visible, Shape shape, @Nullable ResourceLocation model, float lengthMm,
                             float diameterMm, int body, int tip, int band, float spinRps, boolean trail,
                             boolean flame, boolean sparks) {

    public static final int OLIVE = 0x4B5320;
    public static final int COPPER = 0xB87333;
    public static final int STEEL = 0x6E7378;
    public static final int DARK = 0x2E3033;
    public static final int ALUMINIUM = 0xB9BDC2;

    public enum Shape {
        /** Boat tail + ogive. */
        BULLET("bullet"),
        /** Spun shell: driving band + ogive + fuze. */
        SHELL("shell"),
        /** Short spun grenade: shouldered body, tip-coloured ogive. */
        GRENADE("grenade"),
        /** {@link #GRENADE} with a stepped metal point fuze. */
        FUZED("fuzed"),
        /** {@link #FUZED}, caseless: pre-engraved ribs, vented propellant base. */
        STUDDED("studded"),
        /** Flat-nosed carrier (smoke, gas, flare): tip-coloured cap and band. */
        CANISTER("canister"),
        /** Cup of shot, balls proud of the rim. */
        SHOT("shot"),
        /** Vehicle discharger grenade: ribbed body, tip-coloured dome, spigot base. */
        DISCHARGER("discharger"),
        /** Long rod + tail fins (APFSDS). */
        DART("dart"),
        /** Fin-stabilised shell with a standoff probe (HEAT). */
        FINNED("finned"),
        /** Warhead + motor tube + fins. */
        ROCKET("rocket");

        public final String key;

        Shape(String key) {
            this.key = key;
        }

        public static Shape byKey(String key) {
            for (Shape s : values()) {
                if (s.key.equals(key)) {
                    return s;
                }
            }
            throw new IllegalArgumentException("look shape '" + key
                    + "' not one of " + Arrays.stream(values()).map(s -> s.key).collect(Collectors.joining(", ")));
        }
    }

    /** Variant overrides; null field => default. */
    public record Override(@Nullable Boolean visible, @Nullable Shape shape, @Nullable ResourceLocation model,
                           @Nullable Float lengthMm, @Nullable Float diameterMm, @Nullable Integer body,
                           @Nullable Integer band, @Nullable Float spinRps, @Nullable Boolean trail,
                           @Nullable Boolean flame, @Nullable Boolean sparks,
                           @Nullable ResourceLocation carried, @Nullable ResourceLocation spent) {
        public static final Override NONE = new Override(null, null, null, null, null, null, null, null, null, null, null);

        public Override(@Nullable Boolean visible, @Nullable Shape shape, @Nullable ResourceLocation model,
                        @Nullable Float lengthMm, @Nullable Float diameterMm, @Nullable Integer body,
                        @Nullable Integer band, @Nullable Float spinRps, @Nullable Boolean trail,
                        @Nullable Boolean flame, @Nullable Boolean sparks) {
            this(visible, shape, model, lengthMm, diameterMm, body, band, spinRps, trail, flame, sparks, null, null);
        }

        public static Override visible(boolean v) {
            return new Override(v, null, null, null, null, null, null, null, null, null, null);
        }

        public Override withBody(int rgb) {
            return new Override(visible, shape, model, lengthMm, diameterMm, rgb, band, spinRps, trail, flame, sparks, carried, spent);
        }

        public Override withBand(int rgb) {
            return new Override(visible, shape, model, lengthMm, diameterMm, body, rgb, spinRps, trail, flame, sparks, carried, spent);
        }

        public Override withSparks() {
            return new Override(visible, shape, model, lengthMm, diameterMm, body, band, spinRps, trail, flame, true, carried, spent);
        }

        public Override withShape(Shape s, @Nullable Float lengthMm, @Nullable Float diameterMm) {
            return new Override(visible, s, model, lengthMm, diameterMm, body, band, spinRps, trail, flame, sparks, carried, spent);
        }

        /** glTF {@code model} (metres, base at the origin, nose +Z) of overall {@code lengthMm} x {@code diameterMm}. */
        public Override withModel(ResourceLocation model, float lengthMm, float diameterMm) {
            return new Override(visible, shape, model, lengthMm, diameterMm, body, band, spinRps, trail, flame, sparks, carried, spent);
        }

        /** {@link #withModel}-shaped glTF drawn in hand, inventory and feed (fins folded, sealed tube); null => the flown one. */
        public Override withCarried(ResourceLocation model) {
            return new Override(visible, shape, this.model, lengthMm, diameterMm, body, band, spinRps, trail, flame, sparks, model, spent);
        }

        /** Launch tube left in the weapon and thrown out as its case, frame of {@link #withCarried}; for a {@code Casing.NONE} calibre. */
        public Override withSpent(ResourceLocation model) {
            return new Override(visible, shape, this.model, lengthMm, diameterMm, body, band, spinRps, trail, flame, sparks, carried, model);
        }
    }

    /** Visible: calibre kind grenade/autocannon/tank/rocket, bullet >= 20 mm, or a motor. */
    public static ProjectileLook resolve(Calibre c, AmmoVariant v) {
        Override o = v.look();
        boolean explosive = v.explosive() != null;
        boolean shaped = explosive && v.explosive().warhead().getPath().equals("shaped_charge");
        Shape shape = o.shape() != null ? o.shape() : switch (c.kind()) {
            case GRENADE -> Shape.GRENADE;
            case AUTOCANNON -> Shape.SHELL;
            case TANK -> shaped ? Shape.FINNED : explosive ? Shape.SHELL : Shape.DART;
            case ROCKET -> Shape.ROCKET;
            default -> v.motor() != null ? Shape.ROCKET : Shape.BULLET;
        };
        float length = o.lengthMm() != null ? o.lengthMm()
                : shape == Shape.DART ? c.bulletMm() * 6.5f : c.projectileLengthMm();
        float diameter = o.diameterMm() != null ? o.diameterMm()
                : shape == Shape.DART ? c.bulletMm() * 0.22f : c.bulletMm();
        int body = o.body() != null ? o.body() : switch (shape) {
            case BULLET -> COPPER;
            case DART -> DARK;
            case GRENADE, FUZED, STUDDED, CANISTER, SHOT, DISCHARGER, ROCKET -> OLIVE;
            case SHELL, FINNED -> explosive ? OLIVE : v.armorPenMm() > 0 ? DARK : STEEL;
        };
        int band = o.band() != null ? o.band() : shape == Shape.DART || shape == Shape.FINNED || shape == Shape.ROCKET
                ? ALUMINIUM : COPPER;
        float spin = o.spinRps() != null ? o.spinRps() : switch (shape) {
            case BULLET -> 6f;
            case SHELL -> 4f;
            case GRENADE, FUZED, STUDDED, CANISTER, SHOT, DISCHARGER -> 3f;
            case ROCKET -> 2f;
            case DART, FINNED -> 1f;
        };
        boolean visible = o.visible() != null ? o.visible()
                : c.kind().visible || c.bulletMm() >= 20 || v.motor() != null;
        boolean trail = o.trail() != null ? o.trail() : v.motor() != null;
        if (Boolean.TRUE.equals(o.flame()) && v.motor() == null) {
            throw new IllegalArgumentException("look flame without a motor");
        }
        boolean flame = v.motor() != null && !Boolean.FALSE.equals(o.flame());
        return new ProjectileLook(visible, shape, o.model(), length, diameter, body, v.tip(), band, spin, trail,
                flame, Boolean.TRUE.equals(o.sparks()));
    }
}
