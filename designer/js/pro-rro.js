/**
 * 换皮 Pro：旁包应用清单、逻辑槽位聚合（去重多语言/无效密度）、
 * 以及 template/rro + importedRro + userRro 三层缩略图/字节解析。
 */
import JSZip from "../vendor/jszip.esm.js";

/** 有图但不进换皮 Pro UI / 基线采集的 targetPackage（导出时仍保留原厂底包透传） */
export const PRO_EXCLUDE_PACKAGES = new Set([
  "ecarx.autosecure",
  "com.ecarx.multimedia",
  "ecarx.news",
  "com.ecarx.xiaoka",
  "com.ecarx.settings",
]);

/** 无业务图槽 / Dock 色旁包，本来就不进 Pro */
const PRO_ALWAYS_SKIP = new Set([
  "android",
  "com.ecarx.thememanager",
  "ecarx.upgrade",
  "com.ecarx.systemui.plugin",
]);

/**
 * @deprecated 多场景后改用 pro-scenes 的 scene.label；仅作旧文案兜底。
 */
export const PRO_HOME_SCENE_PACKAGES = new Set([
  "com.ecarx.hvac",
  "ecarx.xsf.mediacenter",
  "ecarx.naviservice",
  "ecarx.calendar",
  "com.ecarx.xcvehicle",
]);

/** @param {object|null} proScenes @param {string} targetPackage */
export function getProPackageScenes(proScenes, targetPackage) {
  const pkgs = proScenes && proScenes.packages;
  if (!pkgs || !targetPackage) return null;
  return pkgs[targetPackage] || null;
}

/**
 * 某包场景列表（保序）。
 * @param {object|null} proScenes
 * @param {string} targetPackage
 */
export function listProScenes(proScenes, targetPackage) {
  const pkg = getProPackageScenes(proScenes, targetPackage);
  return (pkg && Array.isArray(pkg.scenes) ? pkg.scenes : []).filter((s) => s && s.id);
}

/** @param {object|null} proScenes @param {string} targetPackage */
export function defaultProSceneId(proScenes, targetPackage) {
  const pkg = getProPackageScenes(proScenes, targetPackage);
  if (!pkg) return null;
  if (pkg.defaultSceneId) return pkg.defaultSceneId;
  const first = listProScenes(proScenes, targetPackage)[0];
  return first ? first.id : null;
}

/** @param {object|null} proScenes @param {string} targetPackage @param {string|null} sceneId */
export function sceneDrawableWhitelist(proScenes, targetPackage, sceneId) {
  if (!sceneId) return null;
  const sc = listProScenes(proScenes, targetPackage).find((s) => s.id === sceneId);
  if (!sc) return null;
  return new Set(sc.drawables || []);
}

/** @param {object|null} proScenes @param {string} targetPackage @param {string} name */
export function isDrawableMapped(proScenes, targetPackage, name) {
  const pkg = getProPackageScenes(proScenes, targetPackage);
  if (!pkg) return true;
  if ((pkg.orphan || []).includes(name)) return true;
  for (const sc of pkg.scenes || []) {
    if ((sc.drawables || []).includes(name)) return true;
  }
  return false;
}

/**
 * 解析 mock-layouts 某一 mode 下的场景帧（兼容旧单 baseline）。
 * @param {object|null} modeData
 * @param {string|null} sceneId
 */
export function resolveLayoutScene(modeData, sceneId) {
  if (!modeData) return null;
  const scenes = modeData.scenes;
  if (scenes && sceneId && scenes[sceneId]) return scenes[sceneId];
  if (scenes && sceneId) return null;
  if (scenes) {
    const keys = Object.keys(scenes);
    if (keys.length) return scenes[keys[0]];
  }
  if (modeData.baseline) return modeData;
  return null;
}

/** @param {object|null} coverageDoc @param {string} targetPackage @param {string} name */
export function drawableCoverage(coverageDoc, targetPackage, name) {
  const pkg = coverageDoc && coverageDoc.packages && coverageDoc.packages[targetPackage];
  if (!pkg || !Array.isArray(pkg.drawables)) return null;
  const hit = pkg.drawables.find((d) => d && d.name === name);
  return hit ? hit.coverage || null : null;
}

