package com.uestcit.jimu.dimcast.theme;

import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Immutable AST for declarative {@code dim-theme/v1} packages.
 */
public final class DimThemeModel {
    public static final String SCHEMA_V1 = "dim-theme/v1";
    public static final int DEFAULT_WIDTH = 1920;
    public static final int DEFAULT_HEIGHT = 720;

    public static final class BackgroundSpec {
        public final String type; // "gradient" | "image" | "color"
        public final String color;
        public final String topColor;
        public final String bottomColor;
        public final String accentGlow;
        public final String daySrc;
        public final String nightSrc;
        public final String parkVideoSrc;
        public final String scrimColor;
        public final boolean blurAlbumArtFallback;

        public BackgroundSpec(
                String type,
                String color,
                String topColor,
                String bottomColor,
                String accentGlow,
                String daySrc,
                String nightSrc,
                String parkVideoSrc,
                String scrimColor,
                boolean blurAlbumArtFallback) {
            this.type = type == null || type.isEmpty() ? "gradient" : type;
            this.color = safe(color);
            this.topColor = safe(topColor);
            this.bottomColor = safe(bottomColor);
            this.accentGlow = safe(accentGlow);
            this.daySrc = safe(daySrc);
            this.nightSrc = safe(nightSrc);
            this.parkVideoSrc = safe(parkVideoSrc);
            this.scrimColor = safe(scrimColor);
            this.blurAlbumArtFallback = blurAlbumArtFallback;
        }

        public static BackgroundSpec defaultGradient() {
            return new BackgroundSpec("gradient", "", "#0B1220", "#111D33", "#38BDF8", "", "", "", "", false);
        }
    }

    public static final class ViewportSpec {
        public final int x;
        public final int y;
        public final int w;
        public final int h;
        public final float borderRadius;
        public final float dimScrim;

        public ViewportSpec(int x, int y, int w, int h, float borderRadius, float dimScrim) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.borderRadius = Math.max(0f, borderRadius);
            this.dimScrim = Math.max(0f, Math.min(0.95f, dimScrim));
        }

