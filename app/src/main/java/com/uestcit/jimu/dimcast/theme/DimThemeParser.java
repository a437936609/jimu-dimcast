package com.uestcit.jimu.dimcast.theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Strict parser and validator for {@code dim-theme/v1} JSON documents.
 * Rejects path traversal in asset references and clamps coordinates/counts safely.
 */
public final class DimThemeParser {
    private static final int MAX_LAYERS = 128;
    private static final int MAX_DEPTH = 4;

    private DimThemeParser() {}

    public static DimThemeModel parse(String json) {
        if (json == null || json.trim().isEmpty()) {
            throw new IllegalArgumentException("Empty dim-theme.json");
        }
        JSONObject root;
        try {
            root = new JSONObject(json);
        } catch (org.json.JSONException e) {
            throw new IllegalArgumentException("Invalid dim-theme.json: " + e.getMessage(), e);
        }
        String schema = optStr(root, "schema", "");
        if (!DimThemeModel.SCHEMA_V1.equals(schema)) {
            throw new IllegalArgumentException("Unsupported schema: " + schema);
        }
        String id = sanitizeId(optStr(root, "id", ""));
        if (id.isEmpty()) {
            throw new IllegalArgumentException("Missing valid theme id");
        }
        String name = optStr(root, "name", id).trim();
        String author = optStr(root, "author", "").trim();
        String version = optStr(root, "version", "1.0.0").trim();

        JSONObject canvas = root.optJSONObject("canvas");
        int width = canvas != null ? clamp(canvas.optInt("width", 1920), 320, 3840) : 1920;
        int height = canvas != null ? clamp(canvas.optInt("height", 720), 240, 2160) : 720;

        JSONObject caps = root.optJSONObject("capabilities");
        boolean supportsTheme = caps == null || caps.optBoolean("supportsTheme", true);
        boolean supportsOverlay = caps == null || caps.optBoolean("supportsMapOverlay", true);

        JSONObject tokens = root.optJSONObject("tokens");
        Map<String, String> dayTokens = parseTokenMap(tokens != null ? tokens.optJSONObject("day") : null);
        Map<String, String> nightTokens = parseTokenMap(tokens != null ? tokens.optJSONObject("night") : null);
        Map<String, Map<String, String>> driveModeTokens = parseDriveModeTokens(root.optJSONObject("driveModeTokens"));
        Map<String, String> fonts = parseFontMap(root.optJSONObject("fonts"));

        JSONObject themeMode = root.optJSONObject("themeMode");
        DimThemeModel.BackgroundSpec bg = parseBackground(themeMode != null ? themeMode.optJSONObject("background") : null);
        List<DimThemeModel.LayerSpec> themeLayers = parseLayers(
                themeMode != null ? themeMode.optJSONArray("layers") : null, 0);

        JSONObject overlayMode = root.optJSONObject("mapOverlayMode");
        List<DimThemeModel.LayerSpec> overlayLayers = parseLayers(
                overlayMode != null ? overlayMode.optJSONArray("layers") : null, 0);
        DimThemeModel.ViewportSpec overlayViewport = parseViewport(
                overlayMode != null ? overlayMode.optJSONObject("viewport") : null, width, height);

        return new DimThemeModel(
                schema, id, name, author, version,
                width, height, supportsTheme, supportsOverlay,
                dayTokens, nightTokens, driveModeTokens, fonts, bg, themeLayers, overlayLayers, overlayViewport);
    }

