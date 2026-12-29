package com.uestcit.jimu.dimcast.data;

import android.content.Context;
import android.content.SharedPreferences;
import com.uestcit.jimu.dimcast.mode.DimMode;

public final class DimPreferences {
    private static final String PREF_NAME = "dimcast_prefs";
    private static final String KEY_MODE = "user_mode";
    private static final String KEY_THEME_ID = "theme_id";
    private static final String KEY_IDLE_FALLBACK_THEME = "idle_fallback_theme";
    private static final String KEY_OFFSET_X = "offset_x";
    private static final String KEY_OFFSET_Y = "offset_y";
    private static final String KEY_FONT_SCALE = "font_scale";
    private static final String KEY_NIGHT_DIM = "night_dim_factor";
    private static final String KEY_PILL_ALPHA = "pill_alpha";
    private static final String KEY_CALIBRATOR = "show_calibrator";
    private static final String KEY_QUICK_BALL = "show_quick_ball";
    private static final String KEY_DEBUG_HUD = "show_debug_hud";
    private static final String KEY_SIGNAL_OVERRIDES = "signal_priority_overrides";
    private static final String KEY_OBD_BLE_MAC = "obd_ble_mac";
    private static final String KEY_OBD_BLE_NAME = "obd_ble_name";
    private static final String KEY_OBD_BLE_PIN = "obd_ble_pin";
    private static final String KEY_OBD_AUTO_CONNECT = "obd_auto_connect";
    private static final String KEY_OBD_AUTO_TELEMETRY = "obd_auto_telemetry";
    private static final String KEY_OBD_OTA_URL = "obd_ota_url";
    private static final String KEY_OVERSPEED_ALERT_MODE = "overspeed_alert_mode";
    private static final String KEY_OVERSPEED_ALLOW_IN_THEME = "overspeed_allow_in_theme";
    private static final String KEY_OVERSPEED_COLOR_STYLE = "overspeed_color_style";
    private static final String KEY_OVERSPEED_EDGE_SCOPE = "overspeed_edge_scope";
    private static final String KEY_OVERSPEED_INTENSITY_PCT = "overspeed_intensity_pct";
    private static final String KEY_OVERSPEED_WIDTH_PCT = "overspeed_width_pct";
    private static final String KEY_OVERSPEED_PULSE_SPEED_PCT = "overspeed_pulse_speed_pct";
    private static final String KEY_OVERSPEED_NIGHT_INTENSITY_PCT = "overspeed_night_intensity_pct";
    private static final String KEY_OVERSPEED_CAN_OFFSET_KMH = "overspeed_can_offset_kmh";
    private static final String KEY_OVERSPEED_PRESET_VER = "overspeed_preset_ver";
    private static final int CURRENT_OVERSPEED_PRESET_VER = 2;

    public static final DimMode DEFAULT_USER_MODE = DimMode.MAP_OVERLAY;
    public static final com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy DEFAULT_OVERSPEED_ALERT_POLICY =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT;
    public static final boolean DEFAULT_OVERSPEED_ALLOW_IN_THEME = true;
    public static final com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle DEFAULT_OVERSPEED_COLOR_STYLE =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle.CRIMSON;
    public static final com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope DEFAULT_OVERSPEED_EDGE_SCOPE =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope.FULL_CURVE;
    public static final int DEFAULT_OVERSPEED_INTENSITY_PCT =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_INTENSITY_PCT;
    public static final int DEFAULT_OVERSPEED_WIDTH_PCT =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_WIDTH_PCT;
    public static final int DEFAULT_OVERSPEED_PULSE_SPEED_PCT =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_PULSE_SPEED_PCT;
    public static final int DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT;
    public static final int DEFAULT_OVERSPEED_CAN_OFFSET_KMH =
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_CAN_OFFSET_KMH;
    public static final String DEFAULT_THEME_ID = "default_minimal";
    public static final boolean DEFAULT_IDLE_FALLBACK_THEME = false;
    public static final int DEFAULT_OFFSET_X = 0;
    public static final int DEFAULT_OFFSET_Y = 0;
    public static final float DEFAULT_FONT_SCALE = 1.0f;
    public static final float DEFAULT_NIGHT_DIM = 0.58f;
    public static final float DEFAULT_PILL_ALPHA = 0.90f;
    public static final float MIN_FONT_SCALE = 0.50f;
    public static final float MAX_FONT_SCALE = 2.00f;
    public static final float MIN_NIGHT_DIM = 0.00f;
    public static final float MAX_NIGHT_DIM = 1.00f;
    public static final float MIN_PILL_ALPHA = 0.00f;
    public static final float MAX_PILL_ALPHA = 1.00f;
    public static final boolean DEFAULT_SHOW_CALIBRATOR = false;
    public static final boolean DEFAULT_SHOW_QUICK_BALL = false;
    public static final boolean DEFAULT_SHOW_DEBUG_HUD = false;

