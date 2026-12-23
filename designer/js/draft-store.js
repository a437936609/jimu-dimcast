/**
 * 主题设计器本机草稿：localStorage 为主，超配额时降级只存元数据。
 * 键：theme-designer:draft:v1
 */

const KEY = "theme-designer:draft:v1";
/** MP4 走 IndexedDB，避免 localStorage 2MB 上限导致刷新后只剩海报静帧 */
const IDB_NAME = "theme-designer-draft-v1";
const IDB_STORE = "bin";
const IDB_VIDEO_KEY = "wallpaperVideo";
const IDB_NIGHT_VIDEO_KEY = "wallpaperNightVideo";
const IDB_IMPORTED_RRO_KEY = "importedRro";
const IDB_DIM_ASSETS_KEY = "dimAssets";
const IDB_STANDALONE_DIM_ASSETS_KEY = "standaloneDimAssets";
const KEY_STANDALONE_DIM = "theme-designer:standalone-dim:v1";

function openDraftIdb() {
  return new Promise((resolve, reject) => {
    const req = indexedDB.open(IDB_NAME, 1);
    req.onupgradeneeded = () => {
      const db = req.result;
      if (!db.objectStoreNames.contains(IDB_STORE)) {
        db.createObjectStore(IDB_STORE);
      }
    };
    req.onsuccess = () => resolve(req.result);
    req.onerror = () => reject(req.error || new Error("idb open failed"));
  });
}

/**
 * 持久化视频壁纸到 IndexedDB；传 null/空则删除。
 * @param {ArrayBuffer|Uint8Array|null|undefined} bytes
 */
export async function saveDraftVideo(bytes) {
  const db = await openDraftIdb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    const store = tx.objectStore(IDB_STORE);
    if (!bytes || (bytes.byteLength !== undefined && bytes.byteLength === 0)) {
      store.delete(IDB_VIDEO_KEY);
    } else {
      const u8 =
        bytes instanceof ArrayBuffer ? new Uint8Array(bytes) : new Uint8Array(bytes);
      store.put(u8.slice().buffer, IDB_VIDEO_KEY);
    }
    tx.oncomplete = () => {
      db.close();
      resolve();
    };
    tx.onerror = () => {
      db.close();
      reject(tx.error || new Error("idb write failed"));
    };
  });
}

/** @returns {Promise<ArrayBuffer|null>} */
export async function loadDraftVideo() {
  try {
    const db = await openDraftIdb();
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(IDB_STORE, "readonly");
      const req = tx.objectStore(IDB_STORE).get(IDB_VIDEO_KEY);
      req.onsuccess = () => {
        db.close();
        const v = req.result;
        if (!v) {
          resolve(null);
          return;
        }
        if (v instanceof ArrayBuffer) resolve(v);
        else if (v instanceof Uint8Array) {
          resolve(
            v.buffer.slice(v.byteOffset, v.byteOffset + v.byteLength)
          );
        } else resolve(null);
      };
      req.onerror = () => {
        db.close();
        reject(req.error || new Error("idb read failed"));
      };
    });
  } catch {
    return null;
  }
}

export async function clearDraftVideo() {
  try {
    await saveDraftVideo(null);
  } catch {
    /* ignore */
  }
}

export async function saveDraftNightVideo(bytes) {
  const db = await openDraftIdb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    const store = tx.objectStore(IDB_STORE);
    if (!bytes || (bytes.byteLength !== undefined && bytes.byteLength === 0)) {
      store.delete(IDB_NIGHT_VIDEO_KEY);
    } else {
      const u8 = new Uint8Array(bytes);
      store.put(u8.slice().buffer, IDB_NIGHT_VIDEO_KEY);
    }
    tx.oncomplete = () => { db.close(); resolve(); };
    tx.onerror = () => { db.close(); reject(tx.error || new Error("idb write night video failed")); };
  });
}

