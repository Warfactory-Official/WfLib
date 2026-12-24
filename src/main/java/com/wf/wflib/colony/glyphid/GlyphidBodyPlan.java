package com.wf.wflib.colony.glyphid;

import com.google.gson.JsonObject;
import com.wf.wflib.colony.glyphid.GlyphidAnatomy.Part;
import com.wf.wflib.geom.api.OBB;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * Pack data {@code data/<ns>/wflib/glyphid_body_plans/<id>.json}: per part group share of max health, bleed, chitin and
 * plate DT / DR; per damage kind DT / DR multipliers. Arrays by {@link Part} ordinal.
 *
 * <pre>{@code
 * {"parts": {"center": {"share": .36, "chitin": {"dt": 1, "dr": 1}, "plate": {"dt": 1.5, "dr": .15}},
 *            "back": {"share": .24, "bleed": .0333, ...}, "mandibles": {..}, "arm": {..}, "wing": {..}, "leg": {..}},
 *  "damage": {"laser": {"dt": .5, "dr": .5}, "electric": {..}, "fire": {..}, "explosion": {..}}}
 * }</pre>
 * Group {@code share} splits over its members ({@code arm} 2, {@code wing} 2, {@code leg} 6); shares sum to 1 without
 * {@code wing}, a pool of its own (no chitin). DT = caste plate unit x
 * (chitin + plate x plates on); DR = caste resistance x chitin + plate x plates on.
 */
public record GlyphidBodyPlan(ResourceLocation id, double[] share, double[] bleed, double[] chitinDT, double[] chitinDR,
                              double[] plateDT, double[] plateDR, Kind laser, Kind electric, Kind fire, Kind explosion) {

    /** DT / DR multipliers for one damage kind. */
    public record Kind(double dt, double dr) {
    }

    public static GlyphidBodyPlan parse(ResourceLocation id, JsonObject o) {
        int n = Part.VALUES.length;
        double[] share = new double[n], bleed = new double[n], cdt = new double[n], cdr = new double[n],
                pdt = new double[n], pdr = new double[n];
        JsonObject parts = GsonHelper.getAsJsonObject(o, "parts");
        for (String key : parts.keySet()) {
            if (java.util.Arrays.stream(Part.VALUES).noneMatch(p -> p.group.equals(key))) {
                throw new IllegalArgumentException("unknown part group " + key);
            }
        }
        double total = 0;
        for (Part p : Part.VALUES) {
            JsonObject g = GsonHelper.getAsJsonObject(parts, p.group);
            long members = java.util.Arrays.stream(Part.VALUES).filter(q -> q.group.equals(p.group)).count();
            int i = p.ordinal();
            share[i] = positive(g, "share") / members;
            bleed[i] = GsonHelper.getAsDouble(g, "bleed", 0);
            JsonObject chitin = GsonHelper.getAsJsonObject(g, "chitin", new JsonObject());
            cdt[i] = GsonHelper.getAsDouble(chitin, "dt", 0);
            cdr[i] = GsonHelper.getAsDouble(chitin, "dr", 0);
            JsonObject plate = GsonHelper.getAsJsonObject(g, "plate", new JsonObject());
            if (p.plates == 0 && plate.size() > 0) {
                throw new IllegalArgumentException(p.group + " carries no plates");
            }
            pdt[i] = GsonHelper.getAsDouble(plate, "dt", 0);
            pdr[i] = GsonHelper.getAsDouble(plate, "dr", 0);
            if (p.isWing() && chitin.size() > 0) {
                throw new IllegalArgumentException("wing carries no chitin");
            }
            total += p.isWing() ? 0 : share[i];
        }
        if (Math.abs(total - 1) > 1e-6) {
            throw new IllegalArgumentException("part shares sum to " + total + ", not 1");
        }
        if (bleed[Part.CENTER.ordinal()] != 0) {
            throw new IllegalArgumentException("center is lethal; it cannot bleed");
        }
        JsonObject damage = GsonHelper.getAsJsonObject(o, "damage");
        return new GlyphidBodyPlan(id, share, bleed, cdt, cdr, pdt, pdr, kind(damage, "laser"), kind(damage, "electric"),
                kind(damage, "fire"), kind(damage, "explosion"));
    }

    private static Kind kind(JsonObject damage, String key) {
        JsonObject k = GsonHelper.getAsJsonObject(damage, key);
        return new Kind(GsonHelper.getAsDouble(k, "dt"), GsonHelper.getAsDouble(k, "dr"));
    }

    private static double positive(JsonObject o, String key) {
        double v = GsonHelper.getAsDouble(o, key);
        if (!(v > 0)) {
            throw new IllegalArgumentException(key + " must be > 0, was " + v);
        }
        return v;
    }

    public double share(Part p) {
        return share[p.ordinal()];
    }

    /** {@link Part#CENTER} allocation / s once {@code p} is severed. */
    public double bleed(Part p) {
        return bleed[p.ordinal()];
    }

    /** {@code [dt, dr]} of {@code p} for caste plate unit / resistance and the plates still on. */
    public double[] dtdr(Part p, double plateUnit, double resistance, int plates) {
        int on = Integer.bitCount(plates & p.plates);
        int i = p.ordinal();
        return new double[]{plateUnit * (chitinDT[i] + plateDT[i] * on), resistance * chitinDR[i] + plateDR[i] * on};
    }

    /** By allocation; wings none. */
    public double[] spread() {
        double[] w = share.clone();
        w[Part.WING_L.ordinal()] = 0;
        w[Part.WING_R.ordinal()] = 0;
        return w;
    }

    /** By allocation x {@code 1 / (1 + (d / falloff)^2)}, {@code d} = part's nearest box centre to {@code origin}. */
    public double[] blast(List<OBB> boxes, Vec3 origin, double falloff) {
        double[] near = new double[Part.VALUES.length];
        java.util.Arrays.fill(near, Double.MAX_VALUE);
        for (int i = 0; i < boxes.size(); i++) {
            OBB box = boxes.get(i);
            int p = GlyphidAnatomy.partOf(i).ordinal();
            near[p] = Math.min(near[p], origin.distanceToSqr(box.centerX(), box.centerY(), box.centerZ()));
        }
        double[] w = new double[Part.VALUES.length];
        for (Part p : Part.VALUES) {
            w[p.ordinal()] = share[p.ordinal()] / (1 + near[p.ordinal()] / (falloff * falloff));
        }
        return w;
    }

    @Override
    public String toString() {
        return "GlyphidBodyPlan[" + id + "]";
    }
}