    private final SharedPreferences prefs;

    public DimPreferences(Context context) {
        this.prefs = context.getApplicationContext().getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE);
        migrateOverspeedDefaultsIfUntouched();
    }

    /**
     * One-time upgrade from early uncalibrated test baseline (100/100/100/75) to the calibrated
     * Lynk & Co 12.3" cockpit preset (115/110/120/65), preserving any user-customized values.
     */
    private void migrateOverspeedDefaultsIfUntouched() {
        int curVer = prefs.getInt(KEY_OVERSPEED_PRESET_VER, 0);
        if (curVer >= CURRENT_OVERSPEED_PRESET_VER) {
            return;
        }
        SharedPreferences.Editor ed = prefs.edit().putInt(KEY_OVERSPEED_PRESET_VER, CURRENT_OVERSPEED_PRESET_VER);
        if (curVer < 1) {
            boolean hasLegacyKeys = prefs.contains(KEY_OVERSPEED_INTENSITY_PCT)
                    || prefs.contains(KEY_OVERSPEED_WIDTH_PCT)
                    || prefs.contains(KEY_OVERSPEED_PULSE_SPEED_PCT)
                    || prefs.contains(KEY_OVERSPEED_NIGHT_INTENSITY_PCT);
            if (hasLegacyKeys) {
                int oldInt = prefs.getInt(KEY_OVERSPEED_INTENSITY_PCT, 100);
                int oldWid = prefs.getInt(KEY_OVERSPEED_WIDTH_PCT, 100);
                int oldSpd = prefs.getInt(KEY_OVERSPEED_PULSE_SPEED_PCT, 100);
                int oldNgt = prefs.getInt(KEY_OVERSPEED_NIGHT_INTENSITY_PCT, 75);
                if (oldInt == 100 && oldWid == 100 && oldSpd == 100 && oldNgt == 75) {
                    ed.putInt(KEY_OVERSPEED_INTENSITY_PCT, DEFAULT_OVERSPEED_INTENSITY_PCT)
                            .putInt(KEY_OVERSPEED_WIDTH_PCT, DEFAULT_OVERSPEED_WIDTH_PCT)
                            .putInt(KEY_OVERSPEED_PULSE_SPEED_PCT, DEFAULT_OVERSPEED_PULSE_SPEED_PCT)
                            .putInt(KEY_OVERSPEED_NIGHT_INTENSITY_PCT, DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT);
                }
            }
        }
        if (curVer < 2 && prefs.contains(KEY_OVERSPEED_ALERT_MODE)) {
            String oldPolicy = prefs.getString(KEY_OVERSPEED_ALERT_MODE, "");
            if ("CAMERA_ANY".equalsIgnoreCase(oldPolicy)) {
                ed.putString(KEY_OVERSPEED_ALERT_MODE, DEFAULT_OVERSPEED_ALERT_POLICY.name());
            }
        }
        ed.apply();
    }

    public DimMode getUserMode() {
        return DimMode.fromName(prefs.getString(KEY_MODE, DEFAULT_USER_MODE.name()), DEFAULT_USER_MODE);
    }

    public void setUserMode(DimMode mode) {
        prefs.edit().putString(KEY_MODE, (mode == null ? DEFAULT_USER_MODE : mode).name()).apply();
    }

    public String getThemeId() {
        return prefs.getString(KEY_THEME_ID, DEFAULT_THEME_ID);
    }

    public void setThemeId(String id) {
        prefs.edit().putString(KEY_THEME_ID, id == null || id.isEmpty() ? DEFAULT_THEME_ID : id).apply();
    }

    /**
     * When Amap is not presenting in {@code MAP_ONLY} / {@code MAP_OVERLAY}:
     * {@code false} keeps OEM cluster default; {@code true} falls back to active {@link #getThemeId()}.
     */
    public boolean isIdleFallbackToTheme() {
        return prefs.getBoolean(KEY_IDLE_FALLBACK_THEME, DEFAULT_IDLE_FALLBACK_THEME);
    }

    public void setIdleFallbackToTheme(boolean fallbackToTheme) {
        prefs.edit().putBoolean(KEY_IDLE_FALLBACK_THEME, fallbackToTheme).apply();
    }

    public int getOffsetX() { return prefs.getInt(KEY_OFFSET_X, DEFAULT_OFFSET_X); }
    public void setOffsetX(int v) { prefs.edit().putInt(KEY_OFFSET_X, clamp(v, -200, 200)).apply(); }

    public int getOffsetY() { return prefs.getInt(KEY_OFFSET_Y, DEFAULT_OFFSET_Y); }
    public void setOffsetY(int v) { prefs.edit().putInt(KEY_OFFSET_Y, clamp(v, -200, 200)).apply(); }

    public float getFontScale() { return prefs.getFloat(KEY_FONT_SCALE, DEFAULT_FONT_SCALE); }
    public void setFontScale(float v) { prefs.edit().putFloat(KEY_FONT_SCALE, clampF(v, MIN_FONT_SCALE, MAX_FONT_SCALE)).apply(); }

    public float getNightDimFactor() { return prefs.getFloat(KEY_NIGHT_DIM, DEFAULT_NIGHT_DIM); }
    public void setNightDimFactor(float v) { prefs.edit().putFloat(KEY_NIGHT_DIM, clampF(v, MIN_NIGHT_DIM, MAX_NIGHT_DIM)).apply(); }

    public float getPillAlpha() { return prefs.getFloat(KEY_PILL_ALPHA, DEFAULT_PILL_ALPHA); }
    public void setPillAlpha(float v) { prefs.edit().putFloat(KEY_PILL_ALPHA, clampF(v, MIN_PILL_ALPHA, MAX_PILL_ALPHA)).apply(); }

    public boolean isShowCalibrator() { return prefs.getBoolean(KEY_CALIBRATOR, DEFAULT_SHOW_CALIBRATOR); }
    public void setShowCalibrator(boolean v) { prefs.edit().putBoolean(KEY_CALIBRATOR, v).apply(); }

    public boolean isShowQuickBall() { return prefs.getBoolean(KEY_QUICK_BALL, DEFAULT_SHOW_QUICK_BALL); }
    public void setShowQuickBall(boolean v) { prefs.edit().putBoolean(KEY_QUICK_BALL, v).apply(); }

    public boolean isShowDebugHud() { return prefs.getBoolean(KEY_DEBUG_HUD, DEFAULT_SHOW_DEBUG_HUD); }
    public void setShowDebugHud(boolean v) { prefs.edit().putBoolean(KEY_DEBUG_HUD, v).apply(); }

    public com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy getOverspeedAlertPolicy() {
        return com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy.fromName(
                prefs.getString(KEY_OVERSPEED_ALERT_MODE, DEFAULT_OVERSPEED_ALERT_POLICY.name()),
                DEFAULT_OVERSPEED_ALERT_POLICY);
    }

    public void setOverspeedAlertPolicy(com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy policy) {
        com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy safe =
                policy == null ? DEFAULT_OVERSPEED_ALERT_POLICY : policy;
        prefs.edit().putString(KEY_OVERSPEED_ALERT_MODE, safe.name()).apply();
    }

    public boolean isOverspeedAllowInTheme() {
        return prefs.getBoolean(KEY_OVERSPEED_ALLOW_IN_THEME, DEFAULT_OVERSPEED_ALLOW_IN_THEME);
    }

    public void setOverspeedAllowInTheme(boolean allow) {
        prefs.edit().putBoolean(KEY_OVERSPEED_ALLOW_IN_THEME, allow).apply();
    }

    public com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle getOverspeedColorStyle() {
        return com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle.fromName(
                prefs.getString(KEY_OVERSPEED_COLOR_STYLE, DEFAULT_OVERSPEED_COLOR_STYLE.name()),
                DEFAULT_OVERSPEED_COLOR_STYLE);
    }

    public void setOverspeedColorStyle(com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle style) {
        com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle safe =
                style == null ? DEFAULT_OVERSPEED_COLOR_STYLE : style;
        prefs.edit().putString(KEY_OVERSPEED_COLOR_STYLE, safe.name()).apply();
    }

    public com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope getOverspeedEdgeScope() {
        return com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope.fromName(
                prefs.getString(KEY_OVERSPEED_EDGE_SCOPE, DEFAULT_OVERSPEED_EDGE_SCOPE.name()),
                DEFAULT_OVERSPEED_EDGE_SCOPE);
    }

    public void setOverspeedEdgeScope(com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope scope) {
        com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope safe =
                scope == null ? DEFAULT_OVERSPEED_EDGE_SCOPE : scope;
        prefs.edit().putString(KEY_OVERSPEED_EDGE_SCOPE, safe.name()).apply();
    }

    public int getOverspeedIntensityPct() {
        return clamp(
                prefs.getInt(KEY_OVERSPEED_INTENSITY_PCT, DEFAULT_OVERSPEED_INTENSITY_PCT),
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_INTENSITY_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_INTENSITY_PCT);
    }

    public void setOverspeedIntensityPct(int pct) {
        prefs.edit().putInt(KEY_OVERSPEED_INTENSITY_PCT, clamp(
                pct,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_INTENSITY_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_INTENSITY_PCT)).apply();
    }

    public int getOverspeedWidthPct() {
        return clamp(
                prefs.getInt(KEY_OVERSPEED_WIDTH_PCT, DEFAULT_OVERSPEED_WIDTH_PCT),
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_WIDTH_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_WIDTH_PCT);
    }

    public void setOverspeedWidthPct(int pct) {
        prefs.edit().putInt(KEY_OVERSPEED_WIDTH_PCT, clamp(
                pct,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_WIDTH_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_WIDTH_PCT)).apply();
    }

    public int getOverspeedPulseSpeedPct() {
        return com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.normalizePulseSpeedPct(
                prefs.getInt(KEY_OVERSPEED_PULSE_SPEED_PCT, DEFAULT_OVERSPEED_PULSE_SPEED_PCT));
    }

    public void setOverspeedPulseSpeedPct(int pct) {
        prefs.edit().putInt(KEY_OVERSPEED_PULSE_SPEED_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.normalizePulseSpeedPct(pct)).apply();
    }

    public int getOverspeedNightIntensityPct() {
        return clamp(
                prefs.getInt(KEY_OVERSPEED_NIGHT_INTENSITY_PCT, DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT),
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_NIGHT_INTENSITY_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_NIGHT_INTENSITY_PCT);
    }

    public void setOverspeedNightIntensityPct(int pct) {
        prefs.edit().putInt(KEY_OVERSPEED_NIGHT_INTENSITY_PCT, clamp(
                pct,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_NIGHT_INTENSITY_PCT,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_NIGHT_INTENSITY_PCT)).apply();
    }

    public int getOverspeedCanOffsetKmh() {
        return clamp(
                prefs.getInt(KEY_OVERSPEED_CAN_OFFSET_KMH, DEFAULT_OVERSPEED_CAN_OFFSET_KMH),
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_CAN_OFFSET_KMH,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_CAN_OFFSET_KMH);
    }

    public void setOverspeedCanOffsetKmh(int offsetKmh) {
        prefs.edit().putInt(KEY_OVERSPEED_CAN_OFFSET_KMH, clamp(
                offsetKmh,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MIN_OVERSPEED_CAN_OFFSET_KMH,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_OVERSPEED_CAN_OFFSET_KMH)).apply();
    }

    /**
     * Optional debug override for {@code VehicleSignalProfile} priority orders, e.g.
     * {@code "RPM=BLE_IPC,ADAPT_API;SPEED_KMH=VHAL,ADAPT_API"}. Empty uses built-in profile.
     */
    public String getSignalPriorityOverrides() { return prefs.getString(KEY_SIGNAL_OVERRIDES, ""); }
    public void setSignalPriorityOverrides(String raw) {
        prefs.edit().putString(KEY_SIGNAL_OVERRIDES, raw == null ? "" : raw.trim()).apply();
    }

    public String getObdBleMac() { return prefs.getString(KEY_OBD_BLE_MAC, ""); }
    public void setObdBleMac(String mac) {
        prefs.edit().putString(KEY_OBD_BLE_MAC, mac == null ? "" : mac.trim()).apply();
    }

    public String getObdBleName() { return prefs.getString(KEY_OBD_BLE_NAME, ""); }
    public void setObdBleName(String name) {
        prefs.edit().putString(KEY_OBD_BLE_NAME, name == null ? "" : name.trim()).apply();
    }

    public String getObdBlePin() { return prefs.getString(KEY_OBD_BLE_PIN, ""); }
    public void setObdBlePin(String pin) {
        prefs.edit().putString(KEY_OBD_BLE_PIN, pin == null ? "" : pin.trim()).apply();
    }

    public boolean isObdAutoConnect() { return prefs.getBoolean(KEY_OBD_AUTO_CONNECT, false); }
    public void setObdAutoConnect(boolean enabled) {
        prefs.edit().putBoolean(KEY_OBD_AUTO_CONNECT, enabled).apply();
    }

    public boolean isObdAutoTelemetry() { return prefs.getBoolean(KEY_OBD_AUTO_TELEMETRY, true); }
    public void setObdAutoTelemetry(boolean enabled) {
        prefs.edit().putBoolean(KEY_OBD_AUTO_TELEMETRY, enabled).apply();
    }

    public String getObdOtaUrl() {
        String u = prefs.getString(KEY_OBD_OTA_URL, "");
        return (u == null || u.trim().isEmpty())
                ? com.uestcit.jimu.dimcast.ble.JimuObdProtocol.DEFAULT_OTA_MANIFEST_URL
                : u.trim();
    }
    public void setObdOtaUrl(String url) {
        prefs.edit().putString(KEY_OBD_OTA_URL, url == null ? "" : url.trim()).apply();
    }

    public void clearObdPairing() {
        prefs.edit()
                .remove(KEY_OBD_BLE_MAC)
                .remove(KEY_OBD_BLE_NAME)
                .remove(KEY_OBD_BLE_PIN)
                .putBoolean(KEY_OBD_AUTO_CONNECT, false)
                .apply();
    }

    /** Resets only layout fine-tune parameters and calibrator overlay, preserving mode and active theme. */
    public void resetTuning() {
        prefs.edit()
                .putInt(KEY_OFFSET_X, DEFAULT_OFFSET_X)
                .putInt(KEY_OFFSET_Y, DEFAULT_OFFSET_Y)
                .putFloat(KEY_FONT_SCALE, DEFAULT_FONT_SCALE)
                .putFloat(KEY_NIGHT_DIM, DEFAULT_NIGHT_DIM)
                .putFloat(KEY_PILL_ALPHA, DEFAULT_PILL_ALPHA)
                .putBoolean(KEY_CALIBRATOR, DEFAULT_SHOW_CALIBRATOR)
                .apply();
    }

    /** Resets only overspeed alert policy and visual/fallback parameters, preserving layout & theme. */
    public void resetOverspeedConfig() {
        prefs.edit()
                .putString(KEY_OVERSPEED_ALERT_MODE, DEFAULT_OVERSPEED_ALERT_POLICY.name())
                .putBoolean(KEY_OVERSPEED_ALLOW_IN_THEME, DEFAULT_OVERSPEED_ALLOW_IN_THEME)
                .putString(KEY_OVERSPEED_COLOR_STYLE, DEFAULT_OVERSPEED_COLOR_STYLE.name())
                .putString(KEY_OVERSPEED_EDGE_SCOPE, DEFAULT_OVERSPEED_EDGE_SCOPE.name())
                .putInt(KEY_OVERSPEED_INTENSITY_PCT, DEFAULT_OVERSPEED_INTENSITY_PCT)
                .putInt(KEY_OVERSPEED_WIDTH_PCT, DEFAULT_OVERSPEED_WIDTH_PCT)
                .putInt(KEY_OVERSPEED_PULSE_SPEED_PCT, DEFAULT_OVERSPEED_PULSE_SPEED_PCT)
                .putInt(KEY_OVERSPEED_NIGHT_INTENSITY_PCT, DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT)
                .putInt(KEY_OVERSPEED_CAN_OFFSET_KMH, DEFAULT_OVERSPEED_CAN_OFFSET_KMH)
                .apply();
    }

    /** Restores every preference to factory default (imported theme files on disk are preserved). */
    public void resetAll() {
        prefs.edit()
                .putString(KEY_MODE, DEFAULT_USER_MODE.name())
                .putString(KEY_THEME_ID, DEFAULT_THEME_ID)
                .putBoolean(KEY_IDLE_FALLBACK_THEME, DEFAULT_IDLE_FALLBACK_THEME)
                .putInt(KEY_OFFSET_X, DEFAULT_OFFSET_X)
                .putInt(KEY_OFFSET_Y, DEFAULT_OFFSET_Y)
                .putFloat(KEY_FONT_SCALE, DEFAULT_FONT_SCALE)
                .putFloat(KEY_NIGHT_DIM, DEFAULT_NIGHT_DIM)
                .putFloat(KEY_PILL_ALPHA, DEFAULT_PILL_ALPHA)
                .putBoolean(KEY_CALIBRATOR, DEFAULT_SHOW_CALIBRATOR)
                .putBoolean(KEY_QUICK_BALL, DEFAULT_SHOW_QUICK_BALL)
                .putBoolean(KEY_DEBUG_HUD, DEFAULT_SHOW_DEBUG_HUD)
                .putString(KEY_OVERSPEED_ALERT_MODE, DEFAULT_OVERSPEED_ALERT_POLICY.name())
                .putBoolean(KEY_OVERSPEED_ALLOW_IN_THEME, DEFAULT_OVERSPEED_ALLOW_IN_THEME)
                .putString(KEY_OVERSPEED_COLOR_STYLE, DEFAULT_OVERSPEED_COLOR_STYLE.name())
                .putString(KEY_OVERSPEED_EDGE_SCOPE, DEFAULT_OVERSPEED_EDGE_SCOPE.name())
                .putInt(KEY_OVERSPEED_INTENSITY_PCT, DEFAULT_OVERSPEED_INTENSITY_PCT)
                .putInt(KEY_OVERSPEED_WIDTH_PCT, DEFAULT_OVERSPEED_WIDTH_PCT)
                .putInt(KEY_OVERSPEED_PULSE_SPEED_PCT, DEFAULT_OVERSPEED_PULSE_SPEED_PCT)
                .putInt(KEY_OVERSPEED_NIGHT_INTENSITY_PCT, DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT)
                .putInt(KEY_OVERSPEED_CAN_OFFSET_KMH, DEFAULT_OVERSPEED_CAN_OFFSET_KMH)
                .putString(KEY_SIGNAL_OVERRIDES, "")
                .apply();
    }

    public static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    public static float clampF(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