export async function loadDraftNightVideo() {
  try {
    const db = await openDraftIdb();
    return await new Promise((resolve, reject) => {
      const tx = db.transaction(IDB_STORE, "readonly");
      const req = tx.objectStore(IDB_STORE).get(IDB_NIGHT_VIDEO_KEY);
      req.onsuccess = () => {
        db.close();
        const v = req.result;
        if (!v) return resolve(null);
        if (v instanceof ArrayBuffer) resolve(v);
        else if (v instanceof Uint8Array) resolve(v.buffer.slice(v.byteOffset, v.byteOffset + v.byteLength));
        else resolve(null);
      };
      req.onerror = () => { db.close(); reject(req.error || new Error("idb read night video failed")); };
    });
  } catch {
    return null;
  }
}

export async function clearDraftNightVideo() {
  try { await saveDraftNightVideo(null); } catch { /* ignore */ }
}

/**
 * 持久化导入的 RRO 旁包 Map<file, Uint8Array> 到 IndexedDB（总计约 15–25MB，localStorage 装不下）。
 * @param {Map<string, Uint8Array>|null|undefined} map
 */
export async function saveDraftImportedRro(map) {
  const db = await openDraftIdb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    const store = tx.objectStore(IDB_STORE);
    if (!map || !map.size) {
      store.delete(IDB_IMPORTED_RRO_KEY);
    } else {
      const entries = [];
      for (const [file, bytes] of map.entries()) {
        if (!bytes || !bytes.byteLength) continue;
        const u8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
        entries.push({ file, buf: u8.slice().buffer });
      }
      store.put(entries, IDB_IMPORTED_RRO_KEY);
    }
    tx.oncomplete = () => {
      db.close();
      resolve();
    };
    tx.onerror = () => {
      db.close();
      reject(tx.error || new Error("idb write importedRro failed"));
    };
  });
}

/** @returns {Promise<Map<string, Uint8Array>>} */
export async function loadDraftImportedRro() {
  const out = new Map();
  try {
    const db = await openDraftIdb();
    return await new Promise((resolve) => {
      const tx = db.transaction(IDB_STORE, "readonly");
      const req = tx.objectStore(IDB_STORE).get(IDB_IMPORTED_RRO_KEY);
      req.onsuccess = () => {
        db.close();
        const list = req.result;
        if (Array.isArray(list)) {
          for (const item of list) {
            if (item && item.file && item.buf) {
              out.set(item.file, new Uint8Array(item.buf));
            }
          }
        }
        resolve(out);
      };
      req.onerror = () => {
        db.close();
        resolve(out);
      };
    });
  } catch {
    return out;
  }
}

export async function clearDraftImportedRro() {
  try {
    await saveDraftImportedRro(null);
  } catch {
    /* ignore */
  }
}

/** 持久化步骤 6 仪表 DIM 二进制素材（底图/贴图/字体/驻车 MP4）至 IndexedDB。 */
export async function saveDraftDimAssets(map) {
  const db = await openDraftIdb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    const store = tx.objectStore(IDB_STORE);
    if (!map || !map.size) {
      store.delete(IDB_DIM_ASSETS_KEY);
    } else {
      const entries = [];
      for (const [rel, bytes] of map.entries()) {
        if (!bytes || !bytes.byteLength) continue;
        const u8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
        entries.push({ rel, buf: u8.slice().buffer });
      }
      store.put(entries, IDB_DIM_ASSETS_KEY);
    }
    tx.oncomplete = () => {
      db.close();
      resolve();
    };
    tx.onerror = () => {
      db.close();
      reject(tx.error || new Error("idb write dimAssets failed"));
    };
  });
}

/** @returns {Promise<Map<string, Uint8Array>>} */
export async function loadDraftDimAssets() {
  const out = new Map();
  try {
    const db = await openDraftIdb();
    return await new Promise((resolve) => {
      const tx = db.transaction(IDB_STORE, "readonly");
      const req = tx.objectStore(IDB_STORE).get(IDB_DIM_ASSETS_KEY);
      req.onsuccess = () => {
        db.close();
        const list = req.result;
        if (Array.isArray(list)) {
          for (const item of list) {
            if (item && item.rel && item.buf) {
              out.set(item.rel, new Uint8Array(item.buf));
            }
          }
        }
        resolve(out);
      };
      req.onerror = () => {
        db.close();
        resolve(out);
      };
    });
  } catch {
    return out;
  }
}

