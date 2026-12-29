package com.uestcit.jimu.dimcast.mode;

/**
 * Pure Java state machine deciding the effective DIM visual state strictly per the 4-mode spec
 * aligned with OEM cluster navigation map display modes ({@code showPresentationOption}):
 * <ul>
 *   <li>{@code OFF}: detach Jimu themes/overlays and return to OEM cluster behavior (preserves
 *       native Amap cluster cast and 3-finger fly-screen)</li>
 *   <li>{@code MAP_ONLY}: pure Amap when Amap map is physically visible per OEM option
 *       ({@code always(2)} / unknown {@code -1}: any {@code amapPresenting};
 *       {@code routeSet(1)} 引导+地图: {@code amapPresenting && navigating};
 *       {@code never(3)} 仅引导: never); otherwise active theme or OEM default</li>
 *   <li>{@code MAP_OVERLAY}: map + lyric overlay when Amap map is physically visible per OEM option;
 *       otherwise active theme or OEM default</li>
 *   <li>{@code THEME}: always fullscreen theme ({@link DimVisualState#FULL_THEME}) regardless of
 *       navigation or OEM map option; {@link #isOemModeHintForTheme()} only provides a non-blocking
 *       UI hint when OEM is in {@code routeSet(1)} non-navigating or {@code never(3)}</li>
 * </ul>
 */
public final class DimModeController {
    /** Unknown / not yet received from DIM MCU (OEM getShowPresentationOption() always returns -1). */
    public static final int SHOW_OPT_UNKNOWN = -1;
    /** OEM "引导+地图" (MQTT routeSet): cluster displays HDMI map only during active navigation. */
    public static final int SHOW_OPT_ROUTE_SET = 1;
    /** OEM "始终显示" (MQTT always): cluster displays HDMI map in both cruise and active navigation. */
    public static final int SHOW_OPT_ALWAYS = 2;
    /** OEM "仅引导" (MQTT never): cluster never displays HDMI map; shows native TBT arrows/lanes only. */
    public static final int SHOW_OPT_NEVER = 3;

    private DimMode userMode = DimMode.MAP_OVERLAY;
    private boolean amapPresenting;
    private boolean navigating;
    private int showPresentationOption = SHOW_OPT_UNKNOWN;
    private boolean idleFallbackToTheme;
    private boolean emergencyHidden;

    /**
     * Pure helper judging whether Amap's cluster map is physically shown by the OEM DIM MCU.
     * Unknown ({@code -1}) or unrecognized options default to {@code always(2)} behavior so older
     * naviservice builds or fresh boots before first MCU option change keep working seamlessly.
     */
    public static boolean isAmapPhysicallyVisible(
            boolean amapPresenting, boolean navigating, int showPresentationOption) {
        if (!amapPresenting) {
            return false;
        }
        if (showPresentationOption == SHOW_OPT_NEVER) {
            return false;
        }
        if (showPresentationOption == SHOW_OPT_ROUTE_SET) {
            return navigating;
        }
        return true;
    }

    /**
     * Pure non-blocking UI hint: true when the resolved state is a fullscreen theme
     * ({@link DimVisualState#FULL_THEME} or {@link DimVisualState#IDLE_THEME}) while the OEM cluster
     * map option is {@code never(3)} or {@code routeSet(1)} without active navigation.
     * Never suppresses or disables user-selected theme / idle-theme fallback.
     */
    public static boolean isOemModeHintForTheme(
            DimVisualState state, int showPresentationOption, boolean navigating) {
        if (state == null || !state.isFullscreenTheme()) {
            return false;
        }
        if (showPresentationOption == SHOW_OPT_NEVER) {
            return true;
        }
        return showPresentationOption == SHOW_OPT_ROUTE_SET && !navigating;
    }

    public static String oemShowOptionLabel(int showPresentationOption) {
        switch (showPresentationOption) {
            case SHOW_OPT_ROUTE_SET:
                return "引导+地图";
            case SHOW_OPT_ALWAYS:
                return "始终显示";
            case SHOW_OPT_NEVER:
                return "仅引导";
            default:
                return "待同步";
        }
    }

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

    public synchronized boolean isNavigating() {
        return navigating;
    }

    public synchronized void setNavigating(boolean navigating) {
        this.navigating = navigating;
    }

    public synchronized int getShowPresentationOption() {
        return showPresentationOption;
    }

    public synchronized void setShowPresentationOption(int option) {
        this.showPresentationOption = option;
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

    public synchronized boolean isAmapPhysicallyVisible() {
        return isAmapPhysicallyVisible(amapPresenting, navigating, showPresentationOption);
    }

    public synchronized DimVisualState resolveVisualState() {
        if (emergencyHidden || userMode == DimMode.OFF) {
            return DimVisualState.OFF;
        }
        if (userMode == DimMode.THEME) {
            return DimVisualState.FULL_THEME;
        }
        if (!isAmapPhysicallyVisible()) {
            return idleFallbackToTheme ? DimVisualState.IDLE_THEME : DimVisualState.IDLE_DEFAULT;
        }
        return userMode == DimMode.MAP_ONLY ? DimVisualState.PURE_MAP : DimVisualState.MAP_OVERLAY;
    }

    public synchronized boolean isOemModeHintForTheme() {
        return isOemModeHintForTheme(resolveVisualState(), showPresentationOption, navigating);
    }

    public synchronized DimMode resolveEffectiveMode() {
        return resolveVisualState().toLegacyEffectiveMode();
    }
}
