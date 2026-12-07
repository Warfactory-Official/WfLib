package com.wf.wflib.armor.api;

/**
 * One armour layer's numbers against one {@link ProtectionType}. Values are damage, never condition
 * points; see {@link ArmorUnits} for the conversion.
 *
 * @param dt       flat damage removed before the rest (Factorio's decrease, HBM's threshold)
 * @param dr       fraction of the remainder removed, 0..1 (Factorio's percent, HBM's resistance)
 * @param hardness damage below which a hit only scuffs the layer instead of wearing it
 * @param tier     hazard rate shrugged off per exposure interval; same units as the hazard's own tier
 * @param blunt    share of the damage this layer absorbs from a non-impact hit that reaches the wearer as
 *                 {@link ProtectionType#IMPACT}, 0..{@link #MAX_BLUNT}; resolved against the same layers' impact rows
 * @param rating   penetration in mm RHA this layer fully resists, scaled by its condition; 0 = ungated. A hit
 *                 with {@code Threat.penetrationMm} above it fades the layer's DT/DR to nothing at
 *                 {@code rating x} {@link #DEFEAT_RATIO}; kinetic only
 * @param cores    {@code rating} multiplier per round {@link com.wf.wflib.damage.api.Core}
 */
public record ProtectionRow(double dt, double dr, double hardness, double tier, double blunt, double rating,
                            CoreFactors cores) {

    public static final double MAX_BLUNT = 0.35D;
    public static final double DEFEAT_RATIO = 1.15D;

    public static final ProtectionRow NONE = new ProtectionRow(0.0D, 0.0D, 0.0D, 0.0D, 0.0D, 0.0D);

    public ProtectionRow(double dt, double dr, double hardness, double tier, double blunt, double rating) {
        this(dt, dr, hardness, tier, blunt, rating, CoreFactors.NONE);
    }

    public ProtectionRow {
        if (dt < 0.0D || dr < 0.0D || hardness < 0.0D || tier < 0.0D) {
            throw new IllegalArgumentException("armour rows are non-negative: " + dt + "/" + dr
                    + "/" + hardness + "/" + tier);
        }
        if (!(blunt >= 0.0D && blunt <= MAX_BLUNT)) {
            throw new IllegalArgumentException("blunt outside 0.." + MAX_BLUNT + ": " + blunt);
        }
        if (cores == null) {
            throw new IllegalArgumentException("cores");
        }
        if (!(rating >= 0.0D)) {
            throw new IllegalArgumentException("rating is non-negative: " + rating);
        }
    }

    public static ProtectionRow of(double dt, double dr) {
        return new ProtectionRow(dt, dr, 0.0D, 0.0D, 0.0D, 0.0D);
    }
}
