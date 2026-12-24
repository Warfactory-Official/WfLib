package com.wf.wflib.colony.glyphid;

import com.wf.wflib.corpse.api.CorpseEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** A per-level index of everything that is not a monster, which is everything a glyphid might want to bite. */
public final class PreyTracker {

    /**
     * Above this many candidates the level-wide scan stops being cheaper and the caller goes back to the box query.
     */
    public static final int SCAN_LIMIT = 512;

    private static final Map<Level, Set<LivingEntity>> BY_LEVEL = new ConcurrentHashMap<>();

    private static final Map<Level, Set<CorpseEntity>> CORPSES = new ConcurrentHashMap<>();

    private PreyTracker() {
    }

    public static Set<CorpseEntity> corpses(Level level) {
        return CORPSES.getOrDefault(level, Set.of());
    }

    public static Set<LivingEntity> prey(Level level) {
        return BY_LEVEL.getOrDefault(level, Set.of());
    }

    /**
     * @return true when scanning the index is the cheaper way to answer "what is near me".
     */
    public static boolean worthScanning(Level level) {
        return prey(level).size() <= SCAN_LIMIT;
    }

    private static boolean indexed(Object entity) {
        return entity instanceof LivingEntity && !(entity instanceof Monster) && !(entity instanceof CorpseEntity);
    }

    private static <T> void drop(Map<Level, Set<T>> index, Level level, Object entity) {
        Set<T> set = index.get(level);
        if (set != null) {
            set.remove(entity);
            if (set.isEmpty()) {
                index.remove(level);
            }
        }
    }

    @SubscribeEvent
    public static void onJoin(EntityJoinLevelEvent event) {
        if (event.getEntity() instanceof CorpseEntity corpse && !event.getLevel().isClientSide) {
            CORPSES.computeIfAbsent(event.getLevel(), k -> ConcurrentHashMap.newKeySet()).add(corpse);
        }
        if (indexed(event.getEntity()) && !event.getLevel().isClientSide) {
            BY_LEVEL.computeIfAbsent(event.getLevel(), k -> ConcurrentHashMap.newKeySet())
                    .add((LivingEntity) event.getEntity());
        }
    }

    @SubscribeEvent
    public static void onLeave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide) {
            return;
        }
        if (event.getEntity() instanceof CorpseEntity) {
            drop(CORPSES, event.getLevel(), event.getEntity());
        } else if (indexed(event.getEntity())) {
            drop(BY_LEVEL, event.getLevel(), event.getEntity());
        }
    }
}
