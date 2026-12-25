package com.uestcit.jimu.dimcast.mode;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import org.junit.Test;

public class DimSafetyGateTrustTest {

    private static DimDataSnapshot parkedSnapshot(long nowMs, long speedTsMs, long gearTsMs) {
        return DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .timestamps(nowMs, speedTsMs, gearTsMs)
                .build();
    }

    @Test
    public void unauthenticatedBle_isRejectedByDefaultEvenWhenFreshParked() {
        DimDataSnapshot snap = parkedSnapshot(10_000L, 9_800L, 9_900L);
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimVisualState.FULL_THEME, snap,
                SignalSource.TrustLevel.BLE_UNAUTHENTICATED,
                SignalSource.TrustLevel.BLE_UNAUTHENTICATED));
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimMode.THEME, snap,
                SignalSource.TrustLevel.OEM_BUS,
                SignalSource.TrustLevel.BLE_UNAUTHENTICATED,
                false));
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimMode.THEME, snap,
                null,
                SignalSource.TrustLevel.OEM_BUS,
                true));
    }

    @Test
    public void oemBusAndAuthenticatedBle_allowOnlyWhenFreshAndParked() {
        DimDataSnapshot fresh = parkedSnapshot(10_000L, 9_500L, 9_600L);
        assertTrue(DimSafetyGate.isParkVideoAllowed(
                DimVisualState.FULL_THEME, fresh,
                SignalSource.TrustLevel.OEM_BUS,
                SignalSource.TrustLevel.OEM_BUS));
        assertTrue(DimSafetyGate.isParkVideoAllowed(
                DimVisualState.IDLE_THEME, fresh,
                SignalSource.TrustLevel.OEM_BUS,
                SignalSource.TrustLevel.BLE_AUTHENTICATED));

        // Exceeds 3.5s stale window -> blocked
        DimDataSnapshot staleSpeed = parkedSnapshot(10_000L, 6_499L, 9_600L);
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimVisualState.FULL_THEME, staleSpeed,
                SignalSource.TrustLevel.BLE_AUTHENTICATED,
                SignalSource.TrustLevel.BLE_AUTHENTICATED));
        DimDataSnapshot staleGear = parkedSnapshot(10_000L, 9_600L, 6_499L);
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimVisualState.FULL_THEME, staleGear,
                SignalSource.TrustLevel.OEM_BUS,
                SignalSource.TrustLevel.OEM_BUS));
    }

    @Test
    public void cloudDerivedOrSystemTrust_neverUnlockParkVideo() {
        DimDataSnapshot fresh = parkedSnapshot(10_000L, 9_900L, 9_900L);
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimMode.THEME, fresh,
                SignalSource.TrustLevel.CLOUD, SignalSource.TrustLevel.OEM_BUS, true));
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimMode.THEME, fresh,
                SignalSource.TrustLevel.DERIVED, SignalSource.TrustLevel.OEM_BUS, true));
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimMode.THEME, fresh,
                SignalSource.TrustLevel.OEM_SYSTEM, SignalSource.TrustLevel.OEM_BUS, true));
    }

    @Test
    public void nonParkedOrExplicitOptInBehavior() {
        DimDataSnapshot fresh = parkedSnapshot(10_000L, 9_900L, 9_900L);
        assertTrue(DimSafetyGate.isParkVideoAllowed(
                DimMode.THEME, fresh,
                SignalSource.TrustLevel.BLE_UNAUTHENTICATED,
                SignalSource.TrustLevel.BLE_UNAUTHENTICATED,
                true));
        DimDataSnapshot moving = DimDataSnapshot.builder()
                .vehicle(false, 2.0f, "P", "", "")
                .timestamps(10_000L, 9_900L, 9_900L)
                .build();
        assertFalse(DimSafetyGate.isParkVideoAllowed(
                DimVisualState.FULL_THEME, moving,
                SignalSource.TrustLevel.BLE_AUTHENTICATED,
                SignalSource.TrustLevel.BLE_AUTHENTICATED));
    }
}
