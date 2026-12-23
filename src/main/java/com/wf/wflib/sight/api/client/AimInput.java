package com.wf.wflib.sight.api.client;

/**
 * Right mouse, Arma: press {@code < HOLD_TICKS} => ADS toggled on release; longer => {@link #hold} (temporary zoom)
 * while down, ADS unchanged. Time in client ticks, injected.
 */
public final class AimInput {
    /** 0.2 s. */
    public static final int HOLD_TICKS = 4;
    /**
     * World FOV divisor at full hold, on top of the sight zoom, at the hip and floor in ADS. 70 deg -> 50 deg: close
     * look without losing the periphery; PiP lens and picture scale with it.
     */
    public static final float HOLD_ZOOM = 1.4F;
    /** ADS hold cap, total world zoom through an unmagnified sight: Arma irons opticsZoomInit 0.75 -> Min 0.25. */
    public static final float MAX_ZOOM = 3F;
    /** Hold ease progress per tick: 0.15 s in or out. */
    public static final float HOLD_STEP = 1 / 3F;

    public boolean ads;
    public boolean hold;
    private boolean down;
    private int pressAt;

    public void tick(boolean down, int now) {
        tick(down, now, HOLD_TICKS);
    }

    public void tick(boolean down, int now, int holdTicks) {
        if (down && !this.down) {
            pressAt = now;
        } else if (!down && this.down && !hold) {
            ads = !ads;
        }
        hold = down && now - pressAt >= holdTicks;
        this.down = down;
    }

    /** Press dropped without a toggle (screen opened); ADS kept. */
    public void cancel() {
        down = hold = false;
    }

    public void off() {
        cancel();
        ads = false;
    }

    /** {@code adsProgress}: linear ADS; sprint waits until it is back at hip. */
    public boolean sprintAllowed(float adsProgress) {
        return !ads && adsProgress <= 0;
    }

    /**
     * Full-hold divisor: {@link #HOLD_ZOOM} at the hip -> {@code max(HOLD_ZOOM, MAX_ZOOM / sightZoom)} by eased ADS.
     * {@code sightZoom}: world zoom x optic magnification seen through it.
     */
    public static float holdMax(float sightZoom, float adsEased) {
        return HOLD_ZOOM + (Math.max(HOLD_ZOOM, MAX_ZOOM / sightZoom) - HOLD_ZOOM) * adsEased;
    }

    /** {@link #zoom(float, float, float)} without scroll, hip cap. */
    public static float zoom(float e) {
        return zoom(1, HOLD_ZOOM, e);
    }

    /** World FOV divisor: {@code scroll} (held extra zoom, >= 1) -> {@code max} by eased hold progress {@code e}. */
    public static float zoom(float scroll, float max, float e) {
        return scroll + (max - scroll) * e;
    }

    /** Held extra zoom {@code z} x {@link ScopeMath#ZOOM_STEP}^{@code notches}, within {@code [1, max]}. */
    public static float scroll(float z, double notches, float max) {
        return Math.min(Math.max(z * (float) Math.pow(ScopeMath.ZOOM_STEP, notches), 1), Math.max(1, max));
    }
}
