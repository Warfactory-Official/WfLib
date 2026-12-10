package com.wf.wflib.respiration.api;

import com.wf.wflib.backpack.BackpackSystem;
import com.wf.wflib.backpack.api.BackpackContainer;
import com.wf.wflib.backpack.api.WornGear;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Inhaled share of a threat through the worn mask's filters. Airflow splits evenly over the filters present:
 * pass = mean(spent ? 1 : 1 - rating); no mask / no filter => 1. Players only (the mask slot is).
 */
public final class Respiration {
    /** Sync the worn mask (filter durability) at most this often while wearing. */
    private static final int SYNC_TICKS = 20;
    /** Wearer -> threat -> tick last inhaled: one wear per threat per tick, however many cells / sources. */
    private static final Map<LivingEntity, Map<ResourceLocation, Long>> LAST = new WeakHashMap<>();

    private Respiration() {
    }

    /** Pass-through of {@code threat}, [0, 1]; no wear. */
    public static double pass(LivingEntity wearer, ResourceLocation threat) {
        BackpackContainer mask = mask(wearer);
        if (mask == null) {
            return 1;
        }
        double sum = 0;
        int filters = 0;
        for (int i = 0; i < mask.slots(); i++) {
            ItemStack s = mask.getItem(i);
            if (s.getItem() instanceof RespiratorFilter f) {
                sum += spent(s) ? 1 : 1 - f.rating(s, threat);
                filters++;
            }
        }
        return filters == 0 ? 1 : sum / filters;
    }

    /**
     * One tick of breathing {@code threat} at {@code concentration} [0, 1] (server): filters wear by what they stop.
     * Repeat calls within the tick only read.
     *
     * @return pass-through, multiply the inhaled effect by it
     */
    public static double inhale(LivingEntity wearer, ResourceLocation threat, double concentration) {
        long now = wearer.level().getGameTime();
        Long last;
        synchronized (LAST) {
            last = LAST.computeIfAbsent(wearer, w -> new HashMap<>()).put(threat, now);
        }
        if (last == null || last != now) {
            wear(wearer, threat, Math.min(1, concentration));
        }
        return pass(wearer, threat);
    }

    /** {@code ticks} of full-concentration breathing of {@code threat}, spread over the filters by airflow. */
    public static void wear(LivingEntity wearer, ResourceLocation threat, double ticks) {
        BackpackContainer mask = mask(wearer);
        if (mask == null || ticks <= 0 || wearer.level().isClientSide) {
            return;
        }
        int filters = 0;
        for (int i = 0; i < mask.slots(); i++) {
            filters += mask.getItem(i).getItem() instanceof RespiratorFilter ? 1 : 0;
        }
        boolean changed = false;
        boolean exhausted = false;
        for (int i = 0; i < mask.slots(); i++) {
            ItemStack s = mask.getItem(i);
            if (s.getItem() instanceof RespiratorFilter f && !spent(s)) {
                double points = ticks / filters * f.rating(s, threat);
                int whole = (int) points + (wearer.getRandom().nextDouble() < points - (int) points ? 1 : 0);
                if (whole > 0) {
                    ItemStack worn = s.copy();
                    worn.setDamageValue(Math.min(worn.getMaxDamage(), worn.getDamageValue() + whole));
                    mask.setItem(i, worn);
                    changed = true;
                    exhausted |= spent(worn);
                }
            }
        }
        if (changed && (wearer.level().getGameTime() % SYNC_TICKS == 0 || exhausted)) {
            WornGear.MASK.sync(wearer);
        }
    }

    public static boolean spent(ItemStack filter) {
        return filter.isDamageableItem() && filter.getDamageValue() >= filter.getMaxDamage();
    }

    @Nullable
    private static BackpackContainer mask(LivingEntity wearer) {
        if (!(wearer instanceof Player p) || !BackpackSystem.active() || WornGear.MASK.source(p).isEmpty()) {
            return null;
        }
        return WornGear.MASK.container(p);
    }
}
