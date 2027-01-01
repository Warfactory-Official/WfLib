package com.wf.wflib.armor.api;

import com.wf.wflib.audio.api.AudioCategory;
import com.wf.wflib.audio.api.SoundSpec;
import com.wf.wflib.audio.api.WfAudio;
import com.wf.wflib.platform.ids.Ids;
import com.wf.wflib.platform.world.Levels;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Per-piece cues, played server-side at the wearer. Movement cues come from the outermost of
 * feet, legs, chest, head that defines them; they layer over the vanilla step/jump/fall sound.
 * Event ids need no registration: any id in a loaded {@code sounds.json}.
 */
public record ArmorSounds(Map<Cue, SoundSpec> cues) {

    public static final ArmorSounds NONE = new ArmorSounds(Map.of());

    /** Landings shorter than this stay silent: a jump lands from ~1.25, a stair does not. */
    public static final float MIN_LAND_FALL = 1.0F;

    private static final EquipmentSlot[] MOVEMENT_ORDER = {
            EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD};

    public enum Cue {
        WALK("walk"), JUMP("jump"), LAND("land"),
        /** {@link ArmorOutcome#STOPPED}. */
        HIT_ABSORBED("hitAbsorbed"),
        /** {@link ArmorOutcome#REDUCED} or {@link ArmorOutcome#THROUGH} with armour absorbing part of the hit. */
        HIT_PENETRATED("hitPenetrated");

        public final String key;

        Cue(String key) {
            this.key = key;
        }
    }

    public ArmorSounds {
        cues = cues.isEmpty() ? Map.of() : Map.copyOf(new EnumMap<>(cues));
    }

    public boolean isEmpty() {
        return cues.isEmpty();
    }

    @Nullable
    public SoundSpec get(Cue cue) {
        return cues.get(cue);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static final class Builder {
        private final Map<Cue, SoundSpec> cues = new EnumMap<>(Cue.class);

        public Builder cue(Cue cue, SoundSpec spec) {
            cues.put(cue, spec);
            return this;
        }

        public ArmorSounds build() {
            return new ArmorSounds(cues);
        }
    }

    @Nullable
    private static ArmorSounds of(ItemStack stack) {
        return stack.getItem() instanceof ArmorPieceItem item && !item.preset().sounds().isEmpty()
                ? item.preset().sounds() : null;
    }

    public static void playMovement(LivingEntity wearer, Cue cue) {
        if (!(wearer.level() instanceof ServerLevel level) || wearer.isSilent()) {
            return;
        }
        for (EquipmentSlot slot : MOVEMENT_ORDER) {
            ArmorSounds sounds = of(wearer.getItemBySlot(slot));
            SoundSpec spec = sounds == null ? null : sounds.get(cue);
            if (spec != null) {
                WfAudio.at(level, wearer.position(), AudioCategory.ARMOR, List.of(spec));
                return;
            }
        }
    }

    /** What a struck layer sounds like. */
    enum Struck {
        SOFT, PLATE, CERAMIC, HELMET, PIERCE, FLESH, BLOW;

        final SoundSpec spec = new SoundSpec(Ids.of("wflib", "hit." + name().toLowerCase(Locale.ROOT)), 1, 1, 0.08F, 40, 0);
    }

    /** Backface share from which a layer gives like cloth. */
    private static final double SOFT_BLUNT = 0.15D;
    /** Worn-out protection up to which a rigid layer is one that shatters. */
    private static final double BRITTLE_FLOOR = 0.15D;
    private static final int HIT_GAP = 2;
    private static final Map<LivingEntity, Long> LAST_HIT = Collections.synchronizedMap(new WeakHashMap<>());

    /** The layer that wore most is the one heard. */
    static Struck struck(List<ArmorLayer> layers, ArmorResult result, boolean head) {
        if (head) {
            return Struck.HELMET;
        }
        ArmorSpec spec = result.wear().stream().max(Comparator.comparingInt(ArmorResult.LayerWear::points))
                .map(w -> layers.get(w.index()).spec()).orElse(layers.get(0).spec());
        if (spec.row(result.type()).blunt() >= SOFT_BLUNT) {
            return Struck.SOFT;
        }
        return spec.wornFloor() <= BRITTLE_FLOOR ? Struck.CERAMIC : Struck.PLATE;
    }

    /** Armour: the first garment's own cue, else its material; then the body, on players only: mobs have voices. */
    static void playHit(LivingEntity wearer, List<WornArmor> garments, List<ArmorLayer> layers, ArmorResult result,
                        @Nullable DamageSource source) {
        if (!(wearer.level() instanceof ServerLevel level) || wearer.isSilent()) {
            return;
        }
        boolean round = result.type() == ProtectionType.KINETIC;
        boolean blow = !round && source != null && source.getDirectEntity() != null
                && (result.type() == ProtectionType.SHARP || result.type() == ProtectionType.IMPACT);
        boolean player = wearer instanceof Player && (round || blow);
        List<SoundSpec> out = new ArrayList<>(2);
        if (result.absorbed() > 0.0D) {
            SoundSpec own = null;
            Cue cue = result.stopped() ? Cue.HIT_ABSORBED : Cue.HIT_PENETRATED;
            for (WornArmor piece : garments) {
                ArmorSounds sounds = of(piece.garment());
                own = sounds == null ? null : sounds.get(cue);
                if (own != null) {
                    break;
                }
            }
            if (own != null) {
                out.add(own);
            } else if (player && !garments.isEmpty()) {
                out.add((result.stopped() ? struck(layers, result, garments.get(0).slot() == EquipmentSlot.HEAD)
                        : Struck.PIERCE).spec);
            }
        }
        if (player && result.through() > 0.0D) {
            out.add((round ? Struck.FLESH : Struck.BLOW).spec);
        }
        long now = Levels.time(level);
        if (out.isEmpty() || now - LAST_HIT.getOrDefault(wearer, now - HIT_GAP) < HIT_GAP) {
            return;
        }
        LAST_HIT.put(wearer, now);
        WfAudio.at(level, wearer.position().add(0, wearer.getBbHeight() * 0.6, 0), AudioCategory.ARMOR, out);
    }
}
