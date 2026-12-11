package com.wf.wflib.colony;

import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCaste;
import com.wf.wflib.colony.api.GlyphidCastes;
import net.minecraft.resources.ResourceLocation;
import com.wf.wflib.colony.api.capability.GlyphidOrder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/** Doctrine wants -> who goes where: castes for a warband, members for a squad. */
public final class GlyphidComposition {

    private GlyphidComposition() {
    }

    /**
     * {@code count} castes: each wanted tag filled first from unlocked castes carrying it (weighted as the roll), rest
     * rolled; shuffled. A tag no unlocked caste carries is skipped.
     */
    public static List<ResourceLocation> roster(RandomSource random, float evolution, int count,
                                                Map<ResourceLocation, Integer> wants) {
        List<ResourceLocation> out = new ArrayList<>(count);
        for (Map.Entry<ResourceLocation, Integer> want : wants.entrySet()) {
            for (int i = 0; i < want.getValue() && out.size() < count; i++) {
                GlyphidCaste pick = carrying(random, evolution, want.getKey());
                if (pick == null) {
                    break;
                }
                out.add(pick.id());
            }
        }
        while (out.size() < count) {
            out.add(GlyphidCastes.roll(random, evolution).id());
        }
        Collections.shuffle(out, new java.util.Random(random.nextLong()));
        return out;
    }

    private static GlyphidCaste carrying(RandomSource random, float evolution, ResourceLocation tag) {
        float total = 0;
        for (GlyphidCaste c : GlyphidCastes.all()) {
            total += c.has(tag) ? c.weightAt(evolution) : 0;
        }
        if (total <= 0) {
            return null;
        }
        float pick = random.nextFloat() * total;
        for (GlyphidCaste c : GlyphidCastes.all()) {
            if (c.has(tag) && c.weightAt(evolution) > 0 && (pick -= c.weightAt(evolution)) <= 0) {
                return c;
            }
        }
        return null;
    }

    /**
     * Squads from {@code pool} (power descending): each squad's wanted tags first (free member readiest for that tag
     * at the squad's objective), then the rest to the weakest squad by power.
     */
    static List<List<EntityGlyphid>> split(List<EntityGlyphid> pool, List<Map<ResourceLocation, Integer>> wants,
                                           List<Vec3> objectives, long now) {
        int n = wants.size();
        List<List<EntityGlyphid>> squads = new ArrayList<>(n);
        double[] load = new double[n];
        for (int i = 0; i < n; i++) {
            squads.add(new ArrayList<>());
        }
        List<EntityGlyphid> free = new ArrayList<>(pool);
        for (int s = 0; s < n; s++) {
            for (Map.Entry<ResourceLocation, Integer> want : wants.get(s).entrySet()) {
                GlyphidOrder probe = new GlyphidOrder(want.getKey(), objectives.get(s), null, 0, 1, now);
                for (int k = 0; k < want.getValue(); k++) {
                    EntityGlyphid carrier = null;
                    double best = 0;
                    for (EntityGlyphid bug : free) {
                        double r = bug.readiness(probe)[1];
                        if (r > best) {
                            best = r;
                            carrier = bug;
                        }
                    }
                    if (carrier == null) {
                        break;
                    }
                    free.remove(carrier);
                    squads.get(s).add(carrier);
                    load[s] += carrier.getStats().power();
                }
            }
        }
        for (EntityGlyphid bug : free) {
            int weakest = 0;
            for (int i = 1; i < n; i++) {
                if (load[i] < load[weakest]) {
                    weakest = i;
                }
            }
            squads.get(weakest).add(bug);
            load[weakest] += bug.getStats().power();
        }
        return squads;
    }
}