/** 查 pro-catalog 中某包某资源的语义配置 */
export function getCatalogDrawableMeta(catalog, targetPackage, name) {
  const pkg = catalog && catalog.drawables && catalog.drawables[targetPackage];
  if (!pkg || !name) return null;
  return pkg[name] || null;
}

/** @type {Map<string, Promise<import('jszip')>>} */
const zipCache = new Map();

/** 导入 APK 的 JSZip 缓存（按 Uint8Array 引用失效） */
const importedZipCache = new Map();

/**
 * 缩略图 object URL 持久缓存。
 * key：`tpl:${file}::${path}` / `imp:${file}::${path}` / `user:${file}::${path}`
 * @type {Map<string, string>}
 */
const thumbUrlCache = new Map();

/** 1×1 透明 GIF 占位 */
export const THUMB_PLACEHOLDER =
  "data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7";

/** 是否可作为换皮 Pro 应用出现 */
export function isProRroItem(item) {
  const pkg = item && item.targetPackage;
  if (!pkg) return false;
  if (PRO_EXCLUDE_PACKAGES.has(pkg) || PRO_ALWAYS_SKIP.has(pkg)) return false;
  return Array.isArray(item.drawables) && item.drawables.length > 0;
}

/** 显示名：app-labels → layouts.label → 包名末段 */
export function proAppLabel(targetPackage, appLabels, layouts) {
  if (appLabels && appLabels[targetPackage]) return appLabels[targetPackage];
  const lay = layouts && layouts[targetPackage];
  if (lay && lay.label) return lay.label;
  const parts = String(targetPackage || "").split(".");
  return parts[parts.length - 1] || targetPackage;
}

/**
 * 从 slots.rro 列出 Pro 应用（按 catalog.appOrder 排序并标记 isMore）。
 * @param {object|null} slots
 * @param {Record<string, string>} [appLabels]
 * @param {object} [layouts]
 * @param {object|null} [catalog]
 */
export function listProApps(slots, appLabels, layouts, catalog) {
  const order = (catalog && Array.isArray(catalog.appOrder) && catalog.appOrder) || [];
  const moreSet = new Set((catalog && catalog.moreApps) || []);
  const rows = [];
  for (const r of (slots && slots.rro) || []) {
    if (!isProRroItem(r)) continue;
    rows.push({
      targetPackage: r.targetPackage,
      file: r.file,
      package: r.package,
      label: proAppLabel(r.targetPackage, appLabels, layouts),
      drawables: r.drawables || [],
      isMore: moreSet.has(r.targetPackage),
    });
  }
  rows.sort((a, b) => {
    const ia = order.indexOf(a.targetPackage);
    const ib = order.indexOf(b.targetPackage);
    if (ia !== -1 || ib !== -1) {
      return (ia === -1 ? 999 : ia) - (ib === -1 ? 999 : ib);
    }
    return a.label.localeCompare(b.label, "zh");
  });
  return rows;
}

/**
 * 计算路径优先级（越大越优先作为 753 车机主路径）：
 * 领克 05 753 为 1920×1080 mdpi (sw1080dp) 中文环境。
 * @param {object} d
 */
function pathPriority(d) {
  const f = String(d.folder || d.path || "");
  let score = 0;
  if (f.includes("sw1080dp")) score += 40;
  else if (f.includes("sw720dp")) score += 30;
  if (f.includes("mdpi")) score += 20;
  else if (f.includes("hdpi")) score -= 30;
  if (f.includes("zh-rCN")) score += 15;
  else if (!f.includes("-en-")) score += 10;
  else score -= 5;
  return score;
}

