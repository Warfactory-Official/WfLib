package com.wf.wflib.armor.api.shield;

import com.wf.ahf.hit.AhfHitSource;
import com.wf.ahf.lagcomp.EntityHistory;
import com.wf.wflib.core.api.HitRouter;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.damage.api.BodyImpulses;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.living.LivingEquipmentChangeEvent;
import net.neoforged.neoforge.event.entity.living.LivingShieldBlockEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/** Held {@link ShieldItem}s as plates in the world, live and as broadcast ({@link EntityHistory} keys). */
public final class Shields {
    /** Any true => the shield is slung: no plate, not drawn, cannot be raised. */
    public static final OrderedRegistry<Predicate<LivingEntity>> STOWED = OrderedRegistry.create("stowed shields");
    /** Use ticks before the plate counts as up. */
    public static final int RAISE_TICKS = 3;
    private static final int DEPTH = 40;
    /** Farthest plate point from the feet. */
    private static final double REACH = 2.5;

    private static final Map<ServerLevel, Map<LivingEntity, Track>> HOLDERS = new ConcurrentHashMap<>();

    private static final class Track {
        final long[] keys = new long[DEPTH];
        final ShieldPlate.Frame[] frames = new ShieldPlate.Frame[DEPTH];

        Track() {
            Arrays.fill(keys, -1);
        }
    }

    /** @param cost mm steel-eq in the round's way */
    public record Struck(LivingEntity holder, ItemStack stack, Vec3 at, double cost) {
    }

    private Shields() {
    }

    /** Off hand first; empty = none held. */
    public static ItemStack held(LivingEntity e) {
        return e.getOffhandItem().getItem() instanceof ShieldItem ? e.getOffhandItem()
                : e.getMainHandItem().getItem() instanceof ShieldItem ? e.getMainHandItem() : ItemStack.EMPTY;
    }

    public static boolean stowed(LivingEntity e) {
        if (e.isPassenger() || e.getPose() != Pose.STANDING && e.getPose() != Pose.CROUCHING) {
            return true;
        }
        for (Predicate<LivingEntity> p : STOWED.values()) {
            if (p.test(e)) {
                return true;
            }
        }
        return false;
    }

    public static boolean raised(LivingEntity e) {
        return e.isUsingItem() && e.getUseItem().getItem() instanceof ShieldItem && !stowed(e);
    }

    /** -1 = on the left arm. */
    public static int side(LivingEntity e) {
        boolean off = e.getOffhandItem().getItem() instanceof ShieldItem;
        return (e.getMainArm() == HumanoidArm.RIGHT) == off ? -1 : 1;
    }

    /** Null = no shield, or slung. */
    @Nullable
    public static ShieldPlate.Frame frame(LivingEntity e) {
        if (!(held(e).getItem() instanceof ShieldItem item) || stowed(e)) {
            return null;
        }
        return raised(e) && e.getTicksUsingItem() >= RAISE_TICKS
                ? ShieldPose.raised(e.position(), e.getEyeHeight(), e.getYHeadRot(), e.getXRot(), item.plate().height(),
                side(e))
                : ShieldPose.lowered(e.position(), e.getEyeHeight(), e.yBodyRot, side(e));
    }

    /**
     * Nearest plate on {@code from -> to}, holders riding {@code shooterRoot} skipped.
     * @param when {@link EntityHistory#broadcastTick} key, else live
     */
    @Nullable
    public static Struck first(Level level, Vec3 from, Vec3 to, long when, @Nullable Entity shooterRoot) {
        Map<LivingEntity, Track> holders = HOLDERS.get(level);
        if (holders == null || holders.isEmpty()) {
            return null;
        }
        Struck best = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (Map.Entry<LivingEntity, Track> h : holders.entrySet()) {
            LivingEntity e = h.getKey();
            ItemStack stack = held(e);
            if (!e.isAlive() || e.isSpectator() || !(stack.getItem() instanceof ShieldItem item)
                    || shooterRoot != null && e.getRootVehicle() == shooterRoot) {
                continue;
            }
            int i = (int) Math.floorMod(when, (long) DEPTH);
            Track t = h.getValue();
            ShieldPlate.Frame f = t.keys[i] == when ? t.frames[i] : near(e, from, to) ? frame(e) : null;
            ShieldPlate.Hit hit = f == null ? null : item.plate().clip(f, from, to);
            if (hit != null && hit.t() < nearest) {
                nearest = hit.t();
                best = new Struck(e, stack, hit.at(), hit.cost());
            }
        }
        return best;
    }

    private static boolean near(LivingEntity e, Vec3 from, Vec3 to) {
        return EntityHistory.segmentHits(e.getBoundingBox(), REACH, from, to);
    }

    /**
     * The plate took a hit: wear {@code absorbedMm}, push, cue; on the holder's owner thread.
     * @param impulse N s left in the shield
     */
    public static void struck(ServerLevel level, Struck s, double absorbedMm, Vec3 impulse) {
        level.playSound(null, s.at.x, s.at.y, s.at.z, SoundEvents.SHIELD_BLOCK, SoundSource.PLAYERS, 1.0F,
                0.75F + level.random.nextFloat() * 0.2F);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.BLACK_CONCRETE.defaultBlockState()),
                s.at.x, s.at.y, s.at.z, 6, 0.03, 0.03, 0.03, 0.05);
        HitRouter.apply(level, s.holder, () -> {
            if (s.holder instanceof ServerPlayer p) {
                BodyImpulses.hit(p, s.at, impulse);
            }
            s.stack.hurtAndBreak(Math.max(1, (int) Math.round(absorbedMm)), s.holder,
                    s.holder.getOffhandItem() == s.stack ? EquipmentSlot.OFFHAND : EquipmentSlot.MAINHAND);
        });
    }

    @SubscribeEvent
    static void onEquip(LivingEquipmentChangeEvent e) {
        if (e.getTo().getItem() instanceof ShieldItem && e.getEntity().level() instanceof ServerLevel level) {
            HOLDERS.computeIfAbsent(level, l -> new ConcurrentHashMap<>())
                    .computeIfAbsent(e.getEntity(), k -> new Track());
        }
    }

    /** After {@link EntityHistory} stamped the tick. */
    @SubscribeEvent(priority = EventPriority.LOW)
    static void onTick(LevelTickEvent.Pre e) {
        if (!(e.getLevel() instanceof ServerLevel level) || !HOLDERS.containsKey(level)) {
            return;
        }
        long key = EntityHistory.broadcastTick(level);
        int i = (int) Math.floorMod(key, (long) DEPTH);
        HOLDERS.get(level).entrySet().removeIf(h -> {
            LivingEntity holder = h.getKey();
            if (holder.isRemoved() || holder.level() != level || held(holder).isEmpty()) {
                return true;
            }
            h.getValue().frames[i] = frame(holder);
            h.getValue().keys[i] = key;
            return false;
        });
    }

    @SubscribeEvent
    static void onUnload(LevelEvent.Unload e) {
        if (e.getLevel() instanceof ServerLevel level) {
            HOLDERS.remove(level);
        }
    }

    /** A round or fragment that got here missed or beat the plate; blast wraps round it. */
    @SubscribeEvent
    static void onBlock(LivingShieldBlockEvent e) {
        if (e.getEntity().getUseItem().getItem() instanceof ShieldItem && (e.getDamageSource() instanceof AhfHitSource
                || e.getDamageSource().is(DamageTypeTags.IS_EXPLOSION) || e.getDamageSource().getDirectEntity() == null)) {
            e.setBlocked(false);
        }
    }
}