    private static DimThemeModel.ViewportSpec parseViewport(JSONObject obj, int canvasW, int canvasH) {
        if (obj == null) return null;
        int w = obj.optInt("w", 0);
        int h = obj.optInt("h", 0);
        if (w <= 0 || h <= 0) return null;
        int x = clamp(obj.optInt("x", 0), 0, Math.max(0, canvasW - 1));
        int y = clamp(obj.optInt("y", 0), 0, Math.max(0, canvasH - 1));
        int clampedW = clamp(w, 1, Math.max(1, canvasW - x));
        int clampedH = clamp(h, 1, Math.max(1, canvasH - y));
        double rawRadius = obj.has("borderRadius") && !obj.isNull("borderRadius")
                ? obj.optDouble("borderRadius", 0.0)
                : (obj.has("radius") && !obj.isNull("radius") ? obj.optDouble("radius", 0.0) : 0.0);
        float radius = Double.isFinite(rawRadius) ? (float) Math.max(0.0, rawRadius) : 0f;
        double rawScrim = obj.has("dimScrim") && !obj.isNull("dimScrim")
                ? obj.optDouble("dimScrim", 0.0) : 0.0;
        float scrim = Double.isFinite(rawScrim) ? (float) Math.max(0.0, Math.min(1.0, rawScrim)) : 0f;
        return new DimThemeModel.ViewportSpec(x, y, clampedW, clampedH, radius, scrim);
    }

    public static String sanitizeId(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length() && out.length() < 48; i++) {
            char c = s.charAt(i);
            if ((c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z')
                    || (c >= '0' && c <= '9') || c == '_' || c == '-') {
                out.append(c);
            }
        }
        return out.toString();
    }

    public static String safeRelativeAssetPath(String raw) {
        if (raw == null) return "";
        String normalized = raw.trim().replace('\\', '/');
        if (normalized.isEmpty() || normalized.startsWith("/") || normalized.contains(":")) {
            return "";
        }
        if (normalized.contains("..")) {
            return "";
        }
        while (normalized.startsWith("./")) {
            normalized = normalized.substring(2);
        }
        return normalized;
    }

    /**
     * Pure-Java ARGB hex color parser supporting {@code #RGB}, {@code #RRGGBB}, and {@code #AARRGGBB}.
     */
    public static int parseColorHex(String raw, int fallback) {
        if (raw == null) return fallback;
        String s = raw.trim();
        if (!s.startsWith("#")) return fallback;
        String hex = s.substring(1);
        try {
            if (hex.length() == 3) {
                char r = hex.charAt(0), g = hex.charAt(1), b = hex.charAt(2);
                String expanded = "FF" + r + r + g + g + b + b;
                return (int) Long.parseLong(expanded, 16);
            } else if (hex.length() == 6) {
                return (int) (0xFF000000L | Long.parseLong(hex, 16));
            } else if (hex.length() == 8) {
                return (int) Long.parseLong(hex, 16);
            }
        } catch (NumberFormatException ignored) {
        }
        return fallback;
    }

    private static String optStr(JSONObject o, String key, String fallback) {
        if (o == null || !o.has(key) || o.isNull(key)) return fallback;
        String v = o.optString(key, fallback);
        return v == null ? fallback : v;
    }

    private static float optFloatFinite(JSONObject o, String key, float fallback) {
        if (o == null || !o.has(key) || o.isNull(key)) return fallback;
        double d = o.optDouble(key, Double.NaN);
        return Double.isFinite(d) ? (float) d : fallback;
    }

