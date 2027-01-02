package com.wf.wflib.flag;

import com.wf.wflib.compat.api.WarforgeCompat;
import com.wf.wflib.flag.api.FlagCarrier;
import com.wf.wflib.flag.api.FlagChoice;
import com.wf.wflib.flag.api.FlagContent;
import com.wf.wflib.flag.api.FlagDefaults;
import com.wf.wflib.flag.api.FlagEntity;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.flag.api.FlatSpot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Where a flag goes: a {@link FlagCarrier}'s surface, or a block face. */
public final class FlagPlacement {
    public static final double REACH = 5.0;
    /** Pole lean off a wall: up, out. */
    private static final float WALL_UP = 0.8f;
    private static final float WALL_OUT = 0.6f;
    private static final float SKIN = 0.008f;
    /** Banner edge off its wall or ceiling. */
    private static final float BRACKET = 0.07f;

    /** {@code carrier} null: a block. */
    public record Aim(@Nullable Entity carrier, Vec3 from, Vec3 to) {
    }

    private FlagPlacement() {
    }

    private static BlockHitResult block(Player player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
    }

    @Nullable
    public static Aim aim(Player player) {
        Vec3 from = player.getEyePosition();
        Vec3 to = from.add(player.getLookAngle().scale(REACH));
        BlockHitResult block = block(player, from, to);
        boolean solid = block.getType() != HitResult.Type.MISS;
        Vec3 end = solid ? block.getLocation() : to;
        Entity best = null;
        double nearest = Double.MAX_VALUE;
        for (FlagCarrier carrier : FlagCarrier.all()) {
            FlagCarrier.Hit hit = carrier.aim(player, from, end);
            if (hit != null && hit.fraction() < nearest) {
                nearest = hit.fraction();
                best = hit.entity();
            }
        }
        return best == null && !solid ? null : new Aim(best, from, to);
    }

    /** @return null: placed, one item used */
    @Nullable
    public static FlagRefusal place(ServerPlayer player, ItemStack stack, @Nullable Entity entity, Vec3 from, Vec3 to, float aspect) {
        FlagRefusal refusal = FlagRules.place(WarforgeCompat.factionFlagsOnly(), WarforgeCompat.factionOfPlayer(player.getUUID()),
                stack.get(FlagContent.FLAG_CHOICE.get()).image(), stack.has(FlagContent.TAKEN_FLAG.get()));
        if (refusal != null) {
            return refusal;
        }
        if (entity == null) {
            return onBlock(player, stack, block(player, from, to), aspect);
        }
        for (FlagCarrier carrier : FlagCarrier.all()) {
            if (carrier.carries(entity)) {
                return carrier.place(player, stack, entity, from, to, aspect);
            }
        }
        return FlagRefusal.SILENT;
    }

    @Nullable
    private static FlagRefusal onBlock(ServerPlayer player, ItemStack stack, BlockHitResult hit, float aspect) {
        if (hit.getType() == HitResult.Type.MISS) {
            return FlagRefusal.MISSED;
        }
        Level level = player.level();
        BlockPos support = hit.getBlockPos();
        Direction side = hit.getDirection();
        if (!level.mayInteract(player, support) || !player.mayUseItemAt(support.relative(side), side, stack)) {
            return FlagRefusal.SILENT;
        }
        if (!WarforgeCompat.mayPlaceAt(level, player.getUUID(), new ChunkPos(support), FlagDefaults.CLAIM_PROXY)) {
            return FlagRefusal.CLAIM;
        }
        boolean painted = ((FlagItem) stack.getItem()).painted;
        FlagChoice choice = stack.get(FlagContent.FLAG_CHOICE.get());
        Vector3f normal = side.step();
        Vec3 out = new Vec3(normal);
        Vector3f up = new Vector3f(0, 1, 0);
        Vector3f ahead = Vec3.directionFromRotation(0, player.getYRot()).toVector3f();
        Vec3 at = hit.getLocation();
        float roomWidth = 0;
        float roomHeight = 0;
        Quaternionf facing;
        if (painted) {
            facing = FlatSpot.basis(side.getAxis() == Direction.Axis.Y ? ahead : up, normal);
            FlatSpot spot = FlatSpot.find((a, b) -> {
                BlockHitResult probe = block(player, a, b);
                return probe.getType() == HitResult.Type.MISS || probe.isInside() || probe.getDirection() != side ? null : probe.getLocation();
            }, at, facing, choice.size().height, aspect);
            if (spot == null) {
                return FlagRefusal.UNEVEN;
            }
            at = spot.centre().add(out.scale(SKIN));
            roomWidth = spot.width();
            roomHeight = spot.height();
        } else if (choice.banner()) {
            if (side == Direction.UP) {
                return FlagRefusal.SURFACE;
            }
            facing = FlatSpot.basis(up, side == Direction.DOWN ? ahead.negate() : normal);
            at = at.add(out.scale(BRACKET));
            float drop = choice.drop(aspect);
            Vec3 across = new Vec3(facing.transform(new Vector3f(choice.edge(aspect) / 2, 0, 0)));
            for (int i = -1; i <= 1; i++) {
                Vec3 top = at.add(across.scale(i * 0.95));
                if (block(player, top, top.subtract(0, drop, 0)).getType() != HitResult.Type.MISS) {
                    return FlagRefusal.ROOM;
                }
            }
        } else if (side == Direction.DOWN) {
            return FlagRefusal.SURFACE;
        } else if (side == Direction.UP) {
            facing = new Quaternionf();
        } else {
            Vector3f pole = new Vector3f(normal).mul(WALL_OUT).add(0, WALL_UP, 0);
            facing = FlatSpot.basis(pole, new Vector3f(normal).cross(up));
        }
        FlagEntity flag = new FlagEntity(FlagContent.FLAG.get(), level);
        flag.setPos(at);
        flag.set(painted, choice, facing, aspect, roomWidth, roomHeight, support);
        level.addFreshEntity(flag);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1, 1);
        stack.consume(1, player);
        return null;
    }
}
