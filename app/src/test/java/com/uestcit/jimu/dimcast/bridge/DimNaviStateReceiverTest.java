package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimModeController;
import com.uestcit.jimu.dimcast.mode.DimVisualState;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.Test;

public class DimNaviStateReceiverTest {

    @Test
    public void resolveAmapPresenting_clampsStickyTrueWhenPresentationNotReadyOrForceOff() {
        // Legacy naviservice sticky bug: presentationReady=false while amapPresenting=true
        assertFalse(DimNaviStateReceiver.resolveAmapPresenting(true, true, false, false));
        // Missing amapPresenting extra falls back to presentationReady
        assertFalse(DimNaviStateReceiver.resolveAmapPresenting(false, false, false, false));
        assertTrue(DimNaviStateReceiver.resolveAmapPresenting(false, false, true, false));
        // forceOff always suppresses amapPresenting even if presentationReady=true
        assertFalse(DimNaviStateReceiver.resolveAmapPresenting(true, true, true, true));
        assertFalse(DimNaviStateReceiver.resolveAmapPresenting(false, false, true, true));
        // Theme/FALLBACK lease holds presentationReady=true with amapPresenting=false -> must stay false
        assertFalse(DimNaviStateReceiver.resolveAmapPresenting(true, false, true, false));
        // Active Amap presentation -> true
        assertTrue(DimNaviStateReceiver.resolveAmapPresenting(true, true, true, false));
    }

    @Test
    public void clampedStickyState_entersIdleThemeAndReturnsToMapOnRealAmapOn() {
        DimModeController ctrl = new DimModeController();
        ctrl.setUserMode(DimMode.MAP_OVERLAY);
        ctrl.setIdleFallbackToTheme(true);

        // 1. Amap actively presenting
        ctrl.setAmapPresenting(DimNaviStateReceiver.resolveAmapPresenting(true, true, true, false));
        assertEquals(DimVisualState.MAP_OVERLAY, ctrl.resolveVisualState());

        // 2. Amap stops and HDMI switches OFF, even if older naviservice sends sticky amapPresenting=true
        ctrl.setAmapPresenting(DimNaviStateReceiver.resolveAmapPresenting(true, true, false, false));
        assertEquals(DimVisualState.IDLE_THEME, ctrl.resolveVisualState());

        // 3. DimCast acquires FALLBACK lease (presentationReady=true, amapPresenting=false) -> no ping-pong
        ctrl.setAmapPresenting(DimNaviStateReceiver.resolveAmapPresenting(true, false, true, false));
        assertEquals(DimVisualState.IDLE_THEME, ctrl.resolveVisualState());

        // 4. Amap restarts and genuinely presents again -> returns to MAP_OVERLAY
        ctrl.setAmapPresenting(DimNaviStateReceiver.resolveAmapPresenting(true, true, true, false));
        assertEquals(DimVisualState.MAP_OVERLAY, ctrl.resolveVisualState());
    }

    @Test
    public void updateNaviStateWithCastFlags_notifiesOnceAtomicallyAndStoresShowOption() {
        DimDataHub hub = DimDataHub.get();
        // Reset to known baseline before attaching listener
        hub.updateNaviStateWithCastFlags(
                false, false, -1,
                false, false, false, false,
                "", "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "");

        AtomicInteger naviNotifyCount = new AtomicInteger();
        boolean[] observedConsistent = new boolean[1];
        DimDataHub.Listener listener = naviChanged -> {
            if (naviChanged) {
                naviNotifyCount.incrementAndGet();
                observedConsistent[0] = hub.isAmapPresenting() && hub.isPresentationReady()
                        && hub.getShowPresentationOption() == 1;
            }
        };
        hub.addListener(listener);
        try {
            hub.updateNaviStateWithCastFlags(
                    true, false, 1,
                    true, false, false, true,
                    "天府大道", "人民南路", 320, 4200, 360, 2, "", 0, 0, 0, "", 0, false, 0, "");
            assertEquals(1, naviNotifyCount.get());
            assertTrue(observedConsistent[0]);
            assertEquals(1, hub.getShowPresentationOption());

            // Identical payload must not emit duplicate notifications
            hub.updateNaviStateWithCastFlags(
                    true, false, 1,
                    true, false, false, true,
                    "天府大道", "人民南路", 320, 4200, 360, 2, "", 0, 0, 0, "", 0, false, 0, "");
            assertEquals(1, naviNotifyCount.get());

            // Transition OFF must notify once with both flags cleared simultaneously
            hub.updateNaviStateWithCastFlags(
                    false, false, 1,
                    false, false, false, false,
                    "", "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "");
            assertEquals(2, naviNotifyCount.get());
            assertFalse(hub.isAmapPresenting());
            assertFalse(hub.isPresentationReady());
        } finally {
            hub.removeListener(listener);
            hub.updateNaviStateWithCastFlags(
                    false, false, -1,
                    false, false, false, false,
                    "", "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "");
        }
    }
}
