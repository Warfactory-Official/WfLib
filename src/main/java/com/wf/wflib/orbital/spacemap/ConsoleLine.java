package com.wf.wflib.orbital.spacemap;

import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** {@code [callsign|#n] verb args}, as the PDA satellite console reads it. */
public final class ConsoleLine {

    /** {@code index}: 0-based into the list; -1 = the selected one. */
    public record Order(int index, String verb, String[] args) {
    }

    private ConsoleLine() {
    }

    /** @return null for a blank line. */
    @Nullable
    public static Order parse(String line, List<String> callsigns) {
        String[] words = line.strip().split("\\s+");
        if (words[0].isEmpty()) {
            return null;
        }
        int index = words.length > 1 ? index(words[0], callsigns) : -1;
        int verb = index < 0 ? 0 : 1;
        return new Order(index, words[verb].toLowerCase(Locale.ROOT),
                Arrays.copyOfRange(words, verb + 1, words.length));
    }

    /** Callsign, {@code #n} or {@code n} (1-based); -1 = neither. */
    public static int index(String name, List<String> callsigns) {
        String digits = name.startsWith("#") ? name.substring(1) : name;
        if (!digits.isEmpty() && digits.length() < 4 && digits.chars().allMatch(Character::isDigit)) {
            int i = Integer.parseInt(digits) - 1;
            return i >= 0 && i < callsigns.size() ? i : -1;
        }
        for (int i = 0; i < callsigns.size(); i++) {
            if (callsigns.get(i).equalsIgnoreCase(name)) {
                return i;
            }
        }
        return -1;
    }
}
