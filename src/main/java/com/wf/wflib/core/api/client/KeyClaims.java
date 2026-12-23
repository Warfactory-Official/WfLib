package com.wf.wflib.core.api.client;

import net.minecraft.client.KeyMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * A crosshair action takes its key while it has a target: another action sharing the key asks {@link #taken} and
 * drops its press.
 */
public final class KeyClaims {
    private record Claim(KeyMapping mapping, BooleanSupplier live) { }

    private static final List<Claim> CLAIMS = new ArrayList<>();

    private KeyClaims() {
    }

    public static void claim(KeyMapping mapping, BooleanSupplier live) {
        CLAIMS.add(new Claim(mapping, live));
    }

    /** A different mapping on the same key has a target now. */
    public static boolean taken(KeyMapping mapping) {
        for (Claim claim : CLAIMS) {
            if (claim.mapping != mapping && !mapping.isUnbound() && claim.mapping.getKey().equals(mapping.getKey())
                    && claim.live.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }
}
