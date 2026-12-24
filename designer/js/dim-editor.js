/**
 * 领克 820A 仪表 DIM（1920×720）开放主题可视化工作台。
 * - 纯前端运行（零上传 / 零 CDN），依赖本地 JSZip + dim-schema/presets/preview-renderer
 * - 导出格式对齐 com.uestcit.jimu.dimcast（schema: "dim-theme/v1"）
 * - 支持：引导积木模式 + 专业属性/JSON 模式、全量车况场景模拟、DimSafetyGate 实时门禁、
 *   TightBoundsCalculator 紧包络显存估算、A–H 分级遮罩+8 细节子区、3 视角预览与草稿持久化
 */
import JSZip from "../vendor/jszip.esm.js";
import {
  CANVAS_W,
  CANVAS_H,
  DIM_LIMITS,
  DIM_LAYER_TYPES,
  DIM_TOKENS,
  DRIVE_MODES,
  GEAR_OPTIONS,
  LYRIC_SAMPLES,
  SCENARIO_PRESETS,
  TOKEN_PALETTE_KEYS,
  VALUE_BIND_OPTIONS,
  WHEN_BOOL_FIELDS,
  buildAutoTaskSnippets,
  buildSimSnapshot,
  computeTightBounds,
  createDefaultSimState,
  isAmbientAnimationAllowed,
  isParkVideoAllowed,
  validateDimTheme,
} from "./dim-schema.js?v=td202612r7";
import {
  DIM_WIDGET_BLOCKS,
  cloneThemeModel,
  createPresetByKey,
  createPresetMinimal,
  getShowcasePresetMeta,
} from "./dim-presets.js?v=td202612r7";
import {
  renderDimPreviewPngBytes,
  renderDimToCanvas,
} from "./dim-preview-renderer.js?v=td202612r7";
import { buildXtzBlob } from "./xtz-export.js?v=td202612r7";

