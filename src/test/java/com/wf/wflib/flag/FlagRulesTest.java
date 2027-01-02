package com.wf.wflib.flag;

import com.wf.wflib.flag.api.FlagImage;
import com.wf.wflib.flag.api.FlagRefusal;
import com.wf.wflib.platform.ids.Ids;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class FlagRulesTest {
    private static final UUID FACTION = UUID.randomUUID();
    private static final FlagImage OWN = new FlagImage.Faction(FACTION);
    private static final FlagImage ENEMY = new FlagImage.Faction(UUID.randomUUID());
    private static final FlagImage RED = new FlagImage.Resource(Ids.of("wflib", "red"));
    private static final FlagImage UNKNOWN = new FlagImage.Resource(Ids.of("wflib", "unknown"));

    private static boolean choose(boolean locked, UUID faction, FlagImage held, boolean taken, FlagImage image) {
        return FlagRules.mayChoose(locked, faction, held, taken, image, id -> id.getPath().equals("red"));
    }

    @Test
    void unlockedTakesWhatTheServerOffers() {
        assertTrue(choose(false, null, null, false, RED));
        assertFalse(choose(false, null, null, false, UNKNOWN));
        assertTrue(choose(false, FACTION, null, false, OWN));
        assertFalse(choose(false, FACTION, null, false, ENEMY));
        assertTrue(choose(false, null, ENEMY, false, ENEMY), "resizing a picked up flag");
        assertNull(FlagRules.place(false, null, RED, false));
    }

    @Test
    void lockedTakesTheOwnFlagOrAStolenOne() {
        assertTrue(choose(true, FACTION, null, false, OWN));
        assertFalse(choose(true, FACTION, null, false, RED));
        assertFalse(choose(true, FACTION, RED, false, RED), "picked before the lock");
        assertTrue(choose(true, FACTION, ENEMY, true, ENEMY));
        assertFalse(choose(true, FACTION, ENEMY, true, RED));
        assertNull(FlagRules.place(true, FACTION, OWN, false));
        assertNull(FlagRules.place(true, FACTION, ENEMY, true));
        assertNull(FlagRules.place(true, FACTION, RED, true));
        assertEquals(FlagRefusal.NOT_YOURS, FlagRules.place(true, FACTION, ENEMY, false));
        assertEquals(FlagRefusal.NOT_YOURS, FlagRules.place(true, FACTION, RED, false));
    }

    @Test
    void lockedWithoutAFactionPlacesNothing() {
        assertFalse(choose(true, null, ENEMY, true, ENEMY));
        assertEquals(FlagRefusal.NO_FACTION, FlagRules.place(true, null, RED, false));
        assertEquals(FlagRefusal.NO_FACTION, FlagRules.place(true, null, ENEMY, true));
    }
}
