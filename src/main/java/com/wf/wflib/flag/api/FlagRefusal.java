package com.wf.wflib.flag.api;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

import java.util.Locale;

/** Why a flag was not placed; message {@code flag_refused.wflib.<name>}. {@link #SILENT}: already told, or none due. */
public enum FlagRefusal {
    MISSED, SURFACE, UNEVEN, FULL, ROOM, CLAIM, NO_FACTION, NOT_YOURS, SILENT;

    public Component message() {
        return Component.translatable("flag_refused.wflib." + name().toLowerCase(Locale.ROOT)).withStyle(ChatFormatting.RED);
    }
}
