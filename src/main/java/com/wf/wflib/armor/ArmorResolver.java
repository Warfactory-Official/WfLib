package com.wf.wflib.armor;

import java.util.ArrayList;
import java.util.List;
import com.wf.wflib.armor.api.ArmorLayer;
import com.wf.wflib.armor.api.ArmorOutcome;
import com.wf.wflib.armor.api.ArmorResult;
import com.wf.wflib.armor.api.ArmorUnits;
import com.wf.wflib.armor.api.ProtectionRow;
import com.wf.wflib.damage.api.Core;
import com.wf.wflib.armor.api.ProtectionType;

/**
 * Pure DT-then-DR reduction (Factorio decrease/percent, HBM's naming), shared by the per-limb
 * path and the whole-entity path. Wear is per absorbed damage, not per hit: a fully-stopped hit dumps
 * all its energy into the armour, so volume fire wears plate faster than a punch-through round.
 * {@code hardness} brakes that.
 */
public final class ArmorResolver {

    /**
     * Share of a hit the armour must eat before the result reads as {@link ArmorOutcome#REDUCED}
     * rather than {@link ArmorOutcome#THROUGH}.
     */
    public static final double REDUCED_FRACTION = 0.15D;

    private ArmorResolver() {
    }

    public static ArmorResult resolve(List<ArmorLayer> layers, ProtectionType type, double amount) {
        return resolve(layers, type, amount, 0.0D, 0.0D, 0.0D);
    }

    /**
     * Rated layer ({@link #gated}): {@code penMm} + {@code core} only. Unrated: pierce; DT = DR = 0 =>
     * {@link Core#pierceDr()}.
     *
     * @param pierceDt flat threshold this hit ignores (armour-piercing ammunition)
     * @param pierceDr fraction of the resistance this hit ignores, -1..1; < 0 => resistance x (1 - pierceDr), capped
     * @param penMm    penetration of the hit in mm RHA, gating layers with a {@link ProtectionRow#rating()}; 0 = none
     */
    public static ArmorResult resolve(List<ArmorLayer> layers, ProtectionType type, double amount,
                                      double pierceDt, double pierceDr, double penMm) {
        return resolve(layers, type, amount, pierceDt, pierceDr, penMm, Core.SOFT);
    }

    /** @param core core class of the hit, scaling each gated layer's rating by its {@link ProtectionRow#cores()} */
    public static ArmorResult resolve(List<ArmorLayer> layers, ProtectionType type, double amount,
                                      double pierceDt, double pierceDr, double penMm, Core core) {
        if (type == null) {
            throw new IllegalArgumentException("a hit must resolve as some protection type");
        }
        if (amount <= 0.0D || layers == null || layers.isEmpty()) {
            return ArmorResult.untouched(type, Math.max(amount, 0.0D));
        }

        int n = layers.size();
        double[] dt = new double[n];
        double[] dr = new double[n];
        double dtTotal = 0.0D;
        double drTotal = 0.0D;
        double dtRated = 0.0D;
        double drRated = 0.0D;
        double cap = ArmorUnits.MAX_RESISTANCE;
        for (int i = 0; i < n; i++) {
            ArmorLayer layer = layers.get(i);
            if (type.takesExposure()) {
                cap = Math.max(cap, layer.spec().exposureCap());
            }
            ProtectionRow row = layer.spec().row(type);
            double eff = layer.effectiveness() * layer.coverage() * gate(row, layer.effectiveness(), type, penMm, core);
            dt[i] = row.dt() * eff;
            dr[i] = row.dr() * eff;
            dtTotal += dt[i];
            drTotal += dr[i];
            if (gated(row, type)) {
                dtRated += dt[i];
                drRated += dr[i];
            }
        }
        if (pierceDt == 0.0D && pierceDr == 0.0D) {
            pierceDr = core.pierceDr();
        }

        // Piercing is subtracted from totals only; per-layer wear shares below use the unpierced
        // dt[]/dr[] ratios (attribution ratio is invariant under piercing).
        double piercedDt = dtRated + Math.max(0.0D, dtTotal - dtRated - Math.max(pierceDt, 0.0D));
        double keptDr = clamp(1.0D - pierceDr, 0.0D, 2.0D);
        double effectiveDr = Math.min(drRated + Math.min(drTotal - drRated, cap) * keptDr, cap);

        double flesh = type == ProtectionType.KINETIC ? core.fleshFactor() : 1.0D;
        double struck = amount / flesh;
        double absorbedByDt;
        double absorbedByDr;
        double through;
        if (struck <= piercedDt) {
            absorbedByDt = struck;
            absorbedByDr = 0.0D;
            through = 0.0D;
        } else {
            absorbedByDt = piercedDt;
            double afterDt = struck - piercedDt;
            absorbedByDr = afterDt * effectiveDr;
            through = afterDt - absorbedByDr;
            // Already opened on the armour => bonus fades with the share absorbed.
            through *= 1.0D + (flesh - 1.0D) * through / struck;
        }
        double absorbed = amount - through;

        List<ArmorResult.LayerWear> wear = new ArrayList<>(n);
        double worst = 1.0D;
        boolean impactWear = type.takesImpact();
        boolean converts = impactWear && type != ProtectionType.IMPACT;
        double bluntRaw = 0.0D;
        for (int i = 0; i < n; i++) {
            double share = 0.0D;
            if (dtTotal > 0.0D) {
                share += absorbedByDt * (dt[i] / dtTotal);
            }
            if (drTotal > 0.0D) {
                share += absorbedByDr * (dr[i] / drTotal);
            }

            ArmorLayer layer = layers.get(i);
            if (converts) {
                bluntRaw += share * layer.spec().row(type).blunt();
            }
            int points = 0;
            if (impactWear && share > 0.0D) {
                // hardness scaled by effectiveness only, not coverage: it's a material property,
                // independent of how much body the piece is in front of.
                double hardness = layer.spec().row(type).hardness() * layer.effectiveness();
                double excess = share - hardness;
                double wearDamage = excess <= 0.0D
                        ? share * ArmorUnits.SCUFF_RATE
                        : hardness * ArmorUnits.SCUFF_RATE + excess;
                points = ArmorUnits.toPoints(wearDamage);
            }
            if (through > 0.0D && type.punctures() && layer.spec().sealed()) {
                points += ArmorUnits.toPoints(through * layer.coverage());
            }
            if (points > 0) {
                wear.add(new ArmorResult.LayerWear(i, points));
            }
            if (share > 0.0D || dt[i] > 0.0D || dr[i] > 0.0D) {
                worst = Math.min(worst, layer.worn(points).conditionFraction());
            }
        }

        ArmorOutcome outcome;
        if (through <= 0.0D) {
            outcome = ArmorOutcome.STOPPED;
        } else if (absorbed >= amount * REDUCED_FRACTION) {
            outcome = ArmorOutcome.REDUCED;
        } else {
            outcome = ArmorOutcome.THROUGH;
        }

        double blunt = bluntRaw > 0.0D ? resolve(layers, ProtectionType.IMPACT, bluntRaw, 0.0D, 0.0D, 0.0D).through() : 0.0D;
        return new ArmorResult(type, amount, through, absorbed, blunt, outcome, List.copyOf(wear), worst);
    }

