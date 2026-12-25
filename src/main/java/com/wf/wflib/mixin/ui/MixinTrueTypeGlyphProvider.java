package com.wf.wflib.mixin.ui;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.TrueTypeGlyphProvider;
import it.unimi.dsi.fastutil.ints.IntSet;
import org.spongepowered.asm.mixin.Mixin;

/** FontManager finalizes font sets in parallel; `reference` shares one FT_Face across them; FT_Face not thread-safe => SIGSEGV. */
@Mixin(TrueTypeGlyphProvider.class)
public abstract class MixinTrueTypeGlyphProvider {
    @WrapMethod(method = "getGlyph")
    private GlyphInfo wflib$serializeGlyph(int codepoint, Operation<GlyphInfo> original) {
        synchronized (this) {
            return original.call(codepoint);
        }
    }

    @WrapMethod(method = "getSupportedGlyphs")
    private IntSet wflib$serializeSupported(Operation<IntSet> original) {
        synchronized (this) {
            return original.call();
        }
    }
}
