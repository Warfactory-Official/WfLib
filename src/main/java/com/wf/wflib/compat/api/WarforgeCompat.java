package com.wf.wflib.compat.api;

import com.wf.wflib.compat.CompatConfig;
import com.wf.wflib.compat.warforge.WarforgeApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/** Optional WarForge Factions integration entry point. */
public final class WarforgeCompat {

    public static final String MODID = "warforge";

    private static final boolean LOADED = detect();

    /**
     * @return whether WarForge is present.
     */
    private static boolean detect() {
        ModList list = ModList.get();
        return list != null && list.isLoaded(MODID);
    }
    private static volatile boolean territoryProtectionEnabled = true;

    private WarforgeCompat() {
    }

    /** Turn the construction territory gate off entirely, letting drones build anywhere. */
    public static void setTerritoryProtectionEnabled(boolean enabled) {
        territoryProtectionEnabled = enabled;
    }

    public static boolean territoryProtectionEnabled() {
        return territoryProtectionEnabled;
    }

    public static boolean isActive() {
        return LOADED;
    }

    /** Lets WarForge credit kills by unmanned systems to their faction ({@link com.wf.wflib.damage.api.Attribution}). */
    public static void registerKillAttribution() {
        if (LOADED) {
            WarforgeApi.registerKillAttribution();
        }
    }

    public static UUID factionOfPlayer(UUID playerId) {
        if (!LOADED || playerId == null) {
            return null;
        }
        return WarforgeApi.factionOfPlayer(playerId);
    }

    /** The faction's claimed chunks per dimension (packed {@link ChunkPos#toLong}); empty with no WarForge or no faction. */
    public static Map<net.minecraft.resources.ResourceKey<Level>, it.unimi.dsi.fastutil.longs.LongSet> claimedChunks(UUID faction) {
        if (!LOADED || faction == null) {
            return Map.of();
        }
        return WarforgeApi.claimedChunks(faction);
    }

    public static UUID factionClaiming(Level level, BlockPos pos) {
        if (!LOADED || level == null || pos == null) {
            return null;
        }
        return WarforgeApi.factionClaiming(level, pos);
    }

    /**
     * @return whether {@code faction} may have drones change blocks at {@code pos}.
     */
    public static TerritoryVerdict buildVerdict(Level level, UUID faction, BlockPos pos) {
        return verdict(level, faction, pos, ClaimAction.PLACEMENT, CompatConfig.excavationsRespectClaims());
    }

    /** {@link #buildVerdict} for digging: the claim's terraform rule applies. */
    public static TerritoryVerdict excavationVerdict(Level level, UUID faction, BlockPos pos) {
        return verdict(level, faction, pos, ClaimAction.TERRAFORM, CompatConfig.excavationsRespectClaims());
    }

    private static TerritoryVerdict verdict(Level level, UUID faction, BlockPos pos, ClaimAction kind,
                                            boolean claimRules) {
        if (!LOADED || !territoryProtectionEnabled || level == null || pos == null) {
            return TerritoryVerdict.ALLOWED;
        }
        TerritoryVerdict verdict = WarforgeApi.buildVerdict(level, faction, pos, kind);
        return !claimRules && verdict == TerritoryVerdict.CLAIM_RULES ? TerritoryVerdict.ALLOWED : verdict;
    }

    /**
     * Whether an effect of {@code kind} may alter {@code chunk}.
     *
     * @param respect the config switch for this effect; off => always true
     */
    public static boolean mayAlter(Level level, ChunkPos chunk, UUID player, UUID faction, ClaimAction kind,
                                   boolean respect) {
        return !respect || !LOADED || level == null || chunk == null
                || WarforgeApi.mayAlter(level, chunk, player, faction, kind);
    }