    /**
     * Wear from standing in the fire, the gas or the field, for one exposure interval.
     *
     * <p><b>A hazard's tier is what it deals, flat, per interval, in condition points.</b> Nothing is
     * integrated over time and nothing is converted: the number a gas cloud is authored with is the
     * number subtracted from the suit standing in it. The armour's own tier is in the same units, so
     * the two are directly comparable, and the subtraction is the same threshold shape as {@code dt} on
     * a bullet and {@code hardness} on a plate.
     *
     * <p>Subtracted rather than gated, deliberately. A suit one tier under a hazard should last a long
     * time and not forever; a cliff at the rating would make an expensive near-miss worth exactly as
     * much as nothing at all, and {@code dt} does not behave that way either.
     *
     * @param tier the hazard's rate, in condition points per interval
     */
    public static int sustainedWear(ArmorLayer layer, ProtectionType type, double tier) {
        if (layer == null || type == null || tier <= 0.0D || !type.takesExposure() || layer.broken()) {
            return 0;
        }
        double shrugged = layer.spec().row(type).tier() * layer.effectiveness() * layer.coverage();
        double excess = tier - shrugged;
        if (excess <= 0.0D) {
            return 0;
        }
        return excess >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.round(excess);
    }

    /**
     * Wear from a chemical splash or an ignition: a flat share of the layer's maximum, taken at the
     * moment of the hit rather than over time.
     *
     * <p>Charging a fraction of the maximum rather than flat points is deliberate. It costs steel
     * power armour and a cheap vest the same proportion, so heavy armour is not the universal
     * answer: it laughs at bullets and still dissolves. The suit's own resistance to the type is the
     * dial that makes a hazmat rating worth having, and it needs no number of its own.
     */
    public static int acuteWear(ArmorLayer layer, ProtectionType type, double fraction) {
        if (layer == null || type == null || fraction <= 0.0D || !type.takesExposure() || layer.broken()) {
            return 0;
        }
        double resisted = Math.min(layer.spec().row(type).dr() * layer.effectiveness() * layer.coverage(),
                layer.spec().exposureCap());
        double points = layer.spec().maxCondition() * fraction * (1.0D - resisted);
        return points <= 0.0D ? 0 : (int) Math.round(points);
    }

    /** 1 while {@code penMm} is within the layer's rating, fading to 0 at {@link ProtectionRow#DEFEAT_RATIO} x it. */
    private static boolean gated(ProtectionRow row, ProtectionType type) {
        return type == ProtectionType.KINETIC && row.rating() > 0.0D;
    }

    private static double gate(ProtectionRow row, double effectiveness, ProtectionType type, double penMm,
                                Core core) {
        if (!gated(row, type) || penMm <= 0.0D) {
            return 1.0D;
        }
        double rating = row.rating() * effectiveness * row.cores().of(core);
        if (penMm <= rating) {
            return 1.0D;
        }
        return rating <= 0.0D ? 0.0D : clamp(1.0D - (penMm / rating - 1.0D) / (ProtectionRow.DEFEAT_RATIO - 1.0D), 0.0D, 1.0D);
    }

    private static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }
}
