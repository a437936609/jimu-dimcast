/**
 * 高保真 1920×720 仪表 DIM Canvas 渲染器（对齐 com.uestcit.jimu.dimcast DimSceneView）。
 * 统一用于：
 * - preview.png 导出（修复旧版假横线、漏画 text/progress/cover_art/shape/group 子图层）
 * - 步骤 6 / 步骤 7 的 3 视角预览（日间全屏 / 夜间全屏 / 地图叠层 + A–H 分级遮罩）
 */
import {
  CANVAS_W,
  CANVAS_H,
  bindNumeric,
  bindTemplate,
  computeTightBounds,
  formatClockPattern,
  isAmbientAnimationAllowed,
  isParkVideoAllowed,
  isWarnActive,
  matchesCondition,
  resolveThemeColor,
} from "./dim-schema.js?v=td202612r6";

export function argbToCss(hex, fallback = "transparent") {
  if (!hex || !String(hex).startsWith("#")) return fallback;
  const h = String(hex).slice(1);
  if (h.length === 3) {
    return `#${h[0]}${h[0]}${h[1]}${h[1]}${h[2]}${h[2]}`;
  }
  if (h.length === 8) {
    const a = parseInt(h.slice(0, 2), 16) / 255;
    const r = parseInt(h.slice(2, 4), 16);
    const g = parseInt(h.slice(4, 6), 16);
    const b = parseInt(h.slice(6, 8), 16);
    return `rgba(${r},${g},${b},${a.toFixed(3)})`;
  }
  return `#${h}`;
}

export function applyCssAlpha(hex, factor = 1) {
  const f = Math.max(0, Math.min(1, Number(factor ?? 1)));
  if (!hex || !String(hex).startsWith("#")) return hex || "transparent";
  let h = String(hex).slice(1);
  if (h.length === 3) h = h[0] + h[0] + h[1] + h[1] + h[2] + h[2];
  if (h.length === 6) {
    const r = parseInt(h.slice(0, 2), 16);
    const g = parseInt(h.slice(2, 4), 16);
    const b = parseInt(h.slice(4, 6), 16);
    return `rgba(${r},${g},${b},${f.toFixed(3)})`;
  }
  if (h.length === 8) {
    const a = (parseInt(h.slice(0, 2), 16) / 255) * f;
    const r = parseInt(h.slice(2, 4), 16);
    const g = parseInt(h.slice(4, 6), 16);
    const b = parseInt(h.slice(6, 8), 16);
    return `rgba(${r},${g},${b},${a.toFixed(3)})`;
  }
  return hex;
}

function drawRoundRectPath(ctx, x, y, w, h, r) {
  const rr = Math.max(0, Math.min(r || 0, Math.min(w, h) / 2));
  ctx.beginPath();
  ctx.moveTo(x + rr, y);
  ctx.arcTo(x + w, y, x + w, y + h, rr);
  ctx.arcTo(x + w, y + h, x, y + h, rr);
  ctx.arcTo(x, y + h, x, y, rr);
  ctx.arcTo(x, y, x + w, y, rr);
  ctx.closePath();
}

function loadImg(url) {
  return new Promise((resolve) => {
    if (!url) return resolve(null);
    const img = new Image();
    img.onload = () => resolve(img);
    img.onerror = () => resolve(null);
    img.src = url;
  });
}

const loadedFontCache = new Map();
const loadedFontFaces = new Map();
const latestFontReq = new Map();

function normRelPath(p) {
  return String(p || "").replace(/\\/g, "/").replace(/^(\.\/)+/, "");
}

function getAssetUrl(assetUrls, rel) {
  if (!assetUrls || !rel) return "";
  if (assetUrls.has(rel)) return assetUrls.get(rel);
  const norm = normRelPath(rel);
  if (assetUrls.has(norm)) return assetUrls.get(norm);
  return "";
}

async function ensureCustomFontsLoaded(model, assetUrls) {
  if (typeof FontFace === "undefined" || !model?.fonts || !assetUrls) return;
  const tasks = [];
  for (const [fontKey, relPath] of Object.entries(model.fonts)) {
    const url = getAssetUrl(assetUrls, relPath);
    if (!url) continue;
    const family = `dimfont_${String(fontKey).replace(/[^A-Za-z0-9_-]/g, "_")}`;
    const cacheKey = `${family}|${url}`;
    latestFontReq.set(family, cacheKey);
    if (loadedFontCache.has(cacheKey)) {
      tasks.push(loadedFontCache.get(cacheKey));
      continue;
    }
    const loadPromise = (async () => {
      try {
        const ff = new FontFace(family, `url("${url}")`);
        await ff.load();
        if (loadedFontCache.get(cacheKey) !== loadPromise || latestFontReq.get(family) !== cacheKey) {
          return null;
        }
        const prev = loadedFontFaces.get(family);
        if (prev && prev.url !== url) {
          try { document.fonts.delete(prev.face); } catch { /* ignore */ }
          loadedFontCache.delete(`${family}|${prev.url}`);
          loadedFontFaces.delete(family);
        }
        document.fonts.add(ff);
        loadedFontFaces.set(family, { face: ff, url });
        return family;
      } catch {
        if (loadedFontCache.get(cacheKey) === loadPromise) {
          loadedFontCache.delete(cacheKey);
        }
        return null;
      }
    })();
    loadedFontCache.set(cacheKey, loadPromise);
    tasks.push(loadPromise);
  }
  await Promise.all(tasks);
}

