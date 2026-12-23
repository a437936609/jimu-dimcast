/**
 * L1 主题包导出：浏览器内组装 description / wallpaper / preview / icons* / dock。
 * 壁纸 / icons* 未传则不写（装车保持车机默认，勿误打经典底模）。
 * 状态名 *Notnight/*Night 对应 xtz 文件 icons / icons_light（非 UI 白天字面）。
 * 车机桌面：白天读 icons_light、夜晚读 icons（Launcher is_night）；导出文件名不变。
 * nobackground 随图标改动透传。
 * Dock：`dock/{notnight|night}/{apps|chrome|ac}/*.png`（给 systemui.plugin）。
 */
import JSZip from "../vendor/jszip.esm.js";

const ICON_PREFIX = "res/drawable-xhdpi/";
export const PROVIDER_PREFIX = "积木主题设计器";

/**
 * 生成写入 description.xml `<providerName>` 的作者信息。
 * 填写作者名时输出「积木主题设计器-作者名」，留空则回落为「积木主题设计器」。
 * @param {string} [author]
 * @returns {string}
 */
export function formatProviderName(author) {
  const raw = String(author || "").trim();
  if (!raw || raw === PROVIDER_PREFIX) return PROVIDER_PREFIX;
  const prefix = `${PROVIDER_PREFIX}-`;
  const clean = raw.startsWith(prefix) ? raw.slice(prefix.length).trim() : raw;
  return clean ? `${prefix}${clean}` : PROVIDER_PREFIX;
}

/**
 * @param {object} opts
 * @param {string} opts.title
 * @param {string} [opts.author]
 * @param {string} opts.introduce
 * @param {ArrayBuffer} [opts.wallpaperBytes] 白天壁纸海报 JPEG；缺省不写 wallpaper/
 * @param {ArrayBuffer} [opts.wallpaperVideoBytes] 白天可选 MP4；与海报同打进 wallpaper/
 * @param {ArrayBuffer} [opts.wallpaperNightBytes] 夜晚壁纸海报；缺省不写 night 文件（装车回落白天）
 * @param {ArrayBuffer} [opts.wallpaperNightVideoBytes] 夜晚可选 MP4
 * @param {ArrayBuffer[]} opts.previewBytesList 车机列表封面；导出前应由模拟器截图刷新，勿只带经典模板
 * @param {Map<string, Uint8Array>} [opts.notnightIcons] fileName → png；缺省不写 icons
 * @param {Map<string, Uint8Array>} [opts.nightIcons] 缺省不写 icons_light
 * @param {ArrayBuffer} [opts.nobackgroundZipBytes] 原样透传
 * @param {Array<{file:string, bytes:Uint8Array}>} [opts.rroApks]
 * @param {object} [opts.infoJson]
 * @param {Map<string, Uint8Array>|Record<string, Uint8Array>} [opts.dockFiles]
 *        相对 dock/ 的路径 → png，如 notnight/apps/com.ecarx.settings.png
 * @param {Map<string, Uint8Array>|Record<string, Uint8Array>} [opts.dimFiles]
 *        可选开放式仪表 DIM 主题文件（dim-theme.json / assets/*），写入 dim/
 */