function escAttr(val) {
  return String(val ?? "")
    .replace(/&/g, "&amp;")
    .replace(/"/g, "&quot;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;");
}

function parseArgbHex(hex, fallback = { a: 255, r: 15, g: 23, b: 42 }) {
  const s = String(hex || "").trim().replace(/^#/, "");
  if (s.length === 8 && /^[0-9a-fA-F]+$/.test(s)) {
    return {
      a: parseInt(s.slice(0, 2), 16),
      r: parseInt(s.slice(2, 4), 16),
      g: parseInt(s.slice(4, 6), 16),
      b: parseInt(s.slice(6, 8), 16),
    };
  }
  if (s.length === 6 && /^[0-9a-fA-F]+$/.test(s)) {
    return {
      a: 255,
      r: parseInt(s.slice(0, 2), 16),
      g: parseInt(s.slice(2, 4), 16),
      b: parseInt(s.slice(4, 6), 16),
    };
  }
  if (s.length === 3 && /^[0-9a-fA-F]+$/.test(s)) {
    return {
      a: 255,
      r: parseInt(s[0] + s[0], 16),
      g: parseInt(s[1] + s[1], 16),
      b: parseInt(s[2] + s[2], 16),
    };
  }
  return fallback;
}

function toHex2(n) {
  return Math.max(0, Math.min(255, Math.round(n))).toString(16).padStart(2, "0").toUpperCase();
}

function rgbToHex(r, g, b, a = 255) {
  return a >= 255
    ? `#${toHex2(r)}${toHex2(g)}${toHex2(b)}`
    : `#${toHex2(a)}${toHex2(r)}${toHex2(g)}${toHex2(b)}`;
}

function luminance(c) {
  return 0.2126 * c.r + 0.7152 * c.g + 0.0722 * c.b;
}

function chroma(c) {
  return Math.max(c.r, c.g, c.b) - Math.min(c.r, c.g, c.b);
}

function applyDockPaletteToTokens(targetTok, dockModeColors) {
  if (!targetTok || !dockModeColors) return;
  const nav = parseArgbHex(dockModeColors.navibar_bg);
  const panel = parseArgbHex(dockModeColors.color_panel_bg, nav);
  const line = parseArgbHex(dockModeColors.dock_line, { a: 120, r: 56, g: 189, b: 248 });
  targetTok.pillBg = rgbToHex(nav.r, nav.g, nav.b, Math.max(196, nav.a));
  targetTok.pillBorder =
    line.a >= 36 ? rgbToHex(line.r, line.g, line.b, Math.min(220, Math.max(96, line.a))) : targetTok.accent || "#5538BDF8";
  targetTok.bgTop = rgbToHex(panel.r, panel.g, panel.b, 255);
  targetTok.bgBottom = rgbToHex(panel.r * 0.78, panel.g * 0.78, panel.b * 0.78, 255);
  const isLight = luminance(nav) > 155;
  targetTok.text = isLight ? "#0F172A" : "#F8FAFC";
  targetTok.muted = isLight ? "#475569" : "#94A3B8";
  if (chroma(nav) > 28) {
    targetTok.accent = rgbToHex(nav.r, nav.g, nav.b, 255);
  }
}

async function cropImageTo1920x720Jpeg(file, brightness = 1.0) {
  const url = URL.createObjectURL(file);
  try {
    const img = await new Promise((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = reject;
      el.src = url;
    });
    const canvas = document.createElement("canvas");
    canvas.width = CANVAS_W;
    canvas.height = CANVAS_H;
    const ctx = canvas.getContext("2d");
    const scale = Math.max(CANVAS_W / img.width, CANVAS_H / img.height);
    const nw = img.width * scale;
    const nh = img.height * scale;
    const dx = (CANVAS_W - nw) / 2;
    const dy = (CANVAS_H - nh) * 0.35;
    if (brightness < 0.99) ctx.filter = `brightness(${brightness})`;
    ctx.drawImage(img, dx, dy, nw, nh);
    const blob = await new Promise((res) => canvas.toBlob(res, "image/jpeg", 0.85));
    return new Uint8Array(await blob.arrayBuffer());
  } finally {
    URL.revokeObjectURL(url);
  }
}

function estimateSvgPathBbox(pathData) {
  const nums = String(pathData || "").match(/-?\d+(?:\.\d+)?/g);
  if (!nums || nums.length < 2) return { x: 480, y: 280, w: 960, h: 40 };
  let minX = Infinity, minY = Infinity, maxX = -Infinity, maxY = -Infinity;
  for (let i = 0; i + 1 < nums.length; i += 2) {
    const x = parseFloat(nums[i]);
    const y = parseFloat(nums[i + 1]);
    if (Number.isFinite(x) && Number.isFinite(y)) {
      minX = Math.min(minX, x);
      minY = Math.min(minY, y);
      maxX = Math.max(maxX, x);
      maxY = Math.max(maxY, y);
    }
  }
  if (!Number.isFinite(minX)) return { x: 480, y: 280, w: 960, h: 40 };
  return {
    x: Math.max(0, Math.round(minX - 12)),
    y: Math.max(0, Math.round(minY - 12)),
    w: Math.max(36, Math.round(maxX - minX + 24)),
    h: Math.max(24, Math.round(maxY - minY + 24)),
  };
}

function translateSvgPath(pathData, dx, dy) {
  // Simple absolute M/L/C/Q translator; falls back safely for H/V
  return String(pathData || "").replace(/([MLCQ])\s*([^MLCQHVZmlcqhvz]+)/g, (_, cmd, args) => {
    const nums = args.match(/-?\d+(?:\.\d+)?/g) || [];
    const shifted = nums.map((n, i) => {
      const v = parseFloat(n);
      return Number.isFinite(v) ? String(Math.round(v + (i % 2 === 0 ? dx : dy))) : n;
    });
    return `${cmd} ${shifted.join(" ")} `;
  }).trim();
}

function buildArgbRowHtml(idPrefix, val) {
  const s = String(val || "");
  const isTok = s.startsWith("$");
  const parsed = isTok ? { a: 255, r: 56, g: 189, b: 248 } : parseArgbHex(s, { a: 255, r: 56, g: 189, b: 248 });
  const rgb = `#${toHex2(parsed.r)}${toHex2(parsed.g)}${toHex2(parsed.b)}`;
  return `<div class="dim-ed-argb-row">
    <input type="color" id="${idPrefix}_c" value="${rgb}" title="色相（保留 Alpha）"/>
    <input type="text" id="${idPrefix}_t" value="${escAttr(s)}" placeholder="#AARRGGBB 或 $accent"/>
    <input type="range" id="${idPrefix}_a" min="0" max="255" value="${parsed.a}" title="不透明度 0–255"/>
  </div>`;
}

function wireArgbRow(root, idPrefix, onValue) {
  const cEl = root.querySelector(`#${idPrefix}_c`);
  const tEl = root.querySelector(`#${idPrefix}_t`);
  const aEl = root.querySelector(`#${idPrefix}_a`);
  if (!cEl || !tEl || !aEl) return;
  const emitFromPicker = () => {
    const p = parseArgbHex(cEl.value);
    const a = Number(aEl.value);
    const out = rgbToHex(p.r, p.g, p.b, a);
    tEl.value = out;
    onValue(out);
  };
  cEl.addEventListener("input", emitFromPicker);
  aEl.addEventListener("input", emitFromPicker);
  tEl.addEventListener("input", () => {
    const raw = tEl.value.trim();
    if (/^#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})$/.test(raw)) {
      const p = parseArgbHex(raw);
      cEl.value = `#${toHex2(p.r)}${toHex2(p.g)}${toHex2(p.b)}`;
      aEl.value = String(p.a);
    }
    onValue(raw);
  });
}

function ensureTokenOptionsDatalist(root) {
  let dl = root.querySelector("#dimTokenSuggestions");
  if (dl) return;
  dl = document.createElement("datalist");
  dl.id = "dimTokenSuggestions";
  dl.innerHTML = TOKEN_PALETTE_KEYS.map((k) => `<option value="$${k.key}">${k.label}</option>`).join("");
  root.appendChild(dl);
}

export function initDimEditor(opts = {}) {
  const root = opts.root || document.getElementById("panelDim");
  const isStandalone = Boolean(opts.standalone);
  if (!root) {
    return {
      open: () => {},
      refresh: () => {},
      shouldEmbedInXtz: () => false,
      getDimFiles: () => null,
      getDimFilesWithPreview: async () => null,
      reset: () => {},
      loadFromDimFiles: async () => {},
      getValidation: () => ({ ok: true, errors: [], warnings: [], zoneHits: [] }),
      exportDraftState: () => null,
      importDraftState: async () => {},
      renderIntoCanvas: async () => {},
      getModelSummary: () => null,
    };
  }

  let geometry = null;
  let model = createPresetMinimal();
  /** @type {Map<string, Uint8Array>} */
  const assets = new Map();
  const assetUrls = new Map();

  let editMode = "theme"; // "theme" | "mapOverlay"
  let currentPresetKey = "minimal";
  let leftTab = "blocks"; // "blocks" | "layers"
  let rightTab = "props"; // "props" | "palette" | "json"
  let selectedPath = [0]; // supports nested groups up to depth 4
  let embedInXtz = false;
  let widgetSeq = 1;
  let exporting = false;
  let lastBgTarget = "day";
  let lastRenderToken = 0;
  let showUnsupportedSignals = false;

  const sim = createDefaultSimState();
  const undoStack = [];
  const redoStack = [];
  const MAX_UNDO = 30;

  const chkEmbed = document.getElementById("chkIncludeDimInXtz");
  const chkEmbedInline = document.getElementById("chkIncludeDimInXtzInline");
  const statusBadge = document.getElementById("dimStep6Status");

  const ui = {
    preset: document.getElementById("dimEdPreset"),
    modeTheme: document.getElementById("dimEdModeTheme"),
    modeOverlay: document.getElementById("dimEdModeOverlay"),
    dayNight: document.getElementById("dimEdDayNight"),
    toggleMask: document.getElementById("dimEdShowMask"),
    toggleDetails: document.getElementById("dimEdShowDetails"),
    toggleGrid: document.getElementById("dimEdShowGrid"),
    toggleTight: document.getElementById("dimEdShowTight"),
    btnThreeView: document.getElementById("dimEdBtn3View"),
    btnUndo: document.getElementById("dimEdBtnUndo"),
    btnRedo: document.getElementById("dimEdBtnRedo"),
    leftTabs: root.querySelectorAll("[data-dim-ltab]"),
    rightTabs: root.querySelectorAll("[data-dim-rtab]"),
    leftPaneBlocks: document.getElementById("dimPaneBlocks"),
    leftPaneLayers: document.getElementById("dimPaneLayers"),
    rightPaneProps: document.getElementById("dimPaneProps"),
    rightPanePalette: document.getElementById("dimPanePalette"),
    rightPaneJson: document.getElementById("dimPaneJson"),
    canvasBox: document.getElementById("dimEdCanvasBox"),
    stageChips: document.getElementById("dimEdStageChips"),
    simStrip: document.getElementById("dimEdSimStrip"),
    status: document.getElementById("dimEdStatus"),
    btnImport: document.getElementById("dimEdBtnImport"),
    btnExportDim: document.getElementById("dimEdBtnExportDim"),
    btnExportXtz: document.getElementById("dimEdBtnExportXtz"),
    btnApplyXtz: document.getElementById("dimEdBtnApplyXtz"),
    fileBg: document.getElementById("dimEdFileBg"),
    fileImage: document.getElementById("dimEdFileImage"),
    fileVideo: document.getElementById("dimEdFileVideo"),
    fileFont: document.getElementById("dimEdFileFont"),
    fileImport: document.getElementById("dimEdFileImport"),
    dlg3View: document.getElementById("dlgDim3View"),
  };

  ensureTokenOptionsDatalist(root);

  function notifyDirty() {
    if (typeof opts.onStateChange === "function") opts.onStateChange();
    syncEmbedCheckboxes();
    updateValidationStatus();
  }

  function pushUndo() {
    undoStack.push(JSON.stringify(model));
    if (undoStack.length > MAX_UNDO) undoStack.shift();
    redoStack.length = 0;
    syncUndoButtons();
  }

  function syncUndoButtons() {
    if (ui.btnUndo) ui.btnUndo.disabled = undoStack.length === 0;
    if (ui.btnRedo) ui.btnRedo.disabled = redoStack.length === 0;
  }

  function currentLayers() {
    if (editMode === "mapOverlay") {
      if (!model.mapOverlayMode) model.mapOverlayMode = { layers: [] };
      if (!Array.isArray(model.mapOverlayMode.layers)) model.mapOverlayMode.layers = [];
      return model.mapOverlayMode.layers;
    }
    if (!model.themeMode) model.themeMode = { background: { type: "gradient" }, layers: [] };
    if (!Array.isArray(model.themeMode.layers)) model.themeMode.layers = [];
    return model.themeMode.layers;
  }

  function resolvePathInfo(path) {
    let list = currentLayers();
    let parent = null;
    for (let i = 0; i < path.length; i++) {
      const idx = path[i];
      if (!Array.isArray(list) || idx < 0 || idx >= list.length) {
        return { list: currentLayers(), index: -1, layer: null, parent: null, depth: 0 };
      }
      const cur = list[idx];
      if (i === path.length - 1) {
        return { list, index: idx, layer: cur, parent, depth: i };
      }
      if (cur.type !== "group" || !Array.isArray(cur.children)) {
        return { list, index: idx, layer: cur, parent, depth: i };
      }
      parent = cur;
      list = cur.children;
    }
    return { list: currentLayers(), index: -1, layer: null, parent: null, depth: 0 };
  }

  function absoluteParentOffset(path) {
    let ox = 0, oy = 0;
    let list = currentLayers();
    for (let i = 0; i < path.length - 1; i++) {
      const item = list[path[i]];
      if (!item) break;
      ox += Number(item.x || 0);
      oy += Number(item.y || 0);
      list = item.children || [];
    }
    return { ox, oy };
  }

  function refreshAssetUrl(rel) {
    const old = assetUrls.get(rel);
    if (old) URL.revokeObjectURL(old);
    const bytes = assets.get(rel);
    if (!bytes) {
      assetUrls.delete(rel);
      return "";
    }
    const lower = rel.toLowerCase();
    const mime = lower.endsWith(".png")
      ? "image/png"
      : lower.endsWith(".webp")
        ? "image/webp"
        : lower.endsWith(".mp4")
          ? "video/mp4"
          : lower.endsWith(".ttf")
            ? "font/ttf"
            : lower.endsWith(".otf")
              ? "font/otf"
              : "image/jpeg";
    const url = URL.createObjectURL(new Blob([bytes], { type: mime }));
    assetUrls.set(rel, url);
    return url;
  }

  async function ensureGeometry() {
    if (geometry) return geometry;
    try {
      const geoUrl = new URL("../data/dim-geometry.json", import.meta.url).href;
      const resp = await fetch(geoUrl);
      if (resp.ok) geometry = await resp.json();
    } catch (_) {
      geometry = null;
    }
    return geometry;
  }

  function syncEmbedCheckboxes() {
    if (chkEmbed) chkEmbed.checked = embedInXtz;
    if (chkEmbedInline) chkEmbedInline.checked = embedInXtz;
    if (statusBadge) {
      statusBadge.textContent = embedInXtz
        ? `已启用（${model.name || model.id} · ${model.id}）`
        : "未启用（仅中控主题）";
    }
  }

  function setStatus(msg, level = "") {
    if (!ui.status) return;
    ui.status.textContent = msg;
    ui.status.classList.remove("warn", "err");
    if (level) ui.status.classList.add(level);
  }

  function updateValidationStatus() {
    const res = validateDimTheme(model, assets, geometry);
    if (!ui.status) return res;
    if (res.errors.length > 0) {
      setStatus(`自检：${res.errors.length} 错误 · ${res.warnings.length} 警示（点击「3 视角预览」查看明细）`, "err");
    } else if (res.warnings.length > 0) {
      setStatus(`自检通过 · ${res.warnings.length} 条警示 · JSON ${(res.jsonBytes / 1024).toFixed(1)} KB`, "warn");
    } else {
      setStatus(`自检通过 · JSON ${(res.jsonBytes / 1024).toFixed(1)} KB · 零碰撞`, "");
    }
    return res;
  }

  function renderTabs() {
    ui.leftTabs.forEach((b) => {
      const k = b.getAttribute("data-dim-ltab");
      b.classList.toggle("active", k === leftTab);
    });
    if (ui.leftPaneBlocks) ui.leftPaneBlocks.hidden = leftTab !== "blocks";
    if (ui.leftPaneLayers) ui.leftPaneLayers.hidden = leftTab !== "layers";

    ui.rightTabs.forEach((b) => {
      const k = b.getAttribute("data-dim-rtab");
      b.classList.toggle("active", k === rightTab);
    });
    if (ui.rightPaneProps) ui.rightPaneProps.hidden = rightTab !== "props";
    if (ui.rightPanePalette) ui.rightPanePalette.hidden = rightTab !== "palette";
    if (ui.rightPaneJson) ui.rightPaneJson.hidden = rightTab !== "json";
  }

  function renderLeftBlocks() {
    const pane = ui.leftPaneBlocks;
    if (!pane) return;
    const bg = model.themeMode?.background || { type: "gradient" };
    const vidKey = bg.parkVideoSrc || "";
    const vidBytes = vidKey ? assets.get(vidKey) : null;
    const fontKeys = Object.keys(model.fonts || {});

    pane.innerHTML = `
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>中控视觉联动</span><span class="dim-ed-tag">一步同步</span></div>
        <button type="button" class="primary dim-ed-btn-sm" id="dimSyncAllFromConsole">一键同步步骤 1–4 视觉</button>
        <div class="dim-ed-grid-2">
          <button type="button" class="ghost dim-ed-btn-sm" id="dimInheritDock">仅同步 Dock 配色</button>
          <button type="button" class="ghost dim-ed-btn-sm" id="dimReuseWall">复用步骤 2 壁纸</button>
        </div>
      </div>

      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>主题信息与背景</span></div>
        <div class="dim-ed-grid-2">
          <div class="dim-ed-field"><label>主题 ID</label><input id="dimMetaId" value="${escAttr(model.id || "")}"/></div>
          <div class="dim-ed-field"><label>主题名</label><input id="dimMetaName" value="${escAttr(model.name || "")}"/></div>
        </div>
        <div class="dim-ed-field">
          <label>背景类型 (background.type)</label>
          <select id="dimBgType">
            <option value="gradient" ${bg.type === "gradient" ? "selected" : ""}>渐变背景（gradient）</option>
            <option value="color" ${bg.type === "color" ? "selected" : ""}>纯色背景（color）</option>
            <option value="image" ${bg.type === "image" ? "selected" : ""}>静态底图（image）</option>
          </select>
        </div>
        ${
          bg.type === "color"
            ? `<div class="dim-ed-field"><label>背景色 (color)</label>${buildArgbRowHtml("dimBgCol", bg.color || "$bgTop")}</div>`
            : bg.type === "gradient"
              ? `<div class="dim-ed-field"><label>渐变顶色 (topColor)</label>${buildArgbRowHtml("dimBgTop", bg.topColor || "$bgTop")}</div>
                 <div class="dim-ed-field"><label>渐变底色 (bottomColor)</label>${buildArgbRowHtml("dimBgBot", bg.bottomColor || "$bgBottom")}</div>
                 <div class="dim-ed-field"><label>光晕色 (accentGlow)</label>${buildArgbRowHtml("dimBgGlow", bg.accentGlow || "$accent")}</div>`
              : `<div class="dim-ed-grid-2">
                   <button type="button" class="ghost dim-ed-btn-sm" id="dimPickDayBg">日间底图…</button>
                   <button type="button" class="ghost dim-ed-btn-sm" id="dimPickNightBg">夜间底图…</button>
                 </div>
                 <div class="dim-ed-field"><label>底图压暗罩 (scrimColor)</label>${buildArgbRowHtml("dimBgScrim", bg.scrimColor || "#26000000")}</div>`
        }
        <label class="dim-ed-check"><input type="checkbox" id="dimBgBlurCover" ${bg.blurAlbumArtFallback ? "checked" : ""}/> 播放音乐时使用封面柔焦暗底</label>
        <div class="dim-ed-grid-2">
          <button type="button" class="ghost dim-ed-btn-sm" id="dimPickVideo">驻车 MP4…</button>
          <button type="button" class="ghost dim-ed-btn-sm" id="dimClearVideo">清除视频</button>
        </div>
        <span class="dim-ed-video-badge ${vidKey ? "active" : ""}">
          ${vidKey ? `驻车视频：${escAttr(vidKey)}${vidBytes ? `（${(vidBytes.length / 1048576).toFixed(2)} MB）` : "（缺少文件！）"}` : "驻车视频：未设置（≤24MB，仅 P 档 ≤0.5km/h 播放）"}
        </span>
        <div class="dim-ed-grid-2">
          <button type="button" class="ghost dim-ed-btn-sm" id="dimPickFont">上传字体 .ttf/.otf…</button>
          <span class="dim-ed-hint" style="align-self:center;">字体：${fontKeys.length ? escAttr(fontKeys.join(", ")) : "系统默认"}</span>
        </div>
      </div>

      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>车机能力积木库</span><span class="dim-ed-tag">点击即加</span></div>
        <div class="dim-ed-widget-grid">
          ${DIM_WIDGET_BLOCKS.filter((w) => showUnsupportedSignals || w.dcy11Supported !== false).map(
            (w) => `<button type="button" class="dim-ed-widget-card" data-add-widget="${w.key}">
              <div class="dim-ed-widget-top"><span>${escAttr(w.title)}</span><span class="dim-ed-tag">${escAttr(w.tag)}</span></div>
              <div class="dim-ed-widget-desc">${escAttr(w.desc)}</div>
            </button>`,
          ).join("")}
        </div>
      </div>
    `;

    pane.querySelector("#dimSyncAllFromConsole")?.addEventListener("click", async () => {
      pushUndo();
      const meta = opts.getThemeMeta?.();
      if (meta?.code) model.id = String(meta.code).replace(/[^A-Za-z0-9_-]/g, "").slice(0, 48) || model.id;
      if (meta?.title) model.name = meta.title;
      if (meta?.author) model.author = meta.author;
      const dock = opts.getDockColors?.();
      if (dock) {
        if (!model.tokens) model.tokens = { day: {}, night: {} };
        model.tokens.day = model.tokens.day || {};
        model.tokens.night = model.tokens.night || {};
        applyDockPaletteToTokens(model.tokens.day, dock.notnight);
        applyDockPaletteToTokens(model.tokens.night, dock.night);
      }
      const wallBytes = opts.getDesktopWallpaperBytes?.();
      if (wallBytes) {
        const f = new Blob([wallBytes], { type: "image/jpeg" });
        const day = await cropImageTo1920x720Jpeg(f, 0.92);
        const night = await cropImageTo1920x720Jpeg(f, 0.74);
        assets.set("assets/bg_day.jpg", day);
        assets.set("assets/bg_night.jpg", night);
        refreshAssetUrl("assets/bg_day.jpg");
        refreshAssetUrl("assets/bg_night.jpg");
        model.themeMode.background = {
          ...(model.themeMode.background || {}),
          type: "image",
          daySrc: "assets/bg_day.jpg",
          nightSrc: "assets/bg_night.jpg",
          scrimColor: model.themeMode.background?.scrimColor || "#26000000",
        };
      }
      renderAll();
      notifyDirty();
      setStatus(`已同步中控信息、Dock 配色${wallBytes ? "及日/夜壁纸" : ""}（保留原有驻车视频）`);
    });

    pane.querySelector("#dimInheritDock")?.addEventListener("click", () => {
      const dock = opts.getDockColors?.();
      if (!dock) return setStatus("未能读取步骤 4 的 Dock 配色", "warn");
      pushUndo();
      model.tokens = model.tokens || { day: {}, night: {} };
      model.tokens.day = model.tokens.day || {};
      model.tokens.night = model.tokens.night || {};
      applyDockPaletteToTokens(model.tokens.day, dock.notnight);
      applyDockPaletteToTokens(model.tokens.night, dock.night);
      renderAll();
      notifyDirty();
      setStatus("已继承步骤 4 的日/夜 Dock 配色");
    });

    pane.querySelector("#dimReuseWall")?.addEventListener("click", async () => {
      const wallBytes = opts.getDesktopWallpaperBytes?.();
      if (!wallBytes) return setStatus("步骤 2 尚未上传自定义壁纸", "warn");
      pushUndo();
      const f = new Blob([wallBytes], { type: "image/jpeg" });
      assets.set("assets/bg_day.jpg", await cropImageTo1920x720Jpeg(f, 0.92));
      assets.set("assets/bg_night.jpg", await cropImageTo1920x720Jpeg(f, 0.74));
      refreshAssetUrl("assets/bg_day.jpg");
      refreshAssetUrl("assets/bg_night.jpg");
      model.themeMode.background = {
        ...(model.themeMode.background || {}),
        type: "image",
        daySrc: "assets/bg_day.jpg",
        nightSrc: "assets/bg_night.jpg",
        scrimColor: model.themeMode.background?.scrimColor || "#26000000",
      };
      renderAll();
      notifyDirty();
      setStatus("已复用步骤 2 桌面壁纸（保留驻车视频设置）");
    });

    pane.querySelector("#dimMetaId")?.addEventListener("input", (e) => {
      model.id = e.target.value.replace(/[^A-Za-z0-9_-]/g, "").slice(0, 48);
      notifyDirty();
    });
    pane.querySelector("#dimMetaName")?.addEventListener("input", (e) => {
      model.name = e.target.value;
      notifyDirty();
    });
    pane.querySelector("#dimBgType")?.addEventListener("change", (e) => {
      pushUndo();
      model.themeMode.background = { ...(model.themeMode.background || {}), type: e.target.value };
      renderAll();
      notifyDirty();
    });
    wireArgbRow(pane, "dimBgCol", (v) => {
      model.themeMode.background.color = v;
      renderCanvas();
      notifyDirty();
    });
    wireArgbRow(pane, "dimBgTop", (v) => {
      model.themeMode.background.topColor = v;
      renderCanvas();
      notifyDirty();
    });
    wireArgbRow(pane, "dimBgBot", (v) => {
      model.themeMode.background.bottomColor = v;
      renderCanvas();
      notifyDirty();
    });
    wireArgbRow(pane, "dimBgGlow", (v) => {
      model.themeMode.background.accentGlow = v;
      renderCanvas();
      notifyDirty();
    });
    wireArgbRow(pane, "dimBgScrim", (v) => {
      model.themeMode.background.scrimColor = v;
      renderCanvas();
      notifyDirty();
    });
    pane.querySelector("#dimBgBlurCover")?.addEventListener("change", (e) => {
      pushUndo();
      model.themeMode.background.blurAlbumArtFallback = e.target.checked;
      renderCanvas();
      notifyDirty();
    });
    pane.querySelector("#dimPickDayBg")?.addEventListener("click", () => { lastBgTarget = "day"; ui.fileBg?.click(); });
    pane.querySelector("#dimPickNightBg")?.addEventListener("click", () => { lastBgTarget = "night"; ui.fileBg?.click(); });
    pane.querySelector("#dimPickVideo")?.addEventListener("click", () => ui.fileVideo?.click());
    pane.querySelector("#dimClearVideo")?.addEventListener("click", () => {
      pushUndo();
      assets.delete("assets/park_loop.mp4");
      refreshAssetUrl("assets/park_loop.mp4");
      if (model.themeMode?.background) delete model.themeMode.background.parkVideoSrc;
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimPickFont")?.addEventListener("click", () => ui.fileFont?.click());

    pane.querySelectorAll("[data-add-widget]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const key = btn.getAttribute("data-add-widget");
        const def = DIM_WIDGET_BLOCKS.find((w) => w.key === key);
        if (!def) return;
        pushUndo();
        if (def.targetMode && def.targetMode !== editMode) editMode = def.targetMode;
        const layers = currentLayers();
        const item = def.build(widgetSeq++);
        layers.push(item);
        selectedPath = [layers.length - 1];
        rightTab = "props";
        renderAll();
        notifyDirty();
      });
    });
  }

  function buildNewLayer(type, seq) {
    const id = `${type}_${seq}`;
    switch (type) {
      case "lyric":
        return { id, type, x: 520, y: 556, w: 760, h: 52, size: 26, lines: 1, showTitleWhenNoLyric: true, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 26, color: "$text", highlightColor: "$accent", align: "center" };
      case "clock":
        return { id, type, x: 740, y: 324, w: 440, h: 100, size: 88, format: "HH:mm", color: "$text", align: "center" };
      case "progress":
        return { id, type, x: 640, y: 590, w: 640, h: 10, radius: 5, valueBind: "music.progressPct", min: 0, max: 100, color: "#33FFFFFF", highlightColor: "$accent" };
      case "vehicle_gauge":
        return { id, type, x: 500, y: 320, w: 170, h: 170, valueBind: "vehicle.speed", min: 0, max: 220, size: 36, strokeWidth: 12, format: "KM/H", color: "#9994A3B8", highlightColor: "$accent", warnThreshold: 120, warnDirection: "above", warnColor: "$warn" };
      case "spectrum":
        return { id, type, x: 840, y: 492, w: 240, h: 36, color: "#3394A3B8", highlightColor: "$accent", when: { musicActive: true } };
      case "cover_art":
        return { id, type, x: 560, y: 490, w: 84, h: 84, radius: 16, spinWhenPlaying: true };
      case "navi_arrow":
        return { id, type, x: 920, y: 320, w: 80, h: 80, highlightColor: "$accent", when: { navigating: true } };
      case "map":
        return { id, type, x: 480, y: 110, w: 960, h: 500, radius: 24, background: "#1E293B33", borderColor: "$accent", borderWidth: 2 };
      case "svg_path":
        return { id, type, pathData: "M 520 300 L 1400 300", strokeColor: "$accent", strokeWidth: 2.5, alpha: 0.9 };
      case "shape":
        return { id, type, x: 680, y: 380, w: 560, h: 80, radius: 20, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2 };
      case "image":
        return { id, type, src: "", x: 820, y: 360, w: 280, h: 160, alpha: 1 };
      case "group":
        return { id, type, x: 620, y: 470, w: 680, h: 110, background: "$pillBg", borderColor: "$pillBorder", borderWidth: 2, radius: 22, children: [] };
      default:
        return { id, type: "text", x: 680, y: 420, w: 560, h: 38, size: 24, bind: "{{vehicle.driveModeLabel}} · {{vehicle.speed}} km/h", color: "$text", align: "center" };
    }
  }

  function renderLeftLayers() {
    const pane = ui.leftPaneLayers;
    if (!pane) return;
    const rows = [];
    const walk = (list, prefixPath, depth) => {
      list.forEach((layer, idx) => {
        const p = [...prefixPath, idx];
        const key = p.join(".");
        const active = selectedPath.join(".") === key;
        rows.push(
          `<button type="button" class="dim-ed-layer-item ${active ? "active" : ""} ${layer.hidden ? "is-hidden" : ""}" data-path="${key}" style="padding-left:${8 + depth * 14}px">
            <span class="dim-ed-layer-name">${depth > 0 ? "└ " : ""}${escAttr(layer.id || "layer_" + idx)}</span>
            <span class="dim-ed-layer-type">${escAttr(layer.type)}</span>
          </button>`,
        );
        if (layer.type === "group" && Array.isArray(layer.children) && depth < DIM_LIMITS.maxGroupDepth) {
          walk(layer.children, p, depth + 1);
        }
      });
    };
    walk(currentLayers(), [], 0);
    const info = resolvePathInfo(selectedPath);

    pane.innerHTML = `
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>${editMode === "mapOverlay" ? "地图叠层图层" : "全屏主题图层"}</span><span class="dim-ed-tag">可嵌套 4 层</span></div>
        <div class="dim-ed-layer-list">${rows.join("") || `<p class="dim-ed-hint">暂无图层</p>`}</div>
        <div class="dim-ed-grid-3">
          <button type="button" class="ghost dim-ed-btn-sm" id="dimLayerUp">↑ 上移</button>
          <button type="button" class="ghost dim-ed-btn-sm" id="dimLayerDown">↓ 下移</button>
          <button type="button" class="ghost dim-ed-btn-sm" id="dimLayerDup">复制</button>
        </div>
        <div class="dim-ed-grid-2">
          <button type="button" class="ghost dim-ed-btn-sm" id="dimLayerVis">${info.layer?.hidden ? "显示" : "临时隐藏"}</button>
          <button type="button" class="ghost dim-ed-btn-sm danger" id="dimLayerDel">删除选中</button>
        </div>
      </div>
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>新增基础图层（13 类）</span></div>
        <div class="dim-ed-field">
          <select id="dimAddBasicType">
            ${DIM_LAYER_TYPES.map((t) => `<option value="${t.type}">${escAttr(t.label)}（${t.type}）</option>`).join("")}
          </select>
        </div>
        <div class="dim-ed-grid-2">
          <button type="button" class="primary dim-ed-btn-sm" id="dimBtnAddRoot">＋ 添加到顶层</button>
          <button type="button" class="ghost dim-ed-btn-sm" id="dimBtnAddChild" ${info.layer?.type === "group" || info.parent ? "" : "disabled"}>＋ 加入选中组</button>
        </div>
      </div>
    `;

    pane.querySelectorAll("[data-path]").forEach((btn) => {
      btn.addEventListener("click", () => {
        selectedPath = btn.getAttribute("data-path").split(".").map(Number);
        renderAll();
      });
    });

    pane.querySelector("#dimLayerUp")?.addEventListener("click", () => {
      if (info.index <= 0) return;
      pushUndo();
      [info.list[info.index - 1], info.list[info.index]] = [info.list[info.index], info.list[info.index - 1]];
      selectedPath = [...selectedPath.slice(0, -1), info.index - 1];
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimLayerDown")?.addEventListener("click", () => {
      if (info.index < 0 || info.index >= info.list.length - 1) return;
      pushUndo();
      [info.list[info.index + 1], info.list[info.index]] = [info.list[info.index], info.list[info.index + 1]];
      selectedPath = [...selectedPath.slice(0, -1), info.index + 1];
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimLayerDup")?.addEventListener("click", () => {
      if (!info.layer) return;
      pushUndo();
      const copy = cloneThemeModel(info.layer);
      copy.id = `${copy.id || "layer"}_copy`;
      if (copy.type !== "svg_path") {
        copy.x = Number(copy.x || 0) + 16;
        copy.y = Number(copy.y || 0) + 16;
      }
      info.list.splice(info.index + 1, 0, copy);
      selectedPath = [...selectedPath.slice(0, -1), info.index + 1];
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimLayerVis")?.addEventListener("click", () => {
      if (!info.layer) return;
      pushUndo();
      info.layer.hidden = !info.layer.hidden;
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimLayerDel")?.addEventListener("click", () => {
      if (info.index < 0) return;
      pushUndo();
      info.list.splice(info.index, 1);
      if (selectedPath.length > 1 && info.list.length === 0) selectedPath = selectedPath.slice(0, -1);
      else selectedPath = [...selectedPath.slice(0, -1), Math.max(0, info.index - 1)];
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimBtnAddRoot")?.addEventListener("click", () => {
      const t = pane.querySelector("#dimAddBasicType")?.value || "text";
      pushUndo();
      const layers = currentLayers();
      layers.push(buildNewLayer(t, widgetSeq++));
      selectedPath = [layers.length - 1];
      renderAll();
      notifyDirty();
    });
    pane.querySelector("#dimBtnAddChild")?.addEventListener("click", () => {
      const t = pane.querySelector("#dimAddBasicType")?.value || "text";
      const targetGroup = info.layer?.type === "group" ? info.layer : info.parent;
      const targetGroupPath = info.layer?.type === "group" ? selectedPath : selectedPath.slice(0, -1);
      if (!targetGroup) return;
      if (targetGroupPath.length >= DIM_LIMITS.maxGroupDepth) {
        return setStatus(`group 最大嵌套 ${DIM_LIMITS.maxGroupDepth} 层`, "warn");
      }
      pushUndo();
      if (!Array.isArray(targetGroup.children)) targetGroup.children = [];
      const item = buildNewLayer(t, widgetSeq++);
      if (item.type !== "svg_path") { item.x = 16; item.y = 16; item.w = Math.min(item.w || 180, (targetGroup.w || 400) - 32); item.h = Math.min(item.h || 40, (targetGroup.h || 90) - 24); }
      targetGroup.children.push(item);
      selectedPath = [...targetGroupPath, targetGroup.children.length - 1];
      renderAll();
      notifyDirty();
    });
  }

  function renderSimStrip() {
    const el = ui.simStrip;
    if (!el) return;
    el.innerHTML = `
      <div class="dim-ed-sim-scenarios">
        ${Object.entries(SCENARIO_PRESETS)
          .map(
            ([k, p]) => `<button type="button" class="dim-ed-pill-btn ${sim.scenario === k ? "active" : ""}" data-scen="${k}">${escAttr(p.label)}</button>`,
          )
          .join("")}
      </div>
      <div class="dim-ed-sim-grid">
        <div class="dim-ed-field"><label>档位</label>
          <select id="simGear">
            ${["P", "R", "N", "D"].map((g) => `<option value="${g}" ${sim.gear === g ? "selected" : ""}>${g} 档</option>`).join("")}
          </select>
        </div>
        <div class="dim-ed-field"><label>车速 ${Math.round(sim.speedKmh)} km/h</label>
          <input type="range" id="simSpeed" min="0" max="140" value="${sim.speedKmh}"/>
        </div>
        <div class="dim-ed-field"><label>驾驶模式</label>
          <select id="simDriveMode">
            ${DRIVE_MODES.map((m) => `<option value="${m}" ${sim.driveModeLabel === m ? "selected" : ""}>${m}</option>`).join("")}
          </select>
        </div>
        <div class="dim-ed-field"><label>车型动力</label>
          <select id="simPowertrain">
            <option value="phev" ${sim.powertrain === "phev" ? "selected" : ""}>插混 PHEV</option>
            <option value="ice" ${sim.powertrain === "ice" ? "selected" : ""}>燃油 ICE（无 evPct）</option>
          </select>
        </div>
        <div class="dim-ed-field"><label>歌词样例</label>
          <select id="simLyric">
            ${Object.entries(LYRIC_SAMPLES).map(([k, v]) => `<option value="${k}" ${sim.lyricSample === k ? "selected" : ""}>${escAttr(v.label)}</option>`).join("")}
          </select>
        </div>
      </div>
      <div class="dim-ed-sim-adv">
        <div class="dim-ed-field"><label title="100%=夜间不压暗，0%=最大压暗">${Math.round(sim.nightDimFactor * 100) >= 100 ? "夜间亮度 100%（不压暗）" : `夜间亮度 ${Math.round(sim.nightDimFactor * 100)}%（100%不压暗）`}</label>
          <input type="range" id="simNightDim" min="0" max="100" value="${Math.round(sim.nightDimFactor * 100)}" title="100%=夜间不压暗，0%=最大压暗"/>
        </div>
        <div class="dim-ed-field"><label>胶囊透明度 ${Math.round(sim.pillAlpha * 100)}%</label>
          <input type="range" id="simPillAlpha" min="0" max="100" value="${Math.round(sim.pillAlpha * 100)}"/>
        </div>
        <div class="dim-ed-field"><label>字号缩放 ${Math.round(sim.fontScale * 100)}%</label>
          <input type="range" id="simFontScale" min="50" max="200" step="5" value="${Math.round(sim.fontScale * 100)}"/>
        </div>
        <div class="dim-ed-field"><label>导航/路口/高德投屏</label>
          <div style="display:flex;gap:8px;align-items:center;flex-wrap:wrap;">
            <label class="dim-ed-check"><input type="checkbox" id="simNavi" ${sim.navigating ? "checked" : ""}/>导航</label>
            <label class="dim-ed-check"><input type="checkbox" id="simCross" ${sim.crossViewShowing ? "checked" : ""}/>路口</label>
            <label class="dim-ed-check"><input type="checkbox" id="simMusic" ${sim.musicActive ? "checked" : ""}/>音乐</label>
            <label class="dim-ed-check"><input type="checkbox" id="simAmapCast" ${sim.amapPresenting !== false ? "checked" : ""}/>高德投屏中</label>
          </div>
        </div>
      </div>
      <details class="dim-ed-sim-more" style="margin-top:6px;">
        <summary style="cursor:pointer;font-size:12px;color:#94a3b8;">展开 820A 实车可用车况模拟（门窗 / 胎压 / HVAC / 告警 / 座椅 / TSR）</summary>
        <div class="dim-ed-sim-grid" style="margin-top:6px;">
          ${showUnsupportedSignals ? `
          <label class="dim-ed-check"><input type="checkbox" id="simLeftTurn" ${sim.lightLeftTurn ? "checked" : ""}/>左转[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simRightTurn" ${sim.lightRightTurn ? "checked" : ""}/>右转[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simHazard" ${sim.hazard ? "checked" : ""}/>双闪[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simHighBeam" ${sim.lightHighBeam ? "checked" : ""}/>远光[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simLowBeam" ${sim.lightLowBeam ? "checked" : ""}/>近光[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simPosLamp" ${sim.lightPosition ? "checked" : ""}/>示廓[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simFogF" ${sim.lightFogFront ? "checked" : ""}/>前雾[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simFogR" ${sim.lightFogRear ? "checked" : ""}/>后雾[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simLocked" ${sim.allLocked ? "checked" : ""}/>已落锁[无源]</label>
          <label class="dim-ed-check"><input type="checkbox" id="simBelt" ${sim.beltUnbuckled ? "checked" : ""}/>未系带[无源]</label>
          <div class="dim-ed-field"><label>AutoHold[无源]</label><select id="simAutoHold"><option value="-1" ${sim.autoHold===-1?"selected":""}>未知/无源</option><option value="0" ${sim.autoHold===0?"selected":""}>关</option><option value="1" ${sim.autoHold===1?"selected":""}>待命</option><option value="2" ${sim.autoHold===2?"selected":""}>保持</option></select></div>
          <div class="dim-ed-field"><label>手动档[无源]</label><select id="simManualGear">${["", "1", "2", "3", "4", "5", "6", "7", "8"].map((g) => `<option value="${g}" ${sim.gear===g?"selected":""}>${g ? "M"+g : "自动"}</option>`).join("")}</select></div>
          ` : ""}
          <label class="dim-ed-check"><input type="checkbox" id="simDoorOpen" ${sim.doorOpen ? "checked" : ""}/>车门开</label>
          <label class="dim-ed-check"><input type="checkbox" id="simWinOpen" ${sim.windowOpen ? "checked" : ""}/>车窗开</label>
          <label class="dim-ed-check"><input type="checkbox" id="simSunroof" ${sim.sunroofOpen ? "checked" : ""}/>天窗开</label>
          <label class="dim-ed-check"><input type="checkbox" id="simCharge" ${sim.chargeConnected ? "checked" : ""}/>充电枪</label>
          <label class="dim-ed-check"><input type="checkbox" id="simWarn" ${sim.warnCoolantHigh ? "checked" : ""}/>水温警</label>
          <label class="dim-ed-check"><input type="checkbox" id="simHdc" ${sim.hdc ? "checked" : ""}/>HDC</label>
          <label class="dim-ed-check"><input type="checkbox" id="simSteerHeat" ${sim.steeringHeat ? "checked" : ""}/>盘热</label>
          <label class="dim-ed-check"><input type="checkbox" id="simSpeeding" ${sim.speeding ? "checked" : ""}/>超速</label>
          <div class="dim-ed-field"><label>ESC</label><select id="simEsc"><option value="正常" ${sim.escMode==="正常"?"selected":""}>正常</option><option value="运动" ${sim.escMode==="运动"?"selected":""}>运动</option><option value="关闭" ${sim.escMode==="关闭"?"selected":""}>关闭</option></select></div>
          <div class="dim-ed-field"><label>WPC</label><select id="simWpc"><option value="-1" ${sim.wpcState===-1?"selected":""}>未探测</option><option value="0" ${sim.wpcState===0?"selected":""}>待机</option><option value="1" ${sim.wpcState===1?"selected":""}>充电中</option><option value="2" ${sim.wpcState===2?"selected":""}>充满</option><option value="3" ${sim.wpcState===3?"selected":""}>异物警</option></select></div>
          <div class="dim-ed-field"><label>TSR限速</label><input type="number" id="simSpeedLim" min="0" max="150" value="${escAttr(sim.speedLimit??0)}"/></div>
          <div class="dim-ed-field"><label>左前胎压</label><input type="number" id="simTireFL" min="0" max="400" value="${escAttr(sim.tireFL??242)}"/></div>
          <div class="dim-ed-field"><label>胎压警</label><select id="simTireWarn"><option value="0" ${sim.tireWarnLevel===0?"selected":""}>正常</option><option value="1" ${sim.tireWarnLevel===1?"selected":""}>轻</option><option value="2" ${sim.tireWarnLevel===2?"selected":""}>重</option><option value="3" ${sim.tireWarnLevel===3?"selected":""}>故障</option></select></div>
          <div class="dim-ed-field"><label>主热档</label><input type="number" id="simSeatHD" min="0" max="4" value="${escAttr(sim.seatHeatDriver??0)}"/></div>
          <div class="dim-ed-field"><label>主风档</label><input type="number" id="simSeatVD" min="0" max="4" value="${escAttr(sim.seatVentDriver??0)}"/></div>
          <div class="dim-ed-field"><label>AQI内</label><input type="number" id="simAqiIn" min="0" max="500" value="${escAttr(sim.aqiIndoor??16)}"/></div>
          <div class="dim-ed-field"><label>空调温</label><input type="number" id="simHvacT" min="16" max="32" step="0.5" value="${escAttr(sim.hvacTempDriver??22)}"/></div>
        </div>
      </details>
    `;

    el.querySelectorAll("[data-scen]").forEach((btn) => {
      btn.addEventListener("click", () => {
        const k = btn.getAttribute("data-scen");
        const p = SCENARIO_PRESETS[k];
        if (!p) return;
        Object.assign(sim, { ...p, scenario: k });
        if (ui.dayNight) ui.dayNight.textContent = sim.nightMode ? "当前：夜晚" : "当前：白天";
        renderSimStrip();
        renderCanvas();
      });
    });
    el.querySelector("#simGear")?.addEventListener("change", (e) => {
      sim.gear = e.target.value;
      if (sim.gear === "P") { sim.speedKmh = 0; sim.rpm = 820; sim.handbrake = "拉起"; }
      else if (sim.speedKmh < 1) { sim.speedKmh = 42; sim.rpm = 2000; sim.handbrake = "松开"; }
      renderSimStrip();
      renderCanvas();
    });
    el.querySelector("#simSpeed")?.addEventListener("input", (e) => {
      sim.speedKmh = Number(e.target.value);
      sim.rpm = sim.speedKmh === 0 ? 820 : Math.min(6800, Math.round(1200 + sim.speedKmh * 34));
      const lbl = e.target.closest(".dim-ed-field")?.querySelector("label");
      if (lbl) lbl.textContent = `车速 ${Math.round(sim.speedKmh)} km/h`;
      void renderCanvas();
    });
    el.querySelector("#simDriveMode")?.addEventListener("change", (e) => { sim.driveModeLabel = e.target.value; void renderCanvas(); });
    el.querySelector("#simPowertrain")?.addEventListener("change", (e) => { sim.powertrain = e.target.value; void renderCanvas(); });
    el.querySelector("#simLyric")?.addEventListener("change", (e) => { sim.lyricSample = e.target.value; void renderCanvas(); });
    el.querySelector("#simNightDim")?.addEventListener("input", (e) => {
      sim.nightDimFactor = Number(e.target.value) / 100;
      const lbl = e.target.closest(".dim-ed-field")?.querySelector("label");
      const pct = Math.round(sim.nightDimFactor * 100);
      if (lbl) lbl.textContent = pct >= 100 ? "夜间亮度 100%（不压暗）" : `夜间亮度 ${pct}%（100%不压暗）`;
      void renderCanvas();
    });
    el.querySelector("#simPillAlpha")?.addEventListener("input", (e) => {
      sim.pillAlpha = Number(e.target.value) / 100;
      const lbl = e.target.closest(".dim-ed-field")?.querySelector("label");
      if (lbl) lbl.textContent = `胶囊透明度 ${Math.round(sim.pillAlpha * 100)}%`;
      void renderCanvas();
    });
    el.querySelector("#simFontScale")?.addEventListener("input", (e) => {
      sim.fontScale = Number(e.target.value) / 100;
      const lbl = e.target.closest(".dim-ed-field")?.querySelector("label");
      if (lbl) lbl.textContent = `字号缩放 ${Math.round(sim.fontScale * 100)}%`;
      void renderCanvas();
    });
    el.querySelector("#simNavi")?.addEventListener("change", (e) => { sim.navigating = e.target.checked; renderCanvas(); });
    el.querySelector("#simCross")?.addEventListener("change", (e) => { sim.crossViewShowing = e.target.checked; renderCanvas(); });
    el.querySelector("#simMusic")?.addEventListener("change", (e) => { sim.musicActive = e.target.checked; sim.playing = e.target.checked; renderCanvas(); });
    el.querySelector("#simAmapCast")?.addEventListener("change", (e) => { sim.amapPresenting = e.target.checked; renderCanvas(); });
    const bindSimBool = (id, key) => el.querySelector(`#${id}`)?.addEventListener("change", (e) => { sim[key] = e.target.checked; renderCanvas(); });
    const bindSimNum = (id, key) => el.querySelector(`#${id}`)?.addEventListener("input", (e) => { sim[key] = Number(e.target.value) || 0; renderCanvas(); });
    bindSimBool("simLeftTurn", "lightLeftTurn");
    bindSimBool("simRightTurn", "lightRightTurn");
    bindSimBool("simHazard", "hazard");
    bindSimBool("simHighBeam", "lightHighBeam");
    bindSimBool("simLowBeam", "lightLowBeam");
    bindSimBool("simPosLamp", "lightPosition");
    bindSimBool("simFogF", "lightFogFront");
    bindSimBool("simFogR", "lightFogRear");
    bindSimBool("simDoorOpen", "doorOpen");
    bindSimBool("simWinOpen", "windowOpen");
    bindSimBool("simLocked", "allLocked");
    bindSimBool("simSunroof", "sunroofOpen");
    bindSimBool("simBelt", "beltUnbuckled");
    bindSimBool("simCharge", "chargeConnected");
    bindSimBool("simWarn", "warnCoolantHigh");
    bindSimBool("simHdc", "hdc");
    el.querySelector("#simSteerHeat")?.addEventListener("change", (e) => {
      sim.steeringHeat = e.target.checked;
      sim.steeringHeatLevel = e.target.checked ? Math.max(1, Number(sim.steeringHeatLevel || 0)) : 0;
      renderCanvas();
    });
    bindSimBool("simSpeeding", "speeding");
    el.querySelector("#simAutoHold")?.addEventListener("change", (e) => { sim.autoHold = Number(e.target.value); renderCanvas(); });
    el.querySelector("#simEsc")?.addEventListener("change", (e) => { sim.escMode = e.target.value; renderCanvas(); });
    el.querySelector("#simWpc")?.addEventListener("change", (e) => { sim.wpcState = Number(e.target.value); renderCanvas(); });
    el.querySelector("#simTireWarn")?.addEventListener("change", (e) => { sim.tireWarnLevel = Number(e.target.value); renderCanvas(); });
    el.querySelector("#simManualGear")?.addEventListener("change", (e) => {
      sim.gear = e.target.value ? e.target.value : (sim.speedKmh > 0.5 ? "D" : "P");
      const mainGearSel = el.querySelector("#simGear");
      if (mainGearSel) mainGearSel.value = sim.gear;
      renderCanvas();
    });
    bindSimNum("simSpeedLim", "speedLimit");
    bindSimNum("simTireFL", "tireFL");
    bindSimNum("simSeatHD", "seatHeatDriver");
    bindSimNum("simSeatVD", "seatVentDriver");
    bindSimNum("simAqiIn", "aqiIndoor");
    bindSimNum("simHvacT", "hvacTempDriver");
  }

  async function renderCanvas() {
    const box = ui.canvasBox;
    if (!box) return;
    const token = ++lastRenderToken;
    const snap = buildSimSnapshot(sim);
    const parkAllowed = isParkVideoAllowed(editMode, snap);
    const ambientAllowed = isAmbientAnimationAllowed(snap);
    const vidKey = editMode === "theme" ? model.themeMode?.background?.parkVideoSrc || "" : "";
    const vidUrl = vidKey && parkAllowed ? assetUrls.get(vidKey) : "";

    // Build / update canvas layer + interactive hit overlay
    box.innerHTML = "";
    if (vidUrl) {
      const video = document.createElement("video");
      video.className = "dim-ed-canvas-video";
      video.src = vidUrl;
      video.muted = true;
      video.loop = true;
      video.autoplay = true;
      video.playsInline = true;
      box.appendChild(video);
    }

    const bgCanvas = document.createElement("canvas");
    bgCanvas.className = "dim-ed-bg-canvas";
    bgCanvas.addEventListener("click", () => {
      if (selectedPath.length > 0) {
        selectedPath = [];
        renderLeftLayers();
        if (rightTab === "props") renderRightProps();
        void renderCanvas();
      }
    });
    box.appendChild(bgCanvas);
    await renderDimToCanvas(bgCanvas, {
      model,
      assetUrls,
      geometry,
      mode: editMode,
      snap,
      showMask: sim.showMask,
      showDetails: sim.showDetailRegions,
      showTightBounds: sim.showTightBounds,
      outW: 1280,
      outH: 480,
    });
    if (token !== lastRenderToken) return;

    if (sim.showGrid) {
      const grid = document.createElement("div");
      grid.className = "dim-ed-grid-overlay";
      box.appendChild(grid);
    }

    // Snap guide container
    const snapV = document.createElement("div");
    snapV.className = "dim-ed-snap-line v";
    snapV.hidden = true;
    const snapH = document.createElement("div");
    snapH.className = "dim-ed-snap-line h";
    snapH.hidden = true;
    box.appendChild(snapV);
    box.appendChild(snapH);

    // Interactive hit boxes (top-level + group children + svg_path computed bbox)
    const addHitBoxes = (list, prefixPath, ox, oy) => {
      list.forEach((layer, idx) => {
        if (!layer || layer.hidden) return;
        const p = [...prefixPath, idx];
        const isSelected = selectedPath.join(".") === p.join(".");
        const isChild = prefixPath.length > 0;
        const geom = layer.type === "svg_path"
          ? estimateSvgPathBbox(layer.pathData)
          : {
              x: Number(layer.x || 0) + ox + (prefixPath.length === 0 ? snap.offsetX : 0),
              y: Number(layer.y || 0) + oy + (prefixPath.length === 0 ? snap.offsetY : 0),
              w: Math.max(20, Number(layer.w || 160)),
              h: Math.max(16, Number(layer.h || 40)),
            };
        const hit = document.createElement("div");
        hit.className = `dim-ed-layer-hit ${isChild ? "is-child" : ""} ${isSelected ? "selected" : ""}`;
        hit.style.left = `${(geom.x / CANVAS_W) * 100}%`;
        hit.style.top = `${(geom.y / CANVAS_H) * 100}%`;
        hit.style.width = `${(geom.w / CANVAS_W) * 100}%`;
        hit.style.height = `${(geom.h / CANVAS_H) * 100}%`;
        hit.title = `${layer.id} (${layer.type})`;

        hit.addEventListener("pointerdown", (ev) => {
          ev.stopPropagation();
          ev.preventDefault();
          selectedPath = p;
          const startX = ev.clientX;
          const startY = ev.clientY;
          const curRect = box.getBoundingClientRect();
          const kX = CANVAS_W / curRect.width;
          const kY = CANVAS_H / curRect.height;
          const origX = Number(layer.x || 0);
          const origY = Number(layer.y || 0);
          const origPath = layer.pathData || "";
          let moved = false;
          pushUndo();

          const onMove = (m) => {
            moved = true;
            const dx = Math.round((m.clientX - startX) * kX);
            const dy = Math.round((m.clientY - startY) * kY);
            if (layer.type === "svg_path") {
              layer.pathData = translateSvgPath(origPath, dx, dy);
              const b = estimateSvgPathBbox(layer.pathData);
              hit.style.left = `${(b.x / CANVAS_W) * 100}%`;
              hit.style.top = `${(b.y / CANVAS_H) * 100}%`;
            } else {
              let nx = origX + dx;
              let ny = origY + dy;
              // Smart center snap (top-level only)
              snapV.hidden = true;
              snapH.hidden = true;
              if (!isChild) {
                const cx = nx + Number(layer.w || 0) / 2;
                const cy = ny + Number(layer.h || 0) / 2;
                if (Math.abs(cx - CANVAS_W / 2) <= 8) { nx = Math.round(CANVAS_W / 2 - Number(layer.w || 0) / 2); snapV.style.left = "50%"; snapV.hidden = false; }
                if (Math.abs(cy - CANVAS_H / 2) <= 8) { ny = Math.round(CANVAS_H / 2 - Number(layer.h || 0) / 2); snapH.style.top = "50%"; snapH.hidden = false; }
                if (Math.abs(nx - 480) <= 6) { nx = 480; snapV.style.left = `${(480 / CANVAS_W) * 100}%`; snapV.hidden = false; }
                if (Math.abs(nx + Number(layer.w || 0) - 1440) <= 6) { nx = 1440 - Number(layer.w || 0); snapV.style.left = `${(1440 / CANVAS_W) * 100}%`; snapV.hidden = false; }
              }
              layer.x = Math.max(-200, Math.min(CANVAS_W - 10, nx));
              layer.y = Math.max(-120, Math.min(CANVAS_H - 10, ny));
              hit.style.left = `${((layer.x + ox) / CANVAS_W) * 100}%`;
              hit.style.top = `${((layer.y + oy) / CANVAS_H) * 100}%`;
            }
          };
          const onUp = () => {
            snapV.hidden = true;
            snapH.hidden = true;
            window.removeEventListener("pointermove", onMove);
            window.removeEventListener("pointerup", onUp);
            if (!moved) undoStack.pop();
            renderAll();
            if (moved) notifyDirty();
          };
          window.addEventListener("pointermove", onMove);
          window.addEventListener("pointerup", onUp);
        });

        if (isSelected && layer.type !== "svg_path") {
          const se = document.createElement("div");
          se.className = "dim-ed-resize-handle";
          se.style.right = "-5px";
          se.style.bottom = "-5px";
          se.style.cursor = "nwse-resize";
          se.addEventListener("pointerdown", (ev) => {
            ev.stopPropagation();
            ev.preventDefault();
            pushUndo();
            const sx = ev.clientX, sy = ev.clientY;
            const ow = Number(layer.w || 160), oh = Number(layer.h || 40);
            const curRect = box.getBoundingClientRect();
            const kX = CANVAS_W / curRect.width, kY = CANVAS_H / curRect.height;
            const onMove = (m) => {
              layer.w = Math.max(20, Math.round(ow + (m.clientX - sx) * kX));
              layer.h = Math.max(12, Math.round(oh + (m.clientY - sy) * kY));
              hit.style.width = `${(layer.w / CANVAS_W) * 100}%`;
              hit.style.height = `${(layer.h / CANVAS_H) * 100}%`;
            };
            const onUp = () => {
              window.removeEventListener("pointermove", onMove);
              window.removeEventListener("pointerup", onUp);
              renderAll();
              notifyDirty();
            };
            window.addEventListener("pointermove", onMove);
            window.addEventListener("pointerup", onUp);
          });
          hit.appendChild(se);
        }
        box.appendChild(hit);
        if (layer.type === "group" && Array.isArray(layer.children)) {
          addHitBoxes(layer.children, p, ox + Number(layer.x || 0), oy + Number(layer.y || 0));
        }
      });
    };
    addHitBoxes(editMode === "mapOverlay" ? model.mapOverlayMode?.layers || [] : model.themeMode?.layers || [], [], 0, 0);

    // Update top telemetry chips
    if (ui.stageChips) {
      const tb = editMode === "mapOverlay" ? computeTightBounds(model.mapOverlayMode?.layers || [], snap) : null;
      const val = validateDimTheme(model, assets, geometry);
      const opHits = val.zoneHits.filter((h) => h.severity === "opaque").length;
      const trHits = val.zoneHits.filter((h) => h.severity !== "opaque").length;
      ui.stageChips.innerHTML = [
        `<span class="dim-ed-chip ${parkAllowed ? "ok" : "warn"}">驻车视频门禁：${parkAllowed ? "允许（P≤0.5）" : "锁止回退"}</span>`,
        `<span class="dim-ed-chip ${ambientAllowed ? "ok" : ""}">动画门禁：${ambientAllowed ? "律动" : "静帧"}</span>`,
        tb && !tb.empty
          ? `<span class="dim-ed-chip ok">紧包络：${tb.w}×${tb.h}（~${tb.memMb.toFixed(2)} MB）</span>`
          : `<span class="dim-ed-chip">画布：1920×720${editMode === "theme" ? "（OPAQUE）" : ""}</span>`,
        `<span class="dim-ed-chip ${opHits ? "err" : trHits ? "warn" : "ok"}">A–H：实底 ${opHits} / 半透参考 ${trHits}</span>`,
      ].join("");
    }
    updateValidationStatus();
  }

  function renderRightProps() {
    const pane = ui.rightPaneProps;
    if (!pane) return;
    const info = resolvePathInfo(selectedPath);
    const target = info.layer;
    if (!target) {
      if (editMode === "mapOverlay") {
        // 展示地图开窗视口 (viewport) 调整面板
        model.mapOverlayMode = model.mapOverlayMode || { layers: [] };
        const vp = model.mapOverlayMode.viewport || { x: 360, y: 0, w: 1200, h: 720, borderRadius: 0, dimScrim: 0 };
        pane.innerHTML = `
          <div class="dim-ed-section">
            <div class="dim-ed-section-head"><span>高德投屏开窗视口 (Viewport)</span><span class="dim-ed-tag">透光调节</span></div>
            <p class="dim-ed-hint">车机高德在底屏全屏渲染，仪表主题在上层镂空开窗透出地图。未投屏时自动回落全屏主题底图。</p>
            <div class="dim-ed-grid-2">
              <div class="dim-ed-field"><label>开窗 X</label><input type="number" id="dvp_x" value="${escAttr(vp.x ?? 0)}" min="0" max="1920"/></div>
              <div class="dim-ed-field"><label>开窗 Y</label><input type="number" id="dvp_y" value="${escAttr(vp.y ?? 0)}" min="0" max="720"/></div>
              <div class="dim-ed-field"><label>开窗宽度 W</label><input type="number" id="dvp_w" value="${escAttr(vp.w ?? 1920)}" min="100" max="1920"/></div>
              <div class="dim-ed-field"><label>开窗高度 H</label><input type="number" id="dvp_h" value="${escAttr(vp.h ?? 720)}" min="100" max="720"/></div>
            </div>
            <div class="dim-ed-field"><label>开窗圆角 (${escAttr(vp.borderRadius ?? 0)} px)</label>
              <input type="range" id="dvp_r" min="0" max="60" value="${escAttr(vp.borderRadius ?? 0)}"/>
            </div>
            <div class="dim-ed-field"><label>地图遮罩暗度 (${Math.round((Number(vp.dimScrim) || 0) * 100)}%)</label>
              <input type="range" id="dvp_s" min="0" max="90" value="${Math.round((Number(vp.dimScrim) || 0) * 100)}"/>
            </div>
            <div class="dim-ed-grid-2">
              <button type="button" class="ghost dim-ed-btn-sm" id="dvpResetFull">恢复全屏开窗</button>
              <button type="button" class="ghost dim-ed-btn-sm" id="dvpPresetCenter">中置开窗 (360-1560)</button>
            </div>
          </div>
        `;
        const parseVpNum = (sel, fallback) => {
          const raw = pane.querySelector(sel)?.value;
          if (raw === "" || raw === undefined) return fallback;
          const n = Number(raw);
          return Number.isFinite(n) ? n : fallback;
        };
        let vpUndoPushed = false;
        const syncVp = () => {
          if (!vpUndoPushed) {
            pushUndo();
            vpUndoPushed = true;
          }
          const cur = model.mapOverlayMode.viewport || {};
          const r = Math.max(0, parseVpNum("#dvp_r", 0));
          const sPct = Math.max(0, Math.min(90, parseVpNum("#dvp_s", 0)));
          model.mapOverlayMode.viewport = {
            x: parseVpNum("#dvp_x", cur.x ?? 0),
            y: parseVpNum("#dvp_y", cur.y ?? 0),
            w: Math.max(1, parseVpNum("#dvp_w", cur.w ?? 1920)),
            h: Math.max(1, parseVpNum("#dvp_h", cur.h ?? 720)),
            borderRadius: r,
            dimScrim: sPct / 100,
          };
          const rLbl = pane.querySelector("#dvp_r")?.closest(".dim-ed-field")?.querySelector("label");
          if (rLbl) rLbl.textContent = `开窗圆角 (${Math.round(r)} px)`;
          const sLbl = pane.querySelector("#dvp_s")?.closest(".dim-ed-field")?.querySelector("label");
          if (sLbl) sLbl.textContent = `地图遮罩暗度 (${Math.round(sPct)}%)`;
          renderCanvas();
          notifyDirty();
        };
        const resetVpUndo = () => { vpUndoPushed = false; };
        ["dvp_x", "dvp_y", "dvp_w", "dvp_h"].forEach((id) => {
          const el = pane.querySelector(`#${id}`);
          el?.addEventListener("input", syncVp);
          el?.addEventListener("change", resetVpUndo);
        });
        pane.querySelector("#dvp_r")?.addEventListener("input", syncVp);
        pane.querySelector("#dvp_r")?.addEventListener("change", resetVpUndo);
        pane.querySelector("#dvp_s")?.addEventListener("input", syncVp);
        pane.querySelector("#dvp_s")?.addEventListener("change", resetVpUndo);
        pane.querySelector("#dvpResetFull")?.addEventListener("click", () => {
          pushUndo();
          model.mapOverlayMode.viewport = { x: 0, y: 0, w: 1920, h: 720, borderRadius: 0, dimScrim: 0 };
          renderRightProps();
          renderCanvas();
          notifyDirty();
        });
        pane.querySelector("#dvpPresetCenter")?.addEventListener("click", () => {
          pushUndo();
          model.mapOverlayMode.viewport = { x: 360, y: 0, w: 1200, h: 720, borderRadius: 24, dimScrim: 0.1 };
          renderRightProps();
          renderCanvas();
          notifyDirty();
        });
        return;
      }
      pane.innerHTML = `<p class="dim-ed-hint">请从左侧「积木组件」添加或点选画布上的图层。</p>`;
      return;
    }
    const isChild = selectedPath.length > 1;
    const isSvg = target.type === "svg_path";
    const isGaugeOrProg = target.type === "vehicle_gauge" || target.type === "progress";
    const isImage = target.type === "image";
    const isLyric = target.type === "lyric";
    const isClock = target.type === "clock";
    const isCover = target.type === "cover_art";
    const fontKeys = Object.keys(model.fonts || {});

    const visibleTokens = DIM_TOKENS.filter((t) => showUnsupportedSignals || t.dcy11Supported !== false);
    const visibleValueBinds = VALUE_BIND_OPTIONS.filter(
      (t) => showUnsupportedSignals || t.dcy11Supported !== false || target.valueBind === t.key,
    );
    const visibleWhenFields = WHEN_BOOL_FIELDS.filter(
      (f) => showUnsupportedSignals || f.dcy11Supported !== false || (target.when && Object.prototype.hasOwnProperty.call(target.when, f.key)),
    );
    const groupedTokens = {};
    for (const t of visibleTokens) {
      if (!groupedTokens[t.group]) groupedTokens[t.group] = [];
      groupedTokens[t.group].push(t);
    }

    const triSel = (id, val) => `<select id="${id}">
      <option value="" ${val === undefined || val === null ? "selected" : ""}>忽略</option>
      <option value="true" ${val === true ? "selected" : ""}>是</option>
      <option value="false" ${val === false ? "selected" : ""}>否</option>
    </select>`;

    pane.innerHTML = `
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>${isChild ? "子图层" : "图层"} · ${escAttr(target.type)}</span><span class="dim-ed-tag">层深 ${info.depth}</span></div>
        <div class="dim-ed-field"><label>ID</label><input id="dpId" value="${escAttr(target.id || "")}"/></div>
        ${
          isSvg
            ? `<div class="dim-ed-field"><label>SVG 路径 (pathData)</label><textarea id="dpPathData" rows="3">${escAttr(target.pathData || "")}</textarea></div>
               <div class="dim-ed-field"><label>描边色 (strokeColor)</label>${buildArgbRowHtml("dpStrokeCol", target.strokeColor || "$accent")}</div>
               <div class="dim-ed-grid-2">
                 <div class="dim-ed-field"><label>描边宽</label><input id="dpStrokeW" type="number" step="0.5" value="${escAttr(target.strokeWidth ?? 2)}"/></div>
                 <div class="dim-ed-field"><label>不透明度</label><input id="dpAlpha" type="number" min="0" max="1" step="0.05" value="${escAttr(target.alpha ?? 1)}"/></div>
               </div>`
            : `<div class="dim-ed-grid-2">
                 <div class="dim-ed-field"><label>${isChild ? "相对 X" : "X"}</label><input id="dpX" type="number" value="${escAttr(target.x ?? 0)}"/></div>
                 <div class="dim-ed-field"><label>${isChild ? "相对 Y" : "Y"}</label><input id="dpY" type="number" value="${escAttr(target.y ?? 0)}"/></div>
                 <div class="dim-ed-field"><label>宽 W</label><input id="dpW" type="number" value="${escAttr(target.w ?? 200)}"/></div>
                 <div class="dim-ed-field"><label>高 H</label><input id="dpH" type="number" value="${escAttr(target.h ?? 50)}"/></div>
                 <div class="dim-ed-field"><label>圆角 radius</label><input id="dpRad" type="number" value="${escAttr(target.radius ?? 0)}"/></div>
                 <div class="dim-ed-field"><label>不透明度</label><input id="dpAlpha" type="number" min="0" max="1" step="0.05" value="${escAttr(target.alpha ?? 1)}"/></div>
               </div>`
        }
      </div>

      ${
        isImage
          ? `<div class="dim-ed-section">
               <div class="dim-ed-field"><label>贴图路径 (src)</label><input id="dpImgSrc" value="${escAttr(target.src || "")}" placeholder="assets/img.png"/></div>
               <button type="button" class="primary dim-ed-btn-sm" id="dpPickImg">上传贴图（PNG/JPG/WEBP ≤8MB）</button>
             </div>`
          : ""
      }

      ${
        target.type === "map"
          ? `<div class="dim-ed-section">
               <div class="dim-ed-section-head"><span>导航地图控件属性</span></div>
               <p class="dim-ed-hint" style="margin-bottom:8px;">投屏开启（高德投屏中）时，此区域自动在主题上镂空开窗透出高德导航；未投屏时不透出，展示下方占位贴图或卡片背景色。</p>
               <div class="dim-ed-field"><label>未投屏占位贴图 (src)</label><input id="dpImgSrc" value="${escAttr(target.src || "")}" placeholder="可选：assets/map_placeholder.png"/></div>
               <button type="button" class="primary dim-ed-btn-sm" id="dpPickImg">上传占位贴图（PNG/JPG/WEBP ≤8MB）</button>
             </div>`
          : ""
      }

      ${
        isClock || target.type === "text" || isLyric || isGaugeOrProg
          ? `<div class="dim-ed-section">
               <div class="dim-ed-grid-2">
                 <div class="dim-ed-field"><label>字号 size</label><input id="dpSize" type="number" value="${escAttr(target.size ?? 24)}"/></div>
                 <div class="dim-ed-field"><label>对齐</label>
                   <select id="dpAlign">
                     <option value="left" ${target.align === "left" ? "selected" : ""}>左对齐</option>
                     <option value="center" ${target.align === "center" ? "selected" : ""}>居中</option>
                     <option value="right" ${target.align === "right" ? "selected" : ""}>右对齐</option>
                   </select>
                 </div>
               </div>
               ${
                 fontKeys.length
                   ? `<div class="dim-ed-field"><label>自定义字体 (model.fonts)</label>
                        <select id="dpFont"><option value="">系统默认</option>${fontKeys.map((k) => `<option value="${escAttr(k)}" ${target.font === k ? "selected" : ""}>${escAttr(k)}</option>`).join("")}</select>
                      </div>`
                   : ""
               }
               ${
                 isClock
                   ? `<div class="dim-ed-field"><label>时间格式 (SimpleDateFormat)</label><input id="dpFormat" value="${escAttr(target.format || "HH:mm")}"/></div>
                      <div class="dim-ed-tok-chips">${["HH:mm", "HH:mm:ss", "M月d日 EEEE", "yyyy.MM.dd"].map((p) => `<button type="button" class="dim-ed-tok-chip" data-fmt="${p}">${p}</button>`).join("")}</div>`
                   : ""
               }
               ${
                 target.type === "text"
                   ? `<div class="dim-ed-field"><label>绑定模板 (bind)</label><textarea id="dpBind" rows="2">${escAttr(target.bind || "")}</textarea></div>
                      <div class="dim-ed-field">
                        <select id="dpTokenPick">
                          <option value="">＋ 插入车机变量（共 ${visibleTokens.length} 个${showUnsupportedSignals ? "，含无源兼容项" : ""}）…</option>
                          ${Object.entries(groupedTokens)
                            .map(
                              ([grp, items]) =>
                                `<optgroup label="${escAttr(grp)}">${items
                                  .map((t) => `<option value="{{${t.key}}}">${escAttr(t.label)}${t.powertrain === "phev" ? " [PHEV]" : ""} — {{${t.key}}}</option>`)
                                  .join("")}</optgroup>`,
                            )
                            .join("")}
                        </select>
                      </div>
                      <label class="dim-ed-check" style="margin-top:4px;font-size:11px;color:#94a3b8;"><input type="checkbox" id="dpToggleUnsupported" ${showUnsupportedSignals ? "checked" : ""}/> 显示未在 820A 核实的兼容变量</label>`
                   : ""
               }
               ${
                 isLyric
                   ? `<div class="dim-ed-grid-2">
                        <div class="dim-ed-field"><label>行数 (1–3 行)</label>
                          <select id="dpLines">
                            <option value="1" ${(target.lines || 1) == 1 ? "selected" : ""}>1 行（单句卡拉OK）</option>
                            <option value="2" ${target.lines == 2 ? "selected" : ""}>2 行（主句+译文/下句）</option>
                            <option value="3" ${target.lines == 3 ? "selected" : ""}>3 行（上/中/下）</option>
                          </select>
                        </div>
                        <label class="dim-ed-check" style="margin-top:14px;"><input type="checkbox" id="dpShowTrans" ${target.showTranslation ? "checked" : ""}/> 优先显示译文</label>
                      </div>
                      <label class="dim-ed-check"><input type="checkbox" id="dpFallbackTitle" ${target.showTitleWhenNoLyric !== false ? "checked" : ""}/> 无歌词时兜底显示歌名</label>
                      <div class="dim-ed-field"><label>辅行暗色 (dimColor)</label>${buildArgbRowHtml("dpDimCol", target.dimColor || "$muted")}</div>`
                   : ""
               }
               ${
                 isGaugeOrProg
                   ? `<div class="dim-ed-field"><label>数值源 (valueBind)</label>
                        <select id="dpValBind">
                          ${visibleValueBinds.map((t) => `<option value="${t.key}" ${target.valueBind === t.key ? "selected" : ""}>${escAttr(t.label)} (${t.key})</option>`).join("")}
                        </select>
                      </div>
                      <label class="dim-ed-check" style="margin-top:2px;font-size:11px;color:#94a3b8;"><input type="checkbox" id="dpToggleUnsupported" ${showUnsupportedSignals ? "checked" : ""}/> 显示未在 820A 核实的兼容变量</label>
                      <div class="dim-ed-grid-2">
                        <div class="dim-ed-field"><label>最小值 min</label><input id="dpMin" type="number" value="${escAttr(target.min ?? 0)}"/></div>
                        <div class="dim-ed-field"><label>最大值 max</label><input id="dpMax" type="number" value="${escAttr(target.max ?? 100)}"/></div>
                        <div class="dim-ed-field"><label>弧宽 stroke</label><input id="dpStrokeW" type="number" value="${escAttr(target.strokeWidth ?? 12)}"/></div>
                        <div class="dim-ed-field"><label>单位 format</label><input id="dpFmtUnit" value="${escAttr(target.format || "")}"/></div>
                      </div>
                      <div class="dim-ed-grid-2">
                        <div class="dim-ed-field"><label>告警阈值</label><input id="dpWarnTh" type="number" placeholder="留空不触发" value="${escAttr(target.warnThreshold ?? "")}"/></div>
                        <div class="dim-ed-field"><label>触发方向</label>
                          <select id="dpWarnDir">
                            <option value="above" ${target.warnDirection !== "below" ? "selected" : ""}>≥ 高于告警</option>
                            <option value="below" ${target.warnDirection === "below" ? "selected" : ""}>≤ 低于告警</option>
                          </select>
                        </div>
                      </div>`
                   : ""
               }
             </div>`
          : ""
      }

      ${
        isCover
          ? `<div class="dim-ed-section"><label class="dim-ed-check"><input type="checkbox" id="dpSpin" ${target.spinWhenPlaying ? "checked" : ""}/> 播放时旋转（行车安全门禁自动停转）</label></div>`
          : ""
      }

      ${
        !isSvg
          ? `<div class="dim-ed-section">
               <div class="dim-ed-section-head"><span>颜色与边框（支持 ARGB 与 $token）</span></div>
               <div class="dim-ed-tok-chips">${["$accent", "$text", "$muted", "$pillBg", "$pillBorder", "$warn"].map((tok) => `<span class="dim-ed-tok-chip" title="可填入下方色值框">${tok}</span>`).join("")}</div>
               <div class="dim-ed-field"><label>前景色 / 轨道色</label>${buildArgbRowHtml("dpCol", target.color || "$text")}</div>
               <div class="dim-ed-field"><label>高亮色（歌词/弧表/箭头）</label>${buildArgbRowHtml("dpHi", target.highlightColor || "$accent")}</div>
               <div class="dim-ed-field"><label>背景色 (background)</label>${buildArgbRowHtml("dpBg", target.background || "")}</div>
               <div class="dim-ed-field"><label>边框色 (borderColor)</label>${buildArgbRowHtml("dpBorderCol", target.borderColor || "")}</div>
               <div class="dim-ed-grid-2">
                 <div class="dim-ed-field"><label>边框宽 borderWidth</label><input id="dpBorderW" type="number" step="0.5" value="${escAttr(target.borderWidth ?? 0)}"/></div>
                 <div class="dim-ed-field"><label>告警色 warnColor</label><input id="dpWarnCol" list="dimTokenSuggestions" value="${escAttr(target.warnColor || "")}" placeholder="$warn"/></div>
               </div>
             </div>`
          : ""
      }

      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>显示条件 (when · 三态无损)</span></div>
        <div class="dim-ed-when-grid">
          ${visibleWhenFields.map((f) => `<div class="dim-ed-when-row"><span>${escAttr(f.label)}</span>${triSel(`dw_${f.key}`, target.when?.[f.key])}</div>`).join("")}
        </div>
        <label class="dim-ed-check" style="margin-top:4px;font-size:11px;color:#94a3b8;"><input type="checkbox" id="dwToggleUnsupported" ${showUnsupportedSignals ? "checked" : ""}/> 显示未在 820A 核实的兼容条件与积木</label>
        <div class="dim-ed-grid-2">
          ${
            showUnsupportedSignals || target.when?.gear
              ? `<div class="dim-ed-field"><label>档位限制 [820A无源]</label>
                   <select id="dw_gear">
                     ${GEAR_OPTIONS.map((g) => `<option value="${escAttr(g.value)}" ${(target.when?.gear || "") === g.value ? "selected" : ""}>${escAttr(g.label)}</option>`).join("")}
                     ${target.when?.gear && !GEAR_OPTIONS.some((g) => g.value === target.when.gear) ? `<option value="${escAttr(target.when.gear)}" selected>${escAttr(target.when.gear)}</option>` : ""}
                   </select>
                 </div>`
              : ""
          }
          <div class="dim-ed-field"><label>驾驶模式 (逗号分隔)</label><input id="dw_driveMode" value="${escAttr(target.when?.driveMode || "")}" placeholder="SPORT,POWER"/></div>
        </div>
      </div>

      ${
        !isChild
          ? `<div class="dim-ed-section">
               <div class="dim-ed-section-head"><span>路口放大图避让 (adjustWhen.crossView)</span></div>
               <div class="dim-ed-grid-3">
                 <div class="dim-ed-field"><label>X</label><input id="dcv_x" type="number" placeholder="保持" value="${escAttr(target.adjustWhen?.crossView?.x ?? "")}"/></div>
                 <div class="dim-ed-field"><label>Y</label><input id="dcv_y" type="number" placeholder="保持" value="${escAttr(target.adjustWhen?.crossView?.y ?? "")}"/></div>
                 <div class="dim-ed-field"><label>宽 W</label><input id="dcv_w" type="number" placeholder="保持" value="${escAttr(target.adjustWhen?.crossView?.w ?? "")}"/></div>
                 <div class="dim-ed-field"><label>高 H</label><input id="dcv_h" type="number" placeholder="保持" value="${escAttr(target.adjustWhen?.crossView?.h ?? "")}"/></div>
                 <div class="dim-ed-field"><label>透明度</label><input id="dcv_alpha" type="number" step="0.05" min="0" max="1" placeholder="保持" value="${escAttr(target.adjustWhen?.crossView?.alpha ?? "")}"/></div>
               </div>
             </div>`
          : ""
      }
    `;

    const bindVal = (id, fn, ev = "input") => {
      const el = pane.querySelector(`#${id}`);
      if (el) el.addEventListener(ev, () => { fn(el.value); renderCanvas(); notifyDirty(); });
    };
    bindVal("dpId", (v) => { target.id = v; renderLeftLayers(); });
    bindVal("dpPathData", (v) => { target.pathData = v; });
    bindVal("dpStrokeW", (v) => { target.strokeWidth = Math.max(0, parseFloat(v) || 0); });
    bindVal("dpAlpha", (v) => {
      if (v === "") { target.alpha = 1; return; }
      const n = parseFloat(v);
      if (Number.isFinite(n)) target.alpha = Math.max(0, Math.min(1, n));
    });
    bindVal("dpX", (v) => { target.x = parseInt(v, 10) || 0; });
    bindVal("dpY", (v) => { target.y = parseInt(v, 10) || 0; });
    bindVal("dpW", (v) => { target.w = parseInt(v, 10) || 0; });
    bindVal("dpH", (v) => { target.h = parseInt(v, 10) || 0; });
    bindVal("dpRad", (v) => { target.radius = Math.max(0, parseFloat(v) || 0); });
    bindVal("dpSize", (v) => { target.size = Math.max(8, parseFloat(v) || 24); });
    bindVal("dpAlign", (v) => { target.align = v; }, "change");
    bindVal("dpFont", (v) => { if (v) target.font = v; else delete target.font; }, "change");
    bindVal("dpFormat", (v) => { target.format = v; });
    bindVal("dpBind", (v) => { target.bind = v; });
    bindVal("dpImgSrc", (v) => { target.src = v.trim(); });
    bindVal("dpLines", (v) => { target.lines = Number(v); }, "change");
    bindVal("dpValBind", (v) => { target.valueBind = v; }, "change");
    bindVal("dpMin", (v) => { target.min = Number(v) || 0; });
    bindVal("dpMax", (v) => { target.max = Number(v) || 100; });
    bindVal("dpFmtUnit", (v) => { target.format = v; });
    bindVal("dpWarnTh", (v) => { if (v === "") delete target.warnThreshold; else target.warnThreshold = Number(v); });
    bindVal("dpWarnDir", (v) => { target.warnDirection = v; }, "change");
    bindVal("dpBorderW", (v) => { target.borderWidth = Math.max(0, parseFloat(v) || 0); });
    bindVal("dpWarnCol", (v) => { if (v.trim()) target.warnColor = v.trim(); else delete target.warnColor; });

    pane.querySelector("#dpShowTrans")?.addEventListener("change", (e) => { target.showTranslation = e.target.checked; renderCanvas(); notifyDirty(); });
    pane.querySelector("#dpFallbackTitle")?.addEventListener("change", (e) => { target.showTitleWhenNoLyric = e.target.checked; renderCanvas(); notifyDirty(); });
    pane.querySelector("#dpSpin")?.addEventListener("change", (e) => { target.spinWhenPlaying = e.target.checked; renderCanvas(); notifyDirty(); });
    pane.querySelector("#dpPickImg")?.addEventListener("click", () => ui.fileImage?.click());
    pane.querySelectorAll("[data-fmt]").forEach((b) => {
      b.addEventListener("click", () => { target.format = b.getAttribute("data-fmt"); renderAll(); notifyDirty(); });
    });
    pane.querySelector("#dpToggleUnsupported")?.addEventListener("change", (e) => {
      showUnsupportedSignals = Boolean(e.target.checked);
      renderAll();
    });
    pane.querySelector("#dwToggleUnsupported")?.addEventListener("change", (e) => {
      showUnsupportedSignals = Boolean(e.target.checked);
      renderAll();
    });
    pane.querySelector("#dpTokenPick")?.addEventListener("change", (e) => {
      if (!e.target.value) return;
      target.bind = `${target.bind || ""}${e.target.value}`;
      const ta = pane.querySelector("#dpBind");
      if (ta) ta.value = target.bind;
      e.target.value = "";
      renderCanvas();
      notifyDirty();
    });

    wireArgbRow(pane, "dpStrokeCol", (v) => { target.strokeColor = v; renderCanvas(); notifyDirty(); });
    wireArgbRow(pane, "dpCol", (v) => { target.color = v; renderCanvas(); notifyDirty(); });
    wireArgbRow(pane, "dpHi", (v) => { target.highlightColor = v; renderCanvas(); notifyDirty(); });
    wireArgbRow(pane, "dpDimCol", (v) => { target.dimColor = v; renderCanvas(); notifyDirty(); });
    wireArgbRow(pane, "dpBg", (v) => { if (v) target.background = v; else delete target.background; renderCanvas(); notifyDirty(); });
    wireArgbRow(pane, "dpBorderCol", (v) => { if (v) target.borderColor = v; else delete target.borderColor; renderCanvas(); notifyDirty(); });

    // Non-destructive tri-state when merger (preserves unknown future keys!)
    const mergeWhen = () => {
      const next = { ...(target.when || {}) };
      for (const f of WHEN_BOOL_FIELDS) {
        const selEl = pane.querySelector(`#dw_${f.key}`);
        if (!selEl) continue;
        const val = selEl.value || "";
        if (val === "true") next[f.key] = true;
        else if (val === "false") next[f.key] = false;
        else delete next[f.key];
      }
      const gearEl = pane.querySelector("#dw_gear");
      if (gearEl) {
        const g = gearEl.value || "";
        if (g) next.gear = g; else delete next.gear;
      }
      const dm = (pane.querySelector("#dw_driveMode")?.value || "").trim();
      if (dm) next.driveMode = dm; else delete next.driveMode;
      if (Object.keys(next).length) target.when = next;
      else delete target.when;
      renderCanvas();
      notifyDirty();
    };
    WHEN_BOOL_FIELDS.forEach((f) => pane.querySelector(`#dw_${f.key}`)?.addEventListener("change", mergeWhen));
    pane.querySelector("#dw_gear")?.addEventListener("change", mergeWhen);
    pane.querySelector("#dw_driveMode")?.addEventListener("input", mergeWhen);

    const mergeCross = () => {
      const cv = { ...(target.adjustWhen?.crossView || {}) };
      ["x", "y", "w", "h", "alpha"].forEach((k) => {
        const raw = pane.querySelector(`#dcv_${k}`)?.value ?? "";
        if (raw === "") delete cv[k]; else cv[k] = Number(raw);
      });
      if (Object.keys(cv).length) target.adjustWhen = { ...(target.adjustWhen || {}), crossView: cv };
      else if (target.adjustWhen) {
        delete target.adjustWhen.crossView;
        if (!Object.keys(target.adjustWhen).length) delete target.adjustWhen;
      }
      renderCanvas();
      notifyDirty();
    };
    ["x", "y", "w", "h", "alpha"].forEach((k) => pane.querySelector(`#dcv_${k}`)?.addEventListener("input", mergeCross));
  }

  function renderRightPalette() {
    const pane = ui.rightPanePalette;
    if (!pane) return;
    if (!model.tokens) model.tokens = { day: {}, night: {} };
    const modeKey = sim.nightMode ? "night" : "day";
    model.tokens[modeKey] = model.tokens[modeKey] || {};
    const tok = model.tokens[modeKey];
    const dmTok = model.driveModeTokens || {};
    const autoSnip = buildAutoTaskSnippets(model);

    pane.innerHTML = `
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>当前模式调色板（${sim.nightMode ? "夜晚 night" : "白天 day"}）</span><span class="dim-ed-tag">保留 Alpha</span></div>
        ${TOKEN_PALETTE_KEYS.map((k) => `<div class="dim-ed-field"><label>${escAttr(k.label)} ($${k.key})</label>${buildArgbRowHtml(`dtok_${k.key}`, tok[k.key] || "")}</div>`).join("")}
      </div>
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>驾驶模式联动色 (driveModeTokens)</span><span class="dim-ed-tag">dimcast 1.5.8+</span></div>
        <p class="dim-ed-hint">呼应原厂 IDimMenuInteraction：切任意驾驶模式时自动替换 $accent 强调色。</p>
        ${["ECO", "COMFORT", "SPORT", "SNOW", "OFFROAD"].map((m) => `<div class="dim-ed-field"><label>${m} 模式 $accent</label>${buildArgbRowHtml(`ddm_${m}`, dmTok[m]?.accent || "")}</div>`).join("")}
        <details style="margin-top:6px;">
          <summary style="cursor:pointer;font-size:12px;color:#94a3b8;">展开全部 ${DRIVE_MODES.length} 个驾驶模式</summary>
          ${DRIVE_MODES.filter((m) => !["ECO", "COMFORT", "SPORT", "SNOW", "OFFROAD"].includes(m)).map((m) => `<div class="dim-ed-field"><label>${m} 模式 $accent</label>${buildArgbRowHtml(`ddm_${m.replace(/[^A-Za-z0-9_]/g, "_")}`, dmTok[m]?.accent || "")}</div>`).join("")}
        </details>
      </div>
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>资产管理与体积预算</span><span class="dim-ed-tag">${assets.size} 项</span></div>
        ${(() => {
          const refs = new Set();
          const bg = model.themeMode?.background || {};
          for (const k of ["daySrc", "nightSrc", "parkVideoSrc"]) if (bg[k]) refs.add(bg[k]);
          for (const fp of Object.values(model.fonts || {})) if (fp) refs.add(fp);
          const scan = (arr) => (arr || []).forEach((l) => { if (l?.src) refs.add(l.src); if (l?.children) scan(l.children); });
          scan(model.themeMode?.layers);
          scan(model.mapOverlayMode?.layers);
          let totalBytes = 0;
          const rows = [];
          for (const [rel, u8] of assets.entries()) {
            const sz = u8?.byteLength || 0;
            totalBytes += sz;
            const orphan = !refs.has(rel);
            rows.push(`<div style="display:flex;justify-content:space-between;align-items:center;gap:6px;font-size:11px;padding:3px 0;border-bottom:1px solid rgba(148,163,184,.12);">
              <span title="${escAttr(rel)}" style="overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${orphan ? "⚠ " : ""}${escAttr(rel)} (${(sz / 1024).toFixed(1)} KB)${orphan ? " · 未引用" : ""}</span>
              <button type="button" class="ghost dim-ed-btn-sm" data-del-asset="${escAttr(rel)}">删</button>
            </div>`);
          }
          const head = `<div class="dim-ed-hint">总计 ${(totalBytes / 1048576).toFixed(2)} MB（JSON 上限 256 KB · 单图 8 MB · 字体 4 MB · 视频 24 MB）</div>`;
          return head + (rows.length ? rows.join("") : '<div class="dim-ed-hint">暂无上传资产</div>');
        })()}
      </div>
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>能力声明与元信息</span></div>
        <div class="dim-ed-grid-2">
          <div class="dim-ed-field"><label>作者 author</label><input id="dMetaAuthor" value="${escAttr(model.author || "")}"/></div>
          <div class="dim-ed-field"><label>版本 version</label><input id="dMetaVer" value="${escAttr(model.version || "1.0.0")}"/></div>
        </div>
        <label class="dim-ed-check"><input type="checkbox" id="dCapTheme" ${model.capabilities?.supportsTheme !== false ? "checked" : ""}/> 支持全屏主题态 (THEME)</label>
        <label class="dim-ed-check"><input type="checkbox" id="dCapOverlay" ${model.capabilities?.supportsMapOverlay !== false ? "checked" : ""}/> 支持高德叠层态 (MAP_OVERLAY)</label>
      </div>
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>车机四态与 AutoTask 联动</span></div>
        <p class="dim-ed-hint">车机主题商店支持「锁定仪表」「主主题 × 仅叠层主题混搭」「随 .xtz 级联删除」。可将下列广播填入 <code>jimu.autotask</code> 自动切换：</p>
        <pre class="dim-ed-code-pre">${escAttr(JSON.stringify(autoSnip.parkAction, null, 2))}</pre>
        <button type="button" class="ghost dim-ed-btn-sm" id="dCopyAutoTask">复制 P 档切换动作 JSON</button>
      </div>
    `;

    TOKEN_PALETTE_KEYS.forEach((k) => {
      wireArgbRow(pane, `dtok_${k.key}`, (v) => {
        if (v) tok[k.key] = v; else delete tok[k.key];
        renderCanvas();
        notifyDirty();
      });
    });
    DRIVE_MODES.forEach((m) => {
      const domKey = m.replace(/[^A-Za-z0-9_]/g, "_");
      wireArgbRow(pane, `ddm_${domKey}`, (v) => {
        if (!model.driveModeTokens) model.driveModeTokens = {};
        if (v) model.driveModeTokens[m] = { ...(model.driveModeTokens[m] || {}), accent: v };
        else if (model.driveModeTokens[m]) {
          delete model.driveModeTokens[m].accent;
          if (!Object.keys(model.driveModeTokens[m]).length) delete model.driveModeTokens[m];
        }
        renderCanvas();
        notifyDirty();
      });
    });
    pane.querySelectorAll("[data-del-asset]").forEach((b) => {
      b.addEventListener("click", () => {
        const rel = b.getAttribute("data-del-asset");
        if (!rel) return;
        pushUndo();
        assets.delete(rel);
        const url = assetUrls.get(rel);
        if (url) { try { URL.revokeObjectURL(url); } catch {} assetUrls.delete(rel); }
        renderRightPalette();
        renderCanvas();
        notifyDirty();
      });
    });
    pane.querySelector("#dMetaAuthor")?.addEventListener("input", (e) => { model.author = e.target.value; notifyDirty(); });
    pane.querySelector("#dMetaVer")?.addEventListener("input", (e) => { model.version = e.target.value; notifyDirty(); });
    pane.querySelector("#dCapTheme")?.addEventListener("change", (e) => { model.capabilities = { ...(model.capabilities || {}), supportsTheme: e.target.checked }; notifyDirty(); });
    pane.querySelector("#dCapOverlay")?.addEventListener("change", (e) => { model.capabilities = { ...(model.capabilities || {}), supportsMapOverlay: e.target.checked }; notifyDirty(); });
    pane.querySelector("#dCopyAutoTask")?.addEventListener("click", async () => {
      try {
        await navigator.clipboard.writeText(JSON.stringify(autoSnip.parkAction, null, 2));
        setStatus("已复制 jimu.autotask 联动动作 JSON");
      } catch (_) {
        setStatus("复制失败，请手动选择上方 JSON", "warn");
      }
    });
  }

  function renderRightJson() {
    const pane = ui.rightPaneJson;
    if (!pane) return;
    pane.innerHTML = `
      <div class="dim-ed-section">
        <div class="dim-ed-section-head"><span>dim-theme.json 源码</span><span class="dim-ed-tag">可直编</span></div>
        <textarea class="dim-ed-json-area" id="dJsonArea" spellcheck="false">${escAttr(JSON.stringify(model, null, 2))}</textarea>
        <div class="dim-ed-grid-2">
          <button type="button" class="primary dim-ed-btn-sm" id="dJsonApply">校验并应用 JSON</button>
          <button type="button" class="ghost dim-ed-btn-sm" id="dJsonRefresh">刷新当前模型</button>
        </div>
        <p class="dim-ed-hint" id="dJsonMsg"></p>
      </div>
    `;
    pane.querySelector("#dJsonRefresh")?.addEventListener("click", () => renderRightJson());
    pane.querySelector("#dJsonApply")?.addEventListener("click", () => {
      const ta = pane.querySelector("#dJsonArea");
      const msg = pane.querySelector("#dJsonMsg");
      try {
        const parsed = JSON.parse(ta.value);
        const val = validateDimTheme(parsed, assets, geometry);
        if (!val.ok) {
          if (msg) msg.textContent = `错误：${val.errors.join("；")}`;
          return;
        }
        pushUndo();
        model = parsed;
        selectedPath = [0];
        renderAll();
        notifyDirty();
        setStatus(`JSON 已校验并应用（${val.warnings.length} 条警示）`);
      } catch (err) {
        if (msg) msg.textContent = `JSON 解析失败：${err.message}`;
      }
    });
  }

  function renderAll() {
    if (ui.modeTheme) ui.modeTheme.classList.toggle("active", editMode === "theme");
    if (ui.modeOverlay) ui.modeOverlay.classList.toggle("active", editMode === "mapOverlay");
    if (ui.dayNight) ui.dayNight.textContent = sim.nightMode ? "当前：夜晚" : "当前：白天";
    if (ui.toggleMask) ui.toggleMask.checked = sim.showMask;
    if (ui.toggleDetails) ui.toggleDetails.checked = sim.showDetailRegions;
    if (ui.toggleGrid) ui.toggleGrid.checked = sim.showGrid;
    if (ui.toggleTight) ui.toggleTight.checked = sim.showTightBounds;
    renderTabs();
    syncUndoButtons();
    if (leftTab === "blocks") renderLeftBlocks();
    else renderLeftLayers();
    renderSimStrip();
    if (rightTab === "props") renderRightProps();
    else if (rightTab === "palette") renderRightPalette();
    else renderRightJson();
    void renderCanvas();
  }

  function buildDimFilesMap() {
    const out = new Map();
    const cleanId = String(model.id || "custom_dim").replace(/[^A-Za-z0-9_-]/g, "").slice(0, 48) || "custom_dim";
    model.id = cleanId;
    out.set("dim-theme.json", new TextEncoder().encode(JSON.stringify(model, null, 2)));
    for (const [rel, bytes] of assets.entries()) out.set(rel, bytes);
    return out;
  }

  async function renderThreeViewsInto(dayCv, nightCv, ovCv, showMask = true) {
    const base = buildSimSnapshot({ ...sim, nightMode: false, gear: "P", speedKmh: 0, navigating: false, crossViewShowing: false });
    const night = buildSimSnapshot({ ...sim, nightMode: true, gear: "P", speedKmh: 0, navigating: false, crossViewShowing: false });
    const ov = buildSimSnapshot({ ...sim, nightMode: false, gear: "D", speedKmh: 48, navigating: true, crossViewShowing: false });
    await Promise.all([
      dayCv ? renderDimToCanvas(dayCv, { model, assetUrls, geometry, mode: "theme", snap: base, showMask, outW: 640, outH: 240 }) : null,
      nightCv ? renderDimToCanvas(nightCv, { model, assetUrls, geometry, mode: "theme", snap: night, showMask, outW: 640, outH: 240 }) : null,
      ovCv ? renderDimToCanvas(ovCv, { model, assetUrls, geometry, mode: "mapOverlay", snap: ov, showMask, showTightBounds: true, outW: 640, outH: 240 }) : null,
    ]);
  }

  async function openThreeViewModal() {
    const dlg = ui.dlg3View;
    if (!dlg) return;
    await ensureGeometry();
    const showMask = dlg.querySelector("#dim3ViewMask")?.checked ?? true;
    await renderThreeViewsInto(
      dlg.querySelector("#dim3ViewDay"),
      dlg.querySelector("#dim3ViewNight"),
      dlg.querySelector("#dim3ViewOverlay"),
      showMask,
    );
    const val = validateDimTheme(model, assets, geometry);
    const list = dlg.querySelector("#dim3ViewValList");
    if (list) {
      const items = [];
      val.errors.forEach((e) => items.push(`<div class="dim-val-err">✕ 错误：${escAttr(e)}</div>`));
      val.warnings.forEach((w) => items.push(`<div class="dim-val-warn">⚠ 警示：${escAttr(w)}</div>`));
      if (!items.length) items.push(`<div class="dim-val-ok">✓ 全部校验通过（JSON ${(val.jsonBytes / 1024).toFixed(1)} KB，零 A–H 碰撞）</div>`);
      list.innerHTML = items.join("");
    }
    if (!dlg.open) dlg.showModal();
  }

  async function exportDimThemeZip() {
    if (exporting) return;
    exporting = true;
    if (ui.btnExportDim) ui.btnExportDim.disabled = true;
    if (ui.btnExportXtz) ui.btnExportXtz.disabled = true;
    try {
      const val = validateDimTheme(model, assets, geometry);
      if (!val.ok) {
        setStatus(`导出已阻止：${val.errors[0]}`, "err");
        await openThreeViewModal();
        return;
      }
      const rawCode = String(model.id || "").replace(/[^A-Za-z0-9]/g, "").slice(0, 10);
      if (!rawCode) {
        setStatus("导出提示：独立包名须含至少 1 位字母或数字（model.id）", "err");
        return;
      }
      const files = buildDimFilesMap();
      const prev = await renderDimPreviewPngBytes({
        model,
        assetUrls,
        geometry,
        mode: "theme",
        snap: buildSimSnapshot({ ...sim, nightMode: false }),
        outW: 960,
        outH: 360,
      });
      if (prev && prev.length > 0) files.set("preview.png", prev);
      const z = new JSZip();
      for (const [rel, bytes] of files.entries()) z.file(rel, bytes);
      const blob = await z.generateAsync({ type: "blob", compression: "DEFLATE", compressionOptions: { level: 6 } });
      const a = document.createElement("a");
      const url = URL.createObjectURL(blob);
      a.href = url;
      a.download = `${model.id}.dimtheme`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
      setStatus(`已导出 ${model.id}.dimtheme（${Math.round(blob.size / 1024)} KB，含高清 preview.png）`);
    } finally {
      exporting = false;
      if (ui.btnExportDim) ui.btnExportDim.disabled = false;
      if (ui.btnExportXtz) ui.btnExportXtz.disabled = false;
    }
  }

  async function exportDimThemeXtz() {
    if (exporting) return;
    exporting = true;
    if (ui.btnExportDim) ui.btnExportDim.disabled = true;
    if (ui.btnExportXtz) ui.btnExportXtz.disabled = true;
    try {
      const val = validateDimTheme(model, assets, geometry);
      if (!val.ok) {
        setStatus(`导出已阻止：${val.errors[0]}`, "err");
        await openThreeViewModal();
        return;
      }
      const rawCode = String(model.id || "").replace(/[^A-Za-z0-9]/g, "").slice(0, 10);
      if (!rawCode) {
        setStatus("导出提示：独立包名须含至少 1 位字母或数字（model.id）", "err");
        return;
      }
      const dimFiles = await buildDimFilesWithPreview();
      const prevDay = dimFiles.get("preview.png") || await renderDimPreviewPngBytes({
        model,
        assetUrls,
        geometry,
        mode: "theme",
        snap: buildSimSnapshot({ ...sim, nightMode: false }),
        outW: 960,
        outH: 360,
      });
      const prevNight = await renderDimPreviewPngBytes({
        model,
        assetUrls,
        geometry,
        mode: "theme",
        snap: buildSimSnapshot({ ...sim, nightMode: true }),
        outW: 960,
        outH: 360,
      });
      const previewBytesList = [prevDay, prevNight].filter(Boolean);

      const infoJson = {
        themeType: "dim_standalone",
        dimThemeId: model.id,
        dimThemeName: model.name,
        version: model.version || "1.0.0",
        author: model.author || "",
        buildTime: new Date().toISOString(),
        capabilities: model.capabilities || {},
      };

      const blob = await buildXtzBlob({
        title: model.name || "独立仪表主题",
        author: model.author || "",
        introduce: `领克 820A 独立仪表主题（${model.id}）`,
        previewBytesList,
        dimFiles,
        infoJson,
      });

      const a = document.createElement("a");
      const url = URL.createObjectURL(blob);
      a.href = url;
      a.download = `${model.id}_dim.xtz`;
      a.click();
      setTimeout(() => URL.revokeObjectURL(url), 10000);
      setStatus(`已导出独立仪表 ${model.id}_dim.xtz（${Math.round(blob.size / 1024)} KB，车机直装）`);
    } finally {
      exporting = false;
      if (ui.btnExportDim) ui.btnExportDim.disabled = false;
      if (ui.btnExportXtz) ui.btnExportXtz.disabled = false;
    }
  }

  async function loadFromDimFiles(fileMap) {
    if (!fileMap || !fileMap.size) return;
    const manifestBytes = fileMap.get("dim-theme.json");
    if (!manifestBytes) return;
    try {
      const parsed = JSON.parse(new TextDecoder().decode(manifestBytes));
      if (parsed && parsed.schema === "dim-theme/v1") {
        pushUndo();
        model = parsed;
        assets.clear();
        for (const u of assetUrls.values()) URL.revokeObjectURL(u);
        assetUrls.clear();
        for (const [rel, bytes] of fileMap.entries()) {
          if (rel !== "dim-theme.json") {
            assets.set(rel, bytes);
            refreshAssetUrl(rel);
          }
        }
        selectedPath = [0];
        embedInXtz = true;
        syncEmbedCheckboxes();
        renderAll();
        notifyDirty();
        setStatus(`已加载仪表主题：${model.name}`);
      }
    } catch (err) {
      setStatus(`解析 dim-theme.json 失败：${err.message}`, "err");
    }
  }

  async function importDimPackage(file) {
    const z = await JSZip.loadAsync(await file.arrayBuffer());
    const entries = Object.keys(z.files).filter((p) => !z.files[p].dir && !p.includes(".."));
    const manifestPath =
      entries.find((p) => p === "dim-theme.json") ||
      entries.find((p) => p === "dim/dim-theme.json") ||
      entries.find((p) => p.endsWith("/dim/dim-theme.json")) ||
      entries.find((p) => p.endsWith("/dim-theme.json"));
    if (!manifestPath) return setStatus("所选包内未找到 dim-theme.json", "err");
    const prefix = manifestPath.slice(0, manifestPath.length - "dim-theme.json".length);
    const map = new Map();
    for (const p of entries) {
      if (prefix && !p.startsWith(prefix)) continue;
      const rel = p.slice(prefix.length);
      if (rel === "dim-theme.json" || rel.startsWith("assets/") || rel === "preview.png") {
        map.set(rel, await z.file(p).async("uint8array"));
      }
    }
    await loadFromDimFiles(map);
  }

  // Event bindings
  ui.leftTabs.forEach((b) => {
    b.addEventListener("click", () => { leftTab = b.getAttribute("data-dim-ltab"); renderAll(); });
  });
  ui.rightTabs.forEach((b) => {
    b.addEventListener("click", () => { rightTab = b.getAttribute("data-dim-rtab"); renderAll(); });
  });
  ui.modeTheme?.addEventListener("click", () => { editMode = "theme"; selectedPath = [0]; renderAll(); });
  ui.modeOverlay?.addEventListener("click", () => { editMode = "mapOverlay"; selectedPath = [0]; renderAll(); });
  ui.dayNight?.addEventListener("click", () => { sim.nightMode = !sim.nightMode; renderAll(); });
  ui.toggleMask?.addEventListener("change", () => { sim.showMask = ui.toggleMask.checked; renderCanvas(); });
  ui.toggleDetails?.addEventListener("change", () => { sim.showDetailRegions = ui.toggleDetails.checked; renderCanvas(); });
  ui.toggleGrid?.addEventListener("change", () => { sim.showGrid = ui.toggleGrid.checked; renderCanvas(); });
  ui.toggleTight?.addEventListener("change", () => { sim.showTightBounds = ui.toggleTight.checked; renderCanvas(); });
  ui.btnThreeView?.addEventListener("click", () => openThreeViewModal());
  ui.dlg3View?.querySelector("#dim3ViewClose")?.addEventListener("click", () => ui.dlg3View.close());
  ui.dlg3View?.querySelector("#dim3ViewOk")?.addEventListener("click", () => ui.dlg3View.close());
  ui.dlg3View?.querySelector("#dim3ViewMask")?.addEventListener("change", () => openThreeViewModal());

  ui.btnUndo?.addEventListener("click", () => {
    if (!undoStack.length) return;
    redoStack.push(JSON.stringify(model));
    model = JSON.parse(undoStack.pop());
    selectedPath = [0];
    renderAll();
    notifyDirty();
  });
  ui.btnRedo?.addEventListener("click", () => {
    if (!redoStack.length) return;
    undoStack.push(JSON.stringify(model));
    model = JSON.parse(redoStack.pop());
    selectedPath = [0];
    renderAll();
    notifyDirty();
  });

  ui.preset?.addEventListener("change", async () => {
    const nextKey = ui.preset.value;
    if (assets.size > 0 && !confirm("切换预设将替换当前图层布局，并清空已上传的仪表底图/贴图/视频。确认继续？（可通过撤销恢复 JSON）")) {
      ui.preset.value = currentPresetKey;
      return;
    }
    currentPresetKey = nextKey;
    pushUndo();
    model = createPresetByKey(nextKey);
    assets.clear();
    for (const u of assetUrls.values()) URL.revokeObjectURL(u);
    assetUrls.clear();
    const meta = getShowcasePresetMeta(nextKey);
    if (meta && Array.isArray(meta.assets) && meta.assets.length > 0) {
      setStatus(`正在载入「${model.name}」素材（${meta.assets.length} 项）…`);
      let loaded = 0;
      const missing = [];
      await Promise.all(meta.assets.map(async (rel) => {
        try {
          const fname = rel.replace(/^assets\//, "");
          const url = new URL(`../assets/dim-presets/${fname}`, import.meta.url).href;
          const resp = await fetch(url);
          if (!resp.ok) { missing.push(fname); return; }
          assets.set(rel, new Uint8Array(await resp.arrayBuffer()));
          refreshAssetUrl(rel);
          loaded += 1;
        } catch {
          missing.push(rel);
        }
      }));
      if (meta.simDefaults) {
        Object.assign(sim, { ...createDefaultSimState(), ...meta.simDefaults, showMask: sim.showMask, showDetailRegions: sim.showDetailRegions, showTightBounds: sim.showTightBounds, showGrid: sim.showGrid, nightMode: Boolean(meta.simDefaults.nightMode) });
      }
      selectedPath = [0];
      renderAll();
      notifyDirty();
      setStatus(
        missing.length
          ? `已切换预设：${model.name}（载入 ${loaded} 项，缺失：${missing.join(", ")}）`
          : `已切换预设：${model.name}（已载入 ${loaded} 项素材/字体/视频）`,
        missing.length ? "warn" : undefined,
      );
      return;
    }
    selectedPath = [0];
    renderAll();
    notifyDirty();
    setStatus(`已切换预设：${model.name}`);
  });

  ui.fileBg?.addEventListener("change", async () => {
    const f = ui.fileBg.files?.[0];
    ui.fileBg.value = "";
    if (!f) return;
    pushUndo();
    const rel = lastBgTarget === "night" ? "assets/bg_night.jpg" : "assets/bg_day.jpg";
    assets.set(rel, await cropImageTo1920x720Jpeg(f, lastBgTarget === "night" ? 0.78 : 0.92));
    refreshAssetUrl(rel);
    const prev = model.themeMode?.background || {};
    // Non-destructive update: preserves parkVideoSrc, accentGlow, blurAlbumArtFallback
    model.themeMode.background = {
      ...prev,
      type: "image",
      daySrc: assets.has("assets/bg_day.jpg") ? "assets/bg_day.jpg" : rel,
      nightSrc: assets.has("assets/bg_night.jpg") ? "assets/bg_night.jpg" : rel,
      scrimColor: prev.scrimColor || "#26000000",
    };
    sim.nightMode = lastBgTarget === "night";
    renderAll();
    notifyDirty();
  });

  ui.fileImage?.addEventListener("change", async () => {
    const f = ui.fileImage.files?.[0];
    ui.fileImage.value = "";
    if (!f) return;
    if (f.size > DIM_LIMITS.maxImageBytes) return setStatus(`贴图超过 8 MB 上限`, "err");
    const info = resolvePathInfo(selectedPath);
    if (!info.layer || (info.layer.type !== "image" && info.layer.type !== "map")) return setStatus("请先选中 image 或 map 图层", "warn");
    const lower = (f.name || "").toLowerCase();
    const ext = lower.endsWith(".jpg") || lower.endsWith(".jpeg") ? "jpg" : lower.endsWith(".webp") ? "webp" : "png";
    const safeId = String(info.layer.id || "img").replace(/[^A-Za-z0-9_-]/g, "").slice(0, 28) || "img";
    const rel = `assets/img_${safeId}.${ext}`;
    pushUndo();
    assets.set(rel, new Uint8Array(await f.arrayBuffer()));
    refreshAssetUrl(rel);
    info.layer.src = rel;
    renderAll();
    notifyDirty();
  });

  ui.fileVideo?.addEventListener("change", async () => {
    const f = ui.fileVideo.files?.[0];
    ui.fileVideo.value = "";
    if (!f) return;
    if (f.size > DIM_LIMITS.maxVideoBytes) return setStatus(`视频超过 24 MB 上限`, "err");
    pushUndo();
    const bytes = new Uint8Array(await f.arrayBuffer());
    assets.set("assets/park_loop.mp4", bytes);
    refreshAssetUrl("assets/park_loop.mp4");
    model.themeMode.background = {
      ...(model.themeMode.background || { type: "gradient" }),
      parkVideoSrc: "assets/park_loop.mp4",
      scrimColor: model.themeMode.background?.scrimColor || "#2E000000",
    };
    renderAll();
    notifyDirty();
  });

  ui.fileFont?.addEventListener("change", async () => {
    const f = ui.fileFont.files?.[0];
    ui.fileFont.value = "";
    if (!f) return;
    if (f.size > DIM_LIMITS.maxFontBytes) return setStatus("字体超过 4 MB 上限", "err");
    const ext = (f.name || "").toLowerCase().endsWith(".otf") ? "otf" : "ttf";
    const key = (f.name || "hud").replace(/\.(ttf|otf)$/i, "").replace(/[^A-Za-z0-9_-]/g, "").slice(0, 20) || "display";
    const rel = `assets/font_${key}.${ext}`;
    pushUndo();
    assets.set(rel, new Uint8Array(await f.arrayBuffer()));
    refreshAssetUrl(rel);
    model.fonts = { ...(model.fonts || {}), [key]: rel };
    renderAll();
    notifyDirty();
    setStatus(`已载入字体 ${key}（可在属性面板中选择）`);
  });

  ui.btnImport?.addEventListener("click", () => ui.fileImport?.click());
  ui.fileImport?.addEventListener("change", async () => {
    const f = ui.fileImport.files?.[0];
    ui.fileImport.value = "";
    if (f) await importDimPackage(f);
  });
  ui.btnExportDim?.addEventListener("click", () => exportDimThemeZip());
  ui.btnExportXtz?.addEventListener("click", () => exportDimThemeXtz());
  ui.btnApplyXtz?.addEventListener("click", () => {
    embedInXtz = true;
    syncEmbedCheckboxes();
    notifyDirty();
    if (typeof opts.onApplyDone === "function") opts.onApplyDone();
  });
  const handleEmbedToggle = (checked) => {
    embedInXtz = Boolean(checked);
    syncEmbedCheckboxes();
    notifyDirty();
  };
  chkEmbed?.addEventListener("change", () => handleEmbedToggle(chkEmbed.checked));
  chkEmbedInline?.addEventListener("change", () => handleEmbedToggle(chkEmbedInline.checked));

  // Keyboard nudge & undo/redo inside Step 6
  root.addEventListener("keydown", (ev) => {
    const tag = ev.target?.tagName || "";
    if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") return;
    if ((ev.ctrlKey || ev.metaKey) && ev.key.toLowerCase() === "z") {
      ev.preventDefault();
      if (ev.shiftKey) ui.btnRedo?.click(); else ui.btnUndo?.click();
      return;
    }
    const step = ev.shiftKey ? 10 : 1;
    const info = resolvePathInfo(selectedPath);
    if (!info.layer) return;
    if (ev.key === "ArrowLeft" || ev.key === "ArrowRight" || ev.key === "ArrowUp" || ev.key === "ArrowDown") {
      ev.preventDefault();
      if (!ev.repeat) pushUndo();
      const dx = ev.key === "ArrowLeft" ? -step : ev.key === "ArrowRight" ? step : 0;
      const dy = ev.key === "ArrowUp" ? -step : ev.key === "ArrowDown" ? step : 0;
      if (info.layer.type === "svg_path") info.layer.pathData = translateSvgPath(info.layer.pathData, dx, dy);
      else { info.layer.x = Number(info.layer.x || 0) + dx; info.layer.y = Number(info.layer.y || 0) + dy; }
      renderCanvas();
      if (rightTab === "props") renderRightProps();
      notifyDirty();
    } else if (ev.key === "Delete") {
      pushUndo();
      info.list.splice(info.index, 1);
      selectedPath = [...selectedPath.slice(0, -1), Math.max(0, info.index - 1)];
      renderAll();
      notifyDirty();
    }
  });

  window.addEventListener("resize", () => {
    if (!root.hidden) void renderCanvas();
  });

  async function open() {
    await ensureGeometry();
    const meta = opts.getThemeMeta?.();
    if (meta && !embedInXtz && undoStack.length === 0) {
      if (meta.code && model.id === "default_minimal") model.id = String(meta.code).replace(/[^A-Za-z0-9_-]/g, "") || model.id;
      if (meta.title && model.name === "极简歌词与时钟") model.name = meta.title;
      if (meta.author) model.author = meta.author;
    }
    syncEmbedCheckboxes();
    renderAll();
  }

  async function buildDimFilesWithPreview() {
    await ensureGeometry();
    const files = buildDimFilesMap();
    const prev = await renderDimPreviewPngBytes({
      model,
      assetUrls,
      geometry,
      mode: "theme",
      snap: buildSimSnapshot({ ...sim, nightMode: false }),
      outW: 960,
      outH: 360,
    });
    if (prev && prev.length > 0) files.set("preview.png", prev);
    return files;
  }

  function resetState() {
    model = createPresetMinimal();
    currentPresetKey = "minimal";
    if (ui.preset) ui.preset.value = currentPresetKey;
    assets.clear();
    for (const u of assetUrls.values()) URL.revokeObjectURL(u);
    assetUrls.clear();
    undoStack.length = 0;
    redoStack.length = 0;
    embedInXtz = false;
    editMode = "theme";
    selectedPath = [0];
    syncEmbedCheckboxes();
    renderAll();
  }

  return {
    open,
    refresh: () => renderAll(),
    shouldEmbedInXtz: () => embedInXtz,
    getDimFiles: () => (embedInXtz ? buildDimFilesMap() : null),
    getDimFilesWithPreview: async () => (embedInXtz ? await buildDimFilesWithPreview() : null),
    reset: resetState,
    loadFromDimFiles,
    getValidation: () => validateDimTheme(model, assets, geometry),
    exportDraftState: () => ({
      model: cloneThemeModel(model),
      embedInXtz,
      editMode,
      assets,
    }),
    importDraftState: async (draftDim, assetsMap) => {
      if (!draftDim?.model) return;
      await ensureGeometry();
      model = draftDim.model;
      embedInXtz = Boolean(draftDim.embedInXtz);
      editMode = draftDim.editMode === "mapOverlay" ? "mapOverlay" : "theme";
      assets.clear();
      for (const u of assetUrls.values()) URL.revokeObjectURL(u);
      assetUrls.clear();
      if (assetsMap instanceof Map) {
        for (const [rel, bytes] of assetsMap.entries()) {
          assets.set(rel, bytes);
          refreshAssetUrl(rel);
        }
      }
      selectedPath = [0];
      syncEmbedCheckboxes();
      renderAll();
    },
    exportDimThemeZip,
    exportDimThemeXtz,
    renderThreeViews: (dayCv, nightCv, ovCv, showMask = false) =>
      renderThreeViewsInto(dayCv, nightCv, ovCv, showMask),
    renderIntoCanvas: async (cv, mode, night, showMask = false) => {
      await ensureGeometry();
      return renderDimToCanvas(cv, {
        model,
        assetUrls,
        geometry,
        mode,
        snap: buildSimSnapshot({ ...sim, nightMode: Boolean(night) }),
        showMask,
        outW: 960,
        outH: 360,
      });
    },
    getModelSummary: () => ({
      id: model.id,
      name: model.name,
      hasParkVideo: Boolean(model.themeMode?.background?.parkVideoSrc),
      hasFonts: Object.keys(model.fonts || {}).length > 0,
      hasDriveModeTokens: Object.keys(model.driveModeTokens || {}).length > 0,
      supportsTheme: model.capabilities?.supportsTheme !== false,
      supportsMapOverlay: model.capabilities?.supportsMapOverlay !== false,
      themeLayerCount: (model.themeMode?.layers || []).length,
      overlayLayerCount: (model.mapOverlayMode?.layers || []).length,
    }),
  };
}
