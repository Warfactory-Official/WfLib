package com.wf.wflib.artifact.api;

import com.wf.wflib.armor.api.ArmorResolution;
import com.wf.wflib.armor.api.ProtectionType;
import com.wf.wflib.armor.api.module.ModuleSlots;
import com.wf.wflib.core.api.Hook;
import com.wf.wflib.core.api.OrderedRegistry;
import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.hazard.api.LivingHazardProps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import org.jetbrains.annotations.Nullable;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.SlotResult;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Function;
import com.wf.wflib.platform.ids.Ids;

/**
 * Worn modules at work: Curios {@code artifact} slots and armour pieces' module slots ({@link ModuleSlots}), plus
 * {@link #SOURCES}. Hits scaled by {@code 1 - immunity} per module (GAMMA stacking), health / stamina / wounds / rads /
 * food over time, psy and radiation shields.
 */
public final class Modules {
    /** Armour module slot kind taking any artefact ({@link ArtifactItem}). */
    public static final ResourceLocation ARTIFACT_SLOT = Ids.of("wflib", "artifact");
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET};

    /**
     * How worn modules give health back (or, negative, drain it). A health mod that clamps vanilla healing
     * replaces it with its own, as it claims armour ({@code ArmorResolution.PLAYER_RESOLUTION}).
     */
    public static final Hook<BiConsumer<ServerPlayer, Float>> HEALER = Hook.of("module healer", (player, hp) -> {
        if (hp > 0.0F) {
            player.heal(hp);
        } else if (hp < 0.0F) {
            player.hurt(player.damageSources().starve(), -hp);
        }
    });

    /**
     * How worn modules close wounds (negative: open them): called once a second with their summed bleeding rate per
     * real second. A mod with wounds claims it; without one there is nothing to close.
     */
    public static final Hook<BiConsumer<ServerPlayer, Float>> CLOTTER = Hook.of("module clotter", (player, rate) -> {
    });

    /** Foreign items as modules: first non-null answer. */
    public static final OrderedRegistry<Function<ItemStack, Module>> ADAPTERS =
            OrderedRegistry.create("artifact", "module adapters");

    /** Further worn module stacks of an entity (beyond Curios artefacts and armour module slots). */
    public static final OrderedRegistry<Function<LivingEntity, List<ItemStack>>> SOURCES =
            OrderedRegistry.create("artifact", "module sources");

    private Modules() {
    }

    public static void register() {
        // Before NORMAL: a wound mod turns the hit into wounds there, so the cut must already be in the amount.
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Modules::onIncomingDamage);
        NeoForge.EVENT_BUS.addListener(Modules::onPlayerTick);
        ModuleSlots.FITS.register(ARTIFACT_SLOT, 0,
                (host, kind, module) -> kind.equals(ARTIFACT_SLOT) && module.getItem() instanceof ArtifactItem);
    }

    @Nullable
    public static Module module(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.getItem() instanceof ModuleItem m) {
            return m.module(stack);
        }
        for (Function<ItemStack, Module> a : ADAPTERS.values()) {
            Module m = a.apply(stack);
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    /** Every worn stack that may be a module: Curios artefacts, armour module slots, {@link #SOURCES}. */
    public static List<ItemStack> wornStacks(LivingEntity entity) {
        List<ItemStack> out = new ArrayList<>();
        if (entity instanceof Player p && ModList.get().isLoaded("curios")) {
            out.addAll(Curios.worn(p));
        }
        for (EquipmentSlot slot : ARMOR) {
            out.addAll(ModuleSlots.installed(entity.getItemBySlot(slot)));
        }
        for (Function<LivingEntity, List<ItemStack>> s : SOURCES.values()) {
            out.addAll(s.apply(entity));
        }
        return out;
    }

    public static List<Module> worn(LivingEntity entity) {
        List<ItemStack> stacks = wornStacks(entity);
        if (stacks.isEmpty()) {
            return List.of();
        }
        List<Module> out = new ArrayList<>(stacks.size());
        for (ItemStack s : stacks) {
            Module m = module(s);
            if (m != null) {
                out.add(m);
            }
        }
        return out;
    }

    /**
     * Protection type of a hit for module immunities: the armour classification, except GAMMA's own kind
     * ({@link Artifacts#hit}) for a built-in result or none (falls, unarmed: STALKER strike / wound).
     */
    @Nullable
    public static ProtectionType typeFor(DamageSource source) {
        ProtectionType t = ArmorResolution.typeFor(source);
        if (t != null && t.parent() != null) {
            return t;
        }
        Artifact.Hit hit = Artifacts.hit(source);
        return hit != null && Artifact.TYPES.containsKey(hit) ? Artifact.TYPES.get(hit) : t;
    }

    /** What is left of a hit of {@code type} through {@code worn}: each takes its share in turn; never below 0. */
    public static float damageScale(List<Module> worn, @Nullable ProtectionType type) {
        float scale = 1.0F;
        if (type != null) {
            for (Module m : worn) {
                scale *= 1.0F - m.immunity(type);
            }
        }
        return Math.max(0.0F, scale);
    }

    /**
     * The share of psy (here: stress) the worn modules keep off {@code player}, stacked as GAMMA stacks them;
     * negative makes it worse. A stress mod scales gain by {@code 1 - psyProtection}.
     */
    public static float psyProtection(Player player) {
        float scale = 1.0F;
        for (Module m : worn(player)) {
            scale *= 1.0F - m.psy();
        }
        return 1.0F - Math.max(0.0F, scale);
    }

    private static void onIncomingDamage(LivingIncomingDamageEvent e) {
        if (!(e.getEntity() instanceof Player player) || player.level().isClientSide) {
            return;
        }
        if (Artifacts.hit(e.getSource()) == Artifact.Hit.PSY) {
            e.setAmount(e.getAmount() * (1.0F - psyProtection(player)));
            return;
        }
        float scale = damageScale(worn(player), typeFor(e.getSource()));
        if (scale != 1.0F) {
            e.setAmount(e.getAmount() * scale);
        }
    }

    /** Once a second: health back or drained, wounds closed, radiation dosed or cleared, hunger. */
    private static void onPlayerTick(PlayerTickEvent.Post e) {
        if (!(e.getEntity() instanceof ServerPlayer server) || server.tickCount % 20 != 0 || server.isDeadOrDying()) {
            return;
        }
        float heal = 0.0F;
        float clot = 0.0F;
        float rad = 0.0F;
        float food = 0.0F;
        for (Module m : worn(server)) {
            heal += m.health() * server.getMaxHealth();
            clot += m.bleeding();
            rad += m.radiation();
            food += m.food();
        }
        if (heal != 0.0F) {
            HEALER.get().accept(server, heal);
        }
        if (clot != 0.0F) {
            CLOTTER.get().accept(server, clot);
        }
        if (rad != 0.0F && WFSystems.enabled("hazard")) {
            LivingHazardProps.incrementRadiation(server, rad);
        }
        if (food < 0.0F) {
            server.causeFoodExhaustion(-food * 4.0F);
        }
    }

    /** Server tick a player's shield budget was last refilled on, and what is left of it (RAD). */
    private static final Map<Player, double[]> SHIELD = new WeakHashMap<>();

    /**
     * A radiation dose (RAD) through {@code player}'s worn modules: their {@link Module#radShield} is a budget a
     * second, spent a tick at a time across every dose that tick; a negative one adds its share to the first dose of
     * each tick instead.
     */
    public static double shieldDose(Player player, double dose) {
        if (dose <= 0.0D) {
            return dose;
        }
        List<Module> worn = worn(player);
        if (worn.isEmpty()) {
            return dose;
        }
        long tick = player.level().getGameTime();
        double[] budget = SHIELD.computeIfAbsent(player, p -> new double[] {Long.MIN_VALUE, 0.0D});
        if (budget[0] != tick) {
            budget[0] = tick;
            float sum = 0.0F;
            for (Module m : worn) {
                sum += m.radShield();
            }
            budget[1] = sum / 20.0D;
        }
        double[] out = shield(dose, budget[1]);
        budget[1] = out[1];
        return out[0];
    }

    /** {@code {dose left, budget left}}: a positive budget soaks the dose up; a negative one is added once. */
    static double[] shield(double dose, double budget) {
        if (budget < 0.0D) {
            return new double[] {dose - budget, 0.0D};
        }
        double taken = Math.min(dose, budget);
        return new double[] {dose - taken, budget - taken};
    }

    /** Optional linkage boundary: only this class references Curios. */
    private static final class Curios {
        static List<ItemStack> worn(Player player) {
            return CuriosApi.getCuriosInventory(player)
                    .map(inventory -> inventory.findCurios("artifact").stream()
                            .map(SlotResult::stack).toList())
                    .orElse(List.of());
        }
    }
}
