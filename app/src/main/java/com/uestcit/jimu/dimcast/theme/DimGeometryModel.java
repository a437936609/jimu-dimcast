package com.uestcit.jimu.dimcast.theme;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Loads curved physical DIM outline and A–H OEM overlay paths from {@code assets/dim-geometry.json}.
 */
public final class DimGeometryModel {
    public static final class Zone {
        public final String id;
        public final String name;
        public final int x;
        public final int y;
        public final int w;
        public final int h;
        public final String svgPath;

        public Zone(String id, String name, int x, int y, int w, int h, String svgPath) {
            this.id = id;
            this.name = name;
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.svgPath = svgPath == null ? "" : svgPath;
        }
    }

    public final String visibleOutlinePath;
    public final List<Zone> zones;

    public DimGeometryModel(String visibleOutlinePath, List<Zone> zones) {
        this.visibleOutlinePath = visibleOutlinePath == null ? "" : visibleOutlinePath;
        this.zones = zones == null ? Collections.emptyList() : Collections.unmodifiableList(zones);
    }

    public static DimGeometryModel parse(String json) {
        if (json == null || json.isEmpty()) {
            return new DimGeometryModel("", Collections.emptyList());
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONObject vo = root.optJSONObject("visible_outline");
            String outline = vo != null ? vo.optString("svg_path", "") : "";
            JSONArray comps = root.optJSONArray("components");
            List<Zone> zones = new ArrayList<>();
            if (comps != null) {
                for (int i = 0; i < comps.length(); i++) {
                    JSONObject c = comps.optJSONObject(i);
                    if (c == null) continue;
                    JSONArray bbox = c.optJSONArray("bbox");
                    if (bbox == null || bbox.length() < 4) continue;
                    zones.add(new Zone(
                            c.optString("id", ""),
                            c.optString("name", ""),
                            bbox.optInt(0),
                            bbox.optInt(1),
                            bbox.optInt(2),
                            bbox.optInt(3),
                            c.optString("svg_path", "")));
                }
            }
            return new DimGeometryModel(outline, zones);
        } catch (Throwable ignored) {
            return new DimGeometryModel("", Collections.emptyList());
        }
    }
}