/**
 * 将一个 RRO 包的 raw drawables 聚合为「逻辑槽位」：
 * - 同名多语言（默认 / zh-rCN / en）合并为 1 行，替换时同步写全部同尺寸路径；
 * - 若同名同时存在 mdpi/sw1080dp 与 hdpi（如 membercenter 480×590），剔除 753 不命中的 hdpi 变体；
 * - 注入中文语义、tier（core/advanced/preview）、role、精确宽高与格式。
 *
 * @param {object} rroItem slots.rro 项
 * @param {object|null} [catalog] pro-catalog.json
 * @returns {object[]}
 */
export function buildLogicalSlots(rroItem, catalog) {
  if (!rroItem || !Array.isArray(rroItem.drawables)) return [];
  const byName = new Map();
  for (const d of rroItem.drawables) {
    if (!d || !d.name) continue;
    const key = `${d.uiMode || "default"}::${d.name}`;
    if (!byName.has(key)) byName.set(key, []);
    byName.get(key).push(d);
  }

  const result = [];
  for (const entries of byName.values()) {
    entries.sort((a, b) => pathPriority(b) - pathPriority(a));
    const primary = entries[0];
    // 仅保留与主路径同尺寸（或主路径未知尺寸）的变体，排除 hdpi 缩水图被大尺寸图误覆写
    const sameDim = entries.filter((e) => {
      if (!primary.width || !primary.height || !e.width || !e.height) return true;
      return e.width === primary.width && e.height === primary.height;
    });
    const meta = getCatalogDrawableMeta(catalog, rroItem.targetPackage, primary.name);
    const isPreviewName = /preview|preimg|widget_launcher_|widget_guide_icon/i.test(primary.name);
    const area = (primary.width || 0) * (primary.height || 0);
    const inferredTier =
      (meta && meta.tier) ||
      (isPreviewName ? "preview" : area >= 60000 ? "core" : "advanced");

    result.push({
      name: primary.name,
      zh: (meta && meta.zh) || "",
      tier: inferredTier,
      role: (meta && meta.role) || "",
      path: primary.path,
      paths: sameDim.map((e) => e.path),
      uiMode: primary.uiMode || "default",
      folder: primary.folder || "",
      bytes: primary.bytes || 0,
      width: primary.width || 0,
      height: primary.height || 0,
      format: primary.format || (primary.path.toLowerCase().endsWith(".webp") ? "webp" : "png"),
      variantCount: sameDim.length,
    });
  }
  return result;
}

/**
 * 按当前日夜、搜索词过滤逻辑槽位。
 * @param {object[]} logicalSlots
 * @param {string} uiMode
 * @param {string} [query]
 */
export function filterProDrawables(logicalSlots, uiMode, query) {
  const mode = uiMode === "night" ? "night" : "notnight";
  const other = mode === "night" ? "notnight" : "night";
  const q = String(query || "").trim().toLowerCase();

  function matchQuery(d) {
    if (!q) return true;
    const hay = `${d.name || ""} ${d.zh || ""} ${d.path || ""}`.toLowerCase();
    return hay.includes(q);
  }

  const tierRank = { core: 0, advanced: 1, preview: 2 };
  function collect(accept, asFallback) {
    const rows = [];
    for (const d of logicalSlots || []) {
      const um = d.uiMode || "default";
      if (!accept.includes(um)) continue;
      if (!matchQuery(d)) continue;
      rows.push({ ...d, fallback: asFallback });
    }
    rows.sort((a, b) => {
      const ta = tierRank[a.tier] ?? 9;
      const tb = tierRank[b.tier] ?? 9;
      if (ta !== tb) return ta - tb;
      const areaDiff = (b.width || 0) * (b.height || 0) - (a.width || 0) * (a.height || 0);
      if (areaDiff !== 0) return areaDiff;
      return String(a.name || "").localeCompare(String(b.name || ""));
    });
    return rows;
  }

  const primary = collect([mode, "default"], false);
  if (primary.length) return primary;
  return collect([other], true);
}

/** `${apkFile}::${path}` — 与 buildAllRro / 草稿一致 */
export function rroOverrideKey(apkFile, path) {
  if (!apkFile || !path) return null;
  return `${apkFile}::${path}`;
}

