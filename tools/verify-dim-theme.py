#!/usr/bin/env python3
"""Offline validator for Lynkco 820A dim-theme/v1 packages (.dimtheme, .xtz with dim/, or folder)."""

import json
import math
import os
import re
import sys
import zipfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
GEOM_PATH = os.path.join(ROOT, "app", "src", "main", "assets", "dim-geometry.json")

MAX_JSON_BYTES = 256 * 1024
MAX_IMAGE_BYTES = 8 * 1024 * 1024
MAX_FONT_BYTES = 4 * 1024 * 1024
MAX_VIDEO_BYTES = 24 * 1024 * 1024
ALLOWED_EXTS = {".png", ".jpg", ".jpeg", ".webp", ".ttf", ".otf", ".mp4"}
VALID_ID_RE = re.compile(r"^[A-Za-z0-9_-]{1,48}$")
VALID_TYPES = {
    "image", "svg_path", "shape", "text", "clock",
    "cover_art", "lyric", "progress", "vehicle_gauge", "spectrum", "navi_arrow", "map", "group",
}
HEX_COLOR_RE = re.compile(r"^#(?:[0-9A-Fa-f]{3}|[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")
TPL_RE = re.compile(r"\{\{\s*([a-zA-Z0-9_.]+)\s*\}\}")
DCY11_UNSUPPORTED_TOKENS = {
    "vehicle.gear", "vehicle.rpm", "vehicle.coolantTemp", "vehicle.handbrake",
    "vehicle.allLocked", "vehicle.lockLabel", "vehicle.tripDistDayKm", "vehicle.oilTemp",
    "vehicle.acceleratorPct", "vehicle.brakePct", "vehicle.steeringAngle", "vehicle.accel",
    "vehicle.engineState", "vehicle.beltDriver", "vehicle.beltPassenger", "vehicle.beltUnbuckled",
    "vehicle.lightLeftTurn", "vehicle.lightRightTurn", "vehicle.hazard", "vehicle.lightHighBeam",
    "vehicle.lightLowBeam", "vehicle.lightPosition", "vehicle.lightFogFront", "vehicle.lightFogRear",
    "vehicle.autoHold", "vehicle.tripDistEleKm", "vehicle.tripDistFuelKm",
    "vehicle.passengerOccupied", "vehicle.beltRow2Left", "vehicle.beltRow2Center", "vehicle.beltRow2Right",
    "vehicle.warnSteeringFault", "vehicle.warnTransmissionFault",
}
DCY11_UNSUPPORTED_WHEN = {
    "beltUnbuckled", "lightLeftTurn", "lightRightTurn", "hazard",
    "lightHighBeam", "lightLowBeam", "lightPosition", "lightFogFront", "lightFogRear",
    "autoHold", "handbrake", "allLocked", "engineRunning", "turnLeft", "turnRight", "gear",
}


def load_geometry_zones():
    if not os.path.isfile(GEOM_PATH):
        return []
    with open(GEOM_PATH, "r", encoding="utf-8") as f:
        data = json.load(f)
    zones = []
    for z in data.get("components", []):
        bbox = z.get("bbox")
        if isinstance(bbox, list) and len(bbox) == 4:
            zones.append((z.get("id", "?"), z.get("name", ""), bbox[0], bbox[1], bbox[2], bbox[3]))
    return zones


def rects_overlap(ax, ay, aw, ah, bx, by, bw, bh):
    return aw > 0 and ah > 0 and bw > 0 and bh > 0 and ax < bx + bw and ax + aw > bx and ay < by + bh and ay + ah > by


def normalize_rel_path(path_str):
    if not path_str:
        return ""
    p = str(path_str).replace("\\", "/")
    while p.startswith("./"):
        p = p[2:]
    return p


def check_safe_rel(path_str):
    if not path_str:
        return True
    p = normalize_rel_path(path_str)
    if p.startswith("/") or ":" in p or ".." in p:
        return False
    return True


def safe_int(val, default=0):
    if val is None or isinstance(val, bool):
        return default
    try:
        f = float(val)
        if not math.isfinite(f):
            return default
        return int(f)
    except (TypeError, ValueError):
        return default


