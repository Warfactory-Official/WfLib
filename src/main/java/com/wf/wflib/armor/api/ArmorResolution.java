package com.wf.wflib.armor.api;

import com.wf.ahf.part.HitboxPart;
import com.wf.wflib.core.api.Hook;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.damage.api.Core;
import com.wf.wflib.damage.api.StrikeContext;
import com.wf.wflib.damage.api.DamageResistanceHandler;
import com.wf.wflib.damage.api.ThreatKind;
import com.wf.wflib.round.api.RoundDamageSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import com.wf.wflib.armor.ArmorConfig;
import com.wf.wflib.armor.ArmorProjection;
import com.wf.wflib.armor.ArmorResolver;
import com.wf.wflib.armor.api.exo.ExoParts;
import java.util.Locale;

/**
 * The front door. One reduction step, one owner: everything that wants to know what armour did to a
 * hit asks here, and nothing else reduces damage.
 *
 * <p>Two doors: a caller that knows the limb asks about one slot ({@link #resolveSlot}); a mob has no limb
 * model, so the whole-entity door weights every worn piece by how much of a body it covers.
 */
public final class ArmorResolution {

    /** The slots armour is worn on, and how much of a body each one is in front of. Sums to 1. */
    public static final EquipmentSlot[] SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final double[] COVERAGE = {0.15D, 0.40D, 0.30D, 0.15D};
    /** Carrier: torso share of {@link EquipmentSlot#CHEST}'s coverage (arms not behind it). */
    private static final double CARRIER_COVERAGE = 0.25D;

    /** Innate DT/DR is a handful of distinct values per mob, so the specs behind them are cached. */
    private static final Map<InnateKey, ArmorSpec> INNATE = new ConcurrentHashMap<>();

    /**
     * Set => something else resolves armour for players, per limb: this system's damage handler leaves them alone
     * and that something calls {@link #resolveSlot}. Both reducing one hit is the failure the single door removes.
     */
    public static final Hook<Boolean> PLAYER_RESOLUTION = Hook.of("armor.player_resolution", false);

    /** Bodies another mod resolves armour and HP for besides the {@link #PLAYER_RESOLUTION} players; {@link #resolutionClaimed}. */
    public static final OrderedRegistry<Predicate<? super LivingEntity>> BODY_CLAIMS =
            OrderedRegistry.create("armor", "armor body claims");

    private ArmorResolution() {
    }

    /** Someone else resolves armour and HP for {@code entity}: this mod's handler and headshot factor skip it. */
    public static boolean resolutionClaimed(LivingEntity entity) {
        if (entity instanceof Player && PLAYER_RESOLUTION.get()) {
            return true;
        }
        for (Predicate<? super LivingEntity> p : BODY_CLAIMS.values()) {
            if (p.test(entity)) {
                return true;
            }
        }
        return false;
    }

    /** Slot in front of an AHF part. */
    public static EquipmentSlot slotFor(HitboxPart part) {
        return switch (part) {
            case HEAD -> EquipmentSlot.HEAD;
            case TORSO, LEFT_ARM, RIGHT_ARM -> EquipmentSlot.CHEST;
            case LEFT_LEG, RIGHT_LEG -> EquipmentSlot.LEGS;
        };
    }

    /** How much of a body this slot is in front of, for the whole-entity door. */
    public static double coverage(EquipmentSlot slot) {
        for (int i = 0; i < SLOTS.length; i++) {
            if (SLOTS[i] == slot) {
                return COVERAGE[i];
            }
        }
        return 0.0D;
    }

    // --- the doors ----------------------------------------------------------------------------

    /**
     * The per-limb door: the caller already knows where the hit landed, so the piece on that slot is
     * in front of all of it.
     */
    public static ArmorResult resolveSlot(LivingEntity entity, EquipmentSlot slot, DamageSource source,
                                          float amount, boolean applyWear) {
        return resolveSlot(entity, slot, null, source, amount, applyWear);
    }

    /** @param limb lowercase body zone for exo part wear ({@code head torso left_arm ...}); null = unknown */
    public static ArmorResult resolveSlot(LivingEntity entity, EquipmentSlot slot, @Nullable String limb,
                                          DamageSource source, float amount, boolean applyWear) {
        ProtectionType type = ArmorProjection.typeFor(source);
        if (type == null) {
            return ArmorResult.untouched(ProtectionType.IMPACT, amount);
        }
        List<WornArmor> worn = new ArrayList<>(2);
        WornArmor carrier = slot == EquipmentSlot.CHEST && (limb == null || limb.equals("torso"))
                ? ArmorStacks.carrier(entity, 1.0D) : null;
        if (carrier != null) {
            worn.add(carrier);
        }
        WornArmor piece = ArmorStacks.worn(entity, ArmorStacks.coveringSlot(entity, slot), 1.0D);
        if (piece != null) {
            worn.add(piece);
        }
        return resolve(entity, type, amount, worn, source, applyWear, limb);
    }

