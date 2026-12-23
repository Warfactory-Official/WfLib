package com.wf.wflib.knockdown;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BalanceTest {

    private static final double CHEST = 1.3;

    /** All the momentum stopped at the chest. */
    private static double standing(double grams, double speed) {
        return Balance.GAIN * grams / 1000 * speed * CHEST / Balance.capacity(1.8, Balance.STANDING_BASE);
    }

    private static double kneeling(double grams, double speed) {
        return Balance.GAIN * grams / 1000 * speed * 0.9 / Balance.capacity(1.2, Balance.LOW_BASE);
    }

    @Test
    void platesStoppingRifleFireNeverAddUp() {
        Balance b = new Balance();
        for (int i = 0; i < 200; i++) {
            assertTrue(b.take(standing(9.5, 838)) < Balance.STAGGER, "7.62x51 staggers");
        }
    }

    @Test
    void aSpentFiftyStoppedByAPlateFloors() {
        assertTrue(new Balance().take(standing(42.8, 400)) >= Balance.FALL);
        assertTrue(new Balance().take(kneeling(42.8, 400)) < Balance.STAGGER, "kneeling holds");
    }

    @Test
    void oneSlugStaggersTwoFloor() {
        Balance b = new Balance();
        double slug = standing(28.4, 475);
        double first = b.take(slug);
        assertTrue(first >= Balance.STAGGER && first < Balance.FALL, "first " + first);
        for (int i = 0; i < 6; i++) {
            b.take(0);
        }
        assertTrue(b.take(slug) >= Balance.FALL);
        for (int i = 0; i < 100; i++) {
            b.take(0);
        }
        assertTrue(b.steady());
    }
}