    /**
     * Who owns each of these chunks, in one pass.
     *
     * @return claimed chunks only, and an empty map with no WarForge: nothing is claimed when there is
     *         no claim system
     */
    public static Map<ChunkPos, UUID> ownersAlong(Level level, Collection<ChunkPos> chunks) {
        if (!LOADED || level == null || chunks == null || chunks.isEmpty()) {
            return Map.of();
        }
        return WarforgeApi.ownersAlong(level, chunks);
    }

    /**
     * Whether this player may place this block in this chunk.
     *
     * <p>Open with no WarForge, and open when claim protection has been switched off, so a route check
     * agrees with what the game would actually do rather than with a rule nothing is enforcing.</p>
     */
    public static boolean mayPlaceAt(Level level, UUID playerId, ChunkPos chunk, Block block) {
        if (!LOADED || !CompatConfig.explosionsRespectClaims() || level == null || playerId == null || chunk == null) {
            return true;
        }
        return WarforgeApi.mayPlaceAt(level, playerId, chunk, block);
    }

    /**
     * A faction's chosen colour as 0xRRGGBB.
     *
     * @return {@code fallback} with no WarForge, no faction, or no such faction. A caller drawing
     *         something always gets a colour and never has to branch.
     */
    public static int factionColour(UUID factionId, int fallback) {
        if (!LOADED || factionId == null) {
            return fallback;
        }
        return WarforgeApi.factionColour(factionId, fallback);
    }

    /** A faction's display name, or null when there is none to give. */
    public static String factionName(UUID factionId) {
        if (!LOADED || factionId == null) {
            return null;
        }
        return WarforgeApi.factionName(factionId);
    }

    /** WarForge id of the flag a faction flies; "" => no WarForge, faction gone, or none chosen. Server. */
    public static String factionFlag(UUID factionId) {
        return LOADED && factionId != null ? WarforgeApi.factionFlag(factionId) : "";
    }

    /** Flags limited to the own faction's and taken ones; off without WarForge. */
    public static boolean factionFlagsOnly() {
        return LOADED && CompatConfig.factionFlagsOnly();
    }

    /** Allied or the same faction. Stricter than {@link #areFactionsFriendly}, which a truce satisfies. */
    public static boolean areFactionsAllied(UUID a, UUID b) {
        if (!CompatConfig.factionFriendOrFoe() || a == null || b == null) {
            return false;
        }
        return a.equals(b) || LOADED && WarforgeApi.areFactionsAllied(a, b);
    }

    /**
     * Whether a player may be shown something owned by a faction.
     *
     * <p><b>Open when WarForge is absent.</b> With no faction system there is nothing to hide behind
     * and nobody to hide from, and a closed default would make anything gated on this invisible to
     * everyone in a pack without WarForge, which reads as the feature being broken.</p>
     */
    public static boolean maySeeFactionContent(UUID playerId, UUID ownerFaction) {
        if (!LOADED || !CompatConfig.factionFriendOrFoe()) {
            return true;
        }
        if (ownerFaction == null) {
            return false;
        }
        return WarforgeApi.maySeeFactionContent(playerId, ownerFaction);
    }

    /** Same side (any owner source, WarForge or not), allied or truced. */
    public static boolean areFactionsFriendly(UUID a, UUID b) {
        if (!CompatConfig.factionFriendOrFoe() || a == null || b == null) {
            return false;
        }
        return a.equals(b) || LOADED && WarforgeApi.areFactionsFriendly(a, b);
    }

    /** Claim rules for explosions, as {@code player} (null => outsider). */
    public static boolean claimProtected(Level level, UUID player, BlockPos pos) {
        return CompatConfig.explosionsRespectClaims() && LOADED && WarforgeApi.claimProtected(level, player, pos);
    }

    public static void filterClaimProtected(Level level, UUID igniterFaction, Collection<BlockPos> positions) {
        if (!CompatConfig.explosionsRespectClaims() || !LOADED || level == null || positions == null || positions.isEmpty()) {
            return;
        }
        WarforgeApi.filterClaimProtected(level, igniterFaction, positions);
    }
}
