package com.uestcit.jimu.dimcast.mode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DimModeControllerTest {
    @Test
    public void off_alwaysForcesOffRegardlessOfAmapOrIdleFallbackOrOemOption() {
        int[] opts = {
            DimModeController.SHOW_OPT_UNKNOWN,
            DimModeController.SHOW_OPT_ROUTE_SET,
            DimModeController.SHOW_OPT_ALWAYS,
            DimModeController.SHOW_OPT_NEVER,
        };
        for (int opt : opts) {
            DimModeController c = new DimModeController();
            c.setUserMode(DimMode.OFF);
            c.setAmapPresenting(true);
            c.setNavigating(true);
            c.setShowPresentationOption(opt);
            c.setIdleFallbackToTheme(true);
            assertEquals(DimVisualState.OFF, c.resolveVisualState());
            assertEquals(DimMode.OFF, c.resolveEffectiveMode());
            assertFalse(c.isOemModeHintForTheme());
        }
    }

    @Test
    public void mapOnly_alwaysAndUnknown_gatesOnAmapPresentingAndBinaryIdleFallback() {
        int[] opts = {DimModeController.SHOW_OPT_UNKNOWN, DimModeController.SHOW_OPT_ALWAYS};
        for (int opt : opts) {
            DimModeController c = new DimModeController();
            c.setUserMode(DimMode.MAP_ONLY);
            c.setShowPresentationOption(opt);
            c.setAmapPresenting(false);
            c.setNavigating(false);
            c.setIdleFallbackToTheme(false);
            assertFalse(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());
            assertEquals(DimMode.OFF, c.resolveEffectiveMode());
            assertFalse(c.isOemModeHintForTheme());

            c.setIdleFallbackToTheme(true);
            assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
            assertEquals(DimMode.THEME, c.resolveEffectiveMode());
            assertFalse(c.isOemModeHintForTheme());

            // Cruise (amapPresenting=true, navigating=false) shows PURE_MAP in ALWAYS / UNKNOWN
            c.setAmapPresenting(true);
            assertTrue(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.PURE_MAP, c.resolveVisualState());
            assertEquals(DimMode.MAP_ONLY, c.resolveEffectiveMode());
        }
    }

    @Test
    public void mapOverlay_alwaysAndUnknown_gatesOnAmapPresentingAndBinaryIdleFallback() {
        int[] opts = {DimModeController.SHOW_OPT_UNKNOWN, DimModeController.SHOW_OPT_ALWAYS};
        for (int opt : opts) {
            DimModeController c = new DimModeController();
            c.setUserMode(DimMode.MAP_OVERLAY);
            c.setShowPresentationOption(opt);
            c.setAmapPresenting(false);
            c.setNavigating(false);
            c.setIdleFallbackToTheme(false);
            assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());

            c.setIdleFallbackToTheme(true);
            assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
            assertFalse(c.isOemModeHintForTheme());

            c.setAmapPresenting(true);
            assertTrue(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.MAP_OVERLAY, c.resolveVisualState());
            assertEquals(DimMode.MAP_OVERLAY, c.resolveEffectiveMode());
        }
    }

    @Test
    public void routeSet_followsOemMapVisibilityAndKeepsIdleThemeEnabledWhenChosen() {
        for (DimMode mode : new DimMode[] {DimMode.MAP_ONLY, DimMode.MAP_OVERLAY}) {
            DimVisualState expectedMap = (mode == DimMode.MAP_ONLY)
                    ? DimVisualState.PURE_MAP : DimVisualState.MAP_OVERLAY;
            DimModeController c = new DimModeController();
            c.setUserMode(mode);
            c.setShowPresentationOption(DimModeController.SHOW_OPT_ROUTE_SET);

            // Cruise (amapPresenting=true, navigating=false): OEM hides HDMI map -> IDLE_DEFAULT when fallback=false
            c.setAmapPresenting(true);
            c.setNavigating(false);
            c.setIdleFallbackToTheme(false);
            assertFalse(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());
            assertFalse(c.isOemModeHintForTheme());

            // User explicitly chose "回我的主题" -> IDLE_THEME MUST stay enabled (only non-blocking UI hint)
            c.setIdleFallbackToTheme(true);
            assertFalse(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
            assertTrue(c.isOemModeHintForTheme());

            // Start real navigation -> map becomes physically visible, switches to PURE_MAP / MAP_OVERLAY
            c.setNavigating(true);
            assertTrue(c.isAmapPhysicallyVisible());
            assertEquals(expectedMap, c.resolveVisualState());
            assertFalse(c.isOemModeHintForTheme());

            // Stop navigation back to cruise -> returns to IDLE_THEME (when fallback=true) or IDLE_DEFAULT (when false)
            c.setNavigating(false);
            assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
            assertTrue(c.isOemModeHintForTheme());

            c.setIdleFallbackToTheme(false);
            assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());
            assertFalse(c.isOemModeHintForTheme());

            // Active navigation but Amap has not drawn its first frame yet -> still not physically visible
            c.setAmapPresenting(false);
            c.setNavigating(true);
            assertFalse(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());
            // While navigating in routeSet, OEM allows HDMI map, so theme hint is false even if fallback=true
            c.setIdleFallbackToTheme(true);
            assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
            assertFalse(c.isOemModeHintForTheme());
        }
    }

    @Test
    public void never_neverShowsAmapMapAndStillKeepsIdleThemeEnabledWhenChosen() {
        for (DimMode mode : new DimMode[] {DimMode.MAP_ONLY, DimMode.MAP_OVERLAY}) {
            DimModeController c = new DimModeController();
            c.setUserMode(mode);
            c.setShowPresentationOption(DimModeController.SHOW_OPT_NEVER);
            c.setAmapPresenting(true);
            c.setNavigating(true);

            // Fallback = OEM -> 0 overlay, OEM native TBT arrows/lanes stay intact
            c.setIdleFallbackToTheme(false);
            assertFalse(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());
            assertFalse(c.isOemModeHintForTheme());

            // User explicitly chose "回我的主题" -> IDLE_THEME MUST stay enabled with non-blocking hint
            c.setIdleFallbackToTheme(true);
            assertFalse(c.isAmapPhysicallyVisible());
            assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
            assertTrue(c.isOemModeHintForTheme());
        }
    }

    @Test
    public void theme_alwaysRendersFullThemeAcrossAllOemOptionsWithNonBlockingHintOnly() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.THEME);
        c.setAmapPresenting(true);
        c.setIdleFallbackToTheme(false);

        // always(2) & unknown(-1): FULL_THEME, no hint
        c.setShowPresentationOption(DimModeController.SHOW_OPT_ALWAYS);
        c.setNavigating(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertEquals(DimMode.THEME, c.resolveEffectiveMode());
        assertFalse(c.isOemModeHintForTheme());

        c.setShowPresentationOption(DimModeController.SHOW_OPT_UNKNOWN);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertFalse(c.isOemModeHintForTheme());

        // routeSet(1): FULL_THEME ALWAYS enabled; hint only when not navigating
        c.setShowPresentationOption(DimModeController.SHOW_OPT_ROUTE_SET);
        c.setNavigating(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertTrue(c.isOemModeHintForTheme());

        c.setNavigating(true);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertFalse(c.isOemModeHintForTheme());

        // never(3): FULL_THEME ALWAYS enabled; hint always true
        c.setShowPresentationOption(DimModeController.SHOW_OPT_NEVER);
        c.setNavigating(true);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertTrue(c.isOemModeHintForTheme());
        c.setAmapPresenting(false);
        c.setNavigating(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertTrue(c.isOemModeHintForTheme());
    }

    @Test
    public void emergencyHide_overridesAnyMode() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.THEME);
        c.setShowPresentationOption(DimModeController.SHOW_OPT_NEVER);
        c.setEmergencyHidden(true);
        assertEquals(DimVisualState.OFF, c.resolveVisualState());
        assertFalse(c.isOemModeHintForTheme());
        c.setEmergencyHidden(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertTrue(c.isOemModeHintForTheme());
    }

    @Test
    public void oemShowOptionLabel_mapsAllKnownAndUnknownValues() {
        assertEquals("引导+地图", DimModeController.oemShowOptionLabel(DimModeController.SHOW_OPT_ROUTE_SET));
        assertEquals("始终显示", DimModeController.oemShowOptionLabel(DimModeController.SHOW_OPT_ALWAYS));
        assertEquals("仅引导", DimModeController.oemShowOptionLabel(DimModeController.SHOW_OPT_NEVER));
        assertEquals("待同步", DimModeController.oemShowOptionLabel(DimModeController.SHOW_OPT_UNKNOWN));
        assertEquals("待同步", DimModeController.oemShowOptionLabel(99));
    }
}
