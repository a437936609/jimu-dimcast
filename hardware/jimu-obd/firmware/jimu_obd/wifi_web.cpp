#include "wifi_web.h"
#include "app_config.h"
#include "can_manager.h"
#include "ble_service.h"
#include "ota_manager.h"
#include "hw_io.h"
#include "version.h"
#include "mini_json.h"
#include "web_ui_gz.h"

#include <WiFi.h>
#include <WebServer.h>
#include <DNSServer.h>
#include <ESPmDNS.h>
#include <LittleFS.h>
#include <esp_wifi.h>
#include <vector>

static WebServer s_srv(80);
static DNSServer s_dns;
static bool s_srvStarted = false;
static bool s_dnsStarted = false;
static bool s_mdnsStarted = false;

static WifiBackendMode s_mode = WifiBackendMode::OFF;
static bool s_staFallbackAp = true;
static uint32_t s_staStartMs = 0;
static uint32_t s_lastActivityMs = 0;
static char s_activeSsid[33] = {0};
static char s_apAuthModeStr[24] = "WPA2_PSK";
static bool s_pendingApReload = false;
static uint32_t s_pendingApReloadAtMs = 0;

// Cached LittleFS usage (avoids full 7.5MB metadata walk on every /api/status poll!)
static size_t s_cachedFsTotal = 0;
static size_t s_cachedFsUsed = 0;
static uint32_t s_cachedFsAtMs = 0;
static uint32_t s_cachedFsGen = 0;

static void getFsUsageCached(size_t& totalOut, size_t& usedOut, bool force) {
  uint32_t now = millis();
  uint32_t gen = canGetFsMutationGen();
  if (force || s_cachedFsTotal == 0 || gen != s_cachedFsGen || (now - s_cachedFsAtMs >= 10000)) {
    s_cachedFsTotal = LittleFS.totalBytes();
    s_cachedFsUsed = LittleFS.usedBytes();
    s_cachedFsAtMs = now;
    s_cachedFsGen = gen;
  }
  totalOut = s_cachedFsTotal;
  usedOut = s_cachedFsUsed;
}

// Streaming HTTP OTA upload state + HTTP PIN brute-force guard
static bool s_httpOtaOk = false;
static bool s_httpOtaZlib = false;
static size_t s_httpOtaPayloadSize = 0;
static size_t s_httpOtaPayloadRecv = 0;
static String s_httpOtaErr;
static uint8_t s_httpAuthFails = 0;
static uint32_t s_httpAuthLockUntilMs = 0;

static const char* modeToStr(WifiBackendMode m) {
  switch (m) {
    case WifiBackendMode::OFF:            return "OFF";
    case WifiBackendMode::AP:             return "AP";
    case WifiBackendMode::STA_CONNECTING: return "STA_CONNECTING";
    case WifiBackendMode::STA:            return "STA";
    case WifiBackendMode::APSTA:          return "APSTA";
    default:                              return "OFF";
  }
}

static String getActiveIp() {
  if (s_mode == WifiBackendMode::STA && WiFi.status() == WL_CONNECTED) {
    return WiFi.localIP().toString();
  }
  if (s_mode == WifiBackendMode::APSTA) {
    if (WiFi.status() == WL_CONNECTED) return WiFi.localIP().toString();
    return WiFi.softAPIP().toString();
  }
  if (s_mode == WifiBackendMode::AP) {
    return WiFi.softAPIP().toString();
  }
  return "";
}

static uint32_t getRemainingTtlSec() {
  if (s_mode == WifiBackendMode::OFF) return 0;
  if (g_rt.rescueMode) return 9999;
  uint32_t elapsedSec = (millis() - s_lastActivityMs) / 1000UL;
  if (elapsedSec >= g_cfg.wifiIdleTimeoutSec) return 0;
  return g_cfg.wifiIdleTimeoutSec - elapsedSec;
}

static void sendJson(int code, const String& body) {
  s_srv.sendHeader("Cache-Control", "no-store");
  s_srv.sendHeader("Access-Control-Allow-Origin", "*");
  s_srv.send(code, "application/json; charset=utf-8", body);
}

static void sendOk(const String& extraJson = "") {
  if (extraJson.length() > 0) {
    sendJson(200, "{\"ok\":true," + extraJson + "}");
  } else {
    sendJson(200, "{\"ok\":true}");
  }
}

static void sendErr(int code, const String& msg) {
  sendJson(code, "{\"ok\":false,\"error\":\"" + jsonEscape(msg) + "\"}");
}

static bool checkHttpPinLocked(String& errOut) {
  uint32_t now = millis();
  if ((int32_t)(s_httpAuthLockUntilMs - now) > 0) {
    errOut = "PIN locked for " + String((s_httpAuthLockUntilMs - now) / 1000UL + 1) + "s";
    return true;
  }
  return false;
}

static bool verifyHttpPinWithGuard(const String& pin, String& errOut) {
  if (checkHttpPinLocked(errOut)) return false;
  if (configVerifyPin(pin)) {
    s_httpAuthFails = 0;
    return true;
  }
  s_httpAuthFails++;
  if (s_httpAuthFails >= 5) {
    s_httpAuthFails = 0;
    s_httpAuthLockUntilMs = millis() + 30000;
    errOut = "Too many invalid PIN attempts -> locked 30s";
    logf("W", "HTTP", "%s", errOut.c_str());
  } else {
    errOut = "Invalid PIN";
  }
  return false;
}

static bool requireAuth() {
  s_lastActivityMs = millis();
  String pin = s_srv.header("X-Pin");
  if (pin.length() == 0 && s_srv.hasArg("pin")) {
    pin = s_srv.arg("pin");
  }
  String err;
  if (verifyHttpPinWithGuard(pin, err)) return true;
  sendErr(401, err);
  return false;
}

