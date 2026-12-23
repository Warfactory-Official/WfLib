package com.wf.wflib.platform.gui;

import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;

public final class Styles {
    private Styles() {
    }

    public static Style font(ResourceLocation font) {
        return Style.EMPTY.withFont(font);
    }
}