    /**
     * The whole-entity door: nobody knows where it landed, so every piece is worth its share of a body.
     */
    public static ArmorResult resolveWhole(LivingEntity entity, DamageSource source, float amount,
                                           boolean applyWear) {
        ProtectionType type = ArmorProjection.typeFor(source);
        if (type == null) {
            return ArmorResult.untouched(ProtectionType.IMPACT, amount);
        }
        return resolveWhole(entity, source, type, amount, applyWear);
    }

    /** As above, for a caller that has already projected the source and would rather not do it twice. */
    public static ArmorResult resolveWhole(LivingEntity entity, DamageSource source, ProtectionType type,
                                           float amount, boolean applyWear) {
        List<WornArmor> worn = new ArrayList<>(SLOTS.length + 1);
        WornArmor carrier = ArmorStacks.carrier(entity, CARRIER_COVERAGE);
        if (carrier != null) {
            worn.add(carrier);
        }
        for (int i = 0; i < SLOTS.length; i++) {
            double coverage = 0.0D;
            for (int j = 0; j < SLOTS.length; j++) {
                if (ArmorStacks.coveringSlot(entity, SLOTS[j]) == SLOTS[i]) {
                    coverage += COVERAGE[j];
                }
            }
            WornArmor piece = ArmorStacks.worn(entity, SLOTS[i], coverage);
            if (piece != null) {
                worn.add(piece);
            }
        }
        return resolve(entity, type, amount, worn, source, applyWear);
    }

    /** Another mod's armour piercing for the hit in progress (its own thread context, damage source...). */
    public interface PierceSource {
        float dt(@Nullable DamageSource source);

        float dr(@Nullable DamageSource source);
    }

    /** Highest answer wins, alongside the thread's {@link DamageResistanceHandler#setup} context. */
    public static final OrderedRegistry<PierceSource> PIERCE_SOURCES = OrderedRegistry.create("armor", "pierce sources");

    /** Pierce for {@code source}: a round's own, else the thread's context or {@link #PIERCE_SOURCES}. */
    public static float pierceDT(@Nullable DamageSource source) {
        if (source instanceof RoundDamageSource round) {
            return round.pierceDT();
        }
        float dt = DamageResistanceHandler.currentPierceDT();
        for (PierceSource s : PIERCE_SOURCES.values()) {
            dt = Math.max(dt, s.dt(source));
        }
        return dt;
    }

    /** mm RHA a kinetic round carries at impact; 0 for anything else (ungated). */
    public static float penMm(@Nullable DamageSource source) {
        if (!(source instanceof RoundDamageSource round)) {
            return 0.0F;
        }
        ThreatKind kind = round.threat().kind();
        return kind == ThreatKind.SMALL_ARMS || kind == ThreatKind.KINETIC ? round.threat().penetrationMm() : 0.0F;
    }

    /** Core class of a kinetic round; {@link Core#SOFT} for anything else. */
    public static Core coreOf(@Nullable DamageSource source) {
        return penMm(source) > 0.0F ? ((RoundDamageSource) source).threat().core() : Core.SOFT;
    }

    public static float pierceDR(@Nullable DamageSource source) {
        if (source instanceof RoundDamageSource round) {
            return round.pierceDR();
        }
        float dr = DamageResistanceHandler.currentPierceDR();
        for (PierceSource s : PIERCE_SOURCES.values()) {
            dr = Math.max(dr, s.dr(source));
        }
        return dr;
    }

    /**
     * Resolves a hit against a ready-made set of layers, applies the wear, and hands back the whole
     * answer rather than a single float: a number alone cannot tell "the plate stopped it" from
     * "nothing was there", and those are different injuries.
     */
    public static ArmorResult resolve(LivingEntity entity, ProtectionType type, float amount,
                                      List<WornArmor> worn, @Nullable DamageSource source,
                                      boolean applyWear) {
        return resolve(entity, type, amount, worn, source, applyWear, null);
    }

