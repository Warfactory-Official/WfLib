package com.wf.wflib.emote.api;

import com.wf.wflib.core.api.WFSystems;
import com.wf.wflib.emote.ServerEmotes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Whole-body animations players start from the emote wheel. Server side. */
public final class Emotes {
    private Emotes() {
    }

    /** Starts {@code id}, blending from the current pose or emote. False: unknown, or the player is not standing free. */
    public static boolean play(ServerPlayer player, ResourceLocation id) {
        return WFSystems.enabled("emote") && ServerEmotes.play(player, id);
    }

    /** Blends back to the normal pose. */
    public static void stop(ServerPlayer player) {
        if (WFSystems.enabled("emote")) {
            ServerEmotes.stop(player);
        }
    }

    /** The emote being played; null while blending out. */
    public static @Nullable ResourceLocation playing(ServerPlayer player) {
        return WFSystems.enabled("emote") ? ServerEmotes.playing(player) : null;
    }
}
