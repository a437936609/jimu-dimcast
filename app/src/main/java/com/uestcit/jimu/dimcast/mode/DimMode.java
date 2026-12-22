package com.uestcit.jimu.dimcast.mode;

public enum DimMode {
    OFF,
    MAP_ONLY,
    MAP_OVERLAY,
    THEME;

    public static DimMode fromName(String raw, DimMode fallback) {
        if (raw == null) {
            return fallback;
        }
        String normalized = raw.trim().toUpperCase();
        for (DimMode m : values()) {
            if (m.name().equals(normalized)) {
                return m;
            }
        }
        return fallback;
    }
}
