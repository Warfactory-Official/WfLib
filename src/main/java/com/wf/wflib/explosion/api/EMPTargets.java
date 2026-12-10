package com.wf.wflib.explosion.api;

import com.wf.wflib.core.api.OrderedRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;

/** Block entities an EMP reaches besides GregTech machines and forge-energy storage. */
public final class EMPTargets {

    private EMPTargets() {
    }

    /** One EMP's settings, as {@link BlockProcessorEMP} applies them to GregTech machines. */
    public record Pulse(int lockTicks, boolean drainEnergy, boolean pauseWork, boolean breakMaintenance) {
    }

    @FunctionalInterface
    public interface Target {
        /** Applies {@code pulse} to {@code blockEntity}; true stuns it ({@link EMPStunManager} sparks). */
        boolean pulse(ServerLevel level, BlockPos pos, BlockEntity blockEntity, Pulse pulse);
    }

    public static final OrderedRegistry<Target> TARGETS = OrderedRegistry.create("explosion", "emp targets");

    static boolean pulse(ServerLevel level, BlockPos pos, BlockEntity blockEntity, Pulse pulse) {
        boolean stunned = false;
        for (Target target : TARGETS.values()) {
            stunned |= target.pulse(level, pos, blockEntity, pulse);
        }
        return stunned;
    }
}
