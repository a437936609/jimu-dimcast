package com.uestcit.jimu.dimcast.mode;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.signal.SignalSource;

/**
 * Engine-enforced safety gates (never overridable by theme JSON).
 * Park video strictly fails closed: requires verified, fresh {@code gear == "P"},
 * finite {@code 0 <= speed <= 0.5 km/h}, AND trusted source tiers
 * ({@code OEM_BUS} or {@code BLE_AUTHENTICATED}; unauthenticated BLE is rejected by default).
 */
public final class DimSafetyGate {
    public static final float MAX_PARK_SPEED_KMH = 0.5f;
    public static final long MAX_SIGNAL_STALE_MS = 3_500L;

    private DimSafetyGate() {}

    public static boolean isTrustAllowedForParkVideo(SignalSource.TrustLevel trust, boolean allowUnauthBle) {
        if (trust == null) {
            return false;
        }
        if (trust == SignalSource.TrustLevel.OEM_BUS || trust == SignalSource.TrustLevel.BLE_AUTHENTICATED) {
            return true;
        }
        return allowUnauthBle && trust == SignalSource.TrustLevel.BLE_UNAUTHENTICATED;
    }

    /** Legacy 2-arg overload retained for synthetic unit tests (assumes {@code OEM_BUS}). */
    public static boolean isParkVideoAllowed(DimMode effectiveMode, DimDataSnapshot snap) {
        return isParkVideoAllowed(effectiveMode, snap,
                SignalSource.TrustLevel.OEM_BUS, SignalSource.TrustLevel.OEM_BUS, false);
    }

    /** Legacy 2-arg overload retained for synthetic unit tests (assumes {@code OEM_BUS}). */
    public static boolean isParkVideoAllowed(DimVisualState visualState, DimDataSnapshot snap) {
        return visualState != null && isParkVideoAllowed(visualState.toLegacyEffectiveMode(), snap);
    }

    public static boolean isParkVideoAllowed(DimVisualState visualState, DimDataSnapshot snap,
                                             SignalSource.TrustLevel speedTrust,
                                             SignalSource.TrustLevel gearTrust) {
        return visualState != null && isParkVideoAllowed(
                visualState.toLegacyEffectiveMode(), snap, speedTrust, gearTrust, false);
    }

    public static boolean isParkVideoAllowed(DimMode effectiveMode, DimDataSnapshot snap,
                                             SignalSource.TrustLevel speedTrust,
                                             SignalSource.TrustLevel gearTrust,
                                             boolean allowUnauthBle) {
        if (effectiveMode != DimMode.THEME || snap == null) {
            return false;
        }
        if (!isTrustAllowedForParkVideo(speedTrust, allowUnauthBle)
                || !isTrustAllowedForParkVideo(gearTrust, allowUnauthBle)) {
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

    public static boolean isAmbientAnimationAllowed(DimDataSnapshot snap) {
        if (snap == null) {
            return false;
        }
        return !snap.isMovingOrNotParked();
    }
}