static bool isSafeFilePath(const String& name, String& normalizedOut) {
  String n = name;
  n.trim();
  if (!n.startsWith("/")) n = "/" + n;
  if (n.indexOf("..") >= 0 || n.length() < 2 || n.length() > 60) return false;
  normalizedOut = n;
  return true;
}

// -------- HTTP Route Handlers --------
static void handleRoot() {
  s_lastActivityMs = millis();
  s_srv.sendHeader("Content-Encoding", "gzip");
  s_srv.sendHeader("Cache-Control", "no-cache");
  s_srv.send_P(200, "text/html; charset=utf-8", (const char*)WEB_UI_GZ, WEB_UI_GZ_LEN);
}

static void handleCaptiveRedirect() {
  s_lastActivityMs = millis();
  if (!g_cfg.captivePortalEnabled) {
    s_srv.send(404, "text/plain", "Not Found");
    return;
  }
  s_srv.sendHeader("Location", "http://192.168.4.1/", true);
  s_srv.send(302, "text/plain", "");
}

static void handlePing() {
  s_lastActivityMs = millis();
  String j = "{\"ok\":true,\"device\":\"" + jsonEscape(g_cfg.apSsid) +
             "\",\"macSuffix\":\"" + jsonEscape(configGetMacSuffixLower()) +
             "\",\"version\":\"" + String(JIMU_FW_VERSION) +
             "\",\"versionCode\":" + String(JIMU_FW_VERSION_CODE) +
             ",\"rescue\":" + String(g_rt.rescueMode ? "true" : "false") + "}";
  sendJson(200, j);
}

static void handleAuthVerify() {
  s_lastActivityMs = millis();
  String pin;
  if (!jsonGetString(s_srv.arg("plain"), "pin", pin)) {
    pin = s_srv.header("X-Pin");
  }
  String err;
  if (verifyHttpPinWithGuard(pin, err)) {
    sendOk("\"authed\":true");
  } else {
    sendErr(401, err);
  }
}

static void handleStatus() {
  if (!requireAuth()) return;
  CanStats cs = canGetStats();
  BleStats bs = bleGetStats();
  size_t fsTotal = 0;
  size_t fsUsed  = 0;
  getFsUsageCached(fsTotal, fsUsed, false);

  uint32_t wrRemSec = 0;
  if (g_rt.canWriteUnlocked && (int32_t)(g_rt.canWriteUnlockUntilMs - millis()) > 0) {
    wrRemSec = (g_rt.canWriteUnlockUntilMs - millis()) / 1000UL;
  }

  String s;
  s.reserve(1600);
  s = "{";
  s += "\"ok\":true,";
  s += "\"uptimeSec\":" + String(millis() / 1000UL) + ",";
  s += "\"version\":\"" + String(JIMU_FW_VERSION) + "\",";
  s += "\"versionCode\":" + String(JIMU_FW_VERSION_CODE) + ",";
  s += "\"build\":\"" + String(JIMU_FW_BUILD_DATE) + "\",";
  s += "\"rescueMode\":" + String(g_rt.rescueMode ? "true" : "false") + ",";
  s += "\"bootFailCount\":" + String((int)g_rt.bootFailCount) + ",";
  s += "\"resetReason\":\"" + String(hwGetResetReasonStr()) + "\",";
  s += "\"coredump\":\"" + jsonEscape(hwGetCoredumpSummary()) + "\",";
  s += "\"heapFree\":" + String(ESP.getFreeHeap()) + ",";
  s += "\"psramTotal\":" + String(ESP.getPsramSize()) + ",";
  s += "\"psramFree\":" + String(ESP.getFreePsram()) + ",";
  s += "\"fsTotal\":" + String(fsTotal) + ",";
  s += "\"fsUsed\":" + String(fsUsed) + ",";
  s += "\"wifi\":" + wifiGetStatusJson() + ",";
  s += "\"ota\":" + otaGetStatusJson() + ",";
  s += "\"ble\":{\"ready\":" + String(bs.ready ? "true" : "false") +
       ",\"connected\":" + String(bs.connected ? "true" : "false") +
       ",\"authed\":" + String(bs.authenticated ? "true" : "false") +
       ",\"rssi\":" + String((int)bs.peerRssi) + "},";
  s += "\"features\":{\"bleCanSniff\":" + String(g_rt.bleCanSniffActive ? "true" : "false") +
       ",\"bleRssiDetect\":" + String(g_rt.bleRssiDetectActive ? "true" : "false") +
       ",\"bleTelemetry\":" + String(g_rt.bleTelemetryActive ? "true" : "false") +
       ",\"canWriteAllowedConfig\":" + String(g_cfg.canWriteAllowedConfig ? "true" : "false") +
       ",\"canWriteUnlocked\":" + String(g_rt.canWriteUnlocked ? "true" : "false") +
       ",\"writeUnlockRemSec\":" + String(wrRemSec) +
       ",\"obdPollEnabled\":" + String(g_cfg.obdPollEnabled ? "true" : "false") + "},";
  s += "\"can\":{\"ready\":" + String(cs.driverReady ? "true" : "false") +
       ",\"mode\":\"" + String(cs.normalMode ? "NORMAL" : "LISTEN_ONLY") + "\"" +
       ",\"bitrate\":" + String(cs.bitrate) +
       ",\"rxTotal\":" + String((unsigned long)cs.rxTotal) +
       ",\"txTotal\":" + String((unsigned long)cs.txTotal) +
       ",\"rxRate\":" + String(cs.rxRatePerSec) +
       ",\"rxDropped\":" + String(cs.rxDropped) +
       ",\"busErr\":" + String(cs.busErrCount) +
       ",\"tec\":" + String(cs.tec) +
       ",\"rec\":" + String(cs.rec) +
       ",\"uniqueIds\":" + String(cs.uniqueIds) +
       ",\"capturing\":" + String(cs.capturing ? "true" : "false") +
       ",\"captureFrames\":" + String(cs.captureFrames) +
       ",\"captureFile\":\"" + jsonEscape(cs.captureFile) + "\"" +
       ",\"ringCap\":" + String(cs.ringCapacity) +
       ",\"ringUsed\":" + String(cs.ringUsed) +
       ",\"blackbox\":" + canGetBlackboxJobJson() + "},";
  s += "\"telemetry\":" + canGetTelemetryJson();
  s += "}";
  sendJson(200, s);
}

