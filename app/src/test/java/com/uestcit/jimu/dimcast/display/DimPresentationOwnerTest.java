package com.uestcit.jimu.dimcast.display;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.mode.DimVisualState;
import org.junit.Test;

public class DimPresentationOwnerTest {
    private static final long FAST = DimPresentationOwner.FAST_REASSERT_INTERVAL_MS;
    private static final long SLOW = DimPresentationOwner.SWITCH_REASSERT_INTERVAL_MS;

    @Test
    public void resolvePolicy_mapsAllVisualStates() {
        // OFF ("原车仪表") yields theme/overlay back to OEM normal without force-blocking Amap cast
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.OFF));
        assertEquals(DimPresentationOwner.POLICY_THEME, DimPresentationOwner.resolvePolicy(DimVisualState.FULL_THEME));
        assertEquals(DimPresentationOwner.POLICY_FALLBACK, DimPresentationOwner.resolvePolicy(DimVisualState.IDLE_THEME));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.PURE_MAP));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.MAP_OVERLAY));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.IDLE_DEFAULT));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(null));
    }

    @Test
    public void shouldMarkLeavingTheme_onlyWhenLeavingThemeOrFallbackIntoNormal() {
        assertTrue(DimPresentationOwner.shouldMarkLeavingTheme(
                true, DimPresentationOwner.POLICY_THEME, DimPresentationOwner.POLICY_NORMAL));
        assertTrue(DimPresentationOwner.shouldMarkLeavingTheme(
                true, DimPresentationOwner.POLICY_FALLBACK, DimPresentationOwner.POLICY_NORMAL));

        // Cold start or transitions within NORMAL (e.g. MAP_OVERLAY -> OFF) must NOT mark leavingTheme
        assertFalse(DimPresentationOwner.shouldMarkLeavingTheme(
                false, "", DimPresentationOwner.POLICY_NORMAL));
        assertFalse(DimPresentationOwner.shouldMarkLeavingTheme(
                false, DimPresentationOwner.POLICY_THEME, DimPresentationOwner.POLICY_NORMAL));
        assertFalse(DimPresentationOwner.shouldMarkLeavingTheme(
                true, DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.POLICY_NORMAL));
        assertFalse(DimPresentationOwner.shouldMarkLeavingTheme(
                true, DimPresentationOwner.POLICY_THEME, DimPresentationOwner.POLICY_FALLBACK));
    }

    @Test
    public void heartbeat_reassertsFastWhenDisplayMissingRegardlessOfPresentationReady() {
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(false, false, FAST - 1L, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(false, false, FAST, FAST, SLOW));

        // Even if naviservice already reported presentationReady=true, keep fast reassert until Display 1 binds
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(false, true, FAST - 1L, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(false, true, FAST, FAST, SLOW));
    }

    @Test
    public void heartbeat_reassertsSlowOnlyWhenDisplayPresentButNotReady() {
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, false, FAST, FAST, SLOW));
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, false, SLOW - 1L, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, false, SLOW, FAST, SLOW));
    }

    @Test
    public void heartbeat_silentInSteadyStateWhenBothReady() {
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, 0L, FAST, SLOW));
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, FAST, FAST, SLOW));
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, SLOW * 10L, FAST, SLOW));
    }

    @Test
    public void switchOffOnStateChange_onlyOnMapExitAndAvoidsStartupOrPolicyRace() {
        // Transition from active map states to IDLE_DEFAULT when Amap stops -> must Switch(false)
        assertTrue(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.MAP_OVERLAY, DimVisualState.IDLE_DEFAULT, false));
        assertTrue(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.PURE_MAP, DimVisualState.IDLE_DEFAULT, false));

        // Cold start into IDLE_DEFAULT must NOT Switch(false) before naviservice replies with live state
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                false, null, DimVisualState.IDLE_DEFAULT, false));
        // Leaving OFF / FULL_THEME / IDLE_THEME delegates restore-vs-release atomically to naviservice
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.OFF, DimVisualState.IDLE_DEFAULT, false));
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.FULL_THEME, DimVisualState.IDLE_DEFAULT, false));
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.IDLE_THEME, DimVisualState.IDLE_DEFAULT, false));

        // Do not spam when already in IDLE_DEFAULT
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.IDLE_DEFAULT, DimVisualState.IDLE_DEFAULT, false));
        // Never turn off when Amap is actively presenting
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.MAP_OVERLAY, DimVisualState.IDLE_DEFAULT, true));
        // Do not turn off for non-IDLE_DEFAULT target states (including OFF so Amap cast stays intact)
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.MAP_OVERLAY, DimVisualState.OFF, false));
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.PURE_MAP, DimVisualState.OFF, true));
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.IDLE_DEFAULT, DimVisualState.MAP_OVERLAY, false));
        assertFalse(DimPresentationOwner.shouldInvokeSwitchOffOnStateChange(
                true, DimVisualState.IDLE_DEFAULT, DimVisualState.PURE_MAP, false));
    }
}
