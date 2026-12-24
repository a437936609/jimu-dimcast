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
        assertEquals(DimPresentationOwner.POLICY_OFF, DimPresentationOwner.resolvePolicy(DimVisualState.OFF));
        assertEquals(DimPresentationOwner.POLICY_THEME, DimPresentationOwner.resolvePolicy(DimVisualState.FULL_THEME));
        assertEquals(DimPresentationOwner.POLICY_FALLBACK, DimPresentationOwner.resolvePolicy(DimVisualState.IDLE_THEME));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.PURE_MAP));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.MAP_OVERLAY));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(DimVisualState.IDLE_DEFAULT));
        assertEquals(DimPresentationOwner.POLICY_NORMAL, DimPresentationOwner.resolvePolicy(null));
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
    public void heartbeat_reassertsSlowWhenDisplayPresentRegardlessOfReady() {
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, false, FAST, FAST, SLOW));
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, false, SLOW - 1L, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, false, SLOW, FAST, SLOW));

        // Ready=true must NOT silence keep-alive: MCU can drop mux while Android Display 1 still paints
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, SLOW - 1L, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, SLOW, FAST, SLOW));
    }

    @Test
    public void heartbeat_keepAliveEvenInSteadyStateWhenBothReady() {
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, 0L, FAST, SLOW));
        assertFalse(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, FAST, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, SLOW, FAST, SLOW));
        assertTrue(DimPresentationOwner.shouldReassertSwitchOnHeartbeat(true, true, SLOW * 10L, FAST, SLOW));
    }
}