    private static Map<String, String> parseTokenMap(JSONObject obj) {
        if (obj == null) return Collections.emptyMap();
        Map<String, String> out = new HashMap<>();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String v = optStr(obj, k, "").trim();
            if (!k.isEmpty() && !v.isEmpty()) {
                out.put(k, v);
            }
        }
        return out;
    }

    private static Map<String, Map<String, String>> parseDriveModeTokens(JSONObject obj) {
        if (obj == null) return Collections.emptyMap();
        Map<String, Map<String, String>> out = new HashMap<>();
        Iterator<String> modes = obj.keys();
        while (modes.hasNext()) {
            String mode = modes.next();
            JSONObject mapObj = obj.optJSONObject(mode);
            if (mapObj == null || mode.trim().isEmpty()) continue;
            Map<String, String> parsed = parseTokenMap(mapObj);
            if (!parsed.isEmpty()) {
                out.put(mode.trim().toUpperCase(), Collections.unmodifiableMap(parsed));
            }
        }
        return out;
    }

    private static Map<String, String> parseFontMap(JSONObject obj) {
        if (obj == null) return Collections.emptyMap();
        Map<String, String> out = new HashMap<>();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String rel = safeRelativeAssetPath(optStr(obj, k, ""));
            String lower = rel.toLowerCase();
            if (!k.trim().isEmpty() && (lower.endsWith(".ttf") || lower.endsWith(".otf"))) {
                out.put(k.trim(), rel);
            }
        }
        return out;
    }

    private static DimThemeModel.BackgroundSpec parseBackground(JSONObject obj) {
        if (obj == null) return DimThemeModel.BackgroundSpec.defaultGradient();
        return new DimThemeModel.BackgroundSpec(
                optStr(obj, "type", "gradient").trim(),
                optStr(obj, "color", "").trim(),
                optStr(obj, "topColor", "#0B1220").trim(),
                optStr(obj, "bottomColor", "#111D33").trim(),
                optStr(obj, "accentGlow", "#38BDF8").trim(),
                safeRelativeAssetPath(optStr(obj, "daySrc", "")),
                safeRelativeAssetPath(optStr(obj, "nightSrc", "")),
                safeRelativeAssetPath(optStr(obj, "parkVideoSrc", "")),
                optStr(obj, "scrimColor", "").trim(),
                obj.optBoolean("blurAlbumArtFallback", false));
    }

    private static List<DimThemeModel.LayerSpec> parseLayers(JSONArray arr, int depth) {
        if (arr == null || depth > MAX_DEPTH) {
            return Collections.emptyList();
        }
        int count = Math.min(arr.length(), MAX_LAYERS);
        List<DimThemeModel.LayerSpec> out = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            JSONObject o = arr.optJSONObject(i);
            if (o == null) continue;
            String type = optStr(o, "type", "").trim();
            if (type.isEmpty()) continue;

            DimThemeModel.ConditionSpec when = parseCondition(o.optJSONObject("when"));
            DimThemeModel.ConditionSpec warnWhen = parseCondition(o.optJSONObject("warnWhen"));
            JSONObject adjObj = o.optJSONObject("adjustWhen");
            DimThemeModel.AdjustSpec crossAdj = adjObj != null
                    ? parseAdjust(adjObj.optJSONObject("crossView")) : null;
            List<DimThemeModel.LayerSpec> children = "group".equals(type)
                    ? parseLayers(o.optJSONArray("children"), depth + 1)
                    : Collections.emptyList();
            float warnThreshold = optFloatFinite(o, "warnThreshold", Float.NaN);

            out.add(new DimThemeModel.LayerSpec(
                    optStr(o, "id", "layer_" + i).trim(),
                    type,
                    o.optInt("x", 0),
                    o.optInt("y", 0),
                    o.optInt("w", 0),
                    o.optInt("h", 0),
                    Math.max(0f, optFloatFinite(o, "radius", 0f)),
                    optStr(o, "color", "$text").trim(),
                    optStr(o, "highlightColor", "$accent").trim(),
                    optStr(o, "background", "").trim(),
                    optStr(o, "borderColor", "").trim(),
                    Math.max(0f, optFloatFinite(o, "borderWidth", 0f)),
                    optStr(o, "strokeColor", "").trim(),
                    Math.max(0f, optFloatFinite(o, "strokeWidth", 0f)),
                    Math.max(0f, Math.min(1f, optFloatFinite(o, "alpha", 1f))),
                    Math.max(1f, optFloatFinite(o, "size", 24f)),
                    optStr(o, "align", "left").trim(),
                    optStr(o, "format", "clock".equals(type) ? "HH:mm" : "").trim(),
                    optStr(o, "bind", "").trim(),
                    safeRelativeAssetPath(optStr(o, "src", "")),
                    optStr(o, "pathData", "").trim(),
                    o.optInt("lines", 1),
                    o.optBoolean("showTitleWhenNoLyric", true),
                    o.optBoolean("spinWhenPlaying", false),
                    optFloatFinite(o, "min", 0f),
                    optFloatFinite(o, "max", 100f),
                    optStr(o, "valueBind", "").trim(),
                    when,
                    crossAdj,
                    children,
                    optStr(o, "font", "").trim(),
                    o.optBoolean("showTranslation", false),
                    optStr(o, "dimColor", "").trim(),
                    warnThreshold,
                    optStr(o, "warnDirection", "above").trim(),
                    optStr(o, "warnColor", "").trim(),
                    warnWhen,
                    o.optBoolean("hidden", false)));
        }
        return out;
    }

    private static Boolean optBoolOrNull(JSONObject o, String key) {
        return (o.has(key) && !o.isNull(key)) ? Boolean.valueOf(o.optBoolean(key)) : null;
    }

    private static DimThemeModel.ConditionSpec parseCondition(JSONObject o) {
        if (o == null) return null;
        Boolean turnLeft = optBoolOrNull(o, "lightLeftTurn");
        if (turnLeft == null) turnLeft = optBoolOrNull(o, "turnLeft");
        Boolean turnRight = optBoolOrNull(o, "lightRightTurn");
        if (turnRight == null) turnRight = optBoolOrNull(o, "turnRight");
        return new DimThemeModel.ConditionSpec(
                optBoolOrNull(o, "musicActive"),
                optBoolOrNull(o, "playing"),
                optBoolOrNull(o, "navigating"),
                optBoolOrNull(o, "cruising"),
                optBoolOrNull(o, "crossView"),
                optBoolOrNull(o, "nightMode"),
                optStr(o, "gear", ""),
                optBoolOrNull(o, "doorOpen"),
                optBoolOrNull(o, "windowOpen"),
                optBoolOrNull(o, "tireAlert"),
                optBoolOrNull(o, "hasCamera"),
                optStr(o, "driveMode", ""),
                optBoolOrNull(o, "beltUnbuckled"),
                optBoolOrNull(o, "charging"),
                optBoolOrNull(o, "warnActive"),
                turnLeft,
                turnRight,
                optBoolOrNull(o, "hazard"),
                optBoolOrNull(o, "lightHighBeam"),
                optBoolOrNull(o, "lightLowBeam"),
                optBoolOrNull(o, "lightPosition"),
                optBoolOrNull(o, "lightFogFront"),
                optBoolOrNull(o, "lightFogRear"),
                optBoolOrNull(o, "autoHold"),
                optBoolOrNull(o, "escSport"),
                optBoolOrNull(o, "hdc"),
                optBoolOrNull(o, "seatHeatActive"),
                optBoolOrNull(o, "seatVentActive"),
                optBoolOrNull(o, "steeringHeat"),
                optBoolOrNull(o, "sunroofOpen"),
                optBoolOrNull(o, "speeding"),
                optBoolOrNull(o, "wpcCharging"),
                optBoolOrNull(o, "handbrake"),
                optBoolOrNull(o, "allLocked"),
                optBoolOrNull(o, "engineRunning"),
                optBoolOrNull(o, "phoneConnected"));
    }

    private static DimThemeModel.AdjustSpec parseAdjust(JSONObject o) {
        if (o == null) return null;
        Integer x = (o.has("x") && !o.isNull("x")) ? o.optInt("x") : null;
        Integer y = (o.has("y") && !o.isNull("y")) ? o.optInt("y") : null;
        Integer w = (o.has("w") && !o.isNull("w")) ? o.optInt("w") : null;
        Integer h = (o.has("h") && !o.isNull("h")) ? o.optInt("h") : null;
        Float alpha = null;
        if (o.has("alpha") && !o.isNull("alpha")) {
            double a = o.optDouble("alpha", Double.NaN);
            if (Double.isFinite(a)) {
                alpha = (float) Math.max(0.0, Math.min(1.0, a));
            }
        }
        return new DimThemeModel.AdjustSpec(x, y, w, h, alpha);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