def is_finite_num(val):
    if val is None or isinstance(val, bool):
        return False
    try:
        return math.isfinite(float(val))
    except (TypeError, ValueError):
        return False


def check_viewport(vp, errors, warnings):
    if vp is None:
        return
    if not isinstance(vp, dict):
        errors.append("mapOverlayMode.viewport must be an object")
        return
    for k in ("x", "y", "w", "h"):
        v = vp.get(k)
        if not is_finite_num(v):
            errors.append(f"mapOverlayMode.viewport.{k} must be a finite number (got {v!r})")
    if all(is_finite_num(vp.get(k)) for k in ("x", "y", "w", "h")):
        vx, vy, vw, vh = float(vp["x"]), float(vp["y"]), float(vp["w"]), float(vp["h"])
        if vw <= 0 or vh <= 0:
            errors.append(f"mapOverlayMode.viewport size must be > 0 (got {vw}x{vh})")
        elif vx < 0 or vy < 0 or vx + vw > 1920 or vy + vh > 720:
            warnings.append(f"mapOverlayMode.viewport ({vx:g},{vy:g},{vw:g}x{vh:g}) exceeds 1920x720")
    br = vp.get("borderRadius")
    if br is not None:
        if not is_finite_num(br) or float(br) < 0:
            warnings.append(f"mapOverlayMode.viewport.borderRadius invalid: {br!r}")
    ds = vp.get("dimScrim")
    if ds is not None:
        if not is_finite_num(ds) or float(ds) < 0 or float(ds) > 1:
            warnings.append(f"mapOverlayMode.viewport.dimScrim out of [0,1]: {ds!r}")


def check_layers(
    layers, mode_name, zones, errors, warnings, prefix_assets,
    depth=0, origin_x=0, origin_y=0, total_counter=None
):
    if total_counter is None:
        total_counter = [0, False]
    if depth > 4:
        errors.append(f"{mode_name}: group nesting exceeds max depth 4")
        return
    if not isinstance(layers, list):
        errors.append(f"{mode_name}.layers must be a list")
        return
    for idx, layer in enumerate(layers):
        if not isinstance(layer, dict):
            errors.append(f"{mode_name}.layers[{idx}] is not an object")
            continue
        total_counter[0] += 1
        if total_counter[0] > 128 and not total_counter[1]:
            total_counter[1] = True
            warnings.append(f"{mode_name}: recursive layer count exceeds engine cap 128")
        lid = layer.get("id", f"layer_{idx}")
        ltype = layer.get("type", "")
        if ltype not in VALID_TYPES:
            errors.append(f"{mode_name}/{lid}: unknown layer type '{ltype}'")
        for ck in ("color", "highlightColor", "background", "borderColor", "strokeColor", "dimColor", "warnColor"):
            cv = str(layer.get(ck, "") or "").strip()
            if cv and not cv.startswith("$") and not HEX_COLOR_RE.match(cv):
                warnings.append(f"{mode_name}/{lid}: {ck} '{cv}' is not #RGB/#RRGGBB/#AARRGGBB (ignored on device)")
        src = layer.get("src", "")
        if src:
            norm_src = normalize_rel_path(src)
            if not check_safe_rel(src):
                errors.append(f"{mode_name}/{lid}: unsafe asset path '{src}'")
            elif norm_src not in prefix_assets:
                errors.append(f"{mode_name}/{lid}: missing referenced asset '{src}'")
        bind_str = layer.get("bind")
        if isinstance(bind_str, str) and "{{" in bind_str:
            for m in TPL_RE.finditer(bind_str):
                tok = m.group(1)
                if tok in DCY11_UNSUPPORTED_TOKENS:
                    warnings.append(f"{mode_name}/{lid}: token '{{{{{tok}}}}}' is unavailable/stub/zero on 820A DCY11-753")
        vb_raw = str(layer.get("valueBind", "") or "").strip()
        if vb_raw:
            vb = re.sub(r"^\{\{|\}\}$", "", vb_raw).strip()
            if vb in DCY11_UNSUPPORTED_TOKENS:
                warnings.append(f"{mode_name}/{lid}: valueBind '{vb}' is unavailable/stub/zero on 820A DCY11-753")
        for cond_label in ("when", "warnWhen"):
            cond_obj = layer.get(cond_label)
            if isinstance(cond_obj, dict):
                for wk in cond_obj:
                    if wk in DCY11_UNSUPPORTED_WHEN:
                        warnings.append(f"{mode_name}/{lid}: {cond_label}.{wk} is unavailable/stub on 820A DCY11-753")
        lx = origin_x + safe_int(layer.get("x"), 0)
        ly = origin_y + safe_int(layer.get("y"), 0)
        lw = safe_int(layer.get("w"), 0)
        lh = safe_int(layer.get("h"), 0)
        if ltype != "svg_path":
            if lw > 0 and lh > 0 and (lx < 0 or ly < 0 or lx + lw > 1920 or ly + lh > 720):
                warnings.append(f"{mode_name}/{lid}: bbox ({lx},{ly},{lw}x{lh}) exceeds 1920x720")
            if ltype != "group" and not layer.get("hidden", False):
                for zid, zname, zx, zy, zw, zh in zones:
                    if rects_overlap(lx, ly, lw, lh, zx, zy, zw, zh):
                        warnings.append(f"{mode_name}/{lid}: overlaps OEM zone {zid}({zname}) [{zx},{zy},{zw}x{zh}]")
        if ltype == "group":
            check_layers(
                layer.get("children", []),
                f"{mode_name}/{lid}",
                zones,
                errors,
                warnings,
                prefix_assets,
                depth + 1,
                lx,
                ly,
                total_counter,
            )


