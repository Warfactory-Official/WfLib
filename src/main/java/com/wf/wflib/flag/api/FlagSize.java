package com.wf.wflib.flag.api;

import com.mojang.serialization.Codec;
import net.minecraft.util.StringRepresentable;

/** Picture height, blocks. */
public enum FlagSize implements StringRepresentable {
    SMALL("small", 0.35f), MEDIUM("medium", 0.6f), LARGE("large", 1.0f);

    public static final Codec<FlagSize> CODEC = StringRepresentable.fromEnum(FlagSize::values);

    private final String name;
    public final float height;

    FlagSize(String name, float height) {
        this.name = name;
        this.height = height;
    }

    @Override
    public String getSerializedName() {
        return name;
    }

    public static FlagSize byName(String name) {
        for (FlagSize size : values()) {
            if (size.name.equals(name)) {
                return size;
            }
        }
        return MEDIUM;
    }
}
