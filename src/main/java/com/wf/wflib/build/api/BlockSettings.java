package com.wf.wflib.build.api;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;

/**
 * Settings a block entity keeps beside its state, as text only their reader understands. Never contents: a blueprint
 * would copy them. Whoever reads the text back must not trust it, players paste blueprints.
 */
@FunctionalInterface
public interface BlockSettings {

    /** Longest text, characters. */
    int MAX = 2048;

    List<BlockSettings> READERS = new CopyOnWriteArrayList<>();
    List<UnaryOperator<BlockState>> CORRECTIONS = new CopyOnWriteArrayList<>();

    /** Null: not one of its blocks. */
    @Nullable
    String read(ServerLevel level, BlockPos at, BlockEntity block);

    static void register(BlockSettings reader) {
        READERS.add(reader);
    }

    /** For states the game never makes and a pasted blueprint can name: whatever draws or ticks them may throw. */
    static void correct(UnaryOperator<BlockState> correction) {
        CORRECTIONS.add(correction);
    }

    @Nullable
    static String of(ServerLevel level, BlockPos at) {
        BlockEntity block = level.getBlockEntity(at);
        if (block != null) {
            for (BlockSettings reader : READERS) {
                String text = reader.read(level, at, block);
                if (text != null) {
                    return text;
                }
            }
        }
        return null;
    }
}