static void handleGetConfig() {
  if (!requireAuth()) return;
  sendJson(200, "{\"ok\":true,\"config\":" + configToPublicJson() + "}");
}

static void handlePostConfig() {
  if (!requireAuth()) return;
  uint32_t oldBps = g_cfg.canBitrate;
  bool apChanged = false;
  String err;
  if (!configApplyJsonPatch(s_srv.arg("plain"), err, &apChanged)) {
    sendErr(400, err);
    return;
  }
  if (g_cfg.canBitrate != oldBps) {
    if (!canReconfigureBitrate(g_cfg.canBitrate, err)) {
      sendErr(500, "Config saved, CAN bitrate switch failed: " + err);
      return;
    }
  }
  sendOk("\"needApReload\":" + String(apChanged ? "true" : "false") +
         ",\"config\":" + configToPublicJson());
}

static void handleGetRules() {
  if (!requireAuth()) return;
  sendJson(200, rulesGetRawJson());
}

static void handlePostRules() {
  if (!requireAuth()) return;
  String err;
  if (!rulesSaveRawJson(s_srv.arg("plain"), err)) {
    sendErr(400, err);
    return;
  }
  sendOk("\"rules\":" + rulesGetRawJson());
}

static void handleFeatures() {
  if (!requireAuth()) return;
  String body = s_srv.arg("plain");
  bool bv = false;
  String err;

  if (jsonGetBool(body, "bleCanSniff", bv))   g_rt.bleCanSniffActive = bv;
  if (jsonGetBool(body, "bleRssiDetect", bv)) g_rt.bleRssiDetectActive = bv;
  if (jsonGetBool(body, "bleTelemetry", bv))  g_rt.bleTelemetryActive = bv;
  if (jsonGetBool(body, "obdPollEnabled", bv)) {
    g_cfg.obdPollEnabled = bv;
    configSave();
  }
  if (jsonGetBool(body, "canWriteAllowedConfig", bv)) {
    g_cfg.canWriteAllowedConfig = bv;
    configSave();
    if (!bv) canSetWriteGate(false, err);
  }
  if (jsonGetBool(body, "writeGate", bv)) {
    if (!canSetWriteGate(bv, err)) {
      sendErr(403, err);
      return;
    }
  }
  sendOk();
}

static void handleCanDelta() {
  if (!requireAuth()) return;
  if (s_srv.hasArg("reset") && s_srv.arg("reset") == "1") {
    canResetDelta();
  }
  sendJson(200, "{\"ok\":true,\"items\":" + canGetDeltaJson(128) + "}");
}

static void handleCanFrames() {
  if (!requireAuth()) return;
  uint32_t since = 0;
  if (s_srv.hasArg("since")) since = (uint32_t)strtoul(s_srv.arg("since").c_str(), nullptr, 10);
  sendJson(200, canGetRecentFramesJson(since, 60));
}

static void handleCanTx() {
  if (!requireAuth()) return;
  String body = s_srv.arg("plain");
  String idStr, dataStr;
  bool ext = false;
  if (!jsonGetString(body, "id", idStr)) {
    sendErr(400, "Missing 'id' (hex)");
    return;
  }
  jsonGetString(body, "data", dataStr);
  jsonGetBool(body, "ext", ext);

  idStr.trim();
  if (idStr.startsWith("0x") || idStr.startsWith("0X")) idStr = idStr.substring(2);
  uint32_t id = (uint32_t)strtoul(idStr.c_str(), nullptr, 16);
  if (id > 0x7FF) ext = true;

  String hex;
  for (size_t i = 0; i < dataStr.length(); i++) {
    if (isxdigit((unsigned char)dataStr[i])) hex += dataStr[i];
  }
  if (hex.length() % 2 != 0 || hex.length() > 16) {
    sendErr(400, "Invalid hex data (0..8 bytes)");
    return;
  }
  uint8_t dlc = (uint8_t)(hex.length() / 2);
  uint8_t data[8] = {0};
  for (uint8_t i = 0; i < dlc; i++) {
    char b[3] = { hex[i * 2], hex[i * 2 + 1], '\0' };
    data[i] = (uint8_t)strtoul(b, nullptr, 16);
  }

  String err;
  if (!canSendFrame(id, ext, dlc, data, "WEB", err)) {
    sendErr(403, err);
    return;
  }
  sendOk();
}

static void handleObdProbe() {
  if (!requireAuth()) return;
  String body = s_srv.arg("plain");
  int32_t pid = -1;
  String err;
  if (jsonGetInt(body, "pid", pid) && pid >= 0 && pid <= 0xFF) {
    if (!canSendObdMode01Probe((uint8_t)pid, "WEB_OBD", err)) {
      sendErr(403, err);
      return;
    }
    sendOk("\"pid\":" + String(pid));
    return;
  }
  // Probe all configured PIDs sequentially
  size_t sent = 0;
  for (size_t i = 0; i < g_rules.obdPollPidCount; i++) {
    if (!canSendObdMode01Probe(g_rules.obdPollPids[i], "WEB_OBD", err)) {
      if (sent == 0) { sendErr(403, err); return; }
      break;
    }
    sent++;
    delay(25);
  }
  sendOk("\"sent\":" + String(sent));
}