export async function clearDraftDimAssets() {
  try {
    await saveDraftDimAssets(null);
  } catch {
    /* ignore */
  }
}

function u8ToB64(u8) {
  let s = "";
  const chunk = 0x8000;
  for (let i = 0; i < u8.length; i += chunk) {
    s += String.fromCharCode.apply(null, u8.subarray(i, i + chunk));
  }
  return btoa(s);
}

function b64ToU8(b64) {
  const bin = atob(b64);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
}

function mapToObj(map) {
  /** @type {Record<string,string>} */
  const o = {};
  if (!map) return o;
  for (const [k, v] of map.entries()) {
    if (v instanceof Uint8Array) o[k] = u8ToB64(v);
  }
  return o;
}

function objToMap(obj) {
  const m = new Map();
  if (!obj) return m;
  for (const [k, v] of Object.entries(obj)) {
    try {
      m.set(k, b64ToU8(v));
    } catch {
      /* skip bad */
    }
  }
  return m;
}

/**
 * @param {object} draft 可 JSON 序列化的草稿（图已转 base64）
 */
export function saveDraft(draft) {
  try {
    const payload = JSON.stringify({ ...draft, savedAt: Date.now() });
    localStorage.setItem(KEY, payload);
    return { ok: true };
  } catch (e) {
    // 配额不足：去掉大图再试
    try {
      const slim = {
        ...draft,
        userNotnight: {},
        userNight: {},
        userRro: {},
        dockPanelOverridesNotnight: {},
        dockPanelOverridesNight: {},
        wallpaperB64: null,
        wallpaperVideoB64: null,
        wallpaperNightB64: null,
        wallpaperNightVideoB64: null,
        iconsSlim: true,
        savedAt: Date.now(),
      };
      localStorage.setItem(KEY, JSON.stringify(slim));
      return { ok: true, slim: true };
    } catch (e2) {
      return { ok: false, error: String(e2 && e2.message ? e2.message : e2) };
    }
  }
}

export function loadDraft() {
  try {
    const raw = localStorage.getItem(KEY);
    if (!raw) return null;
    return JSON.parse(raw);
  } catch {
    return null;
  }
}

export function clearDraft() {
  try {
    localStorage.removeItem(KEY);
  } catch {
    /* ignore */
  }
  clearDraftVideo();
  clearDraftNightVideo();
  clearDraftImportedRro();
  clearDraftDimAssets();
}

/** 独立 DIM 仪表草稿持久化 */
export async function saveStandaloneDimDraft(draftDim, assetsMap) {
  try {
    if (!draftDim) {
      localStorage.removeItem(KEY_STANDALONE_DIM);
    } else {
      localStorage.setItem(KEY_STANDALONE_DIM, JSON.stringify(draftDim));
    }
  } catch (e) {
    console.warn("saveStandaloneDimDraft localStorage failed:", e);
  }
  if (!assetsMap || !(assetsMap instanceof Map) || assetsMap.size === 0) {
    await clearStandaloneDimAssets();
  } else {
    await saveStandaloneDimAssets(assetsMap);
  }
}

export async function loadStandaloneDimDraft() {
  let draft = null;
  try {
    const raw = localStorage.getItem(KEY_STANDALONE_DIM);
    if (raw) draft = JSON.parse(raw);
  } catch {
    draft = null;
  }
  const assets = await loadStandaloneDimAssets();
  return { draft, assets };
}

export async function clearStandaloneDimDraft() {
  try {
    localStorage.removeItem(KEY_STANDALONE_DIM);
  } catch {}
  await clearStandaloneDimAssets();
}