def validate_path(pkg_path, zones):
    errors = []
    warnings = []
    if not os.path.exists(pkg_path):
        return [f"Missing path: {pkg_path}"], []

    prefix_assets = {}
    manifest_bytes = None

    if os.path.isdir(pkg_path):
        base = pkg_path
        m1 = os.path.join(base, "dim-theme.json")
        if not os.path.isfile(m1):
            base = os.path.join(pkg_path, "dim")
            m1 = os.path.join(base, "dim-theme.json")
        if not os.path.isfile(m1):
            return ["No dim-theme.json found in directory"], []
        with open(m1, "rb") as f:
            manifest_bytes = f.read()
        assets_dir = os.path.join(base, "assets")
        if os.path.isdir(assets_dir):
            for dp, _, fns in os.walk(assets_dir):
                for fn in fns:
                    full = os.path.join(dp, fn)
                    rel = normalize_rel_path(os.path.relpath(full, base))
                    prefix_assets[rel] = os.path.getsize(full)
        preview_file = os.path.join(base, "preview.png")
        if os.path.isfile(preview_file):
            prefix_assets["preview.png"] = os.path.getsize(preview_file)
    else:
        with zipfile.ZipFile(pkg_path, "r") as zf:
            names = [i.filename.replace("\\", "/") for i in zf.infolist() if not i.is_dir()]
            for n in names:
                if n.startswith("/") or ".." in n:
                    errors.append(f"Zip Slip unsafe entry: {n}")
            manifest_name = None
            for cand in ("dim-theme.json", "dim/dim-theme.json"):
                if cand in names:
                    manifest_name = cand
                    break
            if not manifest_name:
                for n in names:
                    if n.endswith("/dim/dim-theme.json") or n.endswith("/dim-theme.json"):
                        manifest_name = n
                        break
            if not manifest_name:
                return ["No dim-theme.json found in archive"], []
            prefix = manifest_name[: -len("dim-theme.json")]
            info = zf.getinfo(manifest_name)
            manifest_bytes = zf.read(info)
            for zi in zf.infolist():
                if zi.is_dir():
                    continue
                n = zi.filename.replace("\\", "/")
                if prefix and not n.startswith(prefix):
                    continue
                rel = normalize_rel_path(n[len(prefix):])
                if rel == "dim-theme.json":
                    continue
                if rel.startswith("assets/") or rel == "preview.png":
                    prefix_assets[rel] = zi.file_size

    if len(manifest_bytes) > MAX_JSON_BYTES:
        errors.append(f"dim-theme.json exceeds {MAX_JSON_BYTES} bytes ({len(manifest_bytes)})")
    try:
        model = json.loads(manifest_bytes.decode("utf-8"))
    except Exception as exc:
        return [f"Invalid JSON: {exc}"], warnings

    if model.get("schema") != "dim-theme/v1":
        errors.append(f"Unsupported schema: {model.get('schema')!r}")
    tid = str(model.get("id", ""))
    if not VALID_ID_RE.match(tid):
        errors.append(f"Invalid theme id: {tid!r} (expected ASCII [A-Za-z0-9_-]{{1,48}})")

    for rel, size in sorted(prefix_assets.items()):
        ext = os.path.splitext(rel)[1].lower()
        if ext not in ALLOWED_EXTS:
            warnings.append(f"Unsupported asset extension ignored by engine: {rel}")
            continue
        cap = MAX_VIDEO_BYTES if ext == ".mp4" else (MAX_FONT_BYTES if ext in {".ttf", ".otf"} else MAX_IMAGE_BYTES)
        if size > cap:
            errors.append(f"Asset {rel} exceeds cap ({size} > {cap} bytes)")

    bg = (model.get("themeMode") or {}).get("background") or {}
    for ck in ("color", "topColor", "bottomColor", "accentGlow", "scrimColor"):
        cv = str(bg.get(ck, "") or "").strip()
        if cv and not cv.startswith("$") and not HEX_COLOR_RE.match(cv):
            warnings.append(f"background.{ck} '{cv}' is not #RGB/#RRGGBB/#AARRGGBB (ignored on device)")
    for key in ("daySrc", "nightSrc", "parkVideoSrc"):
        val = bg.get(key, "")
        if not val:
            continue
        norm_val = normalize_rel_path(val)
        if not check_safe_rel(val):
            errors.append(f"background.{key}: unsafe path '{val}'")
        elif norm_val not in prefix_assets:
            errors.append(f"background.{key}: missing asset '{val}'")
        elif key == "parkVideoSrc" and not norm_val.lower().endswith(".mp4"):
            errors.append(f"background.parkVideoSrc must end with .mp4: '{val}'")

    fonts = model.get("fonts")
    if isinstance(fonts, dict):
        for fk, fpath in fonts.items():
            if not fpath:
                continue
            norm_fp = normalize_rel_path(fpath)
            if not check_safe_rel(fpath):
                errors.append(f"fonts.{fk}: unsafe path '{fpath}'")
            elif norm_fp not in prefix_assets:
                errors.append(f"fonts.{fk}: missing asset '{fpath}'")
            elif os.path.splitext(norm_fp)[1].lower() not in {".ttf", ".otf"}:
                errors.append(f"fonts.{fk}: expected .ttf/.otf asset: '{fpath}'")

    dmt = model.get("driveModeTokens")
    if dmt is not None and not isinstance(dmt, dict):
        errors.append("driveModeTokens must be an object keyed by drive mode")

    check_viewport((model.get("mapOverlayMode") or {}).get("viewport"), errors, warnings)
    check_layers((model.get("themeMode") or {}).get("layers", []), "themeMode", zones, errors, warnings, prefix_assets)
    check_layers((model.get("mapOverlayMode") or {}).get("layers", []), "mapOverlayMode", zones, errors, warnings, prefix_assets)
    return errors, warnings


def main():
    if len(sys.argv) < 2:
        print("Usage: python scripts/verify-dim-theme.py <path.dimtheme | path.xtz | theme_dir> [...]")
        sys.exit(2)
    zones = load_geometry_zones()
    failed = 0
    for target in sys.argv[1:]:
        errs, warns = validate_path(target, zones)
        label = os.path.basename(target.rstrip("\\/"))
        if errs:
            failed += 1
            print(f"FAIL  {label} ({len(errs)} error(s), {len(warns)} warning(s))")
        else:
            print(f"PASS  {label} ({len(warns)} warning(s))")
        for e in errs:
            print(f"  ERROR: {e}")
        for w in warns:
            print(f"  WARN:  {w}")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