static void handleCaptureStart() {
  if (!requireAuth()) return;
  String tag = "car";
  jsonGetString(s_srv.arg("plain"), "tag", tag);
  String fileOut, err;
  if (!canStartCapture(tag, fileOut, err)) {
    sendErr(400, err);
    return;
  }
  sendOk("\"capturing\":true,\"file\":\"" + jsonEscape(fileOut) + "\",\"frames\":0");
}

static void handleCaptureStop() {
  if (!requireAuth()) return;
  String fileOut;
  uint32_t frames = 0;
  if (!canStopCapture(fileOut, frames)) {
    sendErr(400, "Not capturing");
    return;
  }
  size_t t = 0, u = 0;
  getFsUsageCached(t, u, true);
  sendOk("\"capturing\":false,\"file\":\"" + jsonEscape(fileOut) + "\",\"frames\":" + String(frames));
}

static void handleCaptureBlackbox() {
  if (!requireAuth()) return;
  String body = s_srv.arg("plain");
  int32_t sec = 60;
  String tag = "bb";
  bool syncMode = false;
  jsonGetInt(body, "seconds", sec);
  jsonGetString(body, "tag", tag);
  jsonGetBool(body, "sync", syncMode);
  if (syncMode) {
    String fileOut, err;
    uint32_t frames = 0;
    if (!canSaveBlackbox((uint32_t)sec, tag, fileOut, frames, err)) {
      sendErr(400, err);
      return;
    }
    sendOk("\"async\":false,\"file\":\"" + jsonEscape(fileOut) + "\",\"frames\":" + String(frames));
    return;
  }
  String err;
  if (!canStartBlackboxAsync((uint32_t)sec, tag, err)) {
    sendErr(400, err);
    return;
  }
  sendOk("\"async\":true,\"job\":" + canGetBlackboxJobJson());
}

static void handleCaptureBlackboxStatus() {
  if (!requireAuth()) return;
  sendJson(200, "{\"ok\":true,\"job\":" + canGetBlackboxJobJson() + "}");
}

static void handleCaptureMarker() {
  if (!requireAuth()) return;
  String label = "MARK";
  jsonGetString(s_srv.arg("plain"), "label", label);
  canAddMarker(label);
  sendOk("\"markers\":" + canGetRecentMarkersJson());
}

static void handleGetMarkers() {
  if (!requireAuth()) return;
  sendJson(200, "{\"ok\":true,\"markers\":" + canGetRecentMarkersJson() + "}");
}

static void handleListFiles() {
  if (!requireAuth()) return;
  size_t fsTotal = 0, fsUsed = 0;
  getFsUsageCached(fsTotal, fsUsed, true);
  String s = "{\"ok\":true,\"fsTotal\":" + String(fsTotal) +
             ",\"fsUsed\":" + String(fsUsed) + ",\"files\":[";
  File root = LittleFS.open("/");
  bool first = true;
  if (root) {
    File f = root.openNextFile();
    while (f) {
      if (!f.isDirectory()) {
        if (!first) s += ",";
        first = false;
        String nm = String(f.name());
        if (!nm.startsWith("/")) nm = "/" + nm;
        s += "{\"name\":\"" + jsonEscape(nm) + "\",\"size\":" + String((unsigned long)f.size()) + "}";
      }
      f = root.openNextFile();
    }
    root.close();
  }
  s += "]}";
  sendJson(200, s);
}

static void handleDownloadFile() {
  if (!requireAuth()) return;
  String path;
  if (!s_srv.hasArg("name") || !isSafeFilePath(s_srv.arg("name"), path)) {
    sendErr(400, "Invalid file name");
    return;
  }
  if (!LittleFS.exists(path)) {
    sendErr(404, "File not found");
    return;
  }
  File f = LittleFS.open(path, FILE_READ);
  if (!f) { sendErr(500, "Failed to open file"); return; }

  String baseName = path.substring(1);
  s_srv.sendHeader("Content-Disposition", "attachment; filename=\"" + baseName + "\"");
  const char* mime = path.endsWith(".csv") ? "text/csv" :
                     (path.endsWith(".json") ? "application/json" : "text/plain");
  s_srv.streamFile(f, mime);
  f.close();
}

static void handleDeleteFile() {
  if (!requireAuth()) return;
  CanStats cs = canGetStats();
  String activeCap = cs.capturing ? String(cs.captureFile) : "";

  String body = s_srv.arg("plain");
  bool allCaps = false;
  if (jsonGetBool(body, "allCaptures", allCaps) && allCaps) {
    // Collect names first & close root iterator BEFORE removing files (LittleFS safety!)
    std::vector<String> toDelete;
    File root = LittleFS.open("/");
    if (root) {
      File f = root.openNextFile();
      while (f) {
        String nm = String(f.name());
        if (!nm.startsWith("/")) nm = "/" + nm;
        bool isDir = f.isDirectory();
        f.close();
        if (!isDir && (nm.startsWith("/cap_") || nm.startsWith("/bb_")) && nm != activeCap) {
          toDelete.push_back(nm);
        }
        f = root.openNextFile();
      }
      root.close();
    }
    int removed = 0;
    for (const String& nm : toDelete) {
      if (LittleFS.remove(nm)) removed++;
    }
    size_t t = 0, u = 0;
    getFsUsageCached(t, u, true);
    sendOk("\"removed\":" + String(removed));
    return;
  }

  String name, path;
  if (!jsonGetString(body, "name", name) || !isSafeFilePath(name, path)) {
    sendErr(400, "Invalid file name");
    return;
  }
  if (path == "/rules.json") {
    sendErr(403, "Cannot delete /rules.json");
    return;
  }
  if (activeCap.length() > 0 && path == activeCap) {
    sendErr(409, "Cannot delete active capture file; stop capture first");
    return;
  }
  if (!LittleFS.remove(path)) {
    sendErr(404, "Delete failed");
    return;
  }
  size_t t = 0, u = 0;
  getFsUsageCached(t, u, true);
  sendOk();
}