    private static ArmorResult resolve(LivingEntity entity, ProtectionType type, float amount,
                                       List<WornArmor> worn, @Nullable DamageSource source,
                                       boolean applyWear, @Nullable String limb) {
        List<ArmorLayer> layers = new ArrayList<>();
        List<WornArmor> owners = new ArrayList<>();
        List<Integer> within = new ArrayList<>();

        ArmorLayer innate = innateLayer(entity, type, source);
        if (innate != null) {
            layers.add(innate);
            owners.add(null);
            within.add(-1);
        }
        for (WornArmor piece : worn) {
            for (int i = 0; i < piece.layers().size(); i++) {
                layers.add(piece.layers().get(i));
                owners.add(piece);
                within.add(i);
            }
        }
        if (layers.isEmpty()) {
            ArmorResult bare = ArmorResult.untouched(type, amount);
            if (applyWear) {
                ArmorSounds.playHit(entity, worn, layers, bare, source);
            }
            return bare;
        }

        ArmorResult result = ArmorResolver.resolve(layers, type, amount, pierceDT(source), pierceDR(source), penMm(source),
                coreOf(source));
        if (applyWear && !result.wear().isEmpty()) {
            StrikeContext strike = source == null ? null : StrikeContext.of(source);
            applyWear(result, owners, within, strike == null ? 1.0f : strike.threat().wearFactor());
        }
        if (applyWear) {
            ExoParts.hit(entity, worn, limb, result);
            ArmorSounds.playHit(entity, worn, layers, result, source);
        }
        return result;
    }

    /** Spends the wear the resolver attributed, x {@code factor} (threat), on the stacks that actually earned it. */
    private static void applyWear(ArmorResult result, List<WornArmor> owners, List<Integer> within, float factor) {
        List<WornArmor> dirty = null;
        for (ArmorResult.LayerWear entry : result.wear()) {
            WornArmor owner = owners.get(entry.index());
            if (owner == null) {
                // The entity's own hide. Nothing to write it to, and nothing that wears out.
                continue;
            }
            int slotIndex = within.get(entry.index());
            ItemStack stack = owner.stackFor(slotIndex);
            int points = factor == 1.0f ? entry.points() : (int) Math.ceil(entry.points() * (double) factor);
            if (ArmorStacks.wear(stack, points) > 0 && (owner.layerToInsert()[slotIndex] >= 0
                    || owner.carrierOwner() != null)) {
                if (dirty == null) {
                    dirty = new ArrayList<>(2);
                }
                if (!dirty.contains(owner)) {
                    dirty.add(owner);
                }
            }
        }
        if (dirty != null) {
            // Inserts are copies, so a worn insert is only real once the whole component is rebuilt.
            dirty.forEach(WornArmor::writeBack);
        }
    }

    /** What material would answer this hit; null if nothing can. */
    @Nullable
    public static ProtectionType typeFor(DamageSource source) {
        return ArmorProjection.typeFor(source);
    }

    // --- the damage event ---------------------------------------------------------------------

    /**
     * Resolves the hit and writes the result back onto the event. Called at {@code HIGH} priority, so
     * anything reading {@code getAmount()} at {@code NORMAL} reads what actually reached the body.
     */
    public static void onIncomingDamage(LivingIncomingDamageEvent event) {
        LivingEntity entity = event.getEntity();
        if (entity.level().isClientSide) {
            return;
        }
        if (!(entity instanceof Player) && !ArmorConfig.get().mobArmor() || resolutionClaimed(entity)) {
            return;
        }
        applyToEvent(event);
    }

    /**
     * The same resolution, with no question of who owns the entity.
     *
     * <p>For the {@link #PLAYER_RESOLUTION} owner: a claim makes it responsible for <em>every</em> hit on a
     * player, including the ones its own model declines to look at.
     */
    public static void applyToEvent(LivingIncomingDamageEvent event) {
        if (event.getEntity().level().isClientSide) {
            return;
        }
        LivingEntity entity = event.getEntity();
        float amount = event.getAmount();
        if (amount <= 0.0F) {
            return;
        }
        ProtectionType type = ArmorProjection.typeFor(event.getSource());
        if (type == null) {
            return;
        }
        if (type.takesExposure()) {
            // Taking fire or chemical damage is the cheapest reliable hint that an entity is standing
            // in something. Nothing pushes contact for a burning mob, and polling every entity in the
            // world every interval to find the few that are alight would be the wrong way round.
            ArmorExposure.track(entity);
        }

        StrikeContext strike = StrikeContext.of(event.getSource());
        List<HitboxPart> parts = strike == null ? null : strike.parts();
        ArmorResult result = parts == null ? resolveWhole(entity, event.getSource(), type, amount, true)
                : resolveSlot(entity, slotFor(parts.get(0)), parts.get(0).name().toLowerCase(Locale.ROOT),
                event.getSource(), amount, true);
        if (result.absorbed() <= 0.0D) {
            return;
        }
        if (result.reaching() <= 0.0D) {
            // Cancelled rather than zeroed on purpose. A zero-damage hit still opens the invulnerability
            // window, so armour that stopped a shot would also be protecting the target from the next
            // one, and a stopped burst would arrive as a single hit. The buckshot-wears-the-plate
            // arithmetic depends on every pellet being counted.
            event.setCanceled(true);
            return;
        }
        event.setAmount((float) result.reaching());
    }