function drawKaraokeLineCss(ctx, text, lx, padH, lw, centerY, size, align, baseColor, hiColor, progress, fontFamily) {
  if (!text) return;
  ctx.save();
  const fontStr = `700 ${Math.max(8, size)}px ${fontFamily || '"DM Sans", "Noto Sans SC", sans-serif'}`;
  ctx.font = fontStr;
  ctx.textBaseline = "middle";
  ctx.textAlign = "left";
  const availW = Math.max(40, lw - padH * 2);
  let ell = String(text);
  if (ctx.measureText(ell).width > availW) {
    while (ell.length > 1 && ctx.measureText(ell + "…").width > availW) {
      ell = ell.slice(0, -1);
    }
    ell += "…";
  }
  const tw = ctx.measureText(ell).width;
  let drawX = lx + padH;
  if (align === "center") drawX = lx + (lw - tw) * 0.5;
  else if (align === "right") drawX = lx + lw - padH - tw;
  ctx.fillStyle = baseColor;
  ctx.fillText(ell, drawX, centerY);
  if (progress > 0.01) {
    ctx.save();
    ctx.beginPath();
    ctx.rect(drawX, centerY - size, tw * Math.min(1, progress), size * 2);
    ctx.clip();
    ctx.fillStyle = hiColor;
    ctx.fillText(ell, drawX, centerY);
    ctx.restore();
  }
  ctx.restore();
}

function computeSvgPathListBounds(dList) {
  let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
  const include = (x, y) => {
    if (!Number.isFinite(x) || !Number.isFinite(y)) return;
    if (x < minX) minX = x;
    if (y < minY) minY = y;
    if (x > maxX) maxX = x;
    if (y > maxY) maxY = y;
  };
  for (const d of dList) {
    const tokens = String(d).match(/[a-zA-Z]|[-+]?(?:\d+\.?\d*|\.\d+)(?:[eE][-+]?\d+)?/g);
    if (!tokens) continue;
    let i = 0, cmd = "", cx = 0, cy = 0, sx = 0, sy = 0;
    const nextNum = () => (i < tokens.length && !/^[a-zA-Z]$/.test(tokens[i]) ? Number(tokens[i++]) : NaN);
    while (i < tokens.length) {
      if (/^[a-zA-Z]$/.test(tokens[i])) cmd = tokens[i++];
      const rel = cmd === cmd.toLowerCase();
      const up = cmd.toUpperCase();
      if (up === "Z") { cx = sx; cy = sy; continue; }
      if (up === "M" || up === "L" || up === "T") {
        let x = nextNum(), y = nextNum();
        if (!Number.isFinite(x) || !Number.isFinite(y)) break;
        if (rel) { x += cx; y += cy; }
        cx = x; cy = y;
        if (up === "M") { sx = cx; sy = cy; cmd = rel ? "l" : "L"; }
        include(cx, cy);
      } else if (up === "H") {
        let x = nextNum();
        if (!Number.isFinite(x)) break;
        cx = rel ? cx + x : x;
        include(cx, cy);
      } else if (up === "V") {
        let y = nextNum();
        if (!Number.isFinite(y)) break;
        cy = rel ? cy + y : y;
        include(cx, cy);
      } else if (up === "C") {
        const x1 = nextNum(), y1 = nextNum(), x2 = nextNum(), y2 = nextNum(), x = nextNum(), y = nextNum();
        if (!Number.isFinite(y)) break;
        const bx1 = rel ? cx + x1 : x1, by1 = rel ? cy + y1 : y1;
        const bx2 = rel ? cx + x2 : x2, by2 = rel ? cy + y2 : y2;
        const ex = rel ? cx + x : x, ey = rel ? cy + y : y;
        include(bx1, by1); include(bx2, by2); include(ex, ey);
        cx = ex; cy = ey;
      } else if (up === "S" || up === "Q") {
        const x1 = nextNum(), y1 = nextNum(), x = nextNum(), y = nextNum();
        if (!Number.isFinite(y)) break;
        const bx1 = rel ? cx + x1 : x1, by1 = rel ? cy + y1 : y1;
        const ex = rel ? cx + x : x, ey = rel ? cy + y : y;
        include(bx1, by1); include(ex, ey);
        cx = ex; cy = ey;
      } else if (up === "A") {
        nextNum(); nextNum(); nextNum(); nextNum(); nextNum();
        const x = nextNum(), y = nextNum();
        if (!Number.isFinite(y)) break;
        cx = rel ? cx + x : x; cy = rel ? cy + y : y;
        include(cx, cy);
      } else {
        i++;
      }
    }
  }
  if (!Number.isFinite(minX) || maxX <= minX || maxY <= minY) return null;
  return { x: minX, y: minY, w: maxX - minX, h: maxY - minY, cx: (minX + maxX) * 0.5, cy: (minY + maxY) * 0.5 };
}

export function resolveFontFamilyCss(model, fontKey) {
  if (!fontKey || !model?.fonts?.[fontKey]) return '"DM Sans", "Noto Sans SC", sans-serif';
  const safe = `dimfont_${String(fontKey).replace(/[^A-Za-z0-9_-]/g, "_")}`;
  return `"${safe}", "DM Sans", "Noto Sans SC", sans-serif`;
}

