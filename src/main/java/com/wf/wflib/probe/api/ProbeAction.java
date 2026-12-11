package com.wf.wflib.probe.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * One thing you can do to the thing you are looking at.
 *
 * @param arg a number the handler is given back, so one id can cover a family (which skin, which
 *      side, which channel), without an id per member
 * @param note shown after the label; on a disabled row, why it is unavailable
 * @param ticks how long the action takes, for the row's readout only; the server's
 *      {@link ProbeActions.TimedEntity#ticks} decides. 0 = instant
 * @param input non-null = choosing the row asks for text first; handler = {@link ProbeActions.EntityText}/{@link ProbeActions.BlockText}
 */
public record ProbeAction(ResourceLocation id, int arg, Component label, @Nullable ProbeElement icon,
                          boolean enabled, @Nullable Component note, int ticks, @Nullable Input input) {

    /** @param suggestions Tab cycles those starting with what is typed */
    public record Input(Component prompt, int maxLength, List<String> suggestions) {
        public Input {
            if (maxLength < 1 || maxLength > ProbeActions.MAX_TEXT) throw new IllegalArgumentException("maxLength " + maxLength);
            suggestions = List.copyOf(suggestions);
        }
    }

    public static ProbeAction of(ResourceLocation id, Component label) {
        return new ProbeAction(id, 0, label, null, true, null, 0, null);
    }

    public static ProbeAction of(ResourceLocation id, int arg, Component label) {
        return new ProbeAction(id, arg, label, null, true, null, 0, null);
    }

    public ProbeAction withIcon(ProbeElement element) {
        return new ProbeAction(id, arg, label, element, enabled, note, ticks, input);
    }

    /** Shown, but greyed and not performable. Say why: a row that is simply missing teaches nothing. */
    public ProbeAction unavailable(Component why) {
        return new ProbeAction(id, arg, label, icon, false, why, ticks, input);
    }

    /** Performable, with a remark after the label (a cost, a side effect). */
    public ProbeAction noted(Component remark) {
        return new ProbeAction(id, arg, label, icon, enabled, remark, ticks, input);
    }

    public ProbeAction timed(int ticks) {
        return new ProbeAction(id, arg, label, icon, enabled, note, ticks, input);
    }

    public ProbeAction withInput(Component prompt, int maxLength, List<String> suggestions) {
        return new ProbeAction(id, arg, label, icon, enabled, note, ticks, new Input(prompt, maxLength, suggestions));
    }

    /** Whether this row is the same action as {@code other}, ignoring how it currently reads. */
    public boolean sameAs(@Nullable ProbeAction other) {
        return other != null && other.id.equals(id) && other.arg == arg;
    }
}
