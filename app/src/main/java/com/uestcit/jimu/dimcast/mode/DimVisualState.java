package com.uestcit.jimu.dimcast.mode;

/**
 * Resolved visual rendering state on Display 1 (DIM HDMI).
 * Separates user intent ({@link DimMode}) from whether Amap is actively presenting
 * and whether a shared idle fallback theme is configured.
 */
public enum DimVisualState {
    /** User selected OFF (or emergency hide): detach overlay and hand back to OEM cluster (keeps OEM navi cast). */
    OFF,
    /** User selected MAP_ONLY and Amap is presenting: pure map with zero overlay. */
    PURE_MAP,
    /** User selected MAP_OVERLAY and Amap is presenting: tight translucent overlay over map. */
    MAP_OVERLAY,
    /** User selected THEME: fullscreen opaque theme (never yields to navigation). */
    FULL_THEME,
    /** MAP_ONLY / MAP_OVERLAY while Amap is NOT presenting and no idle theme is set: OEM default. */
    IDLE_DEFAULT,
    /** MAP_ONLY / MAP_OVERLAY while Amap is NOT presenting and an idle theme is set: fullscreen theme. */
    IDLE_THEME;

    public boolean isFullscreenTheme() {
        return this == FULL_THEME || this == IDLE_THEME;
    }

    public boolean isDisplayActive() {
        return isFullscreenTheme() || this == MAP_OVERLAY;
    }

    public DimMode toLegacyEffectiveMode() {
        switch (this) {
            case OFF:
                return DimMode.OFF;
            case PURE_MAP:
                return DimMode.MAP_ONLY;
            case MAP_OVERLAY:
                return DimMode.MAP_OVERLAY;
            case FULL_THEME:
            case IDLE_THEME:
                return DimMode.THEME;
            case IDLE_DEFAULT:
            default:
                return DimMode.OFF;
        }
    }
}