export async function buildXtzBlob(opts) {
  const root = new JSZip();
  const providerName = formatProviderName(opts.author);
  const description =
    `<?xml version="1.0" encoding="UTF-8"?>` +
    `<XUI-Theme>` +
    `<title>${escapeXml(opts.title || "自定义主题")}</title>` +
    `<providerName>${escapeXml(providerName)}</providerName>` +
    `<introduce>${escapeXml(opts.introduce || opts.title || "")}</introduce>` +
    `<price>0</price>` +
    `<version>1</version>` +
    `<uiVersion>1</uiVersion>` +
    `</XUI-Theme>`;
  root.file("description.xml", description);

  if (opts.wallpaperBytes) {
    root.file("wallpaper/default_wallpaper.jpg", opts.wallpaperBytes);
  }
  // 视频壁纸：与海报同目录；车机 WallpaperService 读此路径
  if (opts.wallpaperVideoBytes) {
    root.file("wallpaper/default_wallpaper.mp4", opts.wallpaperVideoBytes);
  }
  // 夜晚壁纸（积木扩展）；缺省不写 → 车机回落白天套
  if (opts.wallpaperNightBytes) {
    root.file("wallpaper/default_wallpaper_night.jpg", opts.wallpaperNightBytes);
  }
  if (opts.wallpaperNightVideoBytes) {
    root.file(
      "wallpaper/default_wallpaper_night.mp4",
      opts.wallpaperNightVideoBytes
    );
  }
  // 经典底模预览多为 png；导出按传入扩展名，默认 png
  const previewNames = opts.previewNames || [];
  (opts.previewBytesList || []).forEach((buf, i) => {
    const name =
      previewNames[i] ||
      `preview/preview${i + 1}.png`;
    root.file(name, buf);
  });

  // 未改图标则不写 icons*：装车保持车机默认，而非打进经典整包
  if (opts.notnightIcons) {
    root.file("icons", await packIconZip(opts.notnightIcons));
  }
  if (opts.nightIcons) {
    root.file("icons_light", await packIconZip(opts.nightIcons));
  }
  if (opts.nobackgroundZipBytes) {
    root.file("icons_nobackground", opts.nobackgroundZipBytes);
  }

  // Dock 主题树：直接落文件，apply 后位于 /data/system/theme/dock/
  const dockFiles = opts.dockFiles;
  if (dockFiles) {
    const entries =
      dockFiles instanceof Map ? dockFiles.entries() : Object.entries(dockFiles);
    for (const [rel, bytes] of entries) {
      if (!rel || !bytes) continue;
      const path = String(rel).replace(/^\/+/, "").replace(/\\/g, "/");
      root.file(path.startsWith("dock/") ? path : `dock/${path}`, bytes);
    }
  }

  // 可选 DIM 开放仪表主题：写入 dim/ 子目录，不影响 18 个原厂 RRO
  const dimFiles = opts.dimFiles;
  if (dimFiles) {
    const entries =
      dimFiles instanceof Map ? dimFiles.entries() : Object.entries(dimFiles);
    for (const [rel, bytes] of entries) {
      if (!rel || !bytes) continue;
      const clean = String(rel).replace(/^\/+/, "").replace(/\\/g, "/");
      if (clean.includes("..")) continue;
      root.file(clean.startsWith("dim/") ? clean : `dim/${clean}`, bytes);
    }
  }

  if (opts.rroApks && opts.rroApks.length) {
    for (const item of opts.rroApks) {
      root.file(item.file, item.bytes);
    }
  }
  if (opts.infoJson) {
    root.file(
      ".info.json",
      JSON.stringify(opts.infoJson, null, 0) + "\n"
    );
  }

  return root.generateAsync({
    type: "blob",
    compression: "DEFLATE",
    compressionOptions: { level: 6 },
  });
}

/** @param {Map<string, Uint8Array>} iconMap */
async function packIconZip(iconMap) {
  const z = new JSZip();
  for (const [file, bytes] of iconMap.entries()) {
    const name = file.includes("/") ? file : ICON_PREFIX + file;
    z.file(name, bytes);
  }
  return z.generateAsync({
    type: "uint8array",
    compression: "DEFLATE",
    compressionOptions: { level: 6 },
  });
}