function drawAlignedText(ctx, text, x, y, w, h, size, align, color, bold, fontFamily) {
  if (!text) return;
  ctx.save();
  ctx.fillStyle = color;
  ctx.font = `${bold ? "700" : "500"} ${Math.max(8, size)}px ${fontFamily || '"DM Sans", "Noto Sans SC", sans-serif'}`;
  ctx.textBaseline = "middle";
  ctx.textAlign = align === "right" ? "right" : align === "left" ? "left" : "center";
  ctx.beginPath();
  ctx.rect(x, y, Math.max(1, w), Math.max(1, h));
  ctx.clip();
  const tx = align === "right" ? x + w : align === "left" ? x : x + w / 2;
  ctx.fillText(String(text), tx, y + h / 2);
  ctx.restore();
}

function drawSimulatedMapBackdrop(ctx, isNight, crossViewShowing, viewport) {
  const vx = viewport ? Number(viewport.x ?? 0) : 0;
  const vy = viewport ? Number(viewport.y ?? 0) : 0;
  const vw = viewport ? Number(viewport.w ?? CANVAS_W) : CANVAS_W;
  const vh = viewport ? Number(viewport.h ?? CANVAS_H) : CANVAS_H;
  const vr = viewport ? Number(viewport.borderRadius ?? 0) : 0;
  const scrim = viewport ? Number(viewport.dimScrim ?? 0) : 0;

  ctx.save();
  // 视口开窗裁剪（若设置了开窗区域）
  if (vw < CANVAS_W || vh < CANVAS_H || vx > 0 || vy > 0) {
    drawRoundRectPath(ctx, vx, vy, vw, vh, vr);
    ctx.clip();
  }

  const g = ctx.createLinearGradient(0, 0, 0, CANVAS_H);
  if (isNight) {
    g.addColorStop(0, "#0F172A");
    g.addColorStop(0.25, "#162235");
    g.addColorStop(1, "#1B2638");
  } else {
    g.addColorStop(0, "#5B9BD5");
    g.addColorStop(0.18, "#DBEAFE");
    g.addColorStop(0.24, "#EFF4F1");
    g.addColorStop(1, "#E6EBE8");
  }
  ctx.fillStyle = g;
  ctx.fillRect(vx, vy, vw, vh);
  // Simulated highway & car ring
  ctx.fillStyle = isNight ? "rgba(21,128,61,0.7)" : "rgba(22,163,74,0.7)";
  ctx.fillRect(920, 0, 28, CANVAS_H);
  ctx.fillStyle = isNight ? "#334155" : "#FFFFFF";
  ctx.globalAlpha = 0.82;
  ctx.fillRect(280, 504, 1360, 14);
  ctx.globalAlpha = 1;
  ctx.beginPath();
  ctx.arc(960, 496, 36, 0, Math.PI * 2);
  ctx.fillStyle = isNight ? "#0F172A" : "#FFFFFF";
  ctx.fill();
  ctx.lineWidth = 6;
  ctx.strokeStyle = "#3B82F6";
  ctx.stroke();
  drawAlignedText(ctx, "0", 924, 460, 72, 72, 28, "center", isNight ? "#E2E8F0" : "#0F172A", true);
  drawAlignedText(ctx, "南", 968, 536, 44, 30, 18, "center", isNight ? "#CBD5E1" : "#334155", true);

  if (crossViewShowing) {
    ctx.save();
    drawRoundRectPath(ctx, 1260, 188, 430, 326, 18);
    ctx.fillStyle = isNight ? "rgba(15,23,42,0.88)" : "rgba(241,245,249,0.92)";
    ctx.fill();
    ctx.strokeStyle = "#F59E0B";
    ctx.lineWidth = 3;
    ctx.setLineDash([10, 6]);
    ctx.stroke();
    ctx.setLineDash([]);
    drawAlignedText(ctx, "模拟路口放大图 (crossView)", 1280, 310, 390, 40, 22, "center", "#F59E0B", true);
    drawAlignedText(ctx, "图层可通过 adjustWhen.crossView 避让", 1280, 354, 390, 34, 17, "center", isNight ? "#CBD5E1" : "#475569", false);
    ctx.restore();
  }

  // 视口深色遮罩暗度调节
  if (scrim > 0) {
    ctx.fillStyle = `rgba(0,0,0,${Math.min(0.95, scrim).toFixed(2)})`;
    ctx.fillRect(vx, vy, vw, vh);
  }

  ctx.restore();

  // 若存在非全屏开窗，在外部区域绘制微暗半透遮罩/提示框
  if (vw < CANVAS_W || vh < CANVAS_H || vx > 0 || vy > 0) {
    ctx.save();
    ctx.strokeStyle = "rgba(56, 189, 248, 0.4)";
    ctx.lineWidth = 2;
    ctx.setLineDash([6, 4]);
    drawRoundRectPath(ctx, vx, vy, vw, vh, vr);
    ctx.stroke();
    ctx.restore();
  }
}

