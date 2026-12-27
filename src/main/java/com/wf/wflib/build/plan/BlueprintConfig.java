package com.wf.wflib.build.plan;

import com.wf.wflib.build.api.BlueprintLimits;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Server config, synced: the screen refuses what the server would. */
public final class BlueprintConfig {

    public static final ModConfigSpec SPEC;

    private static final ModConfigSpec.IntValue SIDE;
    private static final ModConfigSpec.IntValue VOLUME;
    private static final ModConfigSpec.IntValue STATES;
    private static final ModConfigSpec.IntValue CODE_KIB;
    private static final ModConfigSpec.IntValue PER_PLAYER;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        b.comment("Blueprints players make or paste. Lowering a limit keeps the blueprints that already exist.");
        SIDE = b.comment("Longest side of a building, in blocks. The whole area must be loaded to save it, so the",
                        "view distance also sets a limit.")
                .defineInRange("maxSide", 512, 1, BlueprintLimits.CEILING.side());
        VOLUME = b.comment("Largest space a building may take, air included, in blocks. Each block needs 4 bytes of server",
                        "memory while the blueprint is in use: 16777216 (256 x 256 x 256) = 64 MB.")
                .defineInRange("maxVolume", 1 << 24, 1, BlueprintLimits.CEILING.volume());
        STATES = b.comment("Different kinds of block in one building. Each way a block can stand counts.")
                .defineInRange("maxKinds", 8192, 1, BlueprintLimits.CEILING.states());
        CODE_KIB = b.comment("Largest packed blueprint, in KiB. What a player can make the server receive and store at once.")
                .defineInRange("maxCodeKiB", 1024, 1, BlueprintLimits.CEILING.bytes() >> 10);
        PER_PLAYER = b.comment("Blueprints kept per player. Past it the oldest goes, unless drones are building from it.")
                .defineInRange("perPlayer", 64, 1, 4096);
        SPEC = b.build();
    }

    private static volatile BlueprintLimits limits = new BlueprintLimits(SIDE.getDefault(), VOLUME.getDefault(),
            STATES.getDefault(), CODE_KIB.getDefault() << 10);
    private static volatile int perPlayer = PER_PLAYER.getDefault();

    private BlueprintConfig() {
    }

    public static BlueprintLimits limits() {
        return limits;
    }

    public static int perPlayer() {
        return perPlayer;
    }

    public static void onLoad(ModConfigEvent event) {
        if (event.getConfig().getSpec() == SPEC && !(event instanceof ModConfigEvent.Unloading)) {
            limits = new BlueprintLimits(SIDE.get(), VOLUME.get(), STATES.get(), CODE_KIB.get() << 10);
            perPlayer = PER_PLAYER.get();
        }
    }
}