static void handleLogs() {
  if (!requireAuth()) return;
  if (s_srv.hasArg("clear") && s_srv.arg("clear") == "1") {
    logClear();
  }
  s_srv.sendHeader("Cache-Control", "no-store");
  s_srv.send(200, "text/plain; charset=utf-8", logGetRecentText(20480));
}

static void handleOtaStatus() {
  if (!requireAuth()) return;
  sendJson(200, otaGetStatusJson());
}

static void handleOtaUploadChunk() {
  s_lastActivityMs = millis();
  HTTPUpload& up = s_srv.upload();

  if (up.status == UPLOAD_FILE_START) {
    s_httpOtaOk = false;
    s_httpOtaErr = "";

    String pin = s_srv.header("X-Pin");
    if (pin.length() == 0 && s_srv.hasArg("pin")) pin = s_srv.arg("pin");
    if (!verifyHttpPinWithGuard(pin, s_httpOtaErr)) {
      return;
    }

    bleAbortParkedOtaIfAny();

    String sha = s_srv.header("X-Sha256");
    if (sha.length() == 0 && s_srv.hasArg("sha256")) sha = s_srv.arg("sha256");
    size_t declaredSize = 0;
    if (s_srv.hasArg("size")) declaredSize = (size_t)strtoul(s_srv.arg("size").c_str(), nullptr, 10);

    bool isZlib = s_srv.hasArg("mode") && s_srv.arg("mode").equalsIgnoreCase("zlib");
    size_t rawSize = declaredSize;
    if (s_srv.hasArg("rawSize")) rawSize = (size_t)strtoul(s_srv.arg("rawSize").c_str(), nullptr, 10);

    s_httpOtaZlib = isZlib;
    s_httpOtaPayloadSize = declaredSize;
    s_httpOtaPayloadRecv = 0;
    s_httpOtaOk = otaBeginEx(rawSize, sha, isZlib, isZlib ? "WIFI_ZLIB" : "WIFI_UPLOAD", s_httpOtaErr);
  } else if (up.status == UPLOAD_FILE_WRITE) {
    if (s_httpOtaOk && up.currentSize > 0) {
      s_httpOtaPayloadRecv += up.currentSize;
      bool ok = s_httpOtaZlib
          ? otaWriteZlibChunk(up.buf, up.currentSize,
                              (s_httpOtaPayloadSize > 0 && s_httpOtaPayloadRecv >= s_httpOtaPayloadSize),
                              s_httpOtaErr)
          : otaWriteChunk(up.buf, up.currentSize, s_httpOtaErr);
      if (!ok) {
        s_httpOtaOk = false;
      }
    }
  } else if (up.status == UPLOAD_FILE_END) {
    if (s_httpOtaOk) {
      if (!otaFinish(true, s_httpOtaErr)) {
        s_httpOtaOk = false;
      }
    }
  } else if (up.status == UPLOAD_FILE_ABORTED) {
    s_httpOtaOk = false;
    s_httpOtaErr = "Upload aborted";
    otaAbort("HTTP upload aborted");
  }
}

static void handleOtaUploadDone() {
  if (s_httpOtaOk) {
    sendOk("\"ota\":" + otaGetStatusJson());
  } else {
    sendErr(400, s_httpOtaErr.length() ? s_httpOtaErr : "OTA upload failed");
  }
}

static void handleOtaUrl() {
  if (!requireAuth()) return;
  bleAbortParkedOtaIfAny();
  String body = s_srv.arg("plain");
  String url, sha;
  if (!jsonGetString(body, "url", url) || url.length() == 0) {
    url = String(g_cfg.otaManifestUrl);
  }
  jsonGetString(body, "sha256", sha);
  if (url.length() == 0) {
    sendErr(400, "Missing OTA URL");
    return;
  }
  String err;
  if (!otaStartUrlPull(url, sha, err)) {
    sendErr(400, err);
    return;
  }
  sendOk("\"status\":\"downloading\"");
}

static void handleOtaCheckStart() {
  if (!requireAuth()) return;
  String url;
  if (!jsonGetString(s_srv.arg("plain"), "url", url) || url.length() == 0) {
    url = String(g_cfg.otaManifestUrl);
  }
  if (url.length() == 0) url = String(DEFAULT_OTA_MANIFEST_URL);
  String err;
  if (!otaStartRemoteCheck(url, err)) {
    sendErr(400, err);
    return;
  }
  sendOk("\"checking\":true");
}

static void handleOtaCheckStatus() {
  if (!requireAuth()) return;
  sendJson(200, otaGetRemoteCheckJson());
}

static void handleOtaAbort() {
  if (!requireAuth()) return;
  bleAbortParkedOtaIfAny();
  otaAbort("Aborted via Web API");
  sendOk("\"ota\":" + otaGetStatusJson());
}

static void handleOtaConfirm() {
  if (!requireAuth()) return;
  if (otaConfirmRunningImage()) sendOk("\"ota\":" + otaGetStatusJson());
  else sendErr(500, "Confirm failed");
}

static void handleOtaRollback() {
  if (!requireAuth()) return;
  String err;
  if (otaRollbackAndReboot(err)) sendOk("\"rebooting\":true");
  else sendErr(400, err);
}

