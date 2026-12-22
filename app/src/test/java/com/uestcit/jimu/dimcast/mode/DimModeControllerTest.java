package com.uestcit.jimu.dimcast.mode;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class DimModeControllerTest {
    @Test
    public void off_alwaysForcesOffRegardlessOfAmapOrIdleFallback() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.OFF);
        c.setAmapPresenting(true);
        c.setIdleFallbackToTheme(true);
        assertEquals(DimVisualState.OFF, c.resolveVisualState());
        assertEquals(DimMode.OFF, c.resolveEffectiveMode());
    }

    @Test
    public void mapOnly_gatesOnAmapPresentingAndBinaryIdleFallback() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.MAP_ONLY);
        c.setAmapPresenting(false);
        c.setIdleFallbackToTheme(false);
        assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());
        assertEquals(DimMode.OFF, c.resolveEffectiveMode());

        c.setIdleFallbackToTheme(true);
        assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());
        assertEquals(DimMode.THEME, c.resolveEffectiveMode());

        c.setAmapPresenting(true);
        assertEquals(DimVisualState.PURE_MAP, c.resolveVisualState());
        assertEquals(DimMode.MAP_ONLY, c.resolveEffectiveMode());
    }

    @Test
    public void mapOverlay_gatesOnAmapPresentingAndBinaryIdleFallback() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.MAP_OVERLAY);
        c.setAmapPresenting(false);
        c.setIdleFallbackToTheme(false);
        assertEquals(DimVisualState.IDLE_DEFAULT, c.resolveVisualState());

        c.setIdleFallbackToTheme(true);
        assertEquals(DimVisualState.IDLE_THEME, c.resolveVisualState());

        c.setAmapPresenting(true);
        assertEquals(DimVisualState.MAP_OVERLAY, c.resolveVisualState());
        assertEquals(DimMode.MAP_OVERLAY, c.resolveEffectiveMode());
    }

    @Test
    public void theme_alwaysRendersFullThemeEvenWhenAmapIsPresenting() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.THEME);
        c.setAmapPresenting(true);
        c.setIdleFallbackToTheme(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
        assertEquals(DimMode.THEME, c.resolveEffectiveMode());

        c.setAmapPresenting(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
    }

    @Test
    public void emergencyHide_overridesAnyMode() {
        DimModeController c = new DimModeController();
        c.setUserMode(DimMode.THEME);
        c.setEmergencyHidden(true);
        assertEquals(DimVisualState.OFF, c.resolveVisualState());
        c.setEmergencyHidden(false);
        assertEquals(DimVisualState.FULL_THEME, c.resolveVisualState());
    }
}
