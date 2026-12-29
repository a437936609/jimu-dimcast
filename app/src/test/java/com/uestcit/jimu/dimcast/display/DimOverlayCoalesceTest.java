package com.uestcit.jimu.dimcast.display;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.mode.DimVisualState;
import org.junit.Test;

public class DimOverlayCoalesceTest {

    @Test
    public void computeCoalesceDelayMs_handlesBoundaries() {
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(0L, 1_000L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 900L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_050L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_200L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_010L, 0L));
        assertEquals(50L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_000L, 50L));
        assertEquals(30L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_020L, 50L));
        assertEquals(1L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_049L, 50L));
    }

    @Test
    public void simulated50HzBurst_capsRendersAt20Fps() {
        long lastRenderMs = 0L;
        long pendingUntilMs = 0L;
        int renders = 0;

        // 1 second of 50Hz (every 20ms) requests
        for (long now = 1_000L; now < 2_000L; now += 20L) {
            if (pendingUntilMs > 0L && now >= pendingUntilMs) {
                renders++;
                lastRenderMs = pendingUntilMs;
                pendingUntilMs = 0L;
            }
            if (pendingUntilMs == 0L) {
                long delay = DimOverlayHost.computeCoalesceDelayMs(lastRenderMs, now, 50L);
                if (delay == 0L) {
                    renders++;
                    lastRenderMs = now;
                } else {
                    pendingUntilMs = now + delay;
                }
            }
        }
        assertTrue("expected <= 20 renders/sec, got " + renders, renders <= 20);
        assertTrue("expected responsive >= 15 renders/sec, got " + renders, renders >= 15);
    }

    @Test
    public void overspeedWindowPolicy_onDemandPureMapAndAlwaysOverlayTheme() {
        // PURE_MAP attaches only while overspeed glow is visible (0 gralloc when idle)
        assertFalse(DimOverlayHost.shouldAttachWindow(DimVisualState.PURE_MAP, false));
        assertTrue(DimOverlayHost.shouldAttachWindow(DimVisualState.PURE_MAP, true));
        // MAP_OVERLAY and FULL_THEME/IDLE_THEME always attach (and composite overspeed glow on top)
        assertTrue(DimOverlayHost.shouldAttachWindow(DimVisualState.MAP_OVERLAY, false));
        assertTrue(DimOverlayHost.shouldAttachWindow(DimVisualState.MAP_OVERLAY, true));
        assertTrue(DimOverlayHost.shouldAttachWindow(DimVisualState.FULL_THEME, true));
        assertTrue(DimOverlayHost.shouldAttachWindow(DimVisualState.IDLE_THEME, true));
        // OFF and IDLE_DEFAULT never attach for non-preview alerts
        assertFalse(DimOverlayHost.shouldAttachWindow(DimVisualState.OFF, true));
        assertFalse(DimOverlayHost.shouldAttachWindow(DimVisualState.IDLE_DEFAULT, true));
        // IDLE_DEFAULT allows on-demand attach ONLY for explicit local settings preview; OFF never attaches
        assertTrue(DimOverlayHost.shouldAttachWindow(DimVisualState.IDLE_DEFAULT, true, true));
        assertFalse(DimOverlayHost.shouldAttachWindow(DimVisualState.IDLE_DEFAULT, false, false));
        assertFalse(DimOverlayHost.shouldAttachWindow(DimVisualState.OFF, true, true));
        assertTrue(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.IDLE_DEFAULT, false, true));
        assertFalse(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.IDLE_DEFAULT, true, false));
        assertFalse(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.OFF, true, true));
    }

    @Test
    public void overspeedFadeOutAndFastTickUnlock() {
        long fade = DimOverlayHost.OVERSPEED_FADE_OUT_MS;
        assertTrue(DimOverlayHost.isOverspeedVisuallyActive(1, 0L, 1_000L, fade));
        assertTrue(DimOverlayHost.isOverspeedVisuallyActive(0, 1_000L, 1_200L, fade));
        assertFalse(DimOverlayHost.isOverspeedVisuallyActive(0, 1_000L, 1_000L + fade, fade));
        assertFalse(DimOverlayHost.isOverspeedVisuallyActive(0, 0L, 1_200L, fade));
        // Overspeed alert always unlocks 50ms (20 FPS) tick regardless of driving ambient gate
        assertEquals(50L, DimOverlayHost.resolveAlertTickMs(true, 0L));
        assertEquals(50L, DimOverlayHost.resolveAlertTickMs(true, 1_000L));
        assertEquals(1_000L, DimOverlayHost.resolveAlertTickMs(false, 1_000L));
    }

    @Test
    public void overspeedAllowInThemeGateAndSteadyPulseMath() {
        // Map modes always allow overspeed regardless of allowInTheme flag
        assertTrue(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.PURE_MAP, false));
        assertTrue(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.MAP_OVERLAY, false));
        // Theme modes respect allowInTheme
        assertTrue(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.FULL_THEME, true));
        assertTrue(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.IDLE_THEME, true));
        assertFalse(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.FULL_THEME, false));
        assertFalse(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.IDLE_THEME, false));
        // OFF / IDLE_DEFAULT never allow
        assertFalse(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.OFF, true));
        assertFalse(DimOverlayHost.isOverspeedAllowedInState(DimVisualState.IDLE_DEFAULT, true));

        // Steady mode (pulseSpeedPct=0) returns constant 0.85 across all phases
        assertEquals(0.85f, DimSceneView.computeOverspeedPulse(false, 0, 0L), 0.001f);
        assertEquals(0.85f, DimSceneView.computeOverspeedPulse(true, 0, 575L), 0.001f);
        // Breathing mode at 100% speed hits peak at half period (1000ms for mild, 575ms for severe)
        assertEquals(0.36f, DimSceneView.computeOverspeedPulse(false, 100, 0L), 0.001f);
        assertEquals(1.00f, DimSceneView.computeOverspeedPulse(false, 100, 1000L), 0.001f);
        assertEquals(0.45f, DimSceneView.computeOverspeedPulse(true, 100, 0L), 0.001f);
        assertEquals(1.00f, DimSceneView.computeOverspeedPulse(true, 100, 575L), 0.01f);
        // 180% speed runs nearly twice as fast (~556ms half-period for mild)
        assertTrue(DimSceneView.computeOverspeedPulse(false, 180, 556L) > 0.95f);
    }
}
