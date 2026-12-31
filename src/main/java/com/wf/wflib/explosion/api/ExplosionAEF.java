package com.wf.wflib.explosion.api;

import com.wf.wflib.core.api.Turn;
import com.wf.wflib.core.api.Ground;
import com.wf.wflib.explosion.standard.*;
import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.explosion.debug.ExplosionTrace;
import com.wf.wflib.recon.api.SeismicEvents;
import com.wf.wflib.round.api.Rounds;
import it.unimi.dsi.fastutil.objects.Object2FloatMap;
import it.unimi.dsi.fastutil.objects.Object2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;

/**
 * A composable replacement for {@link net.minecraft.world.level.Explosion}: the core of the Advanced Explosion
 * Framework (AEF), ported from HBM's "Vanilla New Technology" (VNT) explosion.
 */
public class ExplosionAEF {

    public final Level level;
    public final double posX;
    public final double posY;
    public final double posZ;
    public final float size;
    /** The entity that caused the blast, or {@code null} for an unattributed/world explosion. */
    public final Entity exploder;
    /** A throwaway vanilla {@link Explosion} carrying this blast's parameters. */
    public final Explosion compat;
    // One of each gameplay strategy is enough; chain-load via a wrapper if you ever need to combine them.
    private IBlockAllocator blockAllocator;
    private IEntityProcessor entityProcessor;
    private IBlockProcessor blockProcessor;
    private IPlayerProcessor playerProcessor;
    // SFX are deliberately plural and granular (bang, smoke, flash, ...) so they can be mixed per blast.
    private IExplosionSFX[] sfx;
    private boolean bypassClaims = false;
    private UUID igniterFaction = null;
    @Nullable
    private BlastPayload payload;
    @Nullable
    private Vec3 jetAxis;
    /** Unbroken rim -> max spent fraction over rays. */
    private final Object2FloatOpenHashMap<BlockPos> chips = new Object2FloatOpenHashMap<>();

    private static final ThreadLocal<ExplosionAEF> RUNNING = new ThreadLocal<>();

    public ExplosionAEF(Level level, double x, double y, double z, float size) {
        this(level, x, y, z, size, null);
    }

    /** Convenience: detonate at the centre of a block. */
    public ExplosionAEF(Level level, BlockPos pos, float size) {
        this(level, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, size, null);
    }

    public ExplosionAEF(Level level, double x, double y, double z, float size, Entity exploder) {
        this.level = level;
        this.posX = x;
        this.posY = y;
        this.posZ = z;
        this.size = size;
        this.exploder = exploder;
        this.compat = new Explosion(level, exploder, x, y, z, size, false, Explosion.BlockInteraction.DESTROY);
    }

    /** The blast whose {@link #compat} this is, while its pipeline runs; null = vanilla or finished. */
    @Nullable
    public static ExplosionAEF running(Explosion compat) {
        ExplosionAEF current = RUNNING.get();
        return current != null && current.compat == compat ? current : null;
    }

    /** Explicit payload, else the size-only synthesis: one {@code blast} component from {@link #size}. */
    public BlastPayload payload() {
        if (payload == null) {
            payload = BlastPayload.ofSize(size);
        }
        return payload;
    }

    /** {@code null} => {@link #payload()} synthesises. */
    public ExplosionAEF payload(@Nullable BlastPayload payload) {
        this.payload = payload;
        return this;
    }

    /** Jet axis of a shaped charge ({@link #makeShapedCharge}); {@code null} otherwise. */
    @Nullable
    public Vec3 jetAxis() {
        return jetAxis;
    }

    /** Whether the entity stage's blast shape (a shaped charge's cone) reaches {@code point}. */
    public boolean inBlastShape(Vec3 point) {
        return !(entityProcessor instanceof EntityProcessorCross cross)
                || cross.withinShape(this, point.x, point.y, point.z, posX, posY, posZ);
    }

    public void explode() {
        ExplosionAEF outer = RUNNING.get();
        RUNNING.set(this);
        try {
            run();
        } finally {
            RUNNING.set(outer);
        }
    }

    /** Entity stages on another face, from where the blast is seen there. */
    private void beyond(Turn turn) {
        ExplosionAEF seen = new ExplosionAEF(level, turn.x(posX, posZ), posY, turn.z(posX, posZ), size, exploder);
        seen.igniterFaction = igniterFaction;
        seen.payload = payload();
        seen.jetAxis = jetAxis == null ? null : turn.direction(jetAxis);
        seen.entityProcessor = entityProcessor.turned(turn);
        RUNNING.set(seen);
        try {
            playerProcessor.process(seen, level, seen.posX, seen.posY, seen.posZ,
                    seen.entityProcessor.process(seen, level, seen.posX, seen.posY, seen.posZ, size));
        } finally {
            RUNNING.set(this);
        }
    }

