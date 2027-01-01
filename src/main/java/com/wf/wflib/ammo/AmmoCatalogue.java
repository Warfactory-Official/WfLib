package com.wf.wflib.ammo;

import static com.wf.wflib.ammo.api.ProjectileLook.ALUMINIUM;
import static com.wf.wflib.ammo.api.ProjectileLook.COPPER;
import static com.wf.wflib.ammo.api.ProjectileLook.DARK;
import static com.wf.wflib.ammo.api.ProjectileLook.OLIVE;
import static com.wf.wflib.ammo.api.ProjectileLook.STEEL;
import static com.wf.wflib.ammo.api.ProjectileLook.Shape.CANISTER;
import static com.wf.wflib.ammo.api.ProjectileLook.Shape.DISCHARGER;
import static com.wf.wflib.ammo.api.ProjectileLook.Shape.FUZED;
import static com.wf.wflib.ammo.api.ProjectileLook.Shape.GRENADE;
import static com.wf.wflib.ammo.api.ProjectileLook.Shape.SHOT;
import static com.wf.wflib.ammo.api.ProjectileLook.Shape.STUDDED;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.wf.wflib.damage.api.Core;
import com.wf.wflib.damage.api.Penetrator;
import com.wf.wflib.explosion.api.BlastPayload;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.round.api.ImpactTrigger;
import com.wf.wflib.warhead.api.TearGasWarhead;
import net.minecraft.resources.ResourceLocation;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import com.wf.wflib.ammo.api.AmmoVariant;
import com.wf.wflib.ammo.api.Calibre;
import com.wf.wflib.ammo.api.CalibreKind;
import com.wf.wflib.ammo.api.CartridgeLook;
import com.wf.wflib.ammo.api.CartridgeLook.Closure;
import com.wf.wflib.ammo.api.CartridgeLook.Nose;
import com.wf.wflib.ammo.api.CaseMaterial;
import com.wf.wflib.ammo.api.ProjectileLook;
import com.wf.wflib.core.api.WFLib;
import com.wf.wflib.platform.ids.Ids;

import static com.wf.wflib.round.api.ImpactEffects.DAMAGE;
import static com.wf.wflib.round.api.ImpactEffects.EXPLODE;
import static com.wf.wflib.round.api.ImpactEffects.IGNITE;
import static com.wf.wflib.round.api.ImpactEffects.MOB_EFFECT;

/**
 * WFLib catalogue calibres + variants (nominal service loads; dims mm); live only once requested. Mass + muzzle velocity: published service loads
 * (Wikipedia cartridge articles, TM 43-0001-27, Nammo handbook); grenade / rocket Cd + motor fitted to published range,
 * peak speed or self-destruct distance; gravity 9.8. {@code damagePerKJ} = median of converted packs; {@code blockPen}:
 * guide §29b anchors, else {@code 31.58 (E kJ / mm)^0.8517}, AP x1.5.
 */
public final class AmmoCatalogue {
    public static final String SOURCE = WFLib.MODID;
    static final double RHO = 1.225;
    /** Ball with a steel tip / mild-steel core: RHA mm above {@code blockPen x} {@link AmmoVariant#RHA_PER_BLOCK_PEN}; M855, 57-N-231. Estimates. */
    static final Map<String, Float> HARD_CORE_BALL_RHA = Map.of("5.56x45", 9f, "7.62x39", 8.5f, "5.45x39", 7.5f);
    /** AP above the {@code blockPen} figure: M995 tungsten core, BZ steel core, Lapua AP485 (>12 mm HB400 at 550 m => ~20 mm muzzle), 7N25 (5 mm St3 at 10 m). Estimates. */
    static final Map<String, Float> HARD_CORE_AP_RHA = Map.of("5.56x45", 13f, "7.62x39", 10.5f, "8.6x70", 20f,
            "9x18", 3f);
    static final Map<String, Float> PEN_ANCHORS = Map.of("9x19", 3f, "5.56x45", 10f, "7.62x51", 16f, "12.7x99", 40f);
    /** Calibres whose default load is a JHP. */
    static final Set<String> HOLLOW_BALL = Set.of("12.7x33", "5.6x27r");
    static final int RED = 0xFF5020;
    static final int GREEN = 0x40FF40;
    static final int TIP_GREEN = 0x2E8B3A;
    static final int TIP_ORANGE = 0xE8751A;
    static final int TIP_BLACK = 0x1A1A1A;
    static final int TIP_RED = 0xB22222;
    static final int TIP_VIOLET = 0x7A3E9D;
    static final int TIP_YELLOW = 0xD8C23A;
    static final int TIP_GOLD = 0xC9A227;
    static final int TIP_BLUE = 0x2F5DA8;
    static final int TIP_STEEL = 0x9AA0A6;
    static final int TIP_SILVER = 0xC0C0C0;
    static final int TIP_LIGHT_BLUE = 0x5FB4E8;
    static final int TIP_AMBER = 0xE0A030;
    /** Exposed steel penetrator (M855A1 / M80A1). */
    static final int PENETRATOR_BRONZE = 0x8C7B58;
    static final int SEAL_RED = 0x9E1B1B;
    static final int ANNULUS_PURPLE = 0x6B3A78;
    static final int BAND_GREY = 0x7E8288;
    /** Group-size ratio vs ball, damped ~half: 7N10/7N22 ~1.2x 7N6 (R50 300 m), tracer 1.14-1.87x; subsonic unknown => 1. */
    static final float AP_CONE = 1.10f;
    static final float MATCH_CONE = 0.88f;
    /** Damage per kJ vs ball: penetrators shed less energy in soft targets, expanding / frangible shed more. Tuning guesses. */
    static final float AP_DAMAGE = 0.9f;
    static final float EXPANDING_DAMAGE = Core.EXPANDING.fleshFactor();
    static final float EXPANDING_PEN = 0.6f;
    /** Mk 211 trades kinetic damage for its blast; value is a tuning guess. */
    static final float MK211_KINETIC = 0.8f;
    static final float TRACER_CONE = 1.10f;
    /** Penetrator diameter / bore: dart rod, APDS core. Drag follows the penetrator, not the bore. */
    static final float ROD_FRACTION = 0.22f;
    static final float APDS_CORE_FRACTION = 0.55f;
    private static final ResourceLocation STANDARD = rl("standard");
    private static final ResourceLocation SHAPED = rl("shaped_charge");

    /** {@code tools/rpg_lathe.py} model; overall length incl. booster. */
    private static ProjectileLook.Override rocket(String key, float lengthMm, float diameterMm) {
        return ProjectileLook.Override.NONE.withModel(rl("models/ammo/" + key + ".gltf"), lengthMm, diameterMm)
                .withCarried(rl("models/ammo/" + key + "_folded.gltf"));
    }

    private static ProjectileLook.Override rpg7(String key, float lengthMm, float diameterMm) {
        return ProjectileLook.Override.NONE.withModel(rl("models/ammo/rpg7/" + key + ".gltf"), lengthMm, diameterMm);
    }
    private static final ResourceLocation FRAG = rl("frag_grenade");
    private static final ResourceLocation HEDP = rl("hedp");
    private static final int GAS_GREY = 0x8B9196;
    private static final int SMOKE_GREEN = 0x8FA86A;
    private static final int THERMOBARIC_RED = 0x8E1F1F;
    private static final int FLARE_WHITE = 0xE6E4DA;

    private static ProjectileLook.Override grenade(ProjectileLook.Shape shape, int body, int band) {
        return ProjectileLook.Override.NONE.withShape(shape, null, null).withBody(body).withBand(band);
    }

    private static AmmoVariant.Builder smoke(AmmoVariant.Builder b, String dye, int rgb) {
        return b.explosive(rl("smoke/" + dye), 0).tip(rgb).look(grenade(CANISTER, SMOKE_GREEN, rgb));
    }

    private static AmmoVariant.Builder tearGas(AmmoVariant.Builder b, float radius) {
        return b.explosive(TearGasWarhead.ID, radius).tip(GAS_GREY).look(grenade(CANISTER, GAS_GREY, TIP_RED));
    }
    private static final ResourceLocation THERMOBARIC = rl("thermobaric");

    private static final Map<ResourceLocation, Calibre> CALIBRES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, AmmoVariant> VARIANTS = new LinkedHashMap<>();

    private AmmoCatalogue() {
    }

    static ResourceLocation rl(String path) {
        return Ids.of(WFLib.MODID, path);
    }

    /** {@code 0.5 rho Cd A / m}, 1/m. */
    public static float quadDrag(float mm, float grams, float cd) {
        double area = Math.PI * Math.pow(mm / 2000.0, 2);
        return (float) (0.5 * RHO * cd * area / (grams / 1000.0));
    }

    /** blockPen (mm steel-eq) of a ball load; rounded to 0.5. */
    static float ballPen(String calibre, float mm, float grams, float ms) {
        Float anchor = PEN_ANCHORS.get(calibre);
        double e = 0.5 * grams / 1000.0 * ms * ms / 1000.0;
        double v = anchor != null ? anchor : 31.58 * Math.pow(e / mm, 0.8517);
        return Math.round(v * 2) / 2f;
    }

    private record Cal(Calibre c, String key, float dpk) {
        AmmoVariant.Builder variant(String role, String name, float grams, float ms, float cd) {
            return AmmoVariant.builder(rl(key + "/" + role), c.id(), name)
                    .flight(ms, grams / 1000f, quadDrag(c.bulletMm(), grams, cd)).damagePerKJ(dpk);
        }

        /** Kinetic small-arms load: pen scaled from ball by energy, x {@code factor}. */
        AmmoVariant.Builder kinetic(String role, String name, float grams, float ms, float cd, float factor,
                                    float ballGrams, float ballMs) {
            float ball = ballPen(key, c.bulletMm(), ballGrams, ballMs);
            double ratio = Math.pow((grams * ms * ms) / (ballGrams * ballMs * ballMs), 0.8517);
            return variant(role, name, grams, ms, cd).blockPen(Math.round(ball * ratio * factor * 2) / 2f);
        }
    }

    private static Cal cal(String key, String name, CalibreKind kind, float bullet, float caseLen, float caseD,
                           float neck, float rim, float oal, float projLen, CaseMaterial mat, float cartGrams,
                           float dpk) {
        Calibre c = new Calibre(rl(key), name, kind, bullet, caseLen, caseD, neck, rim, oal, projLen, mat,
                Calibre.defaultCasing(kind, bullet, mat), cartGrams / 1000f, Calibre.defaultStack(kind));
        CALIBRES.put(c.id(), c);
        return new Cal(c, key, dpk);
    }

