package com.uestcit.jimu.dimcast.mode;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;

/**
 * Engine-enforced safety gates (never overridable by theme JSON).
 * Park video strictly fails closed: requires verified, fresh {@code gear == "P"}
 * AND finite {@code 0 <= speed <= 0.5 km/h}.
 */
public final class DimSafetyGate {
    public static final float MAX_PARK_SPEED_KMH = 0.5f;
    public static final long MAX_SIGNAL_STALE_MS = 3_500L;

    private DimSafetyGate() {}

    public static boolean isParkVideoAllowed(DimMode effectiveMode, DimDataSnapshot snap) {
        if (effectiveMode != DimMode.THEME || snap == null) {
            return false;
        }
        if (!Float.isFinite(snap.speedKmh) || snap.speedKmh < 0f || snap.speedKmh > MAX_PARK_SPEED_KMH) {
            return false;
        }
        if (!"P".equalsIgnoreCase(snap.gear)) {
            return false;
        }
        if (snap.nowElapsedMs <= 0L) {
            return false;
        }
        if (snap.speedTimestampElapsedMs <= 0L
                || snap.speedTimestampElapsedMs > snap.nowElapsedMs
                || (snap.nowElapsedMs - snap.speedTimestampElapsedMs) > MAX_SIGNAL_STALE_MS) {
            return false;
        }
        if (snap.gearTimestampElapsedMs <= 0L
                || snap.gearTimestampElapsedMs > snap.nowElapsedMs
                || (snap.nowElapsedMs - snap.gearTimestampElapsedMs) > MAX_SIGNAL_STALE_MS) {
            return false;
        }
        return true;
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