function escapeXml(s) {
  return String(s)
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

/**
 * 从模板 icons zip 读出默认 PNG Map。
 * @param {ArrayBuffer} zipBuf
 * @returns {Promise<Map<string, Uint8Array>>}
 */
export async function loadIconMapFromZip(zipBuf) {
  const z = await JSZip.loadAsync(zipBuf);
  const map = new Map();
  const tasks = [];
  z.forEach((path, file) => {
    if (file.dir || !path.toLowerCase().endsWith(".png")) return;
    const base = path.replace(/\\/g, "/").split("/").pop();
    tasks.push(
      file.async("uint8array").then((u8) => {
        map.set(base, u8);
      })
    );
  });
  await Promise.all(tasks);
  return map;
}

/** MD5（写 .info.json）；小文件够用。 */
export async function md5Hex(u8) {
  // 优先 SubtleCrypto 不可用 MD5；用纯 JS 实现
  return md5(u8);
}

function md5(u8) {
  // 最小 MD5（RFC 1321），避免再拉依赖
  function cmn(q, a, b, x, s, t) {
    a = (a + q + x + t) | 0;
    return (((a << s) | (a >>> (32 - s))) + b) | 0;
  }
  function ff(a, b, c, d, x, s, t) {
    return cmn((b & c) | (~b & d), a, b, x, s, t);
  }
  function gg(a, b, c, d, x, s, t) {
    return cmn((b & d) | (c & ~d), a, b, x, s, t);
  }
  function hh(a, b, c, d, x, s, t) {
    return cmn(b ^ c ^ d, a, b, x, s, t);
  }
  function ii(a, b, c, d, x, s, t) {
    return cmn(c ^ (b | ~d), a, b, x, s, t);
  }
  function blks(n) {
    const out = [];
    for (let i = 0; i < 16; i++) {
      out[i] =
        n[i * 4] |
        (n[i * 4 + 1] << 8) |
        (n[i * 4 + 2] << 16) |
        (n[i * 4 + 3] << 24);
    }
    return out;
  }
  // 归一化：ArrayBuffer / TypedArray 视图都按 byteLength 算
  const src =
    u8 instanceof Uint8Array
      ? u8
      : u8 instanceof ArrayBuffer
        ? new Uint8Array(u8)
        : ArrayBuffer.isView(u8)
          ? new Uint8Array(u8.buffer, u8.byteOffset, u8.byteLength)
          : new Uint8Array(0);
  // 填充后字节数 = ceil((len+9)/64)*64；旧式 ((len+8)>>>6<<4)+16 会远小于 APK 体积 → set 越界
  const n = ((((src.byteLength + 8) >>> 6) + 1) << 6) >>> 0;
  const bytes = new Uint8Array(n);
  bytes.set(src);
  bytes[src.byteLength] = 0x80;
  const bits = src.byteLength * 8;
  bytes[bytes.length - 8] = bits & 0xff;
  bytes[bytes.length - 7] = (bits >>> 8) & 0xff;
  bytes[bytes.length - 6] = (bits >>> 16) & 0xff;
  bytes[bytes.length - 5] = (bits >>> 24) & 0xff;

  let a0 = 1732584193;
  let b0 = -271733879;
  let c0 = -1732584194;
  let d0 = 271733878;
  for (let i = 0; i < bytes.length; i += 64) {
    const x = blks(bytes.subarray(i, i + 64));
    let a = a0;
    let b = b0;
    let c = c0;
    let d = d0;
    a = ff(a, b, c, d, x[0], 7, -680876936);
    d = ff(d, a, b, c, x[1], 12, -389564586);
    c = ff(c, d, a, b, x[2], 17, 606105819);
    b = ff(b, c, d, a, x[3], 22, -1044525330);
    a = ff(a, b, c, d, x[4], 7, -176418897);
    d = ff(d, a, b, c, x[5], 12, 1200080426);
    c = ff(c, d, a, b, x[6], 17, -1473231341);
    b = ff(b, c, d, a, x[7], 22, -45705983);
    a = ff(a, b, c, d, x[8], 7, 1770035416);
    d = ff(d, a, b, c, x[9], 12, -1958414417);
    c = ff(c, d, a, b, x[10], 17, -42063);
    b = ff(b, c, d, a, x[11], 22, -1990404162);
    a = ff(a, b, c, d, x[12], 7, 1804603682);
    d = ff(d, a, b, c, x[13], 12, -40341101);
    c = ff(c, d, a, b, x[14], 17, -1502002290);
    b = ff(b, c, d, a, x[15], 22, 1236535329);
    a = gg(a, b, c, d, x[1], 5, -165796510);
    d = gg(d, a, b, c, x[6], 9, -1069501632);
    c = gg(c, d, a, b, x[11], 14, 643717713);
    b = gg(b, c, d, a, x[0], 20, -373897302);
    a = gg(a, b, c, d, x[5], 5, -701558691);
    d = gg(d, a, b, c, x[10], 9, 38016083);
    c = gg(c, d, a, b, x[15], 14, -660478335);
    b = gg(b, c, d, a, x[4], 20, -405537848);
    a = gg(a, b, c, d, x[9], 5, 568446438);
    d = gg(d, a, b, c, x[14], 9, -1019803690);
    c = gg(c, d, a, b, x[3], 14, -187363961);
    b = gg(b, c, d, a, x[8], 20, 1163531501);
    a = gg(a, b, c, d, x[13], 5, -1444681467);
    d = gg(d, a, b, c, x[2], 9, -51403784);
    c = gg(c, d, a, b, x[7], 14, 1735328473);
    b = gg(b, c, d, a, x[12], 20, -1926607734);
    a = hh(a, b, c, d, x[5], 4, -378558);
    d = hh(d, a, b, c, x[8], 11, -2022574463);
    c = hh(c, d, a, b, x[11], 16, 1839030562);
    b = hh(b, c, d, a, x[14], 23, -35309556);
    a = hh(a, b, c, d, x[1], 4, -1530992060);
    d = hh(d, a, b, c, x[4], 11, 1272893353);
    c = hh(c, d, a, b, x[7], 16, -155497632);
    b = hh(b, c, d, a, x[10], 23, -1094730640);
    a = hh(a, b, c, d, x[13], 4, 681279174);
    d = hh(d, a, b, c, x[0], 11, -358537222);
    c = hh(c, d, a, b, x[3], 16, -722521979);
    b = hh(b, c, d, a, x[6], 23, 76029189);
    a = hh(a, b, c, d, x[9], 4, -640364487);
    d = hh(d, a, b, c, x[12], 11, -421815835);
    c = hh(c, d, a, b, x[15], 16, 530742520);
    b = hh(b, c, d, a, x[2], 23, -995338651);
    a = ii(a, b, c, d, x[0], 6, -198630844);
    d = ii(d, a, b, c, x[7], 10, 1126891415);
    c = ii(c, d, a, b, x[14], 15, -1416354905);
    b = ii(b, c, d, a, x[5], 21, -57434055);
    a = ii(a, b, c, d, x[12], 6, 1700485571);
    d = ii(d, a, b, c, x[3], 10, -1894986606);
    c = ii(c, d, a, b, x[10], 15, -1051523);
    b = ii(b, c, d, a, x[1], 21, -2054922799);
    a = ii(a, b, c, d, x[8], 6, 1873313359);
    d = ii(d, a, b, c, x[15], 10, -30611744);
    c = ii(c, d, a, b, x[6], 15, -1560198380);
    b = ii(b, c, d, a, x[13], 21, 1309151649);
    a = ii(a, b, c, d, x[4], 6, -145523070);
    d = ii(d, a, b, c, x[11], 10, -1120210379);
    c = ii(c, d, a, b, x[2], 15, 718787259);
    b = ii(b, c, d, a, x[9], 21, -343485551);
    a0 = (a0 + a) | 0;
    b0 = (b0 + b) | 0;
    c0 = (c0 + c) | 0;
    d0 = (d0 + d) | 0;
  }
  function hex(n) {
    let s = "";
    for (let j = 0; j < 4; j++) {
      s += ((n >> (j * 8)) & 0xff).toString(16).padStart(2, "0");
    }
    return s;
  }
  return hex(a0) + hex(b0) + hex(c0) + hex(d0);
}