    private static AmmoVariant.Effect onHit(ResourceLocation id, String params) {
        return new AmmoVariant.Effect(id, ImpactTrigger.HIT, 1f, json(params));
    }

    private static JsonObject json(String s) {
        return JsonParser.parseString(s).getAsJsonObject();
    }

    private static void add(AmmoVariant.Builder b) {
        AmmoVariant v = b.build();
        VARIANTS.put(v.id(), v);
    }

    /** Small arms: ball first (calibre default), tracer, AP, subsonic where fielded. */
    private static void smallArms(Cal c, String ball, float g, float ms, float cd, String tracer, int tracerRgb,
                                  int tracerTip, String ap, float apGrams, float apMs, String sub, float subGrams,
                                  float subMs) {
        smallArms(c, ball, g, ms, cd, tracer, g, ms, tracerRgb, tracerTip, ap, apGrams, apMs, sub, subGrams, subMs);
    }

    /** Mass / speed: commercial loads, estimates. */
    private static AmmoVariant.Builder hollowPoint(Cal c, String name, float grams, float ms, float cd,
                                                   float ballGrams, float ballMs) {
        return c.kinetic("hp", name, grams, ms, cd, EXPANDING_PEN, ballGrams, ballMs).core(Core.EXPANDING)
                .damagePerKJ(c.dpk() * EXPANDING_DAMAGE);
    }

    /** Tracer with its own mass / speed. */
    private static void smallArms(Cal c, String ball, float g, float ms, float cd, String tracer, float tracerGrams,
                                  float tracerMs, int tracerRgb, int tracerTip, String ap, float apGrams, float apMs,
                                  String sub, float subGrams, float subMs) {
        AmmoVariant.Builder ballLoad = c.kinetic("ball", ball, g, ms, cd, 1f, g, ms)
                .tip(c.key().equals("5.56x45") ? TIP_GREEN : AmmoVariant.NONE);
        Float hardCore = HARD_CORE_BALL_RHA.get(c.key());
        if (HOLLOW_BALL.contains(c.key())) {
            ballLoad.core(Core.EXPANDING);
        }
        add(hardCore == null ? ballLoad : ballLoad.armorPen(hardCore).core(Core.TIP));
        if (tracer != null) {
            add(c.kinetic("tracer", tracer, tracerGrams, tracerMs, cd, 1f, g, ms).tracer(tracerRgb).tip(tracerTip)
                    .coneMul(TRACER_CONE));
        }
        if (ap != null) {
            AmmoVariant.Builder apLoad = c.kinetic("ap", ap, apGrams, apMs, cd, 1.5f, g, ms).tip(TIP_BLACK)
                    .coneMul(AP_CONE).damagePerKJ(c.dpk() * AP_DAMAGE);
            Float apRha = HARD_CORE_AP_RHA.get(c.key());
            apLoad.core(c.key().equals("5.56x45") ? Core.TUNGSTEN : Core.HARD);
            add(apRha == null ? apLoad : apLoad.armorPen(apRha));
        }
        if (sub != null) {
            add(c.kinetic("subsonic", sub, subGrams, subMs, cd, 1f, g, ms).tip(c.key().equals("9x19")
                    ? AmmoVariant.NONE : TIP_GREEN));
        }
    }

    public static Collection<Calibre> calibres() {
        return Collections.unmodifiableCollection(CALIBRES.values());
    }

    public static Collection<AmmoVariant> variants() {
        return Collections.unmodifiableCollection(VARIANTS.values());
    }

    public static Calibre calibre(ResourceLocation id) {
        return CALIBRES.get(id);
    }

    public static AmmoVariant variant(ResourceLocation id) {
        return VARIANTS.get(id);
    }