    private void run() {
        if (level instanceof ServerLevel serverLevel) {
            SeismicEvents.report(serverLevel, posX, posY, posZ, size);
        }

        ExplosionTrace.begin(new Vec3(posX, posY, posZ), size,
                level.getGameTime());

        boolean processBlocks = blockAllocator != null && blockProcessor != null;
        boolean processEntities = entityProcessor != null && playerProcessor != null;

        Set<BlockPos> affectedBlocks = null;
        Map<Player, Vec3> affectedPlayers = null;

        // 1: gather block targets before anything is mutated (allocator reads block states).
        if (processBlocks) {
            affectedBlocks = blockAllocator.allocate(this, level, posX, posY, posZ, size);
            chips.keySet().removeAll(affectedBlocks);
        }

        if (processBlocks && !this.bypassClaims) {
            WarforgeCompat.filterClaimProtected(level, this.igniterFaction, affectedBlocks);
            WarforgeCompat.filterClaimProtected(level, this.igniterFaction, chips.keySet());
        }

        // 2: destroy blocks before entity exposure is computed, so entity LOS/knockback sees the
        // post-blast level, not blocks the blast itself is in the middle of removing.
        if (processBlocks) blockProcessor.process(this, level, posX, posY, posZ, affectedBlocks);
        if (processBlocks && level instanceof ServerLevel server) {
            for (Object2FloatMap.Entry<BlockPos> chip : chips.object2FloatEntrySet()) {
                Rounds.blastBlock(server, chip.getKey(), chip.getFloatValue(), exploder);
            }
        }

        // 3 + 4: entity damage, now against the already-breached level.
        if (processEntities) affectedPlayers = entityProcessor.process(this, level, posX, posY, posZ, size);
        if (processEntities) playerProcessor.process(this, level, posX, posY, posZ, affectedPlayers);
        if (processEntities) {
            for (Turn turn : Ground.of(level).within(posX, posZ, entityProcessor.blastRadius(this, size) + 1.0)) {
                if (!turn.isNone()) {
                    beyond(turn);
                }
            }
        }

        if (processBlocks) compat.getToBlow().addAll(affectedBlocks);

        ExplosionTrace.end();

        // 5: sound and particles.
        if (sfx != null) {
            for (IExplosionSFX fx : sfx) {
                fx.doEffect(this, level, posX, posY, posZ, size);
            }
        }
    }

    /** Allocator: ray died in unbroken {@code pos}, {@code fraction} of a break. */
    public void chip(BlockPos pos, float fraction) {
        chips.mergeFloat(pos.immutable(), fraction, Math::max);
    }

    public ExplosionAEF setBlockAllocator(IBlockAllocator blockAllocator) {
        this.blockAllocator = blockAllocator;
        return this;
    }

    public ExplosionAEF setEntityProcessor(IEntityProcessor entityProcessor) {
        this.entityProcessor = entityProcessor;
        return this;
    }

    public ExplosionAEF setBlockProcessor(IBlockProcessor blockProcessor) {
        this.blockProcessor = blockProcessor;
        return this;
    }

    public ExplosionAEF setPlayerProcessor(IPlayerProcessor playerProcessor) {
        this.playerProcessor = playerProcessor;
        return this;
    }

    public ExplosionAEF setSFX(IExplosionSFX... sfx) {
        this.sfx = sfx;
        return this;
    }

    /** True: blast ignores WarForge land claims, destroys protected blocks anyway. */
    public ExplosionAEF bypassClaims(boolean bypassClaims) {
        this.bypassClaims = bypassClaims;
        return this;
    }

    /**
     * Attribute this blast to a WarForge faction (typically a missile's {@code teamId}) so claim filtering is
     * evaluated from that faction's perspective: it may breach a claim it is actively besieging and is stopped by
     * claims it may not touch.
     */
    public ExplosionAEF igniterFaction(UUID igniterFaction) {
        this.igniterFaction = igniterFaction;
        return this;
    }

    @Nullable
    public UUID igniterFaction() {
        return this.igniterFaction;
    }

    public ExplosionAEF makeStandard() {
        this.setBlockAllocator(new BlockAllocatorStandard());
        this.setBlockProcessor(new BlockProcessorStandard());
        this.setEntityProcessor(new EntityProcessorCross());
        this.setPlayerProcessor(new PlayerProcessorStandard());
        this.setSFX(new ExplosionEffectLarge());
        return this;
    }

    /**
     * A directional shaped charge (Munroe / HEAT): a narrow forward cone about {@code direction} whose on-axis jet
     * drills deep while the cone mouth blows a shallow crater.
     *
     * @param direction the jet axis
     * @param halfAngleDeg cone half-angle in degrees (tighter = deeper, narrower)
     * @param jetPower on-axis power multiplier applied to {@link #size}: the penetration knob (&gt; 1 punches
     *      through blocks a same-size sphere couldn't)
     */
    public ExplosionAEF makeShapedCharge(Vec3 direction, float halfAngleDeg, float jetPower) {
        this.jetAxis = direction == null || direction.lengthSqr() < 1.0e-8 ? new Vec3(0, -1, 0) : direction.normalize();
        this.setBlockAllocator(new BlockAllocatorShapedCharge(direction, halfAngleDeg, jetPower));
        this.setBlockProcessor(new BlockProcessorStandard().setNoDrop());
        this.setEntityProcessor(new EntityProcessorCone(direction, halfAngleDeg));
        this.setPlayerProcessor(new PlayerProcessorStandard());
        this.setSFX(new ExplosionEffectStandard());
        return this;
    }

    /** Shaped charge with sensible defaults (see {@link BlockAllocatorShapedCharge}: a ~22° cone, 4x jet). */
    public ExplosionAEF makeShapedCharge(Vec3 direction) {
        return makeShapedCharge(direction, BlockAllocatorShapedCharge.DEFAULT_HALF_ANGLE_DEG,
                BlockAllocatorShapedCharge.DEFAULT_JET_POWER);
    }

    public ExplosionAEF makeAmat() {
        this.setBlockAllocator(new BlockAllocatorStandard(this.size < 15 ? 16 : 32));
        this.setBlockProcessor(new BlockProcessorStandard().setNoDrop());
        this.setEntityProcessor(new EntityProcessorCross()
                .withRangeMod(2F)
                .withDamageMod(new CustomDamageHandlerAmat(50F)));
        this.setPlayerProcessor(new PlayerProcessorStandard());
        this.setSFX(new ExplosionEffectAmat());
        return this;
    }
}