/** 检查逻辑槽位是否已被用户替换（任一同名同步路径在 userRro 即算已替换） */
export function isLogicalSlotReplaced(apkFile, slot, userRro) {
  if (!apkFile || !slot || !userRro) return false;
  const paths = slot.paths && slot.paths.length ? slot.paths : [slot.path];
  return paths.some((p) => userRro.has(rroOverrideKey(apkFile, p)));
}

/** 读取逻辑槽位在 userRro 中的字节 */
export function getLogicalSlotUserBytes(apkFile, slot, userRro) {
  if (!apkFile || !slot || !userRro) return null;
  const paths = slot.paths && slot.paths.length ? slot.paths : [slot.path];
  for (const p of paths) {
    const k = rroOverrideKey(apkFile, p);
    if (userRro.has(k)) return userRro.get(k);
  }
  return null;
}

/** 写入逻辑槽位（同步写全部同尺寸多语言路径） */
export function setLogicalSlotUserBytes(apkFile, slot, bytes, userRro) {
  if (!apkFile || !slot || !userRro || !bytes) return;
  const paths = slot.paths && slot.paths.length ? slot.paths : [slot.path];
  for (const p of paths) {
    const k = rroOverrideKey(apkFile, p);
    userRro.set(k, bytes);
    setUserThumbUrl(k, bytes);
  }
}

/** 恢复逻辑槽位（清理全部关联路径） */
export function clearLogicalSlotUserBytes(apkFile, slot, userRro) {
  if (!apkFile || !slot || !userRro) return;
  const paths = slot.paths && slot.paths.length ? slot.paths : [slot.path];
  for (const p of paths) {
    const k = rroOverrideKey(apkFile, p);
    userRro.delete(k);
    clearUserThumbUrl(k);
  }
}

/** 统计某应用已替换的逻辑槽位数 */
export function countAppReplacedSlots(rroItem, userRro, catalog) {
  if (!rroItem || !userRro || !userRro.size) return 0;
  const slots = buildLogicalSlots(rroItem, catalog);
  let n = 0;
  for (const s of slots) {
    if (isLogicalSlotReplaced(rroItem.file, s, userRro)) n++;
  }
  return n;
}

/** 模板 RRO 缓存版本号（每次升级 template/rro/*.apk 时递增，避免浏览器命中旧缓存） */
export const TEMPLATE_RRO_VER = "dayNightFull2";

/** 懒加载经典旁包 zip */
async function loadTemplateZip(apkFile) {
  if (!apkFile) throw new Error("缺少旁包文件名");
  let p = zipCache.get(apkFile);
  if (!p) {
    p = (async () => {
      const url = new URL(
        `../template/rro/${apkFile}?v=${TEMPLATE_RRO_VER}`,
        import.meta.url
      );
      const res = await fetch(url);
      if (!res.ok) throw new Error(`缺少模板旁包 ${apkFile}`);
      const buf = await res.arrayBuffer();
      return JSZip.loadAsync(buf);
    })();
    zipCache.set(apkFile, p);
  }
  return p;
}

/** 懒加载导入旁包 zip（若字节引用变了自动失效重解） */
async function loadImportedZip(apkFile, importedRro) {
  if (!apkFile || !importedRro || !importedRro.has(apkFile)) return null;
  const bytes = importedRro.get(apkFile);
  const hit = importedZipCache.get(apkFile);
  if (hit && hit.bytes === bytes) return hit.promise;
  // 清理该 APK 旧的 imp 缩略图缓存
  const prefix = `imp:${apkFile}::`;
  for (const [k, url] of thumbUrlCache.entries()) {
    if (k.startsWith(prefix)) {
      try {
        URL.revokeObjectURL(url);
      } catch {
        /* ignore */
      }
      thumbUrlCache.delete(k);
    }
  }
  const promise = JSZip.loadAsync(bytes).catch(() => null);
  importedZipCache.set(apkFile, { bytes, promise });
  return promise;
}

