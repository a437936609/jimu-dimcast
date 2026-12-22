package com.uestcit.jimu.dimcast.mode;

/**
 * Pure Java state machine deciding the effective DIM visual state strictly per the 4-mode spec:
 * <ul>
 *   <li>{@code OFF}: always force-off cast and return to OEM cluster</li>
 *   <li>{@code MAP_ONLY}: pure Amap when Amap is presenting; otherwise active theme or OEM default</li>
 *   <li>{@code MAP_OVERLAY}: map + lyric overlay (active theme) when Amap is presenting; otherwise active theme or OEM default</li>
 *   <li>{@code THEME}: always fullscreen theme (no auto-yield on navigation)</li>
 * </ul>
 */
public final class DimModeController {
    private DimMode userMode = DimMode.MAP_OVERLAY;
    private boolean amapPresenting;
    private boolean idleFallbackToTheme;
    private boolean emergencyHidden;

    public synchronized DimMode getUserMode() {
        return userMode;
    }

    public synchronized void setUserMode(DimMode mode) {
        if (mode != null) {
            userMode = mode;
        }
    }

    public synchronized boolean isAmapPresenting() {
        return amapPresenting;
    }

    public synchronized void setAmapPresenting(boolean presenting) {
        amapPresenting = presenting;
    }

    public synchronized boolean isIdleFallbackToTheme() {
        return idleFallbackToTheme;
    }

    public synchronized void setIdleFallbackToTheme(boolean fallbackToTheme) {
        idleFallbackToTheme = fallbackToTheme;
    }

    public synchronized void setEmergencyHidden(boolean hidden) {
        emergencyHidden = hidden;
    }

    public synchronized boolean isEmergencyHidden() {
        return emergencyHidden;
    }

    public synchronized DimVisualState resolveVisualState() {
        if (emergencyHidden || userMode == DimMode.OFF) {
            return DimVisualState.OFF;
        }
        if (userMode == DimMode.THEME) {
            return DimVisualState.FULL_THEME;
        }
        if (!amapPresenting) {
            return idleFallbackToTheme ? DimVisualState.IDLE_THEME : DimVisualState.IDLE_DEFAULT;
        }
        return userMode == DimMode.MAP_ONLY ? DimVisualState.PURE_MAP : DimVisualState.MAP_OVERLAY;
    }

    public synchronized DimMode resolveEffectiveMode() {
        return resolveVisualState().toLegacyEffectiveMode();
    }
}