static void handleOtaFactory() {
  if (!requireAuth()) return;
  String body = s_srv.arg("plain");
  bool resetCfg = false;
  jsonGetBool(body, "resetConfig", resetCfg);
  String err;
  if (otaRestoreFactoryAndReboot(resetCfg, true, err)) {
    sendOk("\"rebooting\":true,\"factory\":true");
  } else {
    sendErr(400, err);
  }
}

static void handleSystemFactoryReset() {
  if (!requireAuth()) return;
  String err;
  canSetWriteGate(false, err);
  configFactoryReset(false);
  sendOk("\"config\":" + configToPublicJson());
}

static void handleWifiControl() {
  if (!requireAuth()) return;
  String body = s_srv.arg("plain");
  bool extend = false;
  if (jsonGetBool(body, "extend", extend) && extend) {
    wifiExtendIdleTimer();
    sendOk("\"wifi\":" + wifiGetStatusJson());
    return;
  }
  bool reloadAp = false;
  if (jsonGetBool(body, "reloadAp", reloadAp) && reloadAp) {
    s_pendingApReload = true;
    s_pendingApReloadAtMs = millis() + 250;
    sendOk("\"reloadingAp\":true");
    return;
  }
  String mode, err;
  if (!jsonGetString(body, "mode", mode)) {
    sendErr(400, "Missing mode (OFF/AP/STA/APSTA)");
    return;
  }
  if (mode.equalsIgnoreCase("OFF")) {
    sendOk("\"wifi\":{\"mode\":\"OFF\"}");
    delay(150);
    wifiStop();
    return;
  } else if (mode.equalsIgnoreCase("AP")) {
    wifiStartAp(false, err);
  } else if (mode.equalsIgnoreCase("STA")) {
    wifiStartSta(true, err);
  } else if (mode.equalsIgnoreCase("APSTA")) {
    wifiStartApSta(err);
  } else {
    sendErr(400, "Unknown mode");
    return;
  }
  sendOk("\"wifi\":" + wifiGetStatusJson());
}

static void handleSystemReboot() {
  if (!requireAuth()) return;
  sendOk("\"rebooting\":true");
  otaScheduleReboot(500);
}

static void registerRoutesOnce() {
  static bool registered = false;
  if (registered) return;
  registered = true;

  const char* headerKeys[] = { "X-Pin", "X-Sha256" };
  s_srv.collectHeaders(headerKeys, 2);

  s_srv.on("/", HTTP_GET, handleRoot);
  s_srv.on("/generate_204", HTTP_GET, handleCaptiveRedirect);
  s_srv.on("/hotspot-detect.html", HTTP_GET, handleCaptiveRedirect);
  s_srv.on("/connecttest.txt", HTTP_GET, handleCaptiveRedirect);
  s_srv.on("/api/ping", HTTP_GET, handlePing);
  s_srv.on("/api/auth/verify", HTTP_POST, handleAuthVerify);
  s_srv.on("/api/status", HTTP_GET, handleStatus);
  s_srv.on("/api/config", HTTP_GET, handleGetConfig);
  s_srv.on("/api/config", HTTP_POST, handlePostConfig);
  s_srv.on("/api/rules", HTTP_GET, handleGetRules);
  s_srv.on("/api/rules", HTTP_POST, handlePostRules);
  s_srv.on("/api/features", HTTP_POST, handleFeatures);
  s_srv.on("/api/can/delta", HTTP_GET, handleCanDelta);
  s_srv.on("/api/can/frames", HTTP_GET, handleCanFrames);
  s_srv.on("/api/can/tx", HTTP_POST, handleCanTx);
  s_srv.on("/api/can/obd-probe", HTTP_POST, handleObdProbe);
  s_srv.on("/api/capture/start", HTTP_POST, handleCaptureStart);
  s_srv.on("/api/capture/stop", HTTP_POST, handleCaptureStop);
  s_srv.on("/api/capture/blackbox", HTTP_POST, handleCaptureBlackbox);
  s_srv.on("/api/capture/blackbox/status", HTTP_GET, handleCaptureBlackboxStatus);
  s_srv.on("/api/capture/marker", HTTP_POST, handleCaptureMarker);
  s_srv.on("/api/capture/markers", HTTP_GET, handleGetMarkers);
  s_srv.on("/api/files", HTTP_GET, handleListFiles);
  s_srv.on("/api/files/download", HTTP_GET, handleDownloadFile);
  s_srv.on("/api/files/delete", HTTP_POST, handleDeleteFile);
  s_srv.on("/api/logs", HTTP_GET, handleLogs);
  s_srv.on("/api/ota/status", HTTP_GET, handleOtaStatus);
  s_srv.on("/api/ota/check", HTTP_POST, handleOtaCheckStart);
  s_srv.on("/api/ota/check", HTTP_GET, handleOtaCheckStatus);
  s_srv.on("/api/ota/upload", HTTP_POST, handleOtaUploadDone, handleOtaUploadChunk);
  s_srv.on("/api/ota/url", HTTP_POST, handleOtaUrl);
  s_srv.on("/api/ota/abort", HTTP_POST, handleOtaAbort);
  s_srv.on("/api/ota/confirm", HTTP_POST, handleOtaConfirm);
  s_srv.on("/api/ota/rollback", HTTP_POST, handleOtaRollback);
  s_srv.on("/api/ota/factory", HTTP_POST, handleOtaFactory);
  s_srv.on("/api/wifi/control", HTTP_POST, handleWifiControl);
  s_srv.on("/api/system/factory-reset", HTTP_POST, handleSystemFactoryReset);
  s_srv.on("/api/system/reboot", HTTP_POST, handleSystemReboot);

  s_srv.onNotFound([]() {
    if (g_cfg.captivePortalEnabled && (s_mode == WifiBackendMode::AP || s_mode == WifiBackendMode::APSTA)) {
      handleCaptiveRedirect();
    } else {
      sendErr(404, "Not found");
    }
  });
}