/** 清空导入 APK 缓存（重新开始 / 清草稿时调用） */
export function clearImportedRroCache() {
  importedZipCache.clear();
  for (const [k, url] of thumbUrlCache.entries()) {
    if (k.startsWith("imp:")) {
      try {
        URL.revokeObjectURL(url);
      } catch {
        /* ignore */
      }
      thumbUrlCache.delete(k);
    }
  }
}

/** 从经典 template/rro 抽出单张 drawable 字节 */
export async function loadTemplateDrawable(apkFile, path) {
  if (!apkFile || !path) return null;
  try {
    const zip = await loadTemplateZip(apkFile);
    const entry = zip.file(path);
    if (!entry) return null;
    return new Uint8Array(await entry.async("uint8array"));
  } catch {
    return null;
  }
}

/**
 * 归一化 RRO drawable 路径（剥离 -notnight / -night 与尾部 -vN），用于兼容旧版单套 .xtz 旁包。
 * 例如 res/drawable-en-notnight-mdpi-v8/a.png → drawable-en-mdpi::a.png
 * @param {string} path
 */
function normalizeDrawableCompatKey(path) {
  const clean = String(path || "").replace(/\\/g, "/");
  const parts = clean.split("/");
  if (parts.length < 3 || parts[0] !== "res") return "";
  const folder = parts[1]
    .replace(/-(notnight|night)(?=-|$)/g, "")
    .replace(/-v\d+$/g, "");
  const file = parts.slice(2).join("/");
  return `${folder}::${file}`;
}

/**
 * 在导入 RRO zip 中按精确路径查找；若未命中（如旧版无 -notnight/-night 旁包或 -v4/-v8 差异），
 * 回退匹配剥离日夜与 API 版本限定符后的同目录同名资源。
 * @param {import('jszip')} zip
 * @param {string} path
 */
export function findZipEntryCompat(zip, path) {
  if (!zip || !path) return null;
  const exact = zip.file(path);
  if (exact) return exact;
  const targetKey = normalizeDrawableCompatKey(path);
  if (!targetKey) return null;
  let unqualHit = null;
  let otherModeHit = null;
  for (const name of Object.keys(zip.files)) {
    const entry = zip.files[name];
    if (!entry || entry.dir) continue;
    if (normalizeDrawableCompatKey(name) !== targetKey) continue;
    if (!/-(notnight|night)(?=-|\/)/.test(name)) {
      unqualHit = entry;
      break;
    }
    if (!otherModeHit) otherModeHit = entry;
  }
  return unqualHit || otherModeHit || null;
}

/** 从导入旁包抽出单张 drawable 字节（兼容旧版无日夜限定符旁包） */
export async function loadImportedDrawable(apkFile, path, importedRro) {
  if (!apkFile || !path || !importedRro || !importedRro.has(apkFile)) return null;
  try {
    const zip = await loadImportedZip(apkFile, importedRro);
    if (!zip) return null;
    const entry = findZipEntryCompat(zip, path);
    if (!entry) return null;
    return new Uint8Array(await entry.async("uint8array"));
  } catch {
    return null;
  }
}

/**
 * 字节 → object URL。
 * @param {Uint8Array} bytes
 * @param {string} [mime]
 */
export function bytesToObjectUrl(bytes, mime) {
  if (!bytes || !bytes.length) return "";
  return URL.createObjectURL(
    new Blob([bytes], { type: mime || sniffImageMime(bytes) })
  );
}

/** 经典模板缩略图 URL */
export async function resolveTemplateThumbUrl(apkFile, path) {
  const key = `tpl:${apkFile}::${path}`;
  const hit = thumbUrlCache.get(key);
  if (hit) return hit;
  const bytes = await loadTemplateDrawable(apkFile, path);
  if (!bytes) return "";
  const url = bytesToObjectUrl(bytes);
  thumbUrlCache.set(key, url);
  return url;
}

/** 同步取已缓存的模板缩略图 */
export function peekTemplateThumbUrl(apkFile, path) {
  return thumbUrlCache.get(`tpl:${apkFile}::${path}`) || "";
}

