package com.wf.wflib.ui;

import com.mojang.blaze3d.platform.InputConstants;
import com.wf.wflib.ui.expr.ExprException;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.settings.KeyModifier;

/** Display name of a key mapping, rebuilt only when the binding changes. Render thread. */
public final class KeyName {
    public static final int MAX_LENGTH = 32;

    private final KeyMapping mapping;
    private InputConstants.Key key;
    private KeyModifier modifier;
    private String text = "";

    private KeyName(KeyMapping mapping) {
        this.mapping = mapping;
    }

    private static String label(KeyMapping mapping) {
        if (mapping.getKeyModifier() == KeyModifier.NONE && mapping.getKey().getType() == InputConstants.Type.KEYSYM) {
            switch (mapping.getKey().getValue()) {
                case InputConstants.KEY_PAGEUP -> {
                    return "PgUp";
                }
                case InputConstants.KEY_PAGEDOWN -> {
                    return "PgDn";
                }
                default -> {
                }
            }
        }
        return mapping.getTranslatedKeyMessage().getString();
    }

    boolean unbound() {
        return mapping.isUnbound();
    }

    static KeyName of(String name) {
        for (KeyMapping mapping : Minecraft.getInstance().options.keyMappings) {
            if (mapping.getName().equals(name)) {
                return new KeyName(mapping);
            }
        }
        throw new ExprException("unknown key mapping `" + name + "`");
    }

    public String get() {
        if (mapping.getKey() != key || mapping.getKeyModifier() != modifier) {
            key = mapping.getKey();
            modifier = mapping.getKeyModifier();
            text = label(mapping);
        }
        return text;
    }
}
