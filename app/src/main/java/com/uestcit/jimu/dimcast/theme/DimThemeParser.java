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
        String schema = root.optString("schema", "");
        if (!DimThemeModel.SCHEMA_V1.equals(schema)) {
            throw new IllegalArgumentException("Unsupported schema: " + schema);
        }
        String id = sanitizeId(root.optString("id", ""));
        if (id.isEmpty()) {
            throw new IllegalArgumentException("Missing valid theme id");
        }
        String name = root.optString("name", id).trim();
        String author = root.optString("author", "").trim();
        String version = root.optString("version", "1.0.0").trim();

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
        int x = clamp(obj.optInt("x", 0), 0, canvasW);
        int y = clamp(obj.optInt("y", 0), 0, canvasH);
        int clampedW = clamp(w, 1, canvasW);
        int clampedH = clamp(h, 1, canvasH);
        float radius = (float) obj.optDouble("borderRadius", obj.optDouble("radius", 0.0));
        float scrim = (float) obj.optDouble("dimScrim", 0.0);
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

    private static Map<String, String> parseTokenMap(JSONObject obj) {
        if (obj == null) return Collections.emptyMap();
        Map<String, String> out = new HashMap<>();
        Iterator<String> keys = obj.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            String v = obj.optString(k, "").trim();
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
            String rel = safeRelativeAssetPath(obj.optString(k, ""));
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
                obj.optString("type", "gradient").trim(),
                obj.optString("color", "").trim(),
                obj.optString("topColor", "#0B1220").trim(),
                obj.optString("bottomColor", "#111D33").trim(),
                obj.optString("accentGlow", "#38BDF8").trim(),
                safeRelativeAssetPath(obj.optString("daySrc", "")),
                safeRelativeAssetPath(obj.optString("nightSrc", "")),
                safeRelativeAssetPath(obj.optString("parkVideoSrc", "")),
                obj.optString("scrimColor", "").trim(),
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
            String type = o.optString("type", "").trim();
            if (type.isEmpty()) continue;

            DimThemeModel.ConditionSpec when = parseCondition(o.optJSONObject("when"));
            DimThemeModel.ConditionSpec warnWhen = parseCondition(o.optJSONObject("warnWhen"));
            JSONObject adjObj = o.optJSONObject("adjustWhen");
            DimThemeModel.AdjustSpec crossAdj = adjObj != null
                    ? parseAdjust(adjObj.optJSONObject("crossView")) : null;
            List<DimThemeModel.LayerSpec> children = "group".equals(type)
                    ? parseLayers(o.optJSONArray("children"), depth + 1)
                    : Collections.emptyList();
            float warnThreshold = o.has("warnThreshold") && !o.isNull("warnThreshold")
                    ? (float) o.optDouble("warnThreshold", Double.NaN) : Float.NaN;

            out.add(new DimThemeModel.LayerSpec(
                    o.optString("id", "layer_" + i).trim(),
                    type,
                    o.optInt("x", 0),
                    o.optInt("y", 0),
                    o.optInt("w", 0),
                    o.optInt("h", 0),
                    (float) o.optDouble("radius", 0.0),
                    o.optString("color", "#FFFFFF").trim(),
                    o.optString("highlightColor", "#38BDF8").trim(),
                    o.optString("background", "").trim(),
                    o.optString("borderColor", "").trim(),
                    (float) o.optDouble("borderWidth", 0.0),
                    o.optString("strokeColor", "").trim(),
                    (float) o.optDouble("strokeWidth", 0.0),
                    (float) o.optDouble("alpha", 1.0),
                    (float) o.optDouble("size", 24.0),
                    o.optString("align", "left").trim(),
                    o.optString("format", "HH:mm").trim(),
                    o.optString("bind", "").trim(),
                    safeRelativeAssetPath(o.optString("src", "")),
                    o.optString("pathData", "").trim(),
                    o.optInt("lines", 1),
                    o.optBoolean("showTitleWhenNoLyric", true),
                    o.optBoolean("spinWhenPlaying", false),
                    (float) o.optDouble("min", 0.0),
                    (float) o.optDouble("max", 100.0),
                    o.optString("valueBind", "").trim(),
                    when,
                    crossAdj,
                    children,
                    o.optString("font", "").trim(),
                    o.optBoolean("showTranslation", false),
                    o.optString("dimColor", "").trim(),
                    warnThreshold,
                    o.optString("warnDirection", "above").trim(),
                    o.optString("warnColor", "").trim(),
                    warnWhen,
                    o.optBoolean("hidden", false)));
        }
        return out;
    }

    private static DimThemeModel.ConditionSpec parseCondition(JSONObject o) {
        if (o == null) return null;
        Boolean turnLeft = o.has("lightLeftTurn") ? Boolean.valueOf(o.optBoolean("lightLeftTurn"))
                : (o.has("turnLeft") ? Boolean.valueOf(o.optBoolean("turnLeft")) : null);
        Boolean turnRight = o.has("lightRightTurn") ? Boolean.valueOf(o.optBoolean("lightRightTurn"))
                : (o.has("turnRight") ? Boolean.valueOf(o.optBoolean("turnRight")) : null);
        return new DimThemeModel.ConditionSpec(
                o.has("musicActive") ? o.optBoolean("musicActive") : null,
                o.has("playing") ? o.optBoolean("playing") : null,
                o.has("navigating") ? o.optBoolean("navigating") : null,
                o.has("cruising") ? o.optBoolean("cruising") : null,
                o.has("crossView") ? o.optBoolean("crossView") : null,
                o.has("nightMode") ? o.optBoolean("nightMode") : null,
                o.optString("gear", ""),
                o.has("doorOpen") ? o.optBoolean("doorOpen") : null,
                o.has("windowOpen") ? o.optBoolean("windowOpen") : null,
                o.has("tireAlert") ? o.optBoolean("tireAlert") : null,
                o.has("hasCamera") ? o.optBoolean("hasCamera") : null,
                o.optString("driveMode", ""),
                o.has("beltUnbuckled") ? o.optBoolean("beltUnbuckled") : null,
                o.has("charging") ? o.optBoolean("charging") : null,
                o.has("warnActive") ? o.optBoolean("warnActive") : null,
                turnLeft,
                turnRight,
                o.has("hazard") ? o.optBoolean("hazard") : null,
                o.has("lightHighBeam") ? o.optBoolean("lightHighBeam") : null,
                o.has("lightLowBeam") ? o.optBoolean("lightLowBeam") : null,
                o.has("lightPosition") ? o.optBoolean("lightPosition") : null,
                o.has("lightFogFront") ? o.optBoolean("lightFogFront") : null,
                o.has("lightFogRear") ? o.optBoolean("lightFogRear") : null,
                o.has("autoHold") ? o.optBoolean("autoHold") : null,
                o.has("escSport") ? o.optBoolean("escSport") : null,
                o.has("hdc") ? o.optBoolean("hdc") : null,
                o.has("seatHeatActive") ? o.optBoolean("seatHeatActive") : null,
                o.has("seatVentActive") ? o.optBoolean("seatVentActive") : null,
                o.has("steeringHeat") ? o.optBoolean("steeringHeat") : null,
                o.has("sunroofOpen") ? o.optBoolean("sunroofOpen") : null,
                o.has("speeding") ? o.optBoolean("speeding") : null,
                o.has("wpcCharging") ? o.optBoolean("wpcCharging") : null,
                o.has("handbrake") ? o.optBoolean("handbrake") : null,
                o.has("allLocked") ? o.optBoolean("allLocked") : null,
                o.has("engineRunning") ? o.optBoolean("engineRunning") : null,
                o.has("phoneConnected") ? o.optBoolean("phoneConnected") : null);
    }

    private static DimThemeModel.AdjustSpec parseAdjust(JSONObject o) {
        if (o == null) return null;
        return new DimThemeModel.AdjustSpec(
                o.has("x") ? o.optInt("x") : null,
                o.has("y") ? o.optInt("y") : null,
                o.has("w") ? o.optInt("w") : null,
                o.has("h") ? o.optInt("h") : null,
                o.has("alpha") ? (float) o.optDouble("alpha") : null);
    }

    private static int clamp(int v, int lo, int hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