    // --- exposure -----------------------------------------------------------------------------

    /**
     * Charges a splash: a flat share of maximum condition, taken at once, across everything worn.
     *
     * @return condition points spent
     */
    public static int acute(LivingEntity entity, ProtectionType type, double fraction) {
        if (fraction <= 0.0D || !type.takesExposure()) {
            return 0;
        }
        int spent = 0;
        List<WornArmor> pieces = new ArrayList<>(SLOTS.length + 1);
        pieces.add(ArmorStacks.carrier(entity, 1.0D));
        for (EquipmentSlot slot : SLOTS) {
            pieces.add(ArmorStacks.worn(entity, slot, 1.0D));
        }
        for (WornArmor piece : pieces) {
            if (piece == null) {
                continue;
            }
            boolean insertsChanged = false;
            for (int i = 0; i < piece.layers().size(); i++) {
                int points = ArmorResolver.acuteWear(piece.layers().get(i), type, fraction);
                if (points <= 0) {
                    continue;
                }
                int done = ArmorStacks.wear(piece.stackFor(i), points);
                spent += done;
                insertsChanged |= done > 0 && (piece.layerToInsert()[i] >= 0 || piece.carrierOwner() != null);
            }
            if (insertsChanged) {
                piece.writeBack();
            }
        }
        return spent;
    }

    // --- innate resistance --------------------------------------------------------------------

    /**
     * The entity's own hide as a layer, so a glyphid's chitin and a player's plate go through exactly
     * the same arithmetic. It never wears: there is no stack to write it to, and armour you are made
     * of does not come off.
     */
    @Nullable
    private static ArmorLayer innateLayer(LivingEntity entity, ProtectionType type,
                                          @Nullable DamageSource source) {
        float[] dtdr = DamageResistanceHandler.getInnateDTDR(entity, legacyCategory(type), source);
        if (dtdr[0] <= 0.0F && dtdr[1] <= 0.0F) {
            return null;
        }
        // Quantised so a mob whose resistance varies continuously cannot grow the cache without bound.
        InnateKey key = new InnateKey(type, Math.round(dtdr[0] * 16.0F), Math.round(dtdr[1] * 256.0F));
        ArmorSpec spec = INNATE.computeIfAbsent(key, k -> ArmorSpec.builder("innate/" + k.type(), 1)
                .wornFloor(1.0D)
                .row(k.type(), k.dtQ() / 16.0D, k.drQ() / 256.0D, 0.0D, 0.0D)
                .build());
        return ArmorLayer.pristine(spec);
    }

    /**
     * The protection axis projected back onto {@link DamageResistanceHandler}'s five older categories,
     * which is what innate profiles and {@code DynamicResistance} are still authored against. Lossy by
     * construction and that is fine: the older set was always a protection-axis set.
     */
    private static String legacyCategory(ProtectionType type) {
        ProtectionType root = type;
        while (root.parent() != null) {
            root = root.parent();
        }
        if (root == ProtectionType.KINETIC || root == ProtectionType.SHARP || root == ProtectionType.IMPACT) {
            return DamageResistanceHandler.CATEGORY_PHYSICAL;
        }
        if (root == ProtectionType.BLAST) {
            return DamageResistanceHandler.CATEGORY_EXPLOSION;
        }
        if (root == ProtectionType.THERMAL) {
            return DamageResistanceHandler.CATEGORY_FIRE;
        }
        if (root == ProtectionType.ELECTRIC) {
            return DamageResistanceHandler.CATEGORY_ENERGY;
        }
        return DamageResistanceHandler.CATEGORY_OTHER;
    }

    private record InnateKey(ProtectionType type, int dtQ, int drQ) {
    }
}
