package com.wf.wflib.round.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Block geometry the host level's chunks do not show at its world position (moving sub-levels): rigid frame
 * whose blocks sit in the level at local coordinates. Round-step thread; register during mod construction or setup.
 */
public interface RoundTerrain {

    OrderedRegistry<RoundTerrain> PROVIDERS = OrderedRegistry.create("round", "round.terrain_providers");

    /** @return nearest hit on {@code from -> to}, else null */
    @Nullable
    Hit clip(ServerLevel level, Vec3 from, Vec3 to);

    /** Local <-> world map of one frame; directions rotate only. */
    interface Frame {
        Vec3 toLocal(Vec3 world);

        Vec3 toWorld(Vec3 local);

        Vec3 toLocalDir(Vec3 world);

        Vec3 toWorldDir(Vec3 local);
    }

    /** Location = world point; {@link #getBlockPos}, {@link #getDirection} = local block and face. */
    final class Hit extends BlockHitResult {
        public final Frame frame;

        public Hit(Vec3 world, Direction localFace, BlockPos local, Frame frame) {
            super(world, localFace, local, false);
            this.frame = frame;
        }

        /** Struck face normal, world space. */
        public Vec3 worldNormal() {
            Direction face = getDirection();
            return frame.toWorldDir(Vec3.atLowerCornerOf(
                    new BlockPos(face.getStepX(), face.getStepY(), face.getStepZ())));
        }
    }
}