async function saveStandaloneDimAssets(assetsMap) {
  const db = await openDraftIdb();
  return new Promise((resolve, reject) => {
    const tx = db.transaction(IDB_STORE, "readwrite");
    const store = tx.objectStore(IDB_STORE);
    const obj = {};
    for (const [rel, bytes] of assetsMap.entries()) {
      if (!rel || !bytes) continue;
      const u8 = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
      obj[rel] = u8.slice().buffer;
    }
    store.put(obj, IDB_STANDALONE_DIM_ASSETS_KEY);
    tx.oncomplete = () => { db.close(); resolve(); };
    tx.onerror = () => { db.close(); reject(tx.error); };
  });
}

async function loadStandaloneDimAssets() {
  try {
    const db = await openDraftIdb();
    return new Promise((resolve) => {
      const tx = db.transaction(IDB_STORE, "readonly");
      const store = tx.objectStore(IDB_STORE);
      const req = store.get(IDB_STANDALONE_DIM_ASSETS_KEY);
      req.onsuccess = () => {
        db.close();
        const obj = req.result;
        if (!obj || typeof obj !== "object") return resolve(new Map());
        const map = new Map();
        for (const [rel, buf] of Object.entries(obj)) {
          if (buf && buf instanceof ArrayBuffer) map.set(rel, new Uint8Array(buf));
        }
        resolve(map);
      };
      req.onerror = () => { db.close(); resolve(new Map()); };
    });
  } catch {
    return new Map();
  }
}

async function clearStandaloneDimAssets() {
  try {
    const db = await openDraftIdb();
    return new Promise((resolve) => {
      const tx = db.transaction(IDB_STORE, "readwrite");
      tx.objectStore(IDB_STORE).delete(IDB_STANDALONE_DIM_ASSETS_KEY);
      tx.oncomplete = () => { db.close(); resolve(); };
      tx.onerror = () => { db.close(); resolve(); };
    });
  } catch {}
}

export function hasDraft() {
  return !!loadDraft();
}

/**
 * 从运行时 state 打成可存草稿（调用方传入纯对象字段）。
 */
export function serializeMaps({
  userNotnight,
  userNight,
  userRro,
  wallpaperBytes,
  wallpaperNightBytes,
  wallpaperVideoBytes,
  wallpaperNightVideoBytes,
}) {
  const encodeSmallVideo = (bytes) => {
    if (!bytes) return null;
    const u8 = bytes instanceof ArrayBuffer ? new Uint8Array(bytes) : bytes;
    return u8.length > 0 && u8.length <= 512 * 1024 ? u8ToB64(u8) : null;
  };
  const encodeBuf = (bytes) => {
    if (!bytes) return null;
    return bytes instanceof ArrayBuffer ? u8ToB64(new Uint8Array(bytes)) : u8ToB64(bytes);
  };
  return {
    userNotnight: mapToObj(userNotnight),
    userNight: mapToObj(userNight),
    userRro: mapToObj(userRro),
    wallpaperB64: encodeBuf(wallpaperBytes),
    wallpaperNightB64: encodeBuf(wallpaperNightBytes),
    wallpaperVideoB64: encodeSmallVideo(wallpaperVideoBytes),
    wallpaperNightVideoB64: encodeSmallVideo(wallpaperNightVideoBytes),
    wallpaperVideoInIdb: !!(wallpaperVideoBytes && (wallpaperVideoBytes.byteLength || wallpaperVideoBytes.length)),
    wallpaperNightVideoInIdb: !!(wallpaperNightVideoBytes && (wallpaperNightVideoBytes.byteLength || wallpaperNightVideoBytes.length)),
  };
}

export function deserializeMaps(draft) {
  const decodeBuf = (b64) => {
    if (!b64) return null;
    const u8 = b64ToU8(b64);
    return u8.buffer.slice(u8.byteOffset, u8.byteOffset + u8.byteLength);
  };
  return {
    userNotnight: objToMap(draft.userNotnight),
    userNight: objToMap(draft.userNight),
    userRro: objToMap(draft.userRro),
    wallpaperBytes: decodeBuf(draft.wallpaperB64),
    wallpaperNightBytes: decodeBuf(draft.wallpaperNightB64),
    wallpaperVideoBytes: decodeBuf(draft.wallpaperVideoB64),
    wallpaperNightVideoBytes: decodeBuf(draft.wallpaperNightVideoB64),
  };
}
