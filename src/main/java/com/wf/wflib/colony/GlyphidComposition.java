package com.wf.wflib.colony;

import com.wf.wflib.colony.api.EntityGlyphid;
import com.wf.wflib.colony.api.GlyphidCastes;
import com.wf.wflib.colony.api.SpawnProfile;
import org.jetbrains.annotations.Nullable;
import java.util.HashMap;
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
     * {@code count} castes of {@code profile}: each wanted tag filled first from its castes carrying it, rest drawn;
     * caps hold, minimums are garrison only; shuffled. A tag the profile does not field is skipped.
     */
    public static List<ResourceLocation> roster(RandomSource random, @Nullable SpawnProfile profile, int tier,
                                                float evolution, int count, Map<ResourceLocation, Integer> wants) {
        List<ResourceLocation> out = new ArrayList<>(count);
        Map<ResourceLocation, Integer> held = new HashMap<>();
        for (Map.Entry<ResourceLocation, Integer> want : wants.entrySet()) {
            for (int i = 0; i < want.getValue() && out.size() < count && profile != null; i++) {
                ResourceLocation pick = profile.pick(random, tier, evolution, c -> held.getOrDefault(c, 0),
                        c -> GlyphidCastes.get(c).has(want.getKey()), false);
                if (pick == null) {
                    break;
                }
                out.add(pick);
                held.merge(pick, 1, Integer::sum);
            }
        }
        while (out.size() < count) {
            ResourceLocation pick = profile == null ? null
                    : profile.pick(random, tier, evolution, c -> held.getOrDefault(c, 0), c -> true, false);
            if (pick == null) {
                pick = GlyphidCastes.FALLBACK;
            }
            out.add(pick);
            held.merge(pick, 1, Integer::sum);
        }
        Collections.shuffle(out, new java.util.Random(random.nextLong()));
        return out;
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