/** 导入旁包缩略图 URL（若无则回落模板） */
export async function resolveImportedThumbUrl(apkFile, path, importedRro) {
  if (!importedRro || !importedRro.has(apkFile)) return "";
  const key = `imp:${apkFile}::${path}`;
  const hit = thumbUrlCache.get(key);
  if (hit) return hit;
  const bytes = await loadImportedDrawable(apkFile, path, importedRro);
  if (!bytes) return "";
  const url = bytesToObjectUrl(bytes);
  thumbUrlCache.set(key, url);
  return url;
}

/** 同步取已缓存的导入缩略图 */
export function peekImportedThumbUrl(apkFile, path) {
  return thumbUrlCache.get(`imp:${apkFile}::${path}`) || "";
}

/**
 * 解析当前生效的资源 URL：userRro > importedRro > template/rro。
 * 供 Pro 列表与模拟器实时合成共用。
 */
export async function resolveEffectiveAssetUrl(apkFile, path, userRro, importedRro) {
  const rroKey = rroOverrideKey(apkFile, path);
  if (rroKey && userRro && userRro.has(rroKey)) {
    let url = peekUserThumbUrl(rroKey);
    if (!url) url = setUserThumbUrl(rroKey, userRro.get(rroKey));
    return { url, source: "user" };
  }
  if (importedRro && importedRro.has(apkFile)) {
    const imp = await resolveImportedThumbUrl(apkFile, path, importedRro);
    if (imp) return { url: imp, source: "imported" };
  }
  const tpl = await resolveTemplateThumbUrl(apkFile, path);
  return { url: tpl, source: "template" };
}

/** 同步尝试读取当前生效 URL（已缓存则立刻返回，避免闪烁） */
export function peekEffectiveAssetUrl(apkFile, path, userRro, importedRro) {
  const rroKey = rroOverrideKey(apkFile, path);
  if (rroKey && userRro && userRro.has(rroKey)) {
    let url = peekUserThumbUrl(rroKey);
    if (!url) url = setUserThumbUrl(rroKey, userRro.get(rroKey));
    return { url, source: "user" };
  }
  if (importedRro && importedRro.has(apkFile)) {
    const imp = peekImportedThumbUrl(apkFile, path);
    if (imp) return { url: imp, source: "imported" };
  }
  const tpl = peekTemplateThumbUrl(apkFile, path);
  return { url: tpl, source: tpl ? "template" : "" };
}

/** 用户替换图缩略图；同 key 再次写入会 revoke 旧 URL */
export function setUserThumbUrl(rroKey, bytes) {
  const key = `user:${rroKey}`;
  const prev = thumbUrlCache.get(key);
  if (prev) {
    try {
      URL.revokeObjectURL(prev);
    } catch {
      /* ignore */
    }
  }
  const url = bytesToObjectUrl(bytes);
  if (url) thumbUrlCache.set(key, url);
  else thumbUrlCache.delete(key);
  return url;
}

/** @param {string} rroKey */
export function peekUserThumbUrl(rroKey) {
  return thumbUrlCache.get(`user:${rroKey}`) || "";
}

/** 恢复经典时丢掉用户缩略图缓存 */
export function clearUserThumbUrl(rroKey) {
  const key = `user:${rroKey}`;
  const prev = thumbUrlCache.get(key);
  if (!prev) return;
  try {
    URL.revokeObjectURL(prev);
  } catch {
    /* ignore */
  }
  thumbUrlCache.delete(key);
}

/** @param {Uint8Array} u8 */
function sniffImageMime(u8) {
  if (u8.length >= 8 && u8[0] === 0x89 && u8[1] === 0x50) return "image/png";
  if (u8.length >= 3 && u8[0] === 0xff && u8[1] === 0xd8) return "image/jpeg";
  if (u8.length >= 12 && u8[0] === 0x52 && u8[1] === 0x49 && u8[8] === 0x57) {
    return "image/webp";
  }
  return "image/png";
}
