package com.wf.wflib.ammo.api;

import org.jetbrains.annotations.Nullable;

import java.util.stream.IntStream;

/**
 * How a cartridge and its spent case are drawn; colours rgb, -1 = none. Metallic: {@code caseRgb} / {@code headRgb}
 * case body / base, {@code jacketRgb} bullet ({@code SABOT}: the dart), {@code tipRgb} painted tip ({@code SABOT}: the
 * sabot, {@code SOFT_POINT} / {@code PENETRATOR}: the exposed core), {@code bandRgb} ring below it, {@code sealantRgb}
 * mouth lacquer, {@code annulusRgb} primer lacquer. Shotshell: {@code caseRgb} hull, {@code headRgb} base metal,
 * {@code jacketRgb} slug / card, {@code Nose.PENETRATOR} => pointed slug. Grenade, cannon, rocket: {@code jacketRgb} /
 * {@code bandRgb} from {@link ProjectileLook}. Mesh only; {@link AmmoVariant#tip} stays the HUD colour.
 */
public record CartridgeLook(int caseRgb, int headRgb, int primerRgb, int annulusRgb, int sealantRgb, Nose nose,
                            int jacketRgb, int tipRgb, int bandRgb, Closure closure, boolean rimfire) {

    public static final int NONE = -1;
    public static final int LEAD = 0x6C6E73;
    /** Brass primer cup (steel cases: copper). */
    public static final int PRIMER_BRASS = 0xA8863A;
    public static final int HULL_RED = 0xB02020;
    public static final int HULL_GREEN = 0x1F6B3A;

    public enum Nose { FMJ, SOFT_POINT, HOLLOW_POINT, OPEN_TIP, LEAD, PENETRATOR, SABOT }

    /** Case mouth: bullet, folded star (shot), rolled over a slug, over-shot card. */
    public enum Closure { BULLET, STAR_CRIMP, ROLL_CRIMP, CARD }

    /** Variant overrides; null field => default. */
    public record Override(@Nullable Integer caseRgb, @Nullable Integer headRgb, @Nullable Integer primerRgb,
                           @Nullable Integer annulusRgb, @Nullable Integer sealantRgb, @Nullable Nose nose,
                           @Nullable Integer jacketRgb, @Nullable Integer tipRgb, @Nullable Integer bandRgb,
                           @Nullable Closure closure, @Nullable Boolean rimfire) {
        public static final Override NONE = new Override(null, null, null, null, null, null, null, null, null, null,
                null);

        public Override withCase(int rgb) {
            return new Override(rgb, headRgb, primerRgb, annulusRgb, sealantRgb, nose, jacketRgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withHead(int rgb) {
            return new Override(caseRgb, rgb, primerRgb, annulusRgb, sealantRgb, nose, jacketRgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withPrimer(int rgb) {
            return new Override(caseRgb, headRgb, rgb, annulusRgb, sealantRgb, nose, jacketRgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withAnnulus(int rgb) {
            return new Override(caseRgb, headRgb, primerRgb, rgb, sealantRgb, nose, jacketRgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withSealant(int rgb) {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, rgb, nose, jacketRgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withNose(Nose n) {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, n, jacketRgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withJacket(int rgb) {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, nose, rgb, tipRgb, bandRgb,
                    closure, rimfire);
        }

        public Override withTip(int rgb) {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, nose, jacketRgb, rgb, bandRgb,
                    closure, rimfire);
        }

        public Override withBand(int rgb) {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, nose, jacketRgb, tipRgb, rgb,
                    closure, rimfire);
        }

        public Override withClosure(Closure c) {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, nose, jacketRgb, tipRgb, bandRgb,
                    c, rimfire);
        }

        public Override asRimfire() {
            return new Override(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, nose, jacketRgb, tipRgb, bandRgb,
                    closure, true);
        }
    }

    /**
     * Case = material colour (polymer shotshell: red for pellets, green for a single projectile), head = case (shotshell:
     * brass), bullet = the look's body override else copper.
     */
    public static CartridgeLook resolve(Calibre c, AmmoVariant v) {
        Override o = v.cartridge();
        boolean shell = c.kind() == CalibreKind.SHOTSHELL;
        boolean small = c.kind() == CalibreKind.PISTOL || c.kind() == CalibreKind.RIFLE;
        CaseMaterial m = c.caseMaterial();
        Closure closure = o.closure() != null ? o.closure()
                : !shell ? Closure.BULLET : v.pellets() > 1 ? Closure.STAR_CRIMP : Closure.ROLL_CRIMP;
        Nose nose = o.nose() != null ? o.nose() : Nose.FMJ;
        int caseRgb = o.caseRgb() != null ? o.caseRgb()
                : shell && m == CaseMaterial.POLYMER ? (v.pellets() > 1 ? HULL_RED : HULL_GREEN) : m.rgb;
        int head = o.headRgb() != null ? o.headRgb() : shell ? CaseMaterial.BRASS.rgb : caseRgb;
        int primer = o.primerRgb() != null ? o.primerRgb() : m.steel() ? ProjectileLook.COPPER : PRIMER_BRASS;
        ProjectileLook look = small || shell ? null : ProjectileLook.resolve(c, v);
        int jacket = o.jacketRgb() != null ? o.jacketRgb()
                : look != null ? look.body()
                : shell || nose == Nose.LEAD ? LEAD
                : v.look().body() != null ? v.look().body() : ProjectileLook.COPPER;
        int band = o.bandRgb() != null ? o.bandRgb() : look != null ? look.band() : NONE;
        return new CartridgeLook(caseRgb, head, primer, o.annulusRgb() != null ? o.annulusRgb() : NONE,
                o.sealantRgb() != null ? o.sealantRgb() : NONE, nose, jacket,
                o.tipRgb() != null ? o.tipRgb() : v.tip(), band, closure, Boolean.TRUE.equals(o.rimfire()));
    }

    /** Set colours (no -1). */
    public IntStream colours() {
        return IntStream.of(caseRgb, headRgb, primerRgb, annulusRgb, sealantRgb, jacketRgb, tipRgb, bandRgb)
                .filter(c -> c >= 0);
    }
}