function drawSimulatedMapWidget(ctx, x, y, w, h, isNight, crossViewShowing) {
  const g = ctx.createLinearGradient(x, y, x, y + h);
  if (isNight) {
    g.addColorStop(0, "#0F172A");
    g.addColorStop(0.3, "#162235");
    g.addColorStop(1, "#1B2638");
  } else {
    g.addColorStop(0, "#93C5FD");
    g.addColorStop(0.2, "#DBEAFE");
    g.addColorStop(1, "#E2E8F0");
  }
  ctx.fillStyle = g;
  ctx.fillRect(x, y, w, h);

  // Simulated road network
  ctx.fillStyle = isNight ? "rgba(21,128,61,0.65)" : "rgba(22,163,74,0.65)";
  const roadW = Math.max(16, w * 0.04);
  const roadX = x + w * 0.5 - roadW * 0.5;
  ctx.fillRect(roadX, y, roadW, h);

  // Cross street
  ctx.fillStyle = isNight ? "rgba(51,65,85,0.7)" : "rgba(255,255,255,0.75)";
  const crossH = Math.max(10, h * 0.03);
  ctx.fillRect(x, y + h * 0.65, w, crossH);

  // Car icon / center position ring
  const carX = x + w * 0.5;
  const carY = y + h * 0.65;
  const ringR = Math.max(16, Math.min(w, h) * 0.08);
  ctx.beginPath();
  ctx.arc(carX, carY, ringR, 0, Math.PI * 2);
  ctx.fillStyle = isNight ? "#0F172A" : "#FFFFFF";
  ctx.fill();
  ctx.lineWidth = Math.max(2, ringR * 0.18);
  ctx.strokeStyle = "#3B82F6";
  ctx.stroke();

  // Navigation chevron arrow inside car ring
  ctx.fillStyle = "#3B82F6";
  ctx.beginPath();
  ctx.moveTo(carX, carY - ringR * 0.55);
  ctx.lineTo(carX + ringR * 0.4, carY + ringR * 0.45);
  ctx.lineTo(carX, carY + ringR * 0.2);
  ctx.lineTo(carX - ringR * 0.4, carY + ringR * 0.45);
  ctx.closePath();
  ctx.fill();

  // Small Road Name Pill
  const pillW = Math.min(w * 0.6, 200);
  const pillH = Math.max(22, h * 0.08);
  const pillX = x + w * 0.5 - pillW * 0.5;
  const pillY = y + h * 0.12;
  ctx.fillStyle = isNight ? "rgba(15,23,42,0.85)" : "rgba(255,255,255,0.9)";
  drawRoundRectPath(ctx, pillX, pillY, pillW, pillH, pillH * 0.5);
  ctx.fill();
  ctx.strokeStyle = isNight ? "#334155" : "#CBD5E1";
  ctx.lineWidth = 1;
  ctx.stroke();
  drawAlignedText(ctx, "天府大道中段", pillX, pillY, pillW, pillH, Math.max(12, pillH * 0.55), "center", isNight ? "#38BDF8" : "#1D4ED8", true);
}

export function drawGeometryMask(ctx, geometry, { showDetails = false } = {}) {
  if (!geometry) return;
  if (geometry.visible_outline?.svg_path && typeof Path2D !== "undefined") {
    const p = new Path2D(geometry.visible_outline.svg_path);
    ctx.save();
    ctx.strokeStyle = "rgba(0,255,136,0.78)";
    ctx.lineWidth = 3;
    ctx.stroke(p);
    ctx.restore();
  }
  for (const z of geometry.components || []) {
    const isOpaque = z.layer_class === "opaque_background_estimate";
    const isGlyph = z.layer_class === "glyph_overlay_envelope";
    ctx.save();
    ctx.fillStyle = isOpaque
      ? "rgba(239,68,68,0.18)"
      : isGlyph
        ? "rgba(56,189,248,0.10)"
        : "rgba(245,158,11,0.12)";
    ctx.strokeStyle = isOpaque
      ? "rgba(239,68,68,0.85)"
      : isGlyph
        ? "rgba(56,189,248,0.72)"
        : "rgba(245,158,11,0.72)";
    ctx.lineWidth = isOpaque ? 2.5 : 2;
    if (!isOpaque) ctx.setLineDash([8, 5]);
    if (z.svg_path && typeof Path2D !== "undefined") {
      const zp = new Path2D(z.svg_path);
      ctx.fill(zp);
      ctx.stroke(zp);
    } else if (Array.isArray(z.bbox)) {
      ctx.fillRect(z.bbox[0], z.bbox[1], z.bbox[2], z.bbox[3]);
      ctx.strokeRect(z.bbox[0], z.bbox[1], z.bbox[2], z.bbox[3]);
    }
    ctx.setLineDash([]);
    const tag = isOpaque ? `${z.id} ${z.name}（实底）` : `${z.id} ${z.name}`;
    const bx = z.bbox[0], by = z.bbox[1], bw = z.bbox[2], bh = z.bbox[3];
    drawAlignedText(ctx, tag, bx, by, bw, bh, 18, "center", isOpaque ? "#FCA5A5" : isGlyph ? "#7DD3FC" : "#FDE68A", true);
    ctx.restore();
  }
  if (showDetails) {
    for (const d of geometry.detail_regions || []) {
      const [dx, dy, dw, dh] = d.bbox || [0, 0, 0, 0];
      ctx.save();
      ctx.strokeStyle = "rgba(248,250,252,0.45)";
      ctx.lineWidth = 1.5;
      ctx.strokeRect(dx, dy, dw, dh);
      drawAlignedText(ctx, d.name, dx, dy, dw, dh, 13, "center", "rgba(248,250,252,0.8)", false);
      ctx.restore();
    }
  }
}