static const char* authModeName(wifi_auth_mode_t m) {
  switch (m) {
    case WIFI_AUTH_OPEN:            return "OPEN";
    case WIFI_AUTH_WPA_PSK:         return "WPA_PSK";
    case WIFI_AUTH_WPA2_PSK:        return "WPA2_PSK";
    case WIFI_AUTH_WPA_WPA2_PSK:    return "WPA_WPA2_PSK";
    case WIFI_AUTH_WPA3_PSK:        return "WPA3_PSK";
    case WIFI_AUTH_WPA2_WPA3_PSK:   return "WPA2_WPA3_PSK";
    default:                        return "OTHER";
  }
}

static bool startProtectedSoftAp(const char* ssid, const char* requestedPass) {
  String safePass = (requestedPass && strlen(requestedPass) >= 8)
      ? String(requestedPass)
      : configGetDefaultApPass();

  // Configure WPA2-PSK (CCMP) explicitly; NEVER allow an unencrypted AP
  bool ok = WiFi.softAP(ssid, safePass.c_str(), 6, 0, 4, false,
                        WIFI_AUTH_WPA2_PSK, WIFI_CIPHER_TYPE_CCMP);

  wifi_config_t actual = {};
  if (esp_wifi_get_config(WIFI_IF_AP, &actual) == ESP_OK) {
    if (actual.ap.authmode != WIFI_AUTH_WPA2_PSK || strlen((const char*)actual.ap.password) < 8) {
      logf("W", "WIFI", "SoftAP auth readback mismatch (%s) -> forcing WPA2_PSK",
           authModeName(actual.ap.authmode));
      wifi_config_t forced = actual;
      memset(forced.ap.ssid, 0, sizeof(forced.ap.ssid));
      strncpy((char*)forced.ap.ssid, ssid, sizeof(forced.ap.ssid) - 1);
      forced.ap.ssid_len = (uint8_t)strlen(ssid);
      memset(forced.ap.password, 0, sizeof(forced.ap.password));
      strncpy((char*)forced.ap.password, safePass.c_str(), sizeof(forced.ap.password) - 1);
      forced.ap.authmode = WIFI_AUTH_WPA2_PSK;
      forced.ap.pairwise_cipher = WIFI_CIPHER_TYPE_CCMP;
      forced.ap.channel = 6;
      forced.ap.max_connection = 4;
      esp_wifi_set_config(WIFI_IF_AP, &forced);
      esp_wifi_get_config(WIFI_IF_AP, &actual);
    }
    strncpy(s_apAuthModeStr, authModeName(actual.ap.authmode), sizeof(s_apAuthModeStr) - 1);
    s_apAuthModeStr[sizeof(s_apAuthModeStr) - 1] = '\0';
  } else {
    strncpy(s_apAuthModeStr, "WPA2_PSK", sizeof(s_apAuthModeStr) - 1);
  }
  return ok;
}

static void startWebStack(bool allowCaptiveDns) {
  registerRoutesOnce();
  if (!s_srvStarted) {
    s_srv.begin();
    s_srvStarted = true;
  }
  bool wantDns = allowCaptiveDns && g_cfg.captivePortalEnabled;
  if (wantDns && !s_dnsStarted) {
    s_dns.start(53, "*", WiFi.softAPIP());
    s_dnsStarted = true;
  } else if (!wantDns && s_dnsStarted) {
    s_dns.stop();
    s_dnsStarted = false;
  }
  if (!s_mdnsStarted) {
    if (MDNS.begin("jimuobd")) {
      MDNS.addService("http", "tcp", 80);
      s_mdnsStarted = true;
    }
  }
  s_lastActivityMs = millis();
}

// -------- Public API --------
void wifiWebInit() {
  WiFi.persistent(false);
  WiFi.mode(WIFI_OFF);
  s_mode = WifiBackendMode::OFF;
  logf("I", "WIFI", "Initialized in OFF state (on-demand via BLE / BOOT key)");
}

bool wifiStartAp(bool rescue, String& errOut) {
  (void)errOut;
  wifi_mode_t curMode = WiFi.getMode();
  if (curMode & WIFI_MODE_STA) WiFi.disconnect(true, false);
  if (curMode & WIFI_MODE_AP)  WiFi.softAPdisconnect(true);
  String rescuePass = configGetDefaultApPass();
  const char* ssid = rescue ? "JimuOBD-RESCUE" : g_cfg.apSsid;
  const char* pass = rescue ? rescuePass.c_str() : g_cfg.apPass;
  startProtectedSoftAp(ssid, pass);
  strncpy(s_activeSsid, ssid, sizeof(s_activeSsid) - 1);
  s_mode = WifiBackendMode::AP;
  startWebStack(true);
  logf("I", "WIFI", "AP started: SSID='%s' auth=%s passLen=%u captive=%s IP=%s (ttl=%lus)",
       ssid, s_apAuthModeStr, (unsigned)strlen(pass),
       g_cfg.captivePortalEnabled ? "ON" : "OFF",
       WiFi.softAPIP().toString().c_str(), (unsigned long)g_cfg.wifiIdleTimeoutSec);
  bleNotifyWifiStatus();
  return true;
}