    public static void define() {
        CaseMaterial br = CaseMaterial.BRASS, st = CaseMaterial.STEEL, lac = CaseMaterial.LACQUERED_STEEL,
                cw = CaseMaterial.COPPER_WASHED_STEEL;
        CalibreKind p = CalibreKind.PISTOL, r = CalibreKind.RIFLE;
        Cal c919 = cal("9x19", "9x19mm Parabellum", p, 9.02f, 19.15f, 9.93f, 9.65f, 9.96f, 29.69f, 15.6f, br, 12f,
                15.4f);
        smallArms(c919, "FMJ", 8f, 370, 0.25f, null, 0, 0, "7N21", 5.2f, 460, "147 gr subsonic", 9.5f, 300);
        add(hollowPoint(c919, "124 gr JHP", 8f, 360, 0.25f, 8f, 370));
        Cal c918 = cal("9x18", "9x18mm Makarov", p, 9.27f, 18f, 9.95f, 9.91f, 9.95f, 25f, 12f, cw, 10f, 24f);
        smallArms(c918,
                "57-N-181S", 6.1f, 315, 0.25f, null, 0, 0, "7N25", 3.55f, 500, null, 0, 0);
        add(hollowPoint(c918, "95 gr JHP", 6.15f, 310, 0.25f, 6.1f, 315));
        smallArms(cal("9x21", "9x21mm IMI", p, 9.02f, 21.15f, 9.96f, 9.65f, 9.96f, 33f, 15f, br, 12.5f, 10.45f),
                "FMJ", 7.45f, 390, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        // SR-1 Vektor velocities (modernfirearms / weaponsystems). TODO projectile length, case material, cartridge
        // mass, dpk assumed = 9x21 IMI's.
        smallArms(cal("9x21_gyurza", "9x21mm Gyurza", p, 9.05f, 21f, 9.92f, 9.84f, 9.92f, 33f, 15f, br, 12.5f, 10.45f),
                "SP-11", 7.9f, 390, 0.25f, null, 0, 0, "SP-10", 6.7f, 410, null, 0, 0);
        smallArms(cal("7.62x25", "7.62x25mm Tokarev", p, 7.85f, 25f, 9.8f, 8.5f, 9.98f, 34.3f, 14f, cw, 10.7f,
                9.36f), "Type P", 5.5f, 450, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        Cal c45 = cal("11.43x23", ".45 ACP", p, 11.48f, 22.8f, 12f, 12f, 12.2f, 32.4f, 17f, br, 21f, 17.5f);
        smallArms(c45,
                "M1911 ball", 15f, 255, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        add(hollowPoint(c45, "230 gr JHP", 14.9f, 255, 0.25f, 15f, 255));
        smallArms(cal("9x33r", ".357 Magnum", p, 9.07f, 32.8f, 9.63f, 9.63f, 11.2f, 40f, 15f, br, 16f, 13.5f),
                "JSP", 10.24f, 378, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("11.43x33r", ".45 Colt", p, 11.48f, 32.6f, 12.19f, 12.01f, 12.95f, 40.6f, 16f, br, 23f, 12.5f),
                "LRN", 16.5f, 260, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("10.9x33r", ".44 Magnum", p, 10.9f, 32.6f, 11.6f, 11.6f, 13.1f, 40.9f, 17f, br, 22f, 8.3f),
                "JSP", 15.6f, 440, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("12.7x33", ".50 Action Express", p, 12.7f, 32.6f, 13.9f, 13.4f, 13.9f, 40.9f, 16f, br, 33f,
                7f), "JHP", 19.4f, 470, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("12.7x41r", ".500 S&W Magnum", p, 12.7f, 41.3f, 13.6f, 13.6f, 14.3f, 57.2f, 20f, br, 38f,
                5f), "JSP", 25.92f, 495, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("5.7x28", "FN 5.7x28mm", p, 5.7f, 28.9f, 7.95f, 6.3f, 7.8f, 40.5f, 21.6f, br, 6f, 14.3f),
                "SS190", 2f, 715, 0.30f, "L191", RED, TIP_RED, null, 0, 0, null, 0, 0);
        smallArms(cal("4.6x30", "HK 4.6x30mm", p, 4.65f, 30.5f, 8f, 5.3f, 8f, 38.5f, 18f, br, 6.5f, 9.53f),
                "DM11", 2f, 720, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("5.6x27r", ".22 WMR", p, 5.7f, 26.8f, 6.1f, 6.1f, 7.4f, 34f, 12f, br, 4.5f, 15f),
                "JHP", 2.6f, 580, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        Cal c556 = cal("5.56x45", "5.56x45mm NATO", r, 5.7f, 44.7f, 9.6f, 6.43f, 9.6f, 57.4f, 23f, br, 12.3f, 5.94f);
        smallArms(c556, "M855", 4f, 930, 0.30f, "M856", 4.13f, 875, RED, TIP_ORANGE, "M995", 3.4f, 1030, null, 0, 0);
        // M193/M855A1/Mk 262 mass + 20 in velocity: Wikipedia. TODO Mk 318 / Mk 255 mass + velocity assumed
        // (62 gr, ~2950 fps / reduced); Mk 255 pen factor guessed.
        add(c556.kinetic("m193", "M193", 3.56f, 993, 0.30f, 1f, 4f, 930));
        add(c556.kinetic("m855a1", "M855A1 EPR", 4f, 961, 0.30f, 1.3f, 4f, 930).tip(TIP_STEEL).armorPen(10.5f).core(Core.TIP)
                .look(ProjectileLook.Override.NONE.withBody(ProjectileLook.STEEL))
                .damagePerKJ(c556.dpk() * AP_DAMAGE));
        add(c556.kinetic("mk262", "Mk 262 Mod 1", 5f, 838, 0.25f, 1f, 4f, 930).core(Core.EXPANDING).coneMul(MATCH_CONE)
                .look(ProjectileLook.Override.NONE.withShape(ProjectileLook.Shape.BULLET, 26f, null))
                .damagePerKJ(c556.dpk() * EXPANDING_DAMAGE));
        add(c556.kinetic("mk318", "Mk 318 SOST", 4f, 900, 0.28f, 1.2f, 4f, 930).tip(TIP_BLUE).core(Core.TIP)
                .damagePerKJ(c556.dpk() * EXPANDING_DAMAGE));
        add(c556.kinetic("mk255", "Mk 255 Mod 0", 4f, 900, 0.30f, 0.5f, 4f, 930).core(Core.EXPANDING).tip(TIP_YELLOW)
                .damagePerKJ(c556.dpk() * EXPANDING_DAMAGE));
        // AAI SFF (ACR, 1980s): 0.66 g steel flechette in a discarding plastic sabot, 1402 m/s; 1.6 x 41 mm rod.
        // blockPen = 31.58 (0.649 kJ / 1.6 mm)^0.8517. TODO Cd 0.40 (finned rod) assumed.
        add(AmmoVariant.builder(rl("5.56x45/sff"), c556.c().id(), "AAI SFF flechette")
                .flight(1402, 0.00066f, quadDrag(1.6f, 0.66f, 0.40f)).damagePerKJ(10.8f).blockPen(14.5f)
                .penetrator(Penetrator.APDS).core(Core.HARD).tip(TIP_AMBER)
                .look(ProjectileLook.Override.NONE.withShape(ProjectileLook.Shape.DART, 41f, 1.6f)));
        Cal c545 = cal("5.45x39", "5.45x39mm", r, 5.6f, 39.82f, 10f, 6.29f, 10f, 57f, 25.5f, lac, 10.2f, 8.0f);
        smallArms(c545, "7N6", 3.4f, 880, 0.30f, "7T3M", GREEN, TIP_GREEN, "7N22", 3.7f, 890, "7U1", 5.2f, 303);
        add(hollowPoint(c545, "60 gr HP", 3.9f, 830, 0.3f, 3.4f, 880));
        // TODO 7N40 ms assumed 7N6's
        add(c545.kinetic("ap_7n24", "7N24", 4.15f, 840, 0.30f, 2f, 3.4f, 880).tip(TIP_BLACK).core(Core.HARD).coneMul(AP_CONE)
                .damagePerKJ(c545.dpk() * AP_DAMAGE));
        add(c545.kinetic("ap_7n39", "7N39", 4.1f, 850, 0.30f, 3f, 3.4f, 880).tip(TIP_BLACK).core(Core.HARD).coneMul(AP_CONE)
                .damagePerKJ(c545.dpk() * AP_DAMAGE));
        add(c545.kinetic("ap_7n40", "7N40", 4.2f, 880, 0.30f, 1.5f, 3.4f, 880).tip(TIP_BLACK).core(Core.HARD).coneMul(AP_CONE)
                .damagePerKJ(c545.dpk() * AP_DAMAGE));
        smallArms(cal("5.8x42", "5.8x42mm DBP10", r, 6f, 42f, 10.4f, 6.6f, 10.4f, 58f, 24f, lac, 12.9f, 5.7f),
                "DBP10", 4.6f, 915, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("6.8x43", "6.8mm SPC", r, 7f, 42.6f, 10.7f, 7.8f, 10.7f, 58f, 25f, br, 16f, 4.13f),
                "OTM", 7.5f, 790, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("6.8x51", ".277 Fury", r, 7f, 51.2f, 12f, 7.9f, 12f, 71f, 32f, br, 23f, 4.3f),
                "XM1186", 7.3f, 910, 0.28f, "XM1184", RED, TIP_ORANGE, null, 0, 0, null, 0, 0);
        Cal c739 = cal("7.62x39", "7.62x39mm", r, 7.92f, 38.7f, 11.35f, 8.6f, 11.35f, 56f, 26.8f, lac, 16.3f, 5.46f);
        smallArms(c739,
                "57-N-231", 7.9f, 715, 0.33f, "57-T-231P", GREEN, TIP_GREEN, "7N23", 7.9f, 740, "US", 12.5f,
                295);
        add(hollowPoint(c739, "8M3 HP", 8f, 710, 0.33f, 7.9f, 715));
        Cal c762 = cal("7.62x51", "7.62x51mm NATO", r, 7.82f, 51.18f, 11.94f, 8.77f, 12.01f, 71.12f, 29f, br, 24f,
                3.65f);
        smallArms(c762, "M80", 9.5f, 840, 0.30f, "M62", RED, TIP_ORANGE, "M993", 8.2f, 910, null, 0, 0);
        // M80A1/M61/M118LR/Mk 316/Mk 319 mass: Wikipedia; M61 + M118LR velocity too. TODO Mk 316 velocity = M118LR's,
        // Mk 319 velocity assumed, M80A1 / Mk 319 pen factor guessed.
        add(c762.kinetic("m80a1", "M80A1 EPR", 8.4f, 930, 0.30f, 1.2f, 9.5f, 840).tip(TIP_STEEL).core(Core.TIP)
                .look(ProjectileLook.Override.NONE.withBody(ProjectileLook.STEEL))
                .damagePerKJ(c762.dpk() * AP_DAMAGE));
        add(c762.kinetic("m61", "M61 AP", 9.8f, 855, 0.30f, 1.5f, 9.5f, 840).tip(TIP_BLACK).core(Core.HARD).coneMul(AP_CONE)
                .look(ProjectileLook.Override.NONE.withBody(ProjectileLook.STEEL))
                .damagePerKJ(c762.dpk() * AP_DAMAGE));
        add(c762.kinetic("m118lr", "M118LR", 11.3f, 792, 0.25f, 0.7f, 9.5f, 840).core(Core.EXPANDING).coneMul(MATCH_CONE)
                .look(ProjectileLook.Override.NONE.withShape(ProjectileLook.Shape.BULLET, 33f, null))
                .damagePerKJ(c762.dpk() * EXPANDING_DAMAGE));
        add(c762.kinetic("mk316", "Mk 316 Mod 0", 11.3f, 792, 0.25f, 0.7f, 9.5f, 840).core(Core.EXPANDING).coneMul(MATCH_CONE)
                .look(ProjectileLook.Override.NONE.withShape(ProjectileLook.Shape.BULLET, 33f, null))
                .damagePerKJ(c762.dpk() * EXPANDING_DAMAGE));
        add(c762.kinetic("mk319", "Mk 319 Mod 0", 8.4f, 900, 0.28f, 1.2f, 9.5f, 840).tip(TIP_BLUE).core(Core.TIP)
                .damagePerKJ(c762.dpk() * EXPANDING_DAMAGE));
        Cal c754 = cal("7.62x54r", "7.62x54mmR", r, 7.92f, 53.72f, 12.37f, 8.53f, 14.48f, 77.16f, 32f, cw, 22f,
                4.2f);
        smallArms(c754, "57-N-323S", 9.6f, 825, 0.30f, "T-46", GREEN, TIP_GREEN, "7N13", 9.4f, 830, null, 0, 0);
        add(hollowPoint(c754, "174 gr HP", 11.3f, 760, 0.3f, 9.6f, 825));
        smallArms(cal("9.3x64", "9.3x64mm Brenneke", r, 9.3f, 64f, 11.95f, 9.95f, 11.95f, 88f, 32f, st, 29f, 4.4f),
                "7N33", 16.5f, 770, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("7.62x63", ".30-06 Springfield", r, 7.82f, 63.3f, 11.96f, 8.63f, 12.01f, 84.8f, 30f, br, 25f,
                4.2f), "M2 ball", 9.72f, 835, 0.30f, "M25", 9.72f, 812, RED, TIP_ORANGE, "M2 AP", 10.74f, 828, null, 0, 0);
        smallArms(cal("7.92x33", "7.92x33mm Kurz", r, 8.2f, 33f, 11.9f, 8.9f, 11.9f, 48f, 26f, st, 17f, 4.6f),
                "Pist Patr 43", 8.1f, 685, 0.33f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("7.92x57", "7.92x57mm Mauser", r, 8.2f, 57f, 11.95f, 9f, 11.95f, 82f, 28f, br, 26f, 3.9f),
                "sS", 12.8f, 760, 0.30f, null, 0, 0, "SmK", 11.85f, 785, null, 0, 0);
        smallArms(cal("8.6x70", ".338 Lapua Magnum", r, 8.61f, 69.2f, 14.9f, 9.46f, 14.93f, 93.5f, 40f, br, 46f,
                3.88f), "Lock Base", 16.2f, 900, 0.25f, null, 0, 0, "AP485", 16.1f, 900, null, 0, 0);
        smallArms(cal("9x39", "9x39mm", r, 9.25f, 38.7f, 11.35f, 10f, 11.35f, 56f, 34f, lac, 23f, 14f),
                "SP-5", 16f, 295, 0.25f, null, 0, 0, "SP-6", 16f, 310, null, 0, 0);
        smallArms(cal("11.6x53r", ".45-70 Government", r, 11.63f, 53.5f, 12.7f, 12.3f, 15.2f, 64.8f, 25f, br, 39f,
                7.5f), "405 gr", 26.2f, 400, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("12.7x55", "12.7x55mm", r, 12.7f, 55f, 15f, 13.8f, 15f, 81f, 40f, st, 100f, 5.1f),
                "STs-130", 59f, 295, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        Cal c50 = cal("12.7x99", ".50 BMG", r, 12.95f, 99.3f, 20.4f, 14.2f, 20.4f, 138.4f, 58f, br, 115f, 2.33f);
        smallArms(c50, "M33", 42f, 890, 0.28f, "M17", RED, TIP_RED, "M2 AP", 45.8f, 856, null, 0, 0);
        // Tip colours (Wikipedia): M8 silver, M20 red + aluminium ring, Mk 211 green + grey ring, M1 light blue.
        // TODO M8 / M20 / Mk 211 / M1 mass + velocity assumed ~M33's; Mk 211: small blast (BLAST armour axis) for MK211_KINETIC x ball damage.
        add(c50.kinetic("m8", "M8 API", 40.3f, 880, 0.28f, 1.5f, 42f, 890).tip(TIP_SILVER).coneMul(AP_CONE)
                .look(ProjectileLook.Override.NONE.withBody(ProjectileLook.STEEL))
                .effect(onHit(IGNITE, "{\"seconds\": 2}"))
                .damagePerKJ(c50.dpk() * AP_DAMAGE));
        add(c50.kinetic("m20", "M20 APIT", 40f, 880, 0.28f, 1.4f, 42f, 890).tracer(RED).tip(TIP_RED)
                .coneMul(TRACER_CONE).look(ProjectileLook.Override.NONE.withBody(ProjectileLook.STEEL))
                .effect(onHit(IGNITE, "{\"seconds\": 2}"))
                .damagePerKJ(c50.dpk() * AP_DAMAGE));
        add(c50.kinetic("mk211", "Mk 211 Raufoss", 42f, 885, 0.28f, 1f, 42f, 890).tip(TIP_GREEN).coneMul(AP_CONE)
                .damagePerKJ(c50.dpk() * MK211_KINETIC)
                .effect(onHit(EXPLODE, "{\"warhead\": \"wflib:standard\", \"size\": 0.5, \"breaksBlocks\": false}"))
                .effect(new AmmoVariant.Effect(EXPLODE, ImpactTrigger.BLOCK, 1f,
                        json("{\"warhead\": \"wflib:standard\", \"size\": 0.3, \"breaksBlocks\": false}"))));
        add(c50.kinetic("m1", "M1 incendiary", 38f, 890, 0.28f, 0.6f, 42f, 890).tip(TIP_LIGHT_BLUE)
                .coneMul(AP_CONE).effect(onHit(IGNITE, "{\"seconds\": 4}")));
        // SLAP: sabot-launched tungsten penetrator only in flight (355-360 gr, 1200 m/s; 19 mm steel at 1400 m).
        // blockPen ~2x M2 AP (34 mm at 500 m vs 23 mm at 200 m); drag from the ~6.5 mm penetrator.
        add(AmmoVariant.builder(rl("12.7x99/slap"), c50.c().id(), "M903 SLAP")
                .flight(1200, 0.0231f, quadDrag(6.5f, 23.1f, 0.30f)).damagePerKJ(c50.dpk() * AP_DAMAGE).blockPen(120f)
                .penetrator(Penetrator.APDS).tip(TIP_AMBER)
                .look(ProjectileLook.Override.NONE.withShape(ProjectileLook.Shape.DART, 48f, 6.5f)));
        add(AmmoVariant.builder(rl("12.7x99/slap_t"), c50.c().id(), "M962 SLAP-T")
                .flight(1200, 0.0231f, quadDrag(6.5f, 23.1f, 0.30f)).damagePerKJ(c50.dpk() * AP_DAMAGE).blockPen(120f)
                .penetrator(Penetrator.APDS).tracer(RED).tip(TIP_RED)
                .look(ProjectileLook.Override.NONE.withShape(ProjectileLook.Shape.DART, 48f, 6.5f)));
        // 12.7x108 / 14.5x114: Koll, Soviet Cannon (2009) tables, standard MG barrels (DShK 1000, KPV 1350 mm).
        smallArms(cal("12.7x108", "12.7x108mm", r, 12.98f, 107.8f, 21.75f, 13.95f, 21.75f, 147.5f, 64f, st, 130f,
                2.33f), "57-B-541", 48f, 818, 0.28f, "BZT-44", 44f, 818, GREEN, TIP_VIOLET, "B-32", 48.2f, 818, null, 0,
                0);
        smallArms(cal("14.5x114", "14.5x114mm", r, 14.88f, 114f, 26.95f, 16.4f, 26.95f, 155.8f, 66f, st, 200f,
                2f), "B-32 API", 64f, 990, 0.28f, "BZT-M", 59.6f, 1000, GREEN, TIP_VIOLET, "BS-41", 65.5f, 1000, null, 0,
                0);
        smallArms(cal("20x82", "20x82mm Mauser", r, 20.3f, 82f, 24.7f, 22.5f, 24.7f, 153f, 75f, br, 230f,
                1.8f), "Panzergranate", 119f, 710, 0.30f, "Brandgranate", RED, TIP_ORANGE, null, 0, 0, null, 0, 0);
        smallArms(cal("25x59b", "25x59mm OCSW", r, 25f, 59f, 32f, 29f, 32f, 120f, 55f, br, 195f,
                1.5f), "XM1049 HEDP", 137f, 425, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("13.2x92sr", "13.2x92mmSR TuF", r, 13.2f, 92f, 20.9f, 14.6f, 23.1f, 132.6f, 52f, br, 115f,
                2.1f), "SmK", 51.5f, 785, 0.28f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("13.9x99b", ".55 Boys", r, 14.3f, 99f, 20.2f, 15.4f, 21.5f, 133.4f, 50f, br, 110f, 2.1f),
                "W Mk 1", 60f, 747, 0.28f, null, 0, 0, "W Mk 2", 47.6f, 884, null, 0, 0);
        smallArms(cal("20x110", "20x110mm Hispano", r, 20.3f, 110f, 27f, 22.8f, 28.6f, 149f, 75f, br, 260f, 1.8f),
                "Hispano AP", 125f, 880, 0.30f, "Hispano API-T", RED, TIP_ORANGE, null, 0, 0, null, 0, 0);
        smallArms(cal("7.62x33", ".30 Carbine", r, 7.85f, 32.8f, 9.04f, 8.4f, 9.14f, 42.67f, 17f, br, 12.5f, 7.2f),
                "M1 ball", 7.13f, 607, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("7.65x17", ".32 ACP", p, 7.94f, 17.3f, 8.6f, 8.6f, 9.1f, 25f, 12f, br, 7.5f, 40f), "FMJ",
                4.6f, 276, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("8x50r", "8x50mmR Lebel", r, 8.3f, 50.5f, 13.8f, 8.9f, 16f, 70f, 39f, br, 29f, 4.1f),
                "Balle D", 12.8f, 730, 0.28f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("7.7x56r", ".303 British", r, 7.92f, 56.4f, 11.68f, 8.64f, 13.72f, 77f, 31f, br, 25.5f, 4.4f),
                "Mk VII", 11.3f, 744, 0.30f, "G Mk VI", RED, TIP_RED, null, 0, 0, null, 0, 0);
        smallArms(cal("7.7x58", "7.7x58mm Arisaka", r, 7.92f, 57.8f, 12f, 8.6f, 12f, 80.5f, 32f, br, 26f, 4.4f),
                "Type 99 ball", 11.8f, 730, 0.30f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("8x22", "8x22mm Nambu", p, 8.13f, 21.6f, 10.4f, 8.8f, 10.5f, 31.6f, 15f, br, 10.6f, 14f),
                "Type 14 ball", 6.6f, 315, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("7.65x20", "7.65x20mm Longue", p, 7.85f, 19.8f, 8.5f, 8.4f, 8.5f, 30.2f, 13f, br, 9f, 22f),
                "Mle 1935", 5.5f, 345, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("11.55x19r", ".455 Webley", p, 11.56f, 19.3f, 12.2f, 12.2f, 13.5f, 31.2f, 18f, br, 21f, 13f),
                "Mk II", 17.2f, 190, 0.25f, null, 0, 0, null, 0, 0, null, 0, 0);
        smallArms(cal("7.62x67", ".300 Winchester Magnum", r, 7.82f, 66.5f, 13f, 8.6f, 13.5f, 84.8f, 38f, br, 33f,
                4.1f), "Mk 248 Mod 1", 14.26f, 869, 0.26f, null, 0, 0, null, 0, 0, null, 0, 0);

        Cal ga = cal("12ga", "12 gauge", CalibreKind.SHOTSHELL, 18.5f, 65f, 20.2f, 20.2f, 22.8f, 65f, 18f,
                CaseMaterial.POLYMER, 40f, 27.75f);
        // Masses = sphere of lead (11.34 g/cm3); speeds from published loads (Federal / Remington / Winchester). Pellet
        // counts scaled down from the real load (#9 ~590, #7.5 ~350, #2 ~90, #4 buck 27, 00 buck 9, 000 buck 8).
        // Birdshot (greens), buckshot (reds), slugs (blues), specialty each their own hull: no repeats.
        add(AmmoVariant.builder(rl("12ga/birdshot_fine"), ga.c().id(), "#9 birdshot")
                .flight(400, 0.00005f, quadDrag(2.03f, 0.05f, 0.47f)).pellets(28).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 2.03f, 0.05f, 400)));
        add(AmmoVariant.builder(rl("12ga/birdshot_small"), ga.c().id(), "#7.5 birdshot")
                .flight(400, 0.00008f, quadDrag(2.41f, 0.08f, 0.47f)).pellets(24).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 2.41f, 0.08f, 400)));
        add(AmmoVariant.builder(rl("12ga/birdshot_large"), ga.c().id(), "#2 birdshot")
                .flight(395, 0.00033f, quadDrag(3.81f, 0.33f, 0.47f)).pellets(18).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 3.81f, 0.33f, 395)));
        add(AmmoVariant.builder(rl("12ga/buck_small"), ga.c().id(), "#4 buck")
                .flight(400, 0.00135f, quadDrag(6.1f, 1.35f, 0.47f)).pellets(14).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 6.1f, 1.35f, 400)));
        add(AmmoVariant.builder(rl("12ga/buck"), ga.c().id(), "00 buck")
                .flight(400, 0.0035f, quadDrag(8.38f, 3.5f, 0.47f)).pellets(9).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 8.38f, 3.5f, 400)));
        add(AmmoVariant.builder(rl("12ga/buck_large"), ga.c().id(), "000 buck")
                .flight(380, 0.0045f, quadDrag(9.14f, 4.5f, 0.47f)).pellets(8).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 9.14f, 4.5f, 380)));
        // Federal TruBall: 438 gr (28.35 g) at 1300 fps.
        add(AmmoVariant.builder(rl("12ga/slug"), ga.c().id(), "Rifled slug")
                .flight(396, 0.02835f, quadDrag(18.5f, 28.35f, 0.50f)).damagePerKJ(7.5f)
                .blockPen(ballPen("12ga", 18.5f, 28.35f, 396)));
        // 300 gr (19.4 g) at 1900 fps (Federal Trophy Copper), .50 cal bullet in a sabot; played as a hard core, slug = the flesh load.
        add(AmmoVariant.builder(rl("12ga/sabot"), ga.c().id(), "Sabot slug")
                .flight(579, 0.0194f, quadDrag(12.7f, 19.4f, 0.30f)).damagePerKJ(3.6f)
                .blockPen(ballPen("12ga", 12.7f, 19.4f, 579)).armorPen(7f).core(Core.HARD));
        // DT-class bag: 40 g at ~90 m/s; energy far below a slug => high damagePerKJ, slows what it hits. Typical load, not a datasheet.
        add(AmmoVariant.builder(rl("12ga/beanbag"), ga.c().id(), "Bean bag")
                .flight(90, 0.04f, quadDrag(50f, 40f, 0.9f)).damagePerKJ(25f)
                .effect(onHit(MOB_EFFECT, "{\"effect\": \"minecraft:slowness\", \"seconds\": 2, \"amplifier\": 1}")));
        // Hornady TAP Entry: 3/4 oz (21.3 g) frangible sintered slug, 1434 fps (18.5 in). Frangible => blunt drag, ~no armour pen.
        add(AmmoVariant.builder(rl("12ga/breaching"), ga.c().id(), "Breaching")
                .flight(437, 0.0213f, quadDrag(18.5f, 21.3f, 0.80f)).damagePerKJ(5.5f).blockPen(1f));
        // Orion 12 ga aerial: up to 500 ft, burns up to 7 s (Comet Twin Star: 61 m, 5.5 s); star mass / speed estimated.
        add(AmmoVariant.builder(rl("12ga/signal"), ga.c().id(), "Signal flare")
                .flight(75, 0.012f, quadDrag(18f, 12f, 0.80f)).damagePerKJ(5f).tracer(RED).light(32)
                .effect(onHit(IGNITE, "{\"seconds\": 3}"))
                .effect(new AmmoVariant.Effect(IGNITE, ImpactTrigger.BLOCK, 1f, json("{}"))));
        // Burning zirconium shot, flame out to ~30 m (100 ft): pellet mass / speed estimated (no published loads);
        // drag sized to burn out near 30 m. Sets alight + fire damage per pellet.
        add(AmmoVariant.builder(rl("12ga/dragons_breath"), ga.c().id(), "Dragon's breath")
                .flight(400, 0.0005f, quadDrag(6f, 0.5f, 0.60f)).pellets(10).damagePerKJ(12f).tracer(RED).light(8)
                .look(ProjectileLook.Override.NONE.withSparks())
                .effect(onHit(IGNITE, "{\"seconds\": 12}"))
                .effect(onHit(DAMAGE, "{\"type\": \"minecraft:on_fire\", \"amount\": 2}")));

        // KS-23: pellet / slug / payload masses + speeds estimated (no published loads); Shrapnel-N = N deg pattern.
        Cal ks = cal("23x75r", "23x75mmR", CalibreKind.SHOTSHELL, 23f, 75f, 25.5f, 25.5f, 28f, 75f, 30f,
                CaseMaterial.POLYMER, 85f, 27.75f);
        add(AmmoVariant.builder(rl("23x75r/shrapnel10"), ks.c().id(), "Shrapnel-10")
                .flight(300, 0.005f, quadDrag(9.4f, 5f, 0.47f)).pellets(10).pattern(5).damagePerKJ(27.75f)
                .blockPen(ballPen("23x75r", 9.4f, 5f, 300)));
        add(AmmoVariant.builder(rl("23x75r/shrapnel25"), ks.c().id(), "Shrapnel-25")
                .flight(300, 0.0035f, quadDrag(8.4f, 3.5f, 0.47f)).pellets(14).pattern(12.5f).damagePerKJ(27.75f)
                .blockPen(ballPen("23x75r", 8.4f, 3.5f, 300)));
        // Hardened steel: AP x1.5.
        add(AmmoVariant.builder(rl("23x75r/barrikada"), ks.c().id(), "Barrikada")
                .flight(300, 0.05f, quadDrag(23f, 50f, 0.60f)).damagePerKJ(5.5f)
                .blockPen(Math.round(ballPen("23x75r", 23f, 50f, 300) * 3) / 2f));
        add(AmmoVariant.builder(rl("23x75r/volna_r"), ks.c().id(), "Volna-R")
                .flight(150, 0.025f, quadDrag(23f, 25f, 0.47f)).damagePerKJ(10f)
                .effect(onHit(MOB_EFFECT, "{\"effect\": \"minecraft:slowness\", \"seconds\": 3, \"amplifier\": 2}")));
        add(AmmoVariant.builder(rl("23x75r/volna"), ks.c().id(), "Volna")
                .flight(120, 0.06f, quadDrag(23f, 60f, 0.60f)).damagePerKJ(5f).explosive(TearGasWarhead.ID, 3f));
        add(AmmoVariant.builder(rl("23x75r/cheremukha7"), ks.c().id(), "Cheremukha-7")
                .flight(110, 0.075f, quadDrag(23f, 75f, 0.60f)).damagePerKJ(5f).explosive(TearGasWarhead.ID, 4f));
        // Burning star: tracer + light in flight, ignites what it lands on.
        add(AmmoVariant.builder(rl("23x75r/star"), ks.c().id(), "Star")
                .flight(110, 0.02f, quadDrag(23f, 20f, 0.80f)).damagePerKJ(5f).tracer(RED).light(32)
                .effect(onHit(IGNITE, "{\"seconds\": 5}"))
                .effect(new AmmoVariant.Effect(IGNITE, ImpactTrigger.BLOCK, 1f, json("{}"))));

        Cal g40 = cal("40x46", "40x46mm grenade", CalibreKind.GRENADE, 40f, 46f, 43.5f, 43.5f, 43.5f, 99f, 70f,
                CaseMaterial.ALUMINIUM, 230f, 7.37f);
        // Cd: 400 m published max range.
        add(g40.variant("he", "M433 HEDP", 180, 76, 0.27f).explosive(HEDP, 2f).armorPen(63).tip(TIP_GOLD));
        add(g40.variant("frag", "M406 HE", 180, 76, 0.27f).explosive(FRAG, 2f).tip(OLIVE)
                .look(grenade(GRENADE, OLIVE, TIP_YELLOW)));
        // 20 x #4 buck, 24 gr. Pattern: tuning guess.
        add(AmmoVariant.builder(rl("40x46/buck"), g40.c().id(), "M576 buckshot")
                .flight(269, 0.00156f, quadDrag(6.1f, 1.56f, 0.47f)).pellets(20).pattern(4f).damagePerKJ(27.75f)
                .blockPen(ballPen("12ga", 6.1f, 1.56f, 269)).tip(TIP_BLACK)
                .look(ProjectileLook.Override.visible(false).withShape(SHOT, null, null).withBody(OLIVE)
                        .withBand(ALUMINIUM)));
        add(g40.variant("thermobaric", "M1060 thermobaric", 180, 76, 0.27f).explosive(THERMOBARIC, 2.5f)
                .tip(THERMOBARIC_RED).look(grenade(GRENADE, DARK, THERMOBARIC_RED)));
        add(smoke(g40.variant("smoke_white", "M680 white smoke", 180, 76, 0.27f), "white", 0xF2F2F2));
        add(smoke(g40.variant("smoke_red", "M713 red smoke", 180, 76, 0.27f), "red", 0xD02A20));
        add(smoke(g40.variant("smoke_green", "M715 green smoke", 180, 76, 0.27f), "green", 0x1E8A2E));
        add(smoke(g40.variant("smoke_yellow", "M716 yellow smoke", 180, 76, 0.27f), "yellow", 0xF0CC20));
        add(tearGas(g40.variant("cs", "M651 CS gas", 180, 76, 0.27f), 4f));
        add(g40.variant("flare", "M583 star flare", 180, 76, 0.27f).tracer(0xFFF4D0).light(32)
                .effect(onHit(IGNITE, "{\"seconds\": 5}"))
                .effect(new AmmoVariant.Effect(IGNITE, ImpactTrigger.BLOCK, 1f, json("{}")))
                .tip(TIP_BLACK).look(grenade(CANISTER, FLARE_WHITE, TIP_BLACK)));
        Cal g53 = cal("40x53", "40x53mm grenade", CalibreKind.GRENADE, 40f, 53f, 43.8f, 43.8f, 43.8f, 112f, 80f,
                CaseMaterial.ALUMINIUM, 340f, 7.37f);
        CartridgeLook.Override g53Case = CartridgeLook.Override.NONE.withHead(DARK);
        add(g53.variant("he", "M430 HEDP", 240, 241, 0.30f).explosive(HEDP, 2f).armorPen(76).tip(TIP_GOLD)
                .look(grenade(FUZED, OLIVE, TIP_GOLD)).cartridge(g53Case));
        add(g53.variant("frag", "M383 HE", 240, 241, 0.30f).explosive(FRAG, 2.5f).tip(TIP_STEEL)
                .look(grenade(FUZED, OLIVE, COPPER)).cartridge(g53Case));
        // 115 flechettes, 17 gr, as 18. Pattern: tuning guess.
        add(AmmoVariant.builder(rl("40x53/canister"), g53.c().id(), "M1001 canister")
                .flight(240, 0.0011f, quadDrag(2f, 1.1f, 0.30f)).pellets(18).pattern(4f).damagePerKJ(27.75f)
                .blockPen(ballPen("40x53", 2f, 1.1f, 240)).tip(TIP_BLACK)
                .look(ProjectileLook.Override.visible(false).withShape(SHOT, null, null).withBody(DARK)
                        .withBand(TIP_GOLD)).cartridge(g53Case));
        // Vehicle discharger: lobbed short, bursts near the hull (gravity = launcher's arc, not ballistics).
        Cal dis = cal("76mm_discharger", "76mm vehicle grenade", CalibreKind.GRENADE, 76f, 1f, 76f, 76f, 76f, 200f,
                200f, CaseMaterial.NONE, 500f, 1.6f);
        add(dis.variant("frag", "Frag", 500, 30, 0.40f).gravity(28f).explosive(FRAG, 3f).tip(TIP_YELLOW)
                .look(grenade(DISCHARGER, OLIVE, TIP_YELLOW)));
        add(dis.variant("cs", "CS gas", 500, 30, 0.40f).gravity(28f).explosive(TearGasWarhead.ID, 5f).tip(TIP_RED)
                .look(grenade(DISCHARGER, GAS_GREY, TIP_RED)));
        add(dis.variant("stun", "Stun", 500, 30, 0.40f).gravity(28f).explosive(rl("flashbang"), 0).tip(TIP_LIGHT_BLUE)
                .look(grenade(DISCHARGER, DARK, TIP_LIGHT_BLUE)));
        Cal vog = cal("vog25", "VOG-25 grenade", CalibreKind.GRENADE, 40f, 1f, 40f, 40f, 40f, 102f, 102f,
                CaseMaterial.NONE, 250f, 7.37f);
        add(vog.variant("he", "VOG-25", 250, 76.5f, 0.40f).explosive(FRAG, 2f).tip(TIP_BLACK)
                .look(grenade(STUDDED, OLIVE, COPPER)));
        add(vog.variant("thermobaric", "VG-40TB thermobaric", 250, 76.5f, 0.40f).explosive(THERMOBARIC, 2.5f)
                .tip(THERMOBARIC_RED).look(grenade(STUDDED, THERMOBARIC_RED, COPPER)));
        add(vog.variant("smoke", "VG-40MD smoke", 250, 76.5f, 0.40f).explosive(rl("smoke/white"), 0).tip(0xF2F2F2)
                .look(grenade(STUDDED, FLARE_WHITE, STEEL)));
        add(vog.variant("cs", "Gvozd CS gas", 250, 76.5f, 0.40f).explosive(TearGasWarhead.ID, 4f).tip(TIP_RED)
                .look(grenade(STUDDED, GAS_GREY, TIP_RED)));
        Cal vog17 = cal("30x29", "30x29mm grenade", CalibreKind.GRENADE, 30f, 29f, 30f, 30f, 30f, 132f, 113f,
                CaseMaterial.STEEL, 350f, 7.37f);
        add(vog17.variant("he", "VOG-17M", 280, 185, 0.40f).explosive(FRAG, 2f).tip(TIP_RED)
                .look(grenade(FUZED, OLIVE, COPPER)));
        add(vog17.variant("frag", "VOG-30", 275, 185, 0.40f).explosive(FRAG, 2.5f).tip(TIP_BLACK)
                .look(grenade(FUZED, STEEL, TIP_YELLOW)));

        autocannon(cal("20x102", "20x102mm", CalibreKind.AUTOCANNON, 20f, 102f, 29.95f, 21.7f, 29.95f, 166f, 75f,
                br, 258f, 0.5f), "M56 HEI", 102, 1030, 0.8f, "M53 API", 100, 1030, 25, "M220 TP-T");
        autocannon(cal("25x137", "25x137mm", CalibreKind.AUTOCANNON, 25f, 137f, 38.6f, 27.3f, 38.6f, 223f, 100f, st,
                500f, 0.3f), "M792 HEI-T", 185, 1100, 1.2f, "M791 APDS-T", 134, 1345, 55, null);
        autocannon(cal("30x173", "30x173mm", CalibreKind.AUTOCANNON, 30f, 173f, 44.5f, 32f, 44.5f, 290f, 120f,
                CaseMaterial.ALUMINIUM, 680f, 0.25f), "PGU-13 HEI", 360, 1010, 1.6f, "PGU-14 API", 425, 1010, 69,
                null);

        autocannon(cal("23x115", "23x115mm", CalibreKind.AUTOCANNON, 23f, 115f, 36.4f, 25.6f, 36.4f, 199f, 100f, st,
                320f, 0.6f), "OFZ HEI", 175, 715, 0.9f, "BZ API", 200, 690, 30, null);
        autocannon(cal("23x152b", "23x152mmB", CalibreKind.AUTOCANNON, 23f, 152f, 39f, 25.5f, 41f, 236f, 106f, st,
                450f, 0.33f), "OFZ HEI", 188.5f, 980, 1.0f, "BZT API-T", 190, 970, 40, null);
        autocannon(cal("27x145b", "27x145mmB", CalibreKind.AUTOCANNON, 27f, 145f, 40f, 29f, 40f, 231f, 105f, st, 516f,
                0.26f), "HEI", 260, 1025, 1.2f, "APHE", 260, 1100, 50, null);
        autocannon(cal("30x165", "30x165mm", CalibreKind.AUTOCANNON, 30f, 165f, 42.3f, 32.5f, 43.4f, 283f, 121f, st,
                830f, 0.22f), "OF-84 HE-FI", 389, 960, 1.4f, "3UBR8 APDS-T", 304, 1120, 60, null);
        autocannon(cal("30x150b", "30x150mmB", CalibreKind.AUTOCANNON, 30f, 150f, 42f, 32f, 42f, 263f, 115f, br, 880f,
                0.31f), "HEI", 244, 1025, 1.2f, "APFSDS-T", 145, 1350, 60, null);

        tank(cal("105mm", "105mm L7 tank", CalibreKind.TANK, 105f, 617f, 150f, 106f, 150f, 1000f, 420f, br, 18000f,
                0.3f), "M833 APFSDS", 3.7f, 1490, 420, "M456 HEAT", 10.5f, 1174, 400, "L35 HESH", 11.3f, 730);
        tank(cal("120mm", "120mm smoothbore tank", CalibreKind.TANK, 120f, 570f, 150f, 121f, 160f, 980f, 480f,
                CaseMaterial.COMBUSTIBLE, 22000f, 0.3f), "M829A3 APFSDS", 4.6f, 1555, 800, "M830 HEAT", 13.5f,
                1140, 600, "M908 HE-OR", 11.4f, 1400);
        tank(cal("125mm", "125mm smoothbore tank", CalibreKind.TANK, 125f, 455f, 145f, 126f, 145f, 1000f, 500f,
                CaseMaterial.COMBUSTIBLE, 30000f, 0.3f), "3BM42 APFSDS", 4.85f, 1700, 650, "3BK29 HEAT", 19f, 905,
                700, "3OF26 HE-FRAG", 23f, 850);

        // Indirect fire: linear drag only (an exact firing solver exists for it).
        Cal m81 = cal("81mm", "81mm mortar", CalibreKind.TANK, 81f, 1f, 81f, 81f, 81f, 500f, 500f,
                CaseMaterial.NONE, 4100f, 5.4f);
        add(m81.variant("he", "M821 HE", 4100, 120, 0f).drag(0.01f).explosive(STANDARD, 5f).tip(TIP_YELLOW));
        Cal m60 = cal("60mm", "60mm mortar", CalibreKind.TANK, 60f, 1f, 60f, 60f, 60f, 350f, 350f,
                CaseMaterial.NONE, 1720f, 3.3f);
        add(m60.variant("he", "M720 HE", 1720, 237, 0f).drag(0.01f).explosive(STANDARD, 4f).tip(TIP_YELLOW));
        // Flak 18/36/37: Sprgr.Patr. L/4.5 (time fuze not modelled: contact HE), PzGr.Patr. 39 APCBC.
        Cal f88 = cal("88x571r", "8.8 cm Flak", CalibreKind.TANK, 88f, 571f, 107f, 90f, 112f, 931f, 380f, br, 14700f,
                0.3f);
        add(f88.variant("he", "Sprgr.Patr. L/4.5", 9400, 820, 0.30f).damagePerKJ(0.03f).explosive(STANDARD, 4f)
                .tip(TIP_YELLOW));
        add(f88.variant("ap", "PzGr.Patr. 39", 10200, 773, 0.28f).armorPen(160).blockPen(160)
                .penetrator(Penetrator.AP).tip(TIP_BLACK));
        // Flan's vehicle guns. Masses / velocities: Wikipedia + Tank Encyclopedia service loads; armorPen = approx RHA at 0 deg,
        // ~100 m (same basis as 88x571r). TODO 76x585r, 75mm_type3, 57mm_type97, 47mm_sa35, 75mm_abs, 76mm_m1927,
        // 122mm_d25, 150mm_type38 case dims + HE/AP loads estimated; AP of the three low-velocity guns nominal.
        gun(cal("40x304r", "2-pdr", CalibreKind.TANK, 40f, 304f, 58f, 42f, 63f, 425f, 140f, br, 2400f, 0.3f),
                "Mk I HE", 900, 792, 1.2f, "Mk IXB APCBC", 1080, 792, 80);
        gun(cal("57x441r", "6-pdr / M1 57mm", CalibreKind.TANK, 57f, 441f, 80f, 62f, 86f, 600f, 230f, br, 5900f,
                0.3f), "Mk 10T HE", 2720, 792, 1.8f, "Mk 9T APCBC", 2850, 823, 105);
        gun(cal("75x350r", "75mm M3", CalibreKind.TANK, 75f, 350f, 88f, 79f, 96f, 560f, 270f, br, 8500f, 0.3f),
                "M48 HE", 6350, 588, 3f, "M72 AP", 6330, 619, 90);
        gun(cal("75x495r", "7.5 cm KwK 40", CalibreKind.TANK, 75f, 495f, 100f, 80f, 108f, 780f, 285f, br, 9000f,
                0.3f), "Sprgr.Patr. 34", 5740, 590, 3.2f, "PzGr.Patr. 39", 6800, 792, 125);
        gun(cal("85x629r", "85mm ZiS-S-53", CalibreKind.TANK, 85f, 629f, 112f, 90f, 119f, 960f, 360f, br, 14500f,
                0.3f), "O-365K HE-Frag", 9540, 785, 3.8f, "BR-365 APHE", 9200, 792, 140, 0.16f);
        gun(cal("122mm_d25", "122mm D-25T", CalibreKind.TANK, 122f, 385f, 150f, 140f, 160f, 1000f, 520f, br,
                34000f, 0.3f), "OF-471 HE", 25000, 800, 5f, "BR-471 APHE", 25000, 800, 190, 0.8f);
        gun(cal("76x385r", "76.2mm ZiS-5", CalibreKind.TANK, 76.2f, 385f, 100f, 82f, 106f, 665f, 240f, br, 8300f,
                0.3f), "O-350A HE", 6200, 680, 3f, "BR-350A APHE", 6500, 662, 85, 0.15f);
        gun(cal("76x636r", "76mm M1", CalibreKind.TANK, 76.2f, 636f, 106f, 86f, 112f, 965f, 300f, br, 11000f, 0.3f),
                "M42A1 HE", 5800, 792, 3f, "M62 APC", 7000, 792, 110);
        gun(cal("76x585r", "3-inch M7", CalibreKind.TANK, 76.2f, 585f, 106f, 86f, 112f, 915f, 300f, br, 10500f,
                0.3f), "M42A1 HE", 5800, 792, 3f, "M62 APC", 7000, 792, 105);
        gun(cal("37x223r", "37mm M6", CalibreKind.TANK, 37f, 223f, 52f, 40f, 57f, 340f, 120f, br, 1700f, 0.3f),
                "M63 HE", 640, 870, 1f, "M51B1 APC", 870, 884, 75);
        gun(cal("88x822r", "8.8 cm KwK 43", CalibreKind.TANK, 88f, 822f, 135f, 100f, 145f, 1160f, 400f, br, 21000f,
                0.3f), "Sprgr.Patr. 43", 9400, 1000, 4f, "PzGr.Patr. 39/43", 10200, 1000, 230);
        gun(cal("57mm_type97", "57mm Type 97", CalibreKind.TANK, 57f, 120f, 66f, 60f, 70f, 320f, 180f, br, 3200f,
                0.3f), "Type 97 HE", 2500, 365, 1.5f, "Type 1 AP", 2300, 420, 20);
        gun(cal("75mm_type3", "75mm Type 3", CalibreKind.TANK, 75f, 294f, 90f, 80f, 96f, 520f, 260f, br, 8300f,
                0.3f), "Type 90 HE", 6500, 600, 3f, "Type 1 APHE", 6600, 680, 75);
        gun(cal("47mm_sa35", "47mm SA 35", CalibreKind.TANK, 47f, 220f, 58f, 50f, 62f, 380f, 150f, br, 3000f, 0.3f),
                "OEs Mle 1932", 1500, 580, 1.2f, "OPFK Mle 1935", 1600, 660, 50);
        gun(cal("75mm_abs", "75mm ABS SA 35", CalibreKind.TANK, 75f, 200f, 100f, 90f, 104f, 450f, 220f, br, 8000f,
                0.3f), "OEA Mle 1915", 6400, 220, 3f, "OPFK Mle 1915", 5950, 220, 35);
        gun(cal("76mm_m1927", "76.2mm M1927", CalibreKind.TANK, 76.2f, 195f, 95f, 85f, 100f, 480f, 260f, br, 8000f,
                0.3f), "OF-350 HE", 6210, 387, 3f, "BR-350A APHE", 6500, 387, 35, 0.15f);
        // Indirect-fire shell: linear drag only, no case (see 155mm).
        Cal h150 = cal("150mm_type38", "150mm Type 38 howitzer", CalibreKind.TANK, 150f, 1f, 150f, 150f, 150f, 800f,
                550f, CaseMaterial.NONE, 36000f, 0.1f);
        add(h150.variant("he", "Type 88 HE", 36000, 290, 0f).drag(0.005f).explosive(STANDARD, 6f).tip(TIP_YELLOW));
        // Challenger 2 L30A1: separate-loading, bag charge (no case). L27A1 dart mass / velocity approximate.
        Cal l30 = cal("120mm_l30", "120mm L30 rifled tank", CalibreKind.TANK, 120f, 1f, 120f, 120f, 120f, 900f, 600f,
                CaseMaterial.NONE, 24000f, 0.3f);
        add(AmmoVariant.builder(rl("120mm_l30/apfsds"), l30.c().id(), "L27A1 APFSDS")
                .flight(1500, 4.1f, quadDrag(120f * 0.22f, 4100, 0.25f)).damagePerKJ(l30.dpk()).armorPen(600)
                .blockPen(300).penetrator(Penetrator.APFSDS).tracer(RED));
        add(l30.variant("he", "L31A7 HESH", 11800, 670, 0.30f).damagePerKJ(0.03f).explosive(STANDARD, 5f)
                // TODO fill estimate
                .payload(BlastPayload.blast(3f).withHesh(120f))
                .threat(ThreatKind.HESH).tip(TIP_YELLOW));

        autocannon(cal("20x138b", "20x138mmB", CalibreKind.AUTOCANNON, 20f, 138f, 31f, 24f, 32f, 205f, 78f, br, 330f,
                0.5f), "Sprgr.Patr. HEI-T", 115, 900, 0.7f, "Pzgr.Patr. 40 AP-T", 100, 1050, 50, null);
        autocannon(cal("20x99r", "20x99mmR ShVAK", CalibreKind.AUTOCANNON, 20f, 99f, 29f, 22f, 31f, 134f, 56f, br,
                230f, 0.5f), "OZ HEI", 96, 815, 0.7f, "BZ AP", 99, 815, 30, null);
        // TODO Type 99 AP-T mass + velocity assumed = HE's
        autocannon(cal("20x72rb", "20x72mmRB Type 99", CalibreKind.AUTOCANNON, 20f, 72f, 29f, 22f, 31f, 110f, 48f,
                br, 190f, 0.5f), "Type 99 HEI", 128, 600, 0.7f, "Type 99 AP-T", 128, 600, 18, null);
        autocannon(cal("37x263b", "37x263mmB", CalibreKind.AUTOCANNON, 37f, 263f, 60f, 42f, 62f, 368f, 150f, br,
                1500f, 0.4f), "Sprgr.Patr. HEI-T", 635, 820, 1f, "Pzgr.Patr. AP-T", 680, 800, 55, null);
        autocannon(cal("40x311r", "40x311mmR Bofors", CalibreKind.AUTOCANNON, 40f, 311f, 83f, 60f, 86f, 450f, 150f,
                br, 2000f, 0.33f), "HE-T", 900, 881, 1.2f, "AP-T", 900, 881, 65, null);
        autocannon(cal("30x113b", "30x113mmB", CalibreKind.AUTOCANNON, 30f, 113f, 41f, 33f, 41f, 178f, 60f,
                CaseMaterial.ALUMINIUM, 370f, 0.3f), "M799 HEI", 230, 805, 1f, "M789 HEDP", 233, 805, 50, null);
        Cal n127 = cal("127mm_naval", "5-inch/54 naval", CalibreKind.TANK, 127f, 835f, 150f, 128f, 160f, 1500f,
                660f, br, 47000f, 0.105f);
        add(n127.variant("he", "Mk 64 HE-PD", 31750, 600, 0f).drag(0.005f).explosive(STANDARD, 5f).tip(TIP_YELLOW));
        // M795 on the M777: separate-loading, charge bags not modelled (no case).
        Cal h155 = cal("155mm", "155mm howitzer", CalibreKind.TANK, 155f, 1f, 155f, 155f, 155f, 900f, 620f,
                CaseMaterial.NONE, 46700f, 0.1f);
        add(h155.variant("he", "M795 HE", 46700, 400, 0f).drag(0.005f).explosive(STANDARD, 8f)
                // TODO fill + fragment estimates
                .payload(BlastPayload.blast(10.8f).withFragments(1800, 12f, 1500f)).tip(TIP_YELLOW));
        Cal n406 = cal("406mm_naval", "16-inch/50 naval", CalibreKind.TANK, 406f, 1f, 406f, 406f, 406f, 1850f, 1850f,
                CaseMaterial.NONE, 862000f, 0.0102f);
        add(n406.variant("he", "Mk 13 HC", 862000, 800, 0f).drag(0.002f).explosive(STANDARD, 12f)
                .tip(TIP_YELLOW));
        add(n406.variant("ap", "Mk 8 APC", 1225000, 762, 0f).drag(0.002f).explosive(STANDARD, 6f).armorPen(800)
                .penetrator(Penetrator.AP).tip(TIP_BLACK));

        Cal rpg = cal("rpg7", "RPG-7 rocket", CalibreKind.ROCKET, 85f, 1f, 40f, 40f, 40f, 950f, 950f,
                CaseMaterial.NONE, 2600f, 0.315f);
        // 115 m/s launch, 295 peak, 920 m at 4.5 s (self-destruct) => Cd, motor.
        add(rpg.variant("heat", "PG-7V", 2200, 115, 0.50f).explosive(SHAPED, 2.5f).armorPen(260)
                .motor(430, 0.45f).look(rpg7("pg7v", 950, 79)));
        // 93 mm warhead, 2.6 kg; 112 m/s launch.
        add(rpg.variant("heat_large", "PG-7VL", 2600, 112, 0.55f).explosive(SHAPED, 3f).armorPen(500)
                .motor(400, 0.45f).look(rpg7("pg7vl", 950, 86)));
        // Tandem 64 mm precursor + 105 mm main, 4.5 kg; 600 mm RHA behind ERA.
        add(rpg.variant("tandem", "PG-7VR", 4500, 120, 0.60f).explosive(SHAPED, 3.5f).armorPen(600)
                .motor(260, 0.45f).threat(ThreatKind.TANDEM_HEAT).look(rpg7("pg7vr", 931, 97)));
        // No sustainer.
        add(AmmoVariant.builder(rl("rpg7/frag"), rpg.c().id(), "OG-7V").flight(152, 1.35f, quadDrag(40f, 1350, 0.30f))
                .damagePerKJ(rpg.dpk()).explosive(FRAG, 3f).look(rpg7("og7v", 930, 41)));
        // 4.5 kg complete round; motor = PG-7V thrust / 4.1 kg; Cd estimated.
        add(AmmoVariant.builder(rl("rpg7/thermobaric"), rpg.c().id(), "TBG-7V")
                .flight(110, 4.1f, quadDrag(105f, 4100, 0.50f)).damagePerKJ(rpg.dpk()).explosive(THERMOBARIC, 5f)
                .motor(230, 0.45f).look(rpg7("tbg7v", 937, 97)));
        Cal pzf = cal("pzf3", "Panzerfaust 3 rocket", CalibreKind.ROCKET, 110f, 1f, 60f, 60f, 60f, 1200f, 1200f,
                CaseMaterial.NONE, 3900f, 0.3f);
        // 160 m/s launch, 243 peak; burn not published (0.3 s).
        add(pzf.variant("heat", "PzF3 HEAT", 3900, 160, 0.40f).explosive(SHAPED, 3f).armorPen(700).motor(300, 0.3f)
                .look(rocket("pzf3/dm12", 1200, 110)));
        // SPG-9 recoilless: booster charge in a combustible case; 435 m/s launch, sustainer to ~700 (PG-9V).
        Cal spg9 = cal("73mm_spg9", "SPG-9 73 mm", CalibreKind.ROCKET, 73f, 1f, 73f, 73f, 73f, 1120f, 650f,
                CaseMaterial.COMBUSTIBLE, 4400f, 0.315f);
        add(spg9.variant("heat", "PG-9V", 2600, 435, 0.30f).explosive(SHAPED, 2.5f).armorPen(300).motor(600, 0.45f)
                .look(rocket("spg9/pg9v", 784, 73)));
        // No sustainer; 316 m/s, 4.5 km max.
        add(AmmoVariant.builder(rl("73mm_spg9/frag"), spg9.c().id(), "OG-9V")
                .flight(316, 3.7f, quadDrag(73f, 3700, 0.30f)).damagePerKJ(spg9.dpk()).explosive(FRAG, 4f)
                .look(rocket("spg9/og9v", 700, 73)));
        // SMAW Mk 153: encased rocket, burns out in the tube (no sustainer), 220 m/s.
        Cal smaw = cal("83mm_smaw", "SMAW 83 mm rocket", CalibreKind.ROCKET, 83f, 1f, 83f, 83f, 83f, 760f, 540f,
                CaseMaterial.NONE, 6300f, 0.315f);
        add(smaw.variant("hedp", "Mk 3 HEDP", 2900, 220, 0.40f).explosive(STANDARD, 3f).armorPen(300)
                .look(rocket("smaw/mk3_hedp", 561, 83)));
        add(smaw.variant("heaa", "Mk 6 HEAA", 3200, 220, 0.40f).explosive(SHAPED, 2.5f).armorPen(600)
                .look(rocket("smaw/mk6_heaa", 822, 83)));
        // Instalaza C90-CR (M3): disposable, burns out in the tube, 210 m/s.
        Cal c90 = cal("90mm_c90", "C90 90 mm rocket", CalibreKind.ROCKET, 90f, 1f, 90f, 90f, 90f, 840f, 590f,
                CaseMaterial.NONE, 2200f, 0.315f);
        add(c90.variant("heat", "C90-CR M3", 2200, 210, 0.40f).explosive(SHAPED, 2.5f).armorPen(400)
                .look(rocket("c90/m3", 590, 90)));
        // Guided rounds: item + 28 m/s eject only; flight = missile preset of the same id.
        Cal strela = cal("9m32m", "9M32M Strela-2M missile", CalibreKind.ROCKET, 72f, 1f, 72f, 72f, 72f, 1440f,
                1440f, CaseMaterial.NONE, 9150f, 0.315f);
        add(strela.variant("missile", "9M32M", 9150, 28, 0.30f)
                .look(ProjectileLook.Override.NONE.withModel(rl("models/ammo/9m32m/missile_folded.gltf"), 1440, 72)));
        Cal javelin = cal("fgm_148", "FGM-148 Javelin missile", CalibreKind.ROCKET, 127f, 1f, 146f, 146f, 146f,
                1200f, 1080f, CaseMaterial.NONE, 15900f, 0.315f);
        add(javelin.variant("missile", "FGM-148", 11800, 28, 0.30f)
                .look(ProjectileLook.Override.NONE.withModel(rl("models/ammo/fgm_148/lta.gltf"), 1200, 298)
                        .withSpent(rl("models/ammo/fgm_148/lta_spent.gltf"))));
        cartridgeLooks();
    }

    private static void look(CartridgeLook.Override o, String... ids) {
        for (String id : ids) {
            AmmoVariant v = VARIANTS.get(rl(id));
            if (v == null) {
                throw new IllegalStateException("cartridge look for unknown variant " + id);
            }
            VARIANTS.put(v.id(), v.withCartridge(o));
        }
    }

    /**
     * Where a load's cartridge differs from {@link CartridgeLook#resolve}'s defaults. Which markings are sourced and
     * which are design picks: docs/kinetic-rounds.md §31a.
     */
    private static void cartridgeLooks() {
        CartridgeLook.Override o = CartridgeLook.Override.NONE;
        CartridgeLook.Override soft = o.withNose(Nose.SOFT_POINT), hollow = o.withNose(Nose.HOLLOW_POINT),
                lead = o.withNose(Nose.LEAD), match = o.withNose(Nose.OPEN_TIP);
        look(o.withJacket(0x55585E), "9x19/subsonic");
        look(o.withJacket(CaseMaterial.COPPER_WASHED_STEEL.rgb), "9x18/ball", "7.62x25/ball");
        look(soft, "9x33r/ball", "10.9x33r/ball", "12.7x41r/ball");
        look(hollow, "12.7x33/ball", "9x19/hp", "9x18/hp", "11.43x23/hp", "5.45x39/hp", "7.62x39/hp", "7.62x54r/hp");
        look(hollow.asRimfire(), "5.6x27r/ball");
        look(lead, "11.43x33r/ball", "11.55x19r/ball", "11.6x53r/ball");

        // EPR rounds: copper jacket, exposed penetrator (the look body stays steel for flight).
        CartridgeLook.Override epr = o.withNose(Nose.PENETRATOR).withJacket(ProjectileLook.COPPER)
                .withTip(PENETRATOR_BRONZE);
        look(epr, "5.56x45/m855a1", "7.62x51/m80a1");
        look(match, "5.56x45/mk262", "5.56x45/mk318", "7.62x51/m118lr", "7.62x51/mk316", "7.62x51/mk319",
                "6.8x43/ball");
        look(o.withNose(Nose.SABOT).withJacket(ProjectileLook.STEEL), "5.56x45/sff");
        look(o.withJacket(ProjectileLook.COPPER), "7.62x51/m61", "12.7x99/m8");

        CartridgeLook.Override ak74 = o.withAnnulus(SEAL_RED);
        look(ak74.withSealant(SEAL_RED), "5.45x39/ball", "5.45x39/ap");
        look(ak74, "5.45x39/tracer", "5.45x39/ap_7n40");
        look(ak74.withSealant(TIP_BLACK), "5.45x39/ap_7n24", "5.45x39/ap_7n39");
        look(ak74.withTip(TIP_BLACK).withBand(TIP_GREEN), "5.45x39/subsonic");
        CartridgeLook.Override m43 = o.withAnnulus(SEAL_RED).withSealant(SEAL_RED);
        look(m43, "7.62x39/ball", "7.62x39/tracer", "7.62x39/ap");
        look(m43.withTip(TIP_BLACK).withBand(TIP_GREEN), "7.62x39/subsonic");
        look(m43.withTip(TIP_SILVER), "7.62x54r/ball");
        look(m43, "7.62x54r/tracer", "7.62x54r/ap");

        look(o.withAnnulus(TIP_GREEN), "7.92x57/ball");
        look(o.withAnnulus(TIP_RED), "7.92x57/ap");
        look(o.withAnnulus(ANNULUS_PURPLE), "7.7x56r/ball");
        look(o.withAnnulus(TIP_RED), "7.7x56r/tracer");
        look(o.withJacket(0xB5893C), "8x50r/ball");
        look(o.withHead(0xA9ADB0), "6.8x51/ball", "6.8x51/tracer");

        look(o.withJacket(ProjectileLook.COPPER).withBand(ProjectileLook.ALUMINIUM), "12.7x99/m20");
        look(o.withBand(BAND_GREY), "12.7x99/mk211");
        look(o.withNose(Nose.SABOT).withJacket(TIP_SILVER), "12.7x99/slap", "12.7x99/slap_t");
        look(o.withBand(TIP_RED), "12.7x108/tracer", "12.7x108/ap", "14.5x114/tracer");
        look(o.withTip(TIP_BLACK).withBand(TIP_RED), "14.5x114/ball");

        // 12ga hulls, one colour each: greens birdshot, reds buckshot, blues slugs, specialty distinct.
        look(o.withCase(0x9BD770), "12ga/birdshot_fine");
        look(o.withCase(0x2E9A4A), "12ga/birdshot_small");
        look(o.withCase(0x14532D), "12ga/birdshot_large");
        look(o.withCase(0xE8837A), "12ga/buck_small");
        look(o.withCase(0xC62828), "12ga/buck");
        look(o.withCase(0x6D1414), "12ga/buck_large");
        look(o.withCase(0x4FA3E8), "12ga/slug");
        look(o.withNose(Nose.SABOT).withCase(0x1A2F7A), "12ga/sabot");
        look(o.withClosure(Closure.CARD).withCase(0xE0C020), "12ga/beanbag");
        look(o.withCase(0x2A2A2C), "12ga/breaching");
        look(o.withClosure(Closure.CARD).withCase(0xF2F2EA), "12ga/signal");
        look(o.withCase(0xE8751A), "12ga/dragons_breath");
        // KS-23: no published hull colours.
        look(o.withCase(0xD8641E), "23x75r/shrapnel10");
        look(o.withCase(0x7A1F2B), "23x75r/shrapnel25");
        look(o.withCase(0x232428).withNose(Nose.PENETRATOR).withJacket(ProjectileLook.STEEL), "23x75r/barrikada");
        look(o.withCase(0x2F5DA8).withJacket(0x1E1E20), "23x75r/volna_r");
        CartridgeLook.Override card = o.withClosure(Closure.CARD);
        look(card.withCase(0xD8D8D0).withJacket(0x9C8B6A), "23x75r/volna");
        look(card.withCase(0x6A3D8F).withJacket(0x9C8B6A), "23x75r/cheremukha7");
        look(card.withCase(TIP_YELLOW).withJacket(TIP_RED), "23x75r/star");
    }

    private static void gun(Cal c, String he, float heG, float heMs, float blast, String ap, float apG, float apMs,
                            float pen) {
        gun(c, he, heG, heMs, blast, ap, apG, apMs, pen, 0f);
    }

    /** {@code fillerKg} > 0: APHE burst after penetration. */
    private static void gun(Cal c, String he, float heG, float heMs, float blast, String ap, float apG, float apMs,
                            float pen, float fillerKg) {
        add(c.variant("he", he, heG, heMs, 0.30f).damagePerKJ(0.03f).explosive(STANDARD, blast).tip(TIP_YELLOW));
        add(c.variant("ap", ap, apG, apMs, 0.28f).armorPen(pen).blockPen(pen).penetrator(Penetrator.AP)
                .filler(fillerKg).tip(TIP_BLACK));
    }

    private static void autocannon(Cal c, String he, float heG, float heMs, float blast, String ap, float apG,
                                   float apMs, float apPen, String tp) {
        add(c.variant("he", he, heG, heMs, 0.30f).explosive(STANDARD, blast).tip(TIP_RED)
                .tracer(he.endsWith("-T") ? RED : AmmoVariant.NONE));
        Penetrator cls = ap.contains("APFSDS") ? Penetrator.APFSDS : ap.contains("APDS") ? Penetrator.APDS
                : Penetrator.AP;
        AmmoVariant.Builder round = c.variant("ap", ap, apG, apMs, 0.28f).armorPen(apPen).blockPen(apPen * 2)
                .penetrator(cls).tip(TIP_BLACK).tracer(ap.endsWith("-T") ? RED : AmmoVariant.NONE);
        if (cls != Penetrator.AP) {
            float rod = c.c().bulletMm() * (cls == Penetrator.APFSDS ? ROD_FRACTION : APDS_CORE_FRACTION);
            round.flight(apMs, apG / 1000f, quadDrag(rod, apG, 0.28f));
        }
        add(round);
        if (tp != null) {
            add(c.variant("tracer", tp, heG, heMs, 0.30f).blockPen(apPen).penetrator(Penetrator.AP).tracer(RED)
                    .tip(TIP_BLUE));
        }
    }

    private static void tank(Cal c, String apfsds, float dartKg, float dartMs, float dartPen, String heat,
                             float heatKg, float heatMs, float heatPen, String he, float heKg, float heMs) {
        float rod = c.c().bulletMm() * ROD_FRACTION;
        add(AmmoVariant.builder(rl(c.key() + "/apfsds"), c.c().id(), apfsds)
                .flight(dartMs, dartKg, quadDrag(rod, dartKg * 1000, 0.25f)).damagePerKJ(c.dpk()).armorPen(dartPen)
                .blockPen(300).penetrator(Penetrator.APFSDS).tracer(RED));
        add(c.variant("heat", heat, heatKg * 1000, heatMs, 0.30f).damagePerKJ(0.06f).explosive(SHAPED, 2.5f)
                .armorPen(heatPen).tip(TIP_YELLOW));
        add(c.variant("he", he, heKg * 1000, heMs, 0.30f).damagePerKJ(0.03f).explosive(STANDARD, 5f)
                .threat(he.contains("HESH") ? ThreatKind.HESH : null).tip(TIP_YELLOW));
    }
}