export async function renderDimToCanvas(canvas, {
  model,
  assetUrls,
  geometry,
  mode = "theme", // "theme" | "mapOverlay"
  snap,
  showMask = false,
  showDetails = false,
  showTightBounds = false,
  outW = 960,
  outH = 360,
}) {
  canvas.width = outW;
  canvas.height = outH;
  const ctx = canvas.getContext("2d");
  if (!ctx || !model) return;
  ctx.save();
  ctx.clearRect(0, 0, outW, outH);
  ctx.scale(outW / CANVAS_W, outH / CANVAS_H);

  const isNight = Boolean(snap?.nightMode);
  const dm = snap?.driveModeLabel || "";
  const isOverlay = mode === "mapOverlay";
  await ensureCustomFontsLoaded(model, assetUrls);
  const imgCache = new Map();
  const preload = async (rel) => {
    const url = getAssetUrl(assetUrls, rel);
    if (!url) return null;
    const key = normRelPath(rel);
    if (imgCache.has(key)) return imgCache.get(key);
    const img = await loadImg(url);
    imgCache.set(key, img);
    return img;
  };

  // 状态机：若处于投屏模式且投屏状态关闭，自动回落为全屏主题底图
  const amapPresenting = snap?.amapPresenting !== false;
  if (isOverlay && amapPresenting) {
    const vp = model.mapOverlayMode?.viewport;
    drawSimulatedMapBackdrop(ctx, isNight, Boolean(snap?.crossViewShowing), vp);
  } else {
    const bg = model.themeMode?.background || { type: "gradient" };
    const bgKey = isNight ? bg.nightSrc : bg.daySrc;
    const bgImg = bg.type === "image" ? await preload(bgKey || bg.nightSrc || bg.daySrc) : null;
    if (bgImg) {
      ctx.drawImage(bgImg, 0, 0, CANVAS_W, CANVAS_H);
      if (bg.scrimColor) {
        ctx.fillStyle = argbToCss(resolveThemeColor(model, bg.scrimColor, isNight, dm));
        ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
      }
    } else if (bg.type === "color") {
      ctx.fillStyle = argbToCss(resolveThemeColor(model, bg.color || "$bgTop", isNight, dm), "#0B1220");
      ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
    } else {
      const top = argbToCss(resolveThemeColor(model, bg.topColor || "$bgTop", isNight, dm), "#0B1220");
      const bot = argbToCss(resolveThemeColor(model, bg.bottomColor || "$bgBottom", isNight, dm), "#111D33");
      const grad = ctx.createLinearGradient(0, 0, 0, CANVAS_H);
      grad.addColorStop(0, top);
      grad.addColorStop(1, bot);
      ctx.fillStyle = grad;
      ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
      if (bg.accentGlow) {
        const glow = resolveThemeColor(model, bg.accentGlow, isNight, dm);
        ctx.fillStyle = applyCssAlpha(glow, 0.11);
        ctx.beginPath();
        ctx.arc(CANVAS_W * 0.5, CANVAS_H * 0.55, 420, 0, Math.PI * 2);
        ctx.fill();
      }
    }
    if (bg.blurAlbumArtFallback && snap?.musicActive && !bgImg) {
      const lg = ctx.createRadialGradient(CANVAS_W * 0.5, CANVAS_H * 0.5, 40, CANVAS_W * 0.5, CANVAS_H * 0.5, 760);
      lg.addColorStop(0, applyCssAlpha(resolveThemeColor(model, "$accent", isNight, dm) || "#38BDF8", 0.32));
      lg.addColorStop(1, "rgba(6,9,15,0.68)");
      ctx.fillStyle = lg;
      ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
    }
  }

  const now = new Date();
  const layers = isOverlay ? model.mapOverlayMode?.layers || [] : model.themeMode?.layers || [];
  const ambientAllowed = isAmbientAnimationAllowed(snap);

  const drawLayerList = async (list, px, py, parentAlpha = 1) => {
    for (const l of list) {
      if (!l || l.hidden) continue;
      if (!matchesCondition(l.when, snap)) continue;
      let lx = Number(l.x || 0) + px;
      let ly = Number(l.y || 0) + py;
      let lw = Number(l.w || 0);
      let lh = Number(l.h || 0);
      let lAlpha = l.alpha === undefined ? 1 : Number(l.alpha);
      const cv = snap?.crossViewShowing ? l.adjustWhen?.crossView : null;
      if (cv) {
        if (cv.x !== undefined) lx = Number(cv.x) + px;
        if (cv.y !== undefined) ly = Number(cv.y) + py;
        if (cv.w !== undefined) lw = Number(cv.w);
        if (cv.h !== undefined) lh = Number(cv.h);
        if (cv.alpha !== undefined) lAlpha = Number(cv.alpha);
      }
      const effAlpha = Math.max(0, Math.min(1, Number.isFinite(lAlpha) ? lAlpha : 1)) * parentAlpha;
      if (px === 0 && py === 0) {
        lx += Number(snap?.offsetX || 0);
        ly += Number(snap?.offsetY || 0);
      }
      if (isOverlay && l.type === "lyric" && !snap?.lyricCurr && !(l.showTitleWhenNoLyric !== false && snap?.title)) {
        continue;
      }

      ctx.save();
      ctx.globalAlpha = effAlpha;

      // Background box & border
      if (lw > 0 && lh > 0) {
        if (l.background && !(l.type === "map" && amapPresenting)) {
          const rawBg = resolveThemeColor(model, l.background, isNight, dm);
          ctx.fillStyle = isOverlay ? applyCssAlpha(rawBg, snap?.pillAlpha ?? 0.9) : argbToCss(rawBg);
          drawRoundRectPath(ctx, lx, ly, lw, lh, l.radius || 0);
          ctx.fill();
        }
        if (l.borderColor && Number(l.borderWidth || 0) > 0) {
          const boundBorder = l.valueBind ? bindNumeric(l.valueBind, snap, NaN) : NaN;
          const bcRaw = isWarnActive(l, boundBorder, snap) ? l.warnColor : l.borderColor;
          ctx.strokeStyle = argbToCss(resolveThemeColor(model, bcRaw, isNight, dm));
          ctx.lineWidth = Number(l.borderWidth);
          drawRoundRectPath(ctx, lx, ly, lw, lh, l.radius || 0);
          ctx.stroke();
        }
      }

      const colHex = resolveThemeColor(model, l.color || "$text", isNight, dm) || "#FFFFFF";
      const hiHex = resolveThemeColor(model, l.highlightColor || "$accent", isNight, dm) || "#38BDF8";
      const fontScale = Number(snap?.fontScale || 1);

      if (l.type === "group") {
        await drawLayerList(l.children || [], lx, ly, effAlpha);
      } else if (l.type === "svg_path" && l.pathData && typeof Path2D !== "undefined") {
        const sp = new Path2D(l.pathData);
        ctx.save();
        if (lx || ly) ctx.translate(lx, ly);
        if (l.strokeColor && Number(l.strokeWidth || 0) > 0) {
          ctx.strokeStyle = argbToCss(resolveThemeColor(model, l.strokeColor, isNight, dm), "#FFFFFF");
          ctx.lineWidth = Math.max(1, Number(l.strokeWidth));
          ctx.lineCap = "round";
          ctx.lineJoin = "round";
          ctx.stroke(sp);
        } else if (l.color) {
          ctx.fillStyle = argbToCss(resolveThemeColor(model, l.color, isNight, dm), "#FFFFFF");
          ctx.fill(sp);
        }
        ctx.restore();
      } else if (l.type === "image") {
        const im = await preload(l.src);
        if (im) ctx.drawImage(im, lx, ly, lw, lh);
      } else if (l.type === "cover_art") {
        ctx.save();
        drawRoundRectPath(ctx, lx, ly, lw, lh, l.radius || 0);
        ctx.clip();
        ctx.fillStyle = "#1E293B";
        ctx.fillRect(lx, ly, lw, lh);
        drawAlignedText(ctx, "♪", lx, ly, lw, lh, Math.min(lw, lh) * 0.44, "center", ambientAllowed && l.spinWhenPlaying ? hiHex : "#64748B", true);
        ctx.restore();
      } else if (l.type === "clock") {
        const txt = formatClockPattern(l.format || "HH:mm", now);
        const boundClk = l.valueBind ? bindNumeric(l.valueBind, snap, NaN) : NaN;
        const rawC = isWarnActive(l, boundClk, snap) ? l.warnColor : l.color || "$text";
        drawAlignedText(ctx, txt, lx, ly, lw, lh, Number(l.size || 64) * fontScale, l.align, argbToCss(resolveThemeColor(model, rawC, isNight, dm), "#FFFFFF"), true, resolveFontFamilyCss(model, l.font));
      } else if (l.type === "text") {
        const txt = bindTemplate(l.bind || "", snap, now);
        const boundNum = l.valueBind ? bindNumeric(l.valueBind, snap, NaN) : NaN;
        const rawC = isWarnActive(l, boundNum, snap) ? l.warnColor : l.color || "$text";
        drawAlignedText(ctx, txt, lx, ly, lw, lh, Number(l.size || 24) * fontScale, l.align, argbToCss(resolveThemeColor(model, rawC, isNight, dm), "#FFFFFF"), false, resolveFontFamilyCss(model, l.font));
      } else if (l.type === "lyric") {
        const hasLyric = Boolean(snap?.lyricCurr);
        const txt = hasLyric
          ? snap.lyricCurr
          : l.showTitleWhenNoLyric !== false
            ? `${snap?.title || ""}${snap?.artist ? " - " + snap.artist : ""}`
            : "";
        if (txt) {
          const padH = l.background ? 24 : 0;
          const fs = Number(l.size || 26) * fontScale;
          const lines = Math.max(1, Math.min(3, Number(l.lines || 1)));
          const dimCol = l.dimColor
            ? argbToCss(resolveThemeColor(model, l.dimColor, isNight, dm))
            : applyCssAlpha(colHex, 0.58);
          if (lines >= 2 && hasLyric) {
            const activeSz = Math.min(fs, lh * (lines >= 3 ? 0.36 : 0.48));
            const sideSz = Math.max(12, activeSz * 0.72);
            const activeCenterY = lines >= 3 ? ly + lh * 0.5 : ly + lh * 0.34;
            const ff = resolveFontFamilyCss(model, l.font);
            if (lines >= 3 && snap.lyricPrev) {
              drawAlignedText(ctx, snap.lyricPrev, lx + padH, activeCenterY - activeSz * 1.1 - sideSz * 0.65, lw - padH * 2, sideSz * 1.3, sideSz, l.align, dimCol, false, ff);
            }
            drawKaraokeLineCss(ctx, txt, lx, padH, lw, activeCenterY, activeSz, l.align, argbToCss(colHex), argbToCss(hiHex), snap.lyricLineProgress || 0, ff);
            const sub = l.showTranslation && snap.lyricTrans ? snap.lyricTrans : snap.lyricNext;
            if (sub) {
              const subCenterY = lines >= 3 ? activeCenterY + activeSz * 1.05 : ly + lh * 0.74;
              drawAlignedText(ctx, sub, lx + padH, subCenterY - sideSz * 0.65, lw - padH * 2, sideSz * 1.3, sideSz, l.align, dimCol, false, ff);
            }
          } else {
            const ff = resolveFontFamilyCss(model, l.font);
            drawKaraokeLineCss(ctx, txt, lx, padH, lw, ly + lh * 0.5, fs, l.align, argbToCss(colHex), argbToCss(hiHex), hasLyric ? (snap.lyricLineProgress || 0) : 0, ff);
          }
        }
      } else if (l.type === "progress") {
        const rawVal = bindNumeric(l.valueBind, snap, NaN);
        const numForRatio = Number.isFinite(rawVal) ? rawVal : 0;
        const min = Number(l.min ?? 0);
        const max = Number(l.max ?? 100);
        const span = max > min ? max - min : 100;
        const ratio = Math.max(0, Math.min(1, (numForRatio - min) / span));
        ctx.fillStyle = argbToCss(colHex, "rgba(255,255,255,0.2)");
        drawRoundRectPath(ctx, lx, ly, lw, lh, l.radius || 0);
        ctx.fill();
        const fillHex = resolveThemeColor(model, isWarnActive(l, rawVal, snap) ? l.warnColor : l.highlightColor || "$accent", isNight, dm);
        ctx.fillStyle = argbToCss(fillHex, "#38BDF8");
        drawRoundRectPath(ctx, lx, ly, lw * ratio, lh, l.radius || 0);
        ctx.fill();
      } else if (l.type === "vehicle_gauge") {
        const val = bindNumeric(l.valueBind, snap, NaN);
        const hasVal = Number.isFinite(val);
        const min = Number(l.min ?? 0);
        const max = Number(l.max ?? 100);
        const ratio = hasVal ? Math.max(0, Math.min(1, (val - min) / Math.max(1, max - min))) : 0;
        const dia = Math.min(lw, lh);
        const sw = Number(l.strokeWidth || Math.max(6, dia * 0.08));
        const cx = lx + lw / 2;
        const cy = ly + lh / 2;
        const r = Math.max(8, dia / 2 - sw / 2 - 2);
        const start = Math.PI * 0.75;
        const sweep = Math.PI * 1.5;
        ctx.lineCap = "round";
        ctx.lineWidth = sw;
        ctx.strokeStyle = argbToCss(colHex, "rgba(148,163,184,0.3)");
        ctx.beginPath();
        ctx.arc(cx, cy, r, start, start + sweep);
        ctx.stroke();
        const activeHex = resolveThemeColor(model, isWarnActive(l, val, snap) ? l.warnColor : l.highlightColor || "$accent", isNight, dm);
        if (hasVal && ratio > 0.005) {
          ctx.strokeStyle = argbToCss(activeHex, "#38BDF8");
          ctx.beginPath();
          ctx.arc(cx, cy, r, start, start + sweep * ratio);
          ctx.stroke();
        }
        const vsz = Number(l.size || dia * 0.28) * fontScale;
        drawAlignedText(ctx, hasVal ? String(Math.round(val)) : "--", lx, cy - vsz * 0.6, lw, vsz * 1.2, vsz, "center", argbToCss(activeHex, "#FFFFFF"), true, resolveFontFamilyCss(model, l.font));
        if (l.format) {
          drawAlignedText(ctx, l.format, lx, cy + dia * 0.22, lw, Math.max(16, vsz * 0.6), Math.max(12, vsz * 0.36), "center", argbToCss(colHex, "#94A3B8"), false, resolveFontFamilyCss(model, l.font));
        }
      } else if (l.type === "spectrum") {
        const bars = Math.max(5, Math.min(24, Math.floor(lw / 14)));
        const gap = Math.max(3, (lw * 0.3) / Math.max(1, bars - 1));
        const bw = (lw - gap * (bars - 1)) / bars;
        ctx.fillStyle = snap?.playing ? argbToCss(hiHex, "#38BDF8") : argbToCss(colHex, "rgba(255,255,255,0.28)");
        for (let i = 0; i < bars; i++) {
          const level = snap?.playing
            ? ambientAllowed
              ? 0.25 + 0.72 * Math.abs(Math.sin(i * 0.9 + 0.4))
              : 0.22 + 0.25 * Math.abs(Math.sin(i * 0.8))
            : 0.14;
          const bh = Math.max(4, lh * level);
          drawRoundRectPath(ctx, lx + i * (bw + gap), ly + lh - bh, bw, bh, bw * 0.45);
          ctx.fill();
        }
      } else if (l.type === "navi_arrow") {
        const svgStr = String(snap?.naviArrowSvg || "").trim();
        let drewSvg = false;
        if (svgStr && typeof Path2D !== "undefined") {
          const dList = [];
          if (svgStr.indexOf("<") < 0) {
            dList.push(svgStr);
          } else {
            const re = /\bd\s*=\s*(?:"([^"]+)"|'([^']+)')/g;
            let m;
            while ((m = re.exec(svgStr)) && dList.length < 16) {
              const d = m[1] || m[2];
              if (d) dList.push(d);
            }
          }
          if (dList.length) {
            let bounds = null;
            const vb = /\bviewBox\s*=\s*(?:"([^"]+)"|'([^']+)')/i.exec(svgStr);
            if (vb) {
              const nums = (vb[1] || vb[2]).trim().split(/[\s,]+/).map(Number);
              if (nums.length === 4 && nums.every(Number.isFinite) && nums[2] > 0 && nums[3] > 0) {
                bounds = { x: nums[0], y: nums[1], w: nums[2], h: nums[3], cx: nums[0] + nums[2] * 0.5, cy: nums[1] + nums[3] * 0.5 };
              }
            }
            if (!bounds) bounds = computeSvgPathListBounds(dList);
            if (bounds && bounds.w > 0 && bounds.h > 0) {
              const pad = Math.min(lw, lh) * 0.12;
              const scale = Math.min((lw - pad * 2) / bounds.w, (lh - pad * 2) / bounds.h);
              ctx.save();
              ctx.translate(lx + lw * 0.5, ly + lh * 0.5);
              ctx.scale(scale, scale);
              ctx.translate(-bounds.cx, -bounds.cy);
              ctx.fillStyle = argbToCss(hiHex, "#38BDF8");
              for (const d of dList) ctx.fill(new Path2D(d));
              ctx.restore();
              drewSvg = true;
            }
          }
        }
        if (!drewSvg) {
          const cx = lx + lw / 2;
          const topY = ly + lh * 0.16;
          const midY = ly + lh * 0.44;
          const botY = ly + lh * 0.84;
          const hw = Math.min(lw, lh) * 0.28;
          ctx.strokeStyle = argbToCss(hiHex, "#38BDF8");
          ctx.lineWidth = Math.max(4, Math.min(lw, lh) * 0.11);
          ctx.lineCap = "round";
          ctx.beginPath();
          ctx.moveTo(cx, botY);
          ctx.lineTo(cx, topY);
          ctx.moveTo(cx - hw, midY);
          ctx.lineTo(cx, topY);
          ctx.lineTo(cx + hw, midY);
          ctx.stroke();
        }
      } else if (l.type === "map") {
        if (amapPresenting) {
          ctx.save();
          drawRoundRectPath(ctx, lx, ly, lw, lh, l.radius || 0);
          ctx.clip();
          drawSimulatedMapWidget(ctx, lx, ly, lw, lh, isNight, Boolean(snap?.crossViewShowing));
          ctx.restore();
        } else {
          if (l.src) {
            const im = await preload(l.src);
            if (im) ctx.drawImage(im, lx, ly, lw, lh);
          } else if (!l.background) {
            ctx.fillStyle = "rgba(30,41,59,0.20)";
            drawRoundRectPath(ctx, lx, ly, lw, lh, l.radius || 0);
            ctx.fill();
            drawAlignedText(ctx, "未开启导航投屏", lx, ly, lw, lh, Math.max(14, Math.min(lw, lh) * 0.12), "center", "#64748B", false);
          }
        }
      }
      ctx.restore();
    }
  };

  await drawLayerList(layers, 0, 0);

  // Night dim factor matching DimSceneView.java
  if (!isOverlay && isNight && (snap?.nightDimFactor ?? 1) < 0.99) {
    const dimAlpha = ((1 - snap.nightDimFactor) * 190) / 255;
    ctx.fillStyle = `rgba(0,0,0,${dimAlpha.toFixed(3)})`;
    ctx.fillRect(0, 0, CANVAS_W, CANVAS_H);
  }

  // Park video safety badge hint when relevant
  if (!isOverlay && model.themeMode?.background?.parkVideoSrc) {
    const allowed = isParkVideoAllowed(mode, snap);
    if (!allowed) {
      drawAlignedText(ctx, "P 档视频已触发安全门禁暂停", 40, 20, 420, 32, 16, "left", "rgba(251,191,36,0.92)", true);
    }
  }

  if (isOverlay && showTightBounds) {
    const tb = computeTightBounds(layers, snap);
    if (!tb.empty) {
      ctx.save();
      ctx.strokeStyle = "#22D3EE";
      ctx.lineWidth = 3;
      ctx.setLineDash([12, 6]);
      ctx.strokeRect(tb.x, tb.y, tb.w, tb.h);
      ctx.setLineDash([]);
      drawRoundRectPath(ctx, tb.x, Math.max(4, tb.y - 30), 330, 26, 6);
      ctx.fillStyle = "rgba(8,145,178,0.88)";
      ctx.fill();
      drawAlignedText(ctx, `紧包络 ${tb.w}×${tb.h} (~${tb.memMb.toFixed(2)} MB)`, tb.x + 8, Math.max(4, tb.y - 30), 314, 26, 15, "left", "#FFFFFF", true);
      ctx.restore();
    }
  }

  if (showMask) {
    drawGeometryMask(ctx, geometry, { showDetails });
  }

  ctx.restore();
}

export async function renderDimPreviewPngBytes(opts) {
  const c = document.createElement("canvas");
  await renderDimToCanvas(c, { ...opts, outW: opts.outW || 960, outH: opts.outH || 360, showMask: false, showDetails: false, showTightBounds: false });
  const blob = await new Promise((res) => c.toBlob(res, "image/png"));
  return blob ? new Uint8Array(await blob.arrayBuffer()) : null;
}