bool wifiStartSta(bool fallbackAp, String& errOut) {
  if (strlen(g_cfg.staSsid) == 0) {
    errOut = "No STA Wi-Fi SSID configured -> falling back to AP";
    logf("W", "WIFI", "%s", errOut.c_str());
    return fallbackAp ? wifiStartAp(false, errOut) : false;
  }
  WiFi.softAPdisconnect(true);
  WiFi.mode(WIFI_STA);
  WiFi.begin(g_cfg.staSsid, g_cfg.staPass);
  strncpy(s_activeSsid, g_cfg.staSsid, sizeof(s_activeSsid) - 1);
  s_staFallbackAp = fallbackAp;
  s_staStartMs = millis();
  s_mode = WifiBackendMode::STA_CONNECTING;
  s_lastActivityMs = millis();
  logf("I", "WIFI", "Connecting STA SSID='%s' (fallbackAp=%s)...",
       g_cfg.staSsid, fallbackAp ? "YES" : "NO");
  bleNotifyWifiStatus();
  return true;
}

bool wifiStartApSta(String& errOut) {
  WiFi.mode(WIFI_AP_STA);
  startProtectedSoftAp(g_cfg.apSsid, g_cfg.apPass);
  if (strlen(g_cfg.staSsid) > 0) {
    WiFi.begin(g_cfg.staSsid, g_cfg.staPass);
  }
  strncpy(s_activeSsid, g_cfg.apSsid, sizeof(s_activeSsid) - 1);
  s_mode = WifiBackendMode::APSTA;
  startWebStack(true);
  logf("I", "WIFI", "AP+STA started: AP='%s' (%s, auth=%s, captive=%s), STA='%s'",
       g_cfg.apSsid, WiFi.softAPIP().toString().c_str(),
       s_apAuthModeStr, g_cfg.captivePortalEnabled ? "ON" : "OFF", g_cfg.staSsid);
  bleNotifyWifiStatus();
  (void)errOut;
  return true;
}

void wifiStop() {
  if (s_mode == WifiBackendMode::OFF) return;
  if (s_dnsStarted) { s_dns.stop(); s_dnsStarted = false; }
  if (s_mdnsStarted) { MDNS.end(); s_mdnsStarted = false; }
  if (s_srvStarted) { s_srv.stop(); s_srvStarted = false; }
  WiFi.softAPdisconnect(true);
  WiFi.disconnect(true, false);
  WiFi.mode(WIFI_OFF);
  s_mode = WifiBackendMode::OFF;
  s_activeSsid[0] = '\0';
  logf("I", "WIFI", "Wi-Fi backend stopped (low-power BLE-only mode)");
  bleNotifyWifiStatus();
}

void wifiExtendIdleTimer() {
  s_lastActivityMs = millis();
}

bool wifiIsActive() {
  return s_mode != WifiBackendMode::OFF;
}

WifiBackendMode wifiGetMode() {
  return s_mode;
}

String wifiGetStatusJson() {
  String s;
  s.reserve(1400);
  s = "{";
  s += "\"mode\":\"" + String(modeToStr(s_mode)) + "\",";
  s += "\"ssid\":\"" + jsonEscape(s_activeSsid) + "\",";
  s += "\"ip\":\"" + jsonEscape(getActiveIp()) + "\",";
  s += "\"apIp\":\"" + jsonEscape((s_mode == WifiBackendMode::AP || s_mode == WifiBackendMode::APSTA) ? WiFi.softAPIP().toString() : "") + "\",";
  s += "\"staIp\":\"" + jsonEscape((WiFi.status() == WL_CONNECTED) ? WiFi.localIP().toString() : "") + "\",";
  s += "\"staConnected\":" + String(WiFi.status() == WL_CONNECTED ? "true" : "false") + ",";
  s += "\"apAuthMode\":\"" + jsonEscape(s_apAuthModeStr) + "\",";
  s += "\"captivePortal\":" + String(g_cfg.captivePortalEnabled ? "true" : "false") + ",";
  s += "\"clients\":" + String((s_mode == WifiBackendMode::AP || s_mode == WifiBackendMode::APSTA) ? (int)WiFi.softAPgetStationNum() : 0) + ",";
  s += "\"ttl\":" + String(getRemainingTtlSec());
  s += "}";
  return s;
}

void wifiWebTick() {
  if (s_mode == WifiBackendMode::OFF) return;
  uint32_t now = millis();

  if (s_pendingApReload && (int32_t)(now - s_pendingApReloadAtMs) >= 0) {
    s_pendingApReload = false;
    String err;
    if (s_mode == WifiBackendMode::APSTA) {
      wifiStartApSta(err);
    } else if (s_mode == WifiBackendMode::AP) {
      wifiStartAp(g_rt.rescueMode, err);
    }
    return;
  }

  if (s_mode == WifiBackendMode::STA_CONNECTING) {
    if (WiFi.status() == WL_CONNECTED) {
      s_mode = WifiBackendMode::STA;
      startWebStack(false);
      logf("I", "WIFI", "STA connected! IP=%s", WiFi.localIP().toString().c_str());
      bleNotifyWifiStatus();
    } else if (now - s_staStartMs > 15000) {
      logf("W", "WIFI", "STA connect timeout (15s)");
      if (s_staFallbackAp) {
        String err;
        wifiStartAp(false, err);
      } else {
        wifiStop();
      }
    }
    return;
  }

  if (s_dnsStarted) s_dns.processNextRequest();
  if (s_srvStarted) s_srv.handleClient();

  // Auto-shutdown Wi-Fi after idle timeout (disabled during OTA or Rescue Mode)
  if (!g_rt.rescueMode && !g_rt.otaInProgress && getRemainingTtlSec() == 0) {
    logf("I", "WIFI", "Idle timeout (%lus) reached -> auto-stopping Wi-Fi",
         (unsigned long)g_cfg.wifiIdleTimeoutSec);
    wifiStop();
  }
}
