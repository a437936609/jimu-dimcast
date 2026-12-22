package com.uestcit.jimu.dimcast.mode;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;

/**
 * Engine-enforced safety gates (never overridable by theme JSON).
 * Park video strictly fails closed: requires verified {@code gear == "P"} AND {@code speed <= 0.5 km/h}.
 */
public final class DimSafetyGate {
    public static final float MAX_PARK_SPEED_KMH = 0.5f;

    private DimSafetyGate() {}

    public static boolean isParkVideoAllowed(DimMode effectiveMode, DimDataSnapshot snap) {
        if (effectiveMode != DimMode.THEME || snap == null) {
            return false;
        }
        return snap.speedKmh <= MAX_PARK_SPEED_KMH && "P".equalsIgnoreCase(snap.gear);
    }

    public static boolean isParkVideoAllowed(DimVisualState visualState, DimDataSnapshot snap) {
        return visualState != null && isParkVideoAllowed(visualState.toLegacyEffectiveMode(), snap);
    }

    public static boolean isAmbientAnimationAllowed(DimDataSnapshot snap) {
        if (snap == null) {
            return false;
        }
        return !snap.isMovingOrNotParked();
    }
}