        public boolean isFullUnmasked(int canvasW, int canvasH) {
            return x <= 0 && y <= 0 && w >= canvasW && h >= canvasH
                    && borderRadius <= 0.5f && dimScrim <= 0.005f;
        }
    }

    public static final class ConditionSpec {
        public final Boolean musicActive;
        public final Boolean playing;
        public final Boolean navigating;
        public final Boolean cruising;
        public final Boolean crossView;
        public final Boolean nightMode;
        public final String gearEquals;
        public final Boolean doorOpen;
        public final Boolean windowOpen;
        public final Boolean tireAlert;
        public final Boolean hasCamera;
        public final String driveModeEquals;
        public final Boolean beltUnbuckled;
        public final Boolean charging;
        public final Boolean warnActive;
        public final Boolean turnLeft;
        public final Boolean turnRight;
        public final Boolean hazard;
        public final Boolean lightHighBeam;
        public final Boolean lightLowBeam;
        public final Boolean lightPosition;
        public final Boolean lightFogFront;
        public final Boolean lightFogRear;
        public final Boolean autoHold;
        public final Boolean escSport;
        public final Boolean hdc;
        public final Boolean seatHeatActive;
        public final Boolean seatVentActive;
        public final Boolean steeringHeat;
        public final Boolean sunroofOpen;
        public final Boolean speeding;
        public final Boolean wpcCharging;
        public final Boolean handbrake;
        public final Boolean allLocked;
        public final Boolean engineRunning;
        public final Boolean phoneConnected;

        public ConditionSpec(
                Boolean musicActive,
                Boolean playing,
                Boolean navigating,
                Boolean cruising,
                Boolean crossView,
                Boolean nightMode,
                String gearEquals) {
            this(musicActive, playing, navigating, cruising, crossView, nightMode, gearEquals,
                    null, null, null, null, "", null, null, null);
        }

        public ConditionSpec(
                Boolean musicActive,
                Boolean playing,
                Boolean navigating,
                Boolean cruising,
                Boolean crossView,
                Boolean nightMode,
                String gearEquals,
                Boolean doorOpen,
                Boolean windowOpen,
                Boolean tireAlert,
                Boolean hasCamera,
                String driveModeEquals) {
            this(musicActive, playing, navigating, cruising, crossView, nightMode, gearEquals,
                    doorOpen, windowOpen, tireAlert, hasCamera, driveModeEquals, null, null, null);
        }

        public ConditionSpec(
                Boolean musicActive,
                Boolean playing,
                Boolean navigating,
                Boolean cruising,
                Boolean crossView,
                Boolean nightMode,
                String gearEquals,
                Boolean doorOpen,
                Boolean windowOpen,
                Boolean tireAlert,
                Boolean hasCamera,
                String driveModeEquals,
                Boolean beltUnbuckled,
                Boolean charging,
                Boolean warnActive) {
            this(musicActive, playing, navigating, cruising, crossView, nightMode, gearEquals,
                    doorOpen, windowOpen, tireAlert, hasCamera, driveModeEquals, beltUnbuckled, charging, warnActive,
                    null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
        }

        public ConditionSpec(
                Boolean musicActive,
                Boolean playing,
                Boolean navigating,
                Boolean cruising,
                Boolean crossView,
                Boolean nightMode,
                String gearEquals,
                Boolean doorOpen,
                Boolean windowOpen,
                Boolean tireAlert,
                Boolean hasCamera,
                String driveModeEquals,
                Boolean beltUnbuckled,
                Boolean charging,
                Boolean warnActive,
                Boolean turnLeft,
                Boolean turnRight,
                Boolean hazard,
                Boolean lightHighBeam,
                Boolean lightLowBeam,
                Boolean lightPosition,
                Boolean autoHold,
                Boolean escSport,
                Boolean hdc,
                Boolean seatHeatActive,
                Boolean steeringHeat,
                Boolean sunroofOpen,
                Boolean speeding,
                Boolean wpcCharging,
                Boolean phoneConnected) {
            this(musicActive, playing, navigating, cruising, crossView, nightMode, gearEquals,
                    doorOpen, windowOpen, tireAlert, hasCamera, driveModeEquals, beltUnbuckled, charging, warnActive,
                    turnLeft, turnRight, hazard, lightHighBeam, lightLowBeam, lightPosition, null, null,
                    autoHold, escSport, hdc, seatHeatActive, null, steeringHeat, sunroofOpen, speeding,
                    wpcCharging, null, null, null, phoneConnected);
        }

        public ConditionSpec(
                Boolean musicActive,
                Boolean playing,
                Boolean navigating,
                Boolean cruising,
                Boolean crossView,
                Boolean nightMode,
                String gearEquals,
                Boolean doorOpen,
                Boolean windowOpen,
                Boolean tireAlert,
                Boolean hasCamera,
                String driveModeEquals,
                Boolean beltUnbuckled,
                Boolean charging,
                Boolean warnActive,
                Boolean turnLeft,
                Boolean turnRight,
                Boolean hazard,
                Boolean lightHighBeam,
                Boolean lightLowBeam,
                Boolean lightPosition,
                Boolean lightFogFront,
                Boolean lightFogRear,
                Boolean autoHold,
                Boolean escSport,
                Boolean hdc,
                Boolean seatHeatActive,
                Boolean seatVentActive,
                Boolean steeringHeat,
                Boolean sunroofOpen,
                Boolean speeding,
                Boolean wpcCharging,
                Boolean handbrake,
                Boolean allLocked,
                Boolean engineRunning,
                Boolean phoneConnected) {
            this.musicActive = musicActive;
            this.playing = playing;
            this.navigating = navigating;
            this.cruising = cruising;
            this.crossView = crossView;
            this.nightMode = nightMode;
            this.gearEquals = gearEquals == null ? "" : gearEquals.trim();
            this.doorOpen = doorOpen;
            this.windowOpen = windowOpen;
            this.tireAlert = tireAlert;
            this.hasCamera = hasCamera;
            this.driveModeEquals = driveModeEquals == null ? "" : driveModeEquals.trim();
            this.beltUnbuckled = beltUnbuckled;
            this.charging = charging;
            this.warnActive = warnActive;
            this.turnLeft = turnLeft;
            this.turnRight = turnRight;
            this.hazard = hazard;
            this.lightHighBeam = lightHighBeam;
            this.lightLowBeam = lightLowBeam;
            this.lightPosition = lightPosition;
            this.lightFogFront = lightFogFront;
            this.lightFogRear = lightFogRear;
            this.autoHold = autoHold;
            this.escSport = escSport;
            this.hdc = hdc;
            this.seatHeatActive = seatHeatActive;
            this.seatVentActive = seatVentActive;
            this.steeringHeat = steeringHeat;
            this.sunroofOpen = sunroofOpen;
            this.speeding = speeding;
            this.wpcCharging = wpcCharging;
            this.handbrake = handbrake;
            this.allLocked = allLocked;
            this.engineRunning = engineRunning;
            this.phoneConnected = phoneConnected;
        }

        public boolean isEmpty() {
            return musicActive == null && playing == null && navigating == null
                    && cruising == null && crossView == null && nightMode == null
                    && gearEquals.isEmpty() && doorOpen == null && windowOpen == null
                    && tireAlert == null && hasCamera == null && driveModeEquals.isEmpty()
                    && beltUnbuckled == null && charging == null && warnActive == null
                    && turnLeft == null && turnRight == null && hazard == null
                    && lightHighBeam == null && lightLowBeam == null && lightPosition == null
                    && lightFogFront == null && lightFogRear == null
                    && autoHold == null && escSport == null && hdc == null
                    && seatHeatActive == null && seatVentActive == null && steeringHeat == null
                    && sunroofOpen == null && speeding == null && wpcCharging == null
                    && handbrake == null && allLocked == null && engineRunning == null
                    && phoneConnected == null;
        }
    }

    public static final class AdjustSpec {
        public final Integer x;
        public final Integer y;
        public final Integer w;
        public final Integer h;
        public final Float alpha;

        public AdjustSpec(Integer x, Integer y, Integer w, Integer h, Float alpha) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.alpha = alpha;
        }
    }

    public static final class LayerSpec {
        public final String id;
        public final String type; // image, svg_path, shape, text, clock, cover_art, lyric, progress, spectrum, group
        public final int x;
        public final int y;
        public final int w;
        public final int h;
        public final float radius;
        public final String color;
        public final String highlightColor;
        public final String background;
        public final String borderColor;
        public final float borderWidth;
        public final String strokeColor;
        public final float strokeWidth;
        public final float alpha;
        public final float size;
        public final String align; // left | center | right
        public final String format;
        public final String bind;
        public final String src;
        public final String pathData;
        public final int lines;
        public final boolean showTitleWhenNoLyric;
        public final boolean spinWhenPlaying;
        public final float min;
        public final float max;
        public final String valueBind;
        public final ConditionSpec when;
        public final AdjustSpec crossViewAdjust;
        public final List<LayerSpec> children;
        public final String font;
        public final boolean showTranslation;
        public final String dimColor;
        public final float warnThreshold;
        public final boolean hasWarnThreshold;
        public final String warnDirection; // "above" | "below"
        public final String warnColor;
        public final ConditionSpec warnWhen;
        public final boolean hidden;

        public LayerSpec(
                String id,
                String type,
                int x,
                int y,
                int w,
                int h,
                float radius,
                String color,
                String highlightColor,
                String background,
                String borderColor,
                float borderWidth,
                String strokeColor,
                float strokeWidth,
                float alpha,
                float size,
                String align,
                String format,
                String bind,
                String src,
                String pathData,
                int lines,
                boolean showTitleWhenNoLyric,
                boolean spinWhenPlaying,
                float min,
                float max,
                String valueBind,
                ConditionSpec when,
                AdjustSpec crossViewAdjust,
                List<LayerSpec> children) {
            this(id, type, x, y, w, h, radius, color, highlightColor, background, borderColor,
                    borderWidth, strokeColor, strokeWidth, alpha, size, align, format, bind, src,
                    pathData, lines, showTitleWhenNoLyric, spinWhenPlaying, min, max, valueBind,
                    when, crossViewAdjust, children,
                    "", false, "", Float.NaN, "above", "", null);
        }

        public LayerSpec(
                String id,
                String type,
                int x,
                int y,
                int w,
                int h,
                float radius,
                String color,
                String highlightColor,
                String background,
                String borderColor,
                float borderWidth,
                String strokeColor,
                float strokeWidth,
                float alpha,
                float size,
                String align,
                String format,
                String bind,
                String src,
                String pathData,
                int lines,
                boolean showTitleWhenNoLyric,
                boolean spinWhenPlaying,
                float min,
                float max,
                String valueBind,
                ConditionSpec when,
                AdjustSpec crossViewAdjust,
                List<LayerSpec> children,
                String font,
                boolean showTranslation,
                String dimColor,
                float warnThreshold,
                String warnDirection,
                String warnColor,
                ConditionSpec warnWhen) {
            this(id, type, x, y, w, h, radius, color, highlightColor, background, borderColor,
                    borderWidth, strokeColor, strokeWidth, alpha, size, align, format, bind, src,
                    pathData, lines, showTitleWhenNoLyric, spinWhenPlaying, min, max, valueBind,
                    when, crossViewAdjust, children, font, showTranslation, dimColor,
                    warnThreshold, warnDirection, warnColor, warnWhen, false);
        }

        public LayerSpec(
                String id,
                String type,
                int x,
                int y,
                int w,
                int h,
                float radius,
                String color,
                String highlightColor,
                String background,
                String borderColor,
                float borderWidth,
                String strokeColor,
                float strokeWidth,
                float alpha,
                float size,
                String align,
                String format,
                String bind,
                String src,
                String pathData,
                int lines,
                boolean showTitleWhenNoLyric,
                boolean spinWhenPlaying,
                float min,
                float max,
                String valueBind,
                ConditionSpec when,
                AdjustSpec crossViewAdjust,
                List<LayerSpec> children,
                String font,
                boolean showTranslation,
                String dimColor,
                float warnThreshold,
                String warnDirection,
                String warnColor,
                ConditionSpec warnWhen,
                boolean hidden) {
            this.id = safe(id);
            this.type = safe(type);
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.radius = Math.max(0f, radius);
            this.color = safe(color);
            this.highlightColor = safe(highlightColor);
            this.background = safe(background);
            this.borderColor = safe(borderColor);
            this.borderWidth = Math.max(0f, borderWidth);
            this.strokeColor = safe(strokeColor);
            this.strokeWidth = Math.max(0f, strokeWidth);
            this.alpha = Math.max(0f, Math.min(1f, alpha));
            this.size = Math.max(8f, size);
            this.align = align == null || align.isEmpty() ? "left" : align;
            this.format = safe(format);
            this.bind = safe(bind);
            this.src = safe(src);
            this.pathData = safe(pathData);
            this.lines = Math.max(1, Math.min(3, lines));
            this.showTitleWhenNoLyric = showTitleWhenNoLyric;
            this.spinWhenPlaying = spinWhenPlaying;
            this.min = min;
            this.max = max <= min ? min + 100f : max;
            this.valueBind = safe(valueBind);
            this.when = when;
            this.crossViewAdjust = crossViewAdjust;
            this.children = children == null ? Collections.emptyList() : Collections.unmodifiableList(children);
            this.font = safe(font);
            this.showTranslation = showTranslation;
            this.dimColor = safe(dimColor);
            this.hasWarnThreshold = Float.isFinite(warnThreshold);
            this.warnThreshold = warnThreshold;
            this.warnDirection = "below".equalsIgnoreCase(warnDirection) ? "below" : "above";
            this.warnColor = safe(warnColor);
            this.warnWhen = warnWhen;
            this.hidden = hidden;
        }
    }

    public final String schema;
    public final String id;
    public final String name;
    public final String author;
    public final String version;
    public final int width;
    public final int height;
    public final boolean supportsTheme;
    public final boolean supportsMapOverlay;
    public final Map<String, String> tokensDay;
    public final Map<String, String> tokensNight;
    public final Map<String, Map<String, String>> driveModeTokens;
    public final Map<String, String> fonts;
    public final BackgroundSpec background;
    public final List<LayerSpec> themeLayers;
    public final List<LayerSpec> mapOverlayLayers;
    public final ViewportSpec mapOverlayViewport;

    public DimThemeModel(
            String schema,
            String id,
            String name,
            String author,
            String version,
            int width,
            int height,
            boolean supportsTheme,
            boolean supportsMapOverlay,
            Map<String, String> tokensDay,
            Map<String, String> tokensNight,
            BackgroundSpec background,
            List<LayerSpec> themeLayers,
            List<LayerSpec> mapOverlayLayers) {
        this(schema, id, name, author, version, width, height, supportsTheme, supportsMapOverlay,
                tokensDay, tokensNight, Collections.emptyMap(), Collections.emptyMap(),
                background, themeLayers, mapOverlayLayers);
    }

    public DimThemeModel(
            String schema,
            String id,
            String name,
            String author,
            String version,
            int width,
            int height,
            boolean supportsTheme,
            boolean supportsMapOverlay,
            Map<String, String> tokensDay,
            Map<String, String> tokensNight,
            Map<String, Map<String, String>> driveModeTokens,
            Map<String, String> fonts,
            BackgroundSpec background,
            List<LayerSpec> themeLayers,
            List<LayerSpec> mapOverlayLayers) {
        this(schema, id, name, author, version, width, height, supportsTheme, supportsMapOverlay,
                tokensDay, tokensNight, driveModeTokens, fonts, background, themeLayers, mapOverlayLayers, null);
    }

    public DimThemeModel(
            String schema,
            String id,
            String name,
            String author,
            String version,
            int width,
            int height,
            boolean supportsTheme,
            boolean supportsMapOverlay,
            Map<String, String> tokensDay,
            Map<String, String> tokensNight,
            Map<String, Map<String, String>> driveModeTokens,
            Map<String, String> fonts,
            BackgroundSpec background,
            List<LayerSpec> themeLayers,
            List<LayerSpec> mapOverlayLayers,
            ViewportSpec mapOverlayViewport) {
        this.schema = safe(schema);
        this.id = safe(id);
        this.name = name == null || name.isEmpty() ? this.id : name;
        this.author = safe(author);
        this.version = safe(version);
        this.width = width > 0 ? width : DEFAULT_WIDTH;
        this.height = height > 0 ? height : DEFAULT_HEIGHT;
        this.supportsTheme = supportsTheme;
        this.supportsMapOverlay = supportsMapOverlay;
        this.tokensDay = tokensDay == null ? Collections.emptyMap() : Collections.unmodifiableMap(tokensDay);
        this.tokensNight = tokensNight == null ? Collections.emptyMap() : Collections.unmodifiableMap(tokensNight);
        this.driveModeTokens = driveModeTokens == null ? Collections.emptyMap() : Collections.unmodifiableMap(driveModeTokens);
        this.fonts = fonts == null ? Collections.emptyMap() : Collections.unmodifiableMap(fonts);
        this.background = background == null ? BackgroundSpec.defaultGradient() : background;
        this.themeLayers = themeLayers == null ? Collections.emptyList() : Collections.unmodifiableList(themeLayers);
        this.mapOverlayLayers = mapOverlayLayers == null ? Collections.emptyList() : Collections.unmodifiableList(mapOverlayLayers);
        this.mapOverlayViewport = mapOverlayViewport;
    }

    public String resolveToken(String raw, boolean nightMode) {
        return resolveToken(raw, nightMode, "");
    }

    public String resolveToken(String raw, boolean nightMode, String driveModeLabel) {
        if (raw == null || raw.isEmpty()) {
            return "";
        }
        if (!raw.startsWith("$")) {
            return raw;
        }
        String key = raw.substring(1);
        if (driveModeLabel != null && !driveModeLabel.isEmpty() && !driveModeTokens.isEmpty()) {
            String dmKey = driveModeLabel.trim().toUpperCase();
            Map<String, String> dmMap = driveModeTokens.get(dmKey);
            if (dmMap == null) {
                String enKey = toEnglishDriveMode(dmKey);
                if (!enKey.isEmpty()) {
                    dmMap = driveModeTokens.get(enKey);
                }
            }
            if (dmMap == null && dmKey.endsWith("+")) {
                dmMap = driveModeTokens.get(dmKey.substring(0, dmKey.length() - 1));
            }
            if (dmMap != null) {
                String dmVal = dmMap.get(key);
                if (dmVal != null && !dmVal.isEmpty()) {
                    return dmVal;
                }
            }
        }
        Map<String, String> primary = nightMode ? tokensNight : tokensDay;
        Map<String, String> fallback = nightMode ? tokensDay : tokensNight;
        String val = primary.get(key);
        if (val != null && !val.isEmpty()) {
            return val;
        }
        val = fallback.get(key);
        return val == null ? "" : val;
    }

    public static String toEnglishDriveMode(String mode) {
        if (mode == null) return "";
        String m = mode.trim();
        if ("经济".equals(m)) return "ECO";
        if ("舒适".equals(m)) return "COMFORT";
        if ("运动".equals(m)) return "SPORT";
        if ("越野".equals(m)) return "OFFROAD";
        if ("陡坡缓降".equals(m)) return "HDC";
        if ("纯电".equals(m)) return "PURE";
        if ("混动".equals(m)) return "HYBRID";
        if ("性能".equals(m)) return "POWER";
        if ("雪地".equals(m)) return "SNOW";
        if ("泥地".equals(m)) return "MUD";
        if ("岩石".equals(m)) return "ROCK";
        if ("插混".equals(m)) return "PHEV";
        if ("沙地".equals(m)) return "SAND";
        if ("四驱".equals(m)) return "AWD";
        if ("电量保持".equals(m)) return "SAVE";
        if ("节能混动".equals(m)) return "ECO-HEV";
        if ("标准".equals(m)) return "NORMAL";
        if ("智能四驱".equals(m)) return "EAWD";
        if ("极致节能".equals(m)) return "ECO+";
        if ("赛道".equals(m)) return "SPORT+";
        if ("自定义".equals(m)) return "CUSTOM";
        return "";
    }

    public boolean hasOverlayLyricLayer() {
        return containsLyricLayer(mapOverlayLayers);
    }

    public boolean hasThemeMapLayer() {
        return findMapLayer(themeLayers) != null;
    }

    public LayerSpec getFirstThemeMapLayer() {
        return findMapLayer(themeLayers);
    }

    public static LayerSpec findMapLayer(List<LayerSpec> layers) {
        if (layers == null) return null;
        for (LayerSpec l : layers) {
            if (l == null || l.hidden) continue;
            if ("map".equals(l.type)) return l;
            LayerSpec child = findMapLayer(l.children);
            if (child != null) return child;
        }
        return null;
    }

    public boolean hasActiveOverlayViewport() {
        return mapOverlayViewport != null && mapOverlayViewport.w > 0 && mapOverlayViewport.h > 0
                && !mapOverlayViewport.isFullUnmasked(width, height);
    }

    public boolean hasAnimatedLayer(boolean overlayMode) {
        return containsAnimatedLayer(overlayMode ? mapOverlayLayers : themeLayers);
    }

    public boolean hasClockLayer(boolean overlayMode, boolean requireSeconds) {
        return containsClockLayer(overlayMode ? mapOverlayLayers : themeLayers, requireSeconds);
    }

    private static boolean containsAnimatedLayer(List<LayerSpec> layers) {
        if (layers == null) return false;
        for (LayerSpec l : layers) {
            if (l == null || l.hidden) continue;
            if ("spectrum".equals(l.type) || "lyric".equals(l.type)) return true;
            if ("cover_art".equals(l.type) && l.spinWhenPlaying) return true;
            if (containsAnimatedLayer(l.children)) return true;
        }
        return false;
    }

    private static boolean containsClockLayer(List<LayerSpec> layers, boolean requireSeconds) {
        if (layers == null) return false;
        for (LayerSpec l : layers) {
            if (l == null || l.hidden) continue;
            if ("clock".equals(l.type)) {
                if (!requireSeconds || (l.format != null && l.format.contains("s"))) return true;
            }
            if (l.bind != null && (l.bind.contains("time.hhmm") || l.bind.contains("time.date")) && !requireSeconds) {
                return true;
            }
            if (containsClockLayer(l.children, requireSeconds)) return true;
        }
        return false;
    }

    private static boolean containsLyricLayer(List<LayerSpec> layers) {
        if (layers == null) return false;
        for (LayerSpec l : layers) {
            if (l == null || l.hidden) continue;
            if ("lyric".equals(l.type)) return true;
            if (containsLyricLayer(l.children)) return true;
        }
        return false;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
