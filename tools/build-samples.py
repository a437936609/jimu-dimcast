#!/usr/bin/env python3
"""Build ready-to-push Phase 3 sample .dimtheme packages matching theme-designer presets."""

import json
import os
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
OUT_DIR = os.path.join(ROOT, "samples")

BASE_OVERLAY = {
    "layers": [
        {
            "id": "nav_lyric_pill",
            "type": "lyric",
            "x": 520,
            "y": 564,
            "w": 760,
            "h": 50,
            "background": "$pillBg",
            "borderColor": "$pillBorder",
            "borderWidth": 2,
            "radius": 25,
            "size": 26,
            "lines": 1,
            "showTitleWhenNoLyric": True,
            "color": "$text",
            "highlightColor": "$accent",
            "align": "center",
            "when": {"musicActive": True},
            "adjustWhen": {"crossView": {"x": 510, "w": 750}},
        }
    ]
}

SAMPLES = [
    {
        "schema": "dim-theme/v1",
        "id": "telemetry_sport",
        "name": "性能车况 HUD",
        "author": "Jimu",
        "version": "1.0.0",
        "canvas": {"width": 1920, "height": 720},
        "capabilities": {"supportsTheme": True, "supportsMapOverlay": True},
        "tokens": {
            "day": {
                "bgTop": "#09111C", "bgBottom": "#060A12", "accent": "#38BDF8",
                "text": "#F8FAFC", "muted": "#94A3B8", "pillBg": "#CC0B1320", "pillBorder": "#6638BDF8",
            },
            "night": {
                "bgTop": "#04080F", "bgBottom": "#020409", "accent": "#22D3EE",
                "text": "#CBD5E1", "muted": "#64748B", "pillBg": "#DD060B14", "pillBorder": "#5522D3EE",
            },
        },
        "themeMode": {
            "background": {"type": "gradient", "topColor": "$bgTop", "bottomColor": "$bgBottom", "accentGlow": "$accent"},
            "layers": [
                {"id": "hud_line", "type": "svg_path", "pathData": "M 480 296 L 600 296 L 626 286 L 1294 286 L 1320 296 L 1440 296", "strokeColor": "$accent", "strokeWidth": 2, "alpha": 0.75},
                {"id": "gauge_rpm", "type": "vehicle_gauge", "x": 500, "y": 318, "w": 170, "h": 170, "valueBind": "vehicle.rpm", "min": 0, "max": 7000, "size": 38, "strokeWidth": 12, "format": "RPM", "color": "#3394A3B8", "highlightColor": "$accent"},
                {"id": "clock", "type": "clock", "x": 700, "y": 316, "w": 520, "h": 96, "format": "HH:mm", "color": "$text", "size": 88, "align": "center"},
                {"id": "status_strip", "type": "text", "bind": "{{vehicle.driveModeLabel}} · {{vehicle.gear}}档 · 车外 {{vehicle.tempAmbient}}℃", "x": 680, "y": 416, "w": 560, "h": 34, "size": 22, "color": "$muted", "align": "center"},
                {"id": "tire_strip", "type": "text", "bind": "胎压 {{vehicle.tireFL}}/{{vehicle.tireFR}}/{{vehicle.tireRL}}/{{vehicle.tireRR}} kPa", "x": 680, "y": 452, "w": 560, "h": 30, "size": 19, "color": "$muted", "align": "center"},
                {"id": "gauge_range", "type": "vehicle_gauge", "x": 1250, "y": 318, "w": 170, "h": 170, "valueBind": "vehicle.rangeKm", "min": 0, "max": 800, "size": 38, "strokeWidth": 12, "format": "KM", "color": "#3394A3B8", "highlightColor": "#22C55E"},
                {
                    "id": "now_playing", "type": "group", "x": 520, "y": 502, "w": 880, "h": 88,
                    "background": "$pillBg", "borderColor": "$pillBorder", "borderWidth": 2, "radius": 22,
                    "when": {"musicActive": True},
                    "children": [
                        {"id": "cover", "type": "cover_art", "x": 14, "y": 12, "w": 64, "h": 64, "radius": 32, "spinWhenPlaying": True},
                        {"id": "title", "type": "text", "bind": "{{music.title}} - {{music.artist}}", "x": 94, "y": 14, "w": 560, "h": 26, "size": 20, "color": "$muted", "align": "left"},
                        {"id": "lyric", "type": "lyric", "x": 94, "y": 42, "w": 620, "h": 34, "size": 25, "lines": 1, "showTitleWhenNoLyric": True, "color": "$text", "highlightColor": "$accent", "align": "left"},
                        {"id": "eq_bar", "type": "spectrum", "x": 726, "y": 26, "w": 132, "h": 36, "color": "#3394A3B8", "highlightColor": "$accent"},
                    ],
                },
            ],
        },
        "mapOverlayMode": BASE_OVERLAY,
    },
    {
        "schema": "dim-theme/v1",
        "id": "midnight_cruise",
        "name": "简约夜航",
        "author": "Jimu",
        "version": "1.0.0",
        "canvas": {"width": 1920, "height": 720},
        "capabilities": {"supportsTheme": True, "supportsMapOverlay": True},
        "tokens": {
            "day": {
                "bgTop": "#0B1018", "bgBottom": "#06080D", "accent": "#F59E0B",
                "text": "#FDE68A", "muted": "#9CA3AF", "pillBg": "#CC090D14", "pillBorder": "#55F59E0B",
            },
            "night": {
                "bgTop": "#05070C", "bgBottom": "#030407", "accent": "#D97706",
                "text": "#E5CFA0", "muted": "#6B7280", "pillBg": "#E005070C", "pillBorder": "#44D97706",
            },
        },
        "themeMode": {
            "background": {"type": "gradient", "topColor": "$bgTop", "bottomColor": "$bgBottom", "accentGlow": "$accent"},
            "layers": [
                {"id": "clock", "type": "clock", "x": 660, "y": 318, "w": 600, "h": 108, "format": "HH:mm", "color": "$text", "size": 102, "align": "center"},
                {"id": "sub_meta", "type": "text", "bind": "续航 {{vehicle.rangeKm}} km · 车外 {{vehicle.tempAmbient}}℃", "x": 660, "y": 444, "w": 600, "h": 34, "size": 22, "color": "$muted", "align": "center"},
                {"id": "night_eq", "type": "spectrum", "x": 840, "y": 486, "w": 240, "h": 28, "color": "#22FFFFFF", "highlightColor": "$accent", "when": {"musicActive": True}},
                {"id": "lyric_line", "type": "lyric", "x": 520, "y": 526, "w": 880, "h": 52, "background": "$pillBg", "borderColor": "$pillBorder", "borderWidth": 1, "radius": 26, "size": 26, "showTitleWhenNoLyric": True, "color": "$text", "highlightColor": "$accent", "align": "center", "when": {"musicActive": True}},
            ],
        },
        "mapOverlayMode": BASE_OVERLAY,
    },
]


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    for model in SAMPLES:
        out = os.path.join(OUT_DIR, f"{model['id']}.dimtheme")
        with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zf:
            zf.writestr("dim-theme.json", json.dumps(model, ensure_ascii=False, indent=2).encode("utf-8"))
        print(f"WROTE {out} ({os.path.getsize(out)} bytes)")


if __name__ == "__main__":
    main()
