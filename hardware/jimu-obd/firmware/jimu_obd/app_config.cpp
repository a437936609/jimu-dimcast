#include "app_config.h"
#include "version.h"
#include "hw_io.h"
#include "mini_json.h"

#include <Preferences.h>
#include <LittleFS.h>
#include <esp_mac.h>

AppConfig g_cfg;
RulesConfig g_rules;
RuntimeState g_rt;

static const char* NVS_NS = "jimu_cfg";
static const char* RULES_PATH = "/rules.json";

String configGetMacSuffixLower() {
  uint8_t mac[6] = {0};
  esp_read_mac(mac, ESP_MAC_WIFI_SOFTAP);
  char buf[8];
  snprintf(buf, sizeof(buf), "%02x%02x", mac[4], mac[5]);
  return String(buf);
}

String configGetDefaultApPass() {
  String p = String(DEFAULT_AP_PASS_PREFIX) + configGetMacSuffixLower();
  if (p.length() < 8) p = String(DEFAULT_AP_PASS_FALLBACK);
  return p;
}

String configGetDefaultPin() {
  String p = String(DEFAULT_PIN_PREFIX) + configGetMacSuffixLower();
  if (p.length() < 4) p = String(DEFAULT_PIN_CODE_FALLBACK);
  return p;
}

static void getDefaultApSsid(char* out, size_t outSize) {
  uint8_t mac[6] = {0};
  esp_read_mac(mac, ESP_MAC_WIFI_SOFTAP);
  snprintf(out, outSize, "%s-%02X%02X", JIMU_DEVICE_PREFIX, mac[4], mac[5]);
}

static void setDefaultConfig() {
  memset(&g_cfg, 0, sizeof(g_cfg));
  String defPin = configGetDefaultPin();
  String defApPass = configGetDefaultApPass();
  String hash = hwSha256Hex(defPin);
  strncpy(g_cfg.pinHash, hash.c_str(), sizeof(g_cfg.pinHash) - 1);
  getDefaultApSsid(g_cfg.apSsid, sizeof(g_cfg.apSsid));
  strncpy(g_cfg.apPass, defApPass.c_str(), sizeof(g_cfg.apPass) - 1);
  g_cfg.staSsid[0] = '\0';
  g_cfg.staPass[0] = '\0';
  strncpy(g_cfg.otaManifestUrl, DEFAULT_OTA_MANIFEST_URL, sizeof(g_cfg.otaManifestUrl) - 1);

  g_cfg.wifiIdleTimeoutSec    = DEFAULT_WIFI_IDLE_SEC;
  g_cfg.canBitrate            = 500000;
  g_cfg.writeLockTimeoutSec   = DEFAULT_WRITE_LOCK_SEC;
  g_cfg.txRateLimitPerSec     = DEFAULT_TX_RATE_LIMIT;
  g_cfg.sleepSilenceSec       = 0;

  // ALL sensitive/radio/sniff/write features strictly OFF by default
  g_cfg.captivePortalEnabled  = DEFAULT_CAPTIVE_PORTAL;
  g_cfg.bleCanSniffDefault    = false;
  g_cfg.bleRssiDetectDefault  = false;
  g_cfg.bleTelemetryDefault   = false;
  g_cfg.canWriteAllowedConfig = false;
  g_cfg.obdPollEnabled        = false;

  g_cfg.rgbLedPin             = PIN_RGB_LED_DEFAULT;
  g_cfg.rgbBrightness         = 24;
  g_cfg.canRsPin              = PIN_CAN_RS_DEFAULT;
}

static void setDefaultRules() {
  memset(&g_rules, 0, sizeof(g_rules));
  g_rules.filterMode = 0;  // Accept ALL
  g_rules.filterCount = 0;
  g_rules.txWhitelistEnabled = false;
  g_rules.txWhitelistCount = 0;
  g_rules.txBlacklistCount = 0;

  // Standard OBD-II Mode 01 PIDs (RPM, Speed, Coolant, Throttle, Intake, Module Voltage)
  const uint8_t defPids[] = { 0x0C, 0x0D, 0x05, 0x11, 0x0F, 0x42 };
  g_rules.obdPollPidCount = sizeof(defPids);
  memcpy(g_rules.obdPollPids, defPids, sizeof(defPids));
  g_rules.obdPollIntervalMs = 250;
}

void configInit() {
  setDefaultConfig();
  setDefaultRules();
  memset(&g_rt, 0, sizeof(g_rt));

  Preferences prefs;
  if (prefs.begin(NVS_NS, true)) {
    String s;
    s = prefs.getString("pin_hash", "");
    if (s.length() == 64) strncpy(g_cfg.pinHash, s.c_str(), sizeof(g_cfg.pinHash) - 1);

    s = prefs.getString("ap_ssid", "");
    if (s.length() > 0) strncpy(g_cfg.apSsid, s.c_str(), sizeof(g_cfg.apSsid) - 1);

    s = prefs.getString("ap_pass", "");
    if (s.length() >= 8) strncpy(g_cfg.apPass, s.c_str(), sizeof(g_cfg.apPass) - 1);

    s = prefs.getString("sta_ssid", "");
    strncpy(g_cfg.staSsid, s.c_str(), sizeof(g_cfg.staSsid) - 1);

    s = prefs.getString("sta_pass", "");
    strncpy(g_cfg.staPass, s.c_str(), sizeof(g_cfg.staPass) - 1);

    s = prefs.getString("ota_url", "");
    if (s.length() > 0) {
      strncpy(g_cfg.otaManifestUrl, s.c_str(), sizeof(g_cfg.otaManifestUrl) - 1);
      g_cfg.otaManifestUrl[sizeof(g_cfg.otaManifestUrl) - 1] = '\0';
    }

    g_cfg.wifiIdleTimeoutSec    = prefs.getUInt("wifi_ttl", DEFAULT_WIFI_IDLE_SEC);
    g_cfg.canBitrate            = prefs.getUInt("can_bps", 500000);
    g_cfg.writeLockTimeoutSec   = prefs.getUInt("wr_ttl", DEFAULT_WRITE_LOCK_SEC);
    g_cfg.txRateLimitPerSec     = prefs.getUInt("tx_rps", DEFAULT_TX_RATE_LIMIT);
    g_cfg.sleepSilenceSec       = prefs.getUInt("slp_sec", 0);

    g_cfg.captivePortalEnabled  = prefs.getBool("cap_prt", DEFAULT_CAPTIVE_PORTAL);
    g_cfg.bleCanSniffDefault    = prefs.getBool("ble_snf", false);
    g_cfg.bleRssiDetectDefault  = prefs.getBool("ble_rss", false);
    g_cfg.bleTelemetryDefault   = prefs.getBool("ble_tel", false);
    g_cfg.canWriteAllowedConfig = prefs.getBool("can_wrc", false);
    g_cfg.obdPollEnabled        = prefs.getBool("obd_pol", false);

    g_cfg.rgbLedPin             = prefs.getChar("rgb_pin", PIN_RGB_LED_DEFAULT);
    g_cfg.rgbBrightness         = prefs.getUChar("rgb_bri", 24);
    g_cfg.canRsPin              = prefs.getChar("can_rs", PIN_CAN_RS_DEFAULT);

    prefs.end();
  }

  // Ephemeral state on boot: ALWAYS start locked in safe LISTEN_ONLY!
  g_rt.bleCanSniffActive    = g_cfg.bleCanSniffDefault;
  g_rt.bleRssiDetectActive  = g_cfg.bleRssiDetectDefault;
  g_rt.bleTelemetryActive   = g_cfg.bleTelemetryDefault;
  g_rt.canWriteUnlocked     = false;
  g_rt.canWriteUnlockUntilMs = 0;
  g_rt.otaInProgress        = false;
}

bool configSave() {
  Preferences prefs;
  if (!prefs.begin(NVS_NS, false)) return false;

  prefs.putString("pin_hash", g_cfg.pinHash);
  prefs.putString("ap_ssid", g_cfg.apSsid);
  prefs.putString("ap_pass", g_cfg.apPass);
  prefs.putString("sta_ssid", g_cfg.staSsid);
  prefs.putString("sta_pass", g_cfg.staPass);
  prefs.putString("ota_url", g_cfg.otaManifestUrl);

  prefs.putUInt("wifi_ttl", g_cfg.wifiIdleTimeoutSec);
  prefs.putUInt("can_bps", g_cfg.canBitrate);
  prefs.putUInt("wr_ttl", g_cfg.writeLockTimeoutSec);
  prefs.putUInt("tx_rps", g_cfg.txRateLimitPerSec);
  prefs.putUInt("slp_sec", g_cfg.sleepSilenceSec);

  prefs.putBool("cap_prt", g_cfg.captivePortalEnabled);
  prefs.putBool("ble_snf", g_cfg.bleCanSniffDefault);
  prefs.putBool("ble_rss", g_cfg.bleRssiDetectDefault);
  prefs.putBool("ble_tel", g_cfg.bleTelemetryDefault);
  prefs.putBool("can_wrc", g_cfg.canWriteAllowedConfig);
  prefs.putBool("obd_pol", g_cfg.obdPollEnabled);

  prefs.putChar("rgb_pin", g_cfg.rgbLedPin);
  prefs.putUChar("rgb_bri", g_cfg.rgbBrightness);
  prefs.putChar("can_rs", g_cfg.canRsPin);

  prefs.end();
  return true;
}

bool configVerifyPin(const String& pin) {
  if (pin.length() < 4 || pin.length() > 32) return false;
  String hash = hwSha256Hex(pin);
  return hash.equalsIgnoreCase(String(g_cfg.pinHash));
}

bool configSetPin(const String& newPin) {
  if (newPin.length() < 4 || newPin.length() > 32) return false;
  String hash = hwSha256Hex(newPin);
  strncpy(g_cfg.pinHash, hash.c_str(), sizeof(g_cfg.pinHash) - 1);
  g_cfg.pinHash[64] = '\0';
  return configSave();
}

uint8_t configIncrementBootFailCount() {
  Preferences prefs;
  uint8_t cnt = 0;
  if (prefs.begin(NVS_NS, false)) {
    cnt = prefs.getUChar("boot_cnt", 0);
    if (cnt < 250) cnt++;
    prefs.putUChar("boot_cnt", cnt);
    prefs.end();
  }
  g_rt.bootFailCount = cnt;
  return cnt;
}

void configResetBootFailCount() {
  Preferences prefs;
  if (prefs.begin(NVS_NS, false)) {
    prefs.putUChar("boot_cnt", 0);
    prefs.end();
  }
  g_rt.bootFailCount = 0;
}

uint32_t configNextCaptureSeq() {
  Preferences prefs;
  uint32_t seq = 1;
  if (prefs.begin(NVS_NS, false)) {
    seq = prefs.getUInt("cap_seq", 0) + 1;
    prefs.putUInt("cap_seq", seq);
    prefs.end();
  }
  return seq;
}

void configSetForceRescueFlag(bool enabled) {
  Preferences prefs;
  if (prefs.begin(NVS_NS, false)) {
    prefs.putBool("frc_rsc", enabled);
    prefs.end();
  }
}

bool configConsumeForceRescueFlag() {
  Preferences prefs;
  bool flag = false;
  if (prefs.begin(NVS_NS, false)) {
    flag = prefs.getBool("frc_rsc", false);
    if (flag) prefs.putBool("frc_rsc", false);
    prefs.end();
  }
  return flag;
}

bool configFactoryReset(bool setForceRescueOnce) {
  // Preserve capture file sequence counter so existing /cap_*.csv files are never overwritten
  uint32_t keepCapSeq = 0;
  Preferences prefs;
  if (prefs.begin(NVS_NS, false)) {
    keepCapSeq = prefs.getUInt("cap_seq", 0);
    prefs.clear();
    if (keepCapSeq > 0) prefs.putUInt("cap_seq", keepCapSeq);
    if (setForceRescueOnce) prefs.putBool("frc_rsc", true);
    prefs.end();
  }

  setDefaultConfig();
  setDefaultRules();
  g_rt.bleCanSniffActive = false;
  g_rt.bleRssiDetectActive = false;
  g_rt.bleTelemetryActive = false;
  g_rt.canWriteUnlocked = false;
  g_rt.canWriteUnlockUntilMs = 0;
  g_rt.bootFailCount = 0;

  // Reset /rules.json to factory defaults (keeps user's /cap_* & /bb_* capture files intact)
  LittleFS.remove(RULES_PATH);
  rulesLoad();
  hwIoSetRgbConfig(g_cfg.rgbLedPin, g_cfg.rgbBrightness);
  bool ok = configSave();
  logf("W", "CFG", "FACTORY CONFIG RESET complete (AP=%s, AP_PASS=%s, PIN=%s, Write=OFF, Sniff=OFF)",
       g_cfg.apSsid, g_cfg.apPass, configGetDefaultPin().c_str());
  return ok;
}

static bool parseRulesJson(const String& jsonText, RulesConfig& dst, String& errOut) {
  RulesConfig tmp;
  memset(&tmp, 0, sizeof(tmp));
  tmp.obdPollIntervalMs = 250;

  int32_t iv = 0;
  if (jsonGetInt(jsonText, "filterMode", iv)) {
    if (iv < 0 || iv > 2) { errOut = "filterMode must be 0..2"; return false; }
    tmp.filterMode = (uint8_t)iv;
  }

  size_t cnt = 0;
  if (jsonGetUint32Array(jsonText, "filterIds", tmp.filterIds, MAX_FILTER_IDS, cnt)) {
    tmp.filterCount = cnt;
  }

  bool bv = false;
  if (jsonGetBool(jsonText, "txWhitelistEnabled", bv)) {
    tmp.txWhitelistEnabled = bv;
  }
  if (jsonGetUint32Array(jsonText, "txWhitelistIds", tmp.txWhitelistIds, MAX_TX_GUARD_IDS, cnt)) {
    tmp.txWhitelistCount = cnt;
  }
  if (jsonGetUint32Array(jsonText, "txBlacklistIds", tmp.txBlacklistIds, MAX_TX_GUARD_IDS, cnt)) {
    tmp.txBlacklistCount = cnt;
  }

  uint32_t pidBuf[MAX_OBD_PIDS] = {0};
  if (jsonGetUint32Array(jsonText, "obdPollPids", pidBuf, MAX_OBD_PIDS, cnt)) {
    tmp.obdPollPidCount = cnt;
    for (size_t i = 0; i < cnt; i++) tmp.obdPollPids[i] = (uint8_t)(pidBuf[i] & 0xFF);
  } else {
    const uint8_t defPids[] = { 0x0C, 0x0D, 0x05, 0x11, 0x0F, 0x42 };
    tmp.obdPollPidCount = sizeof(defPids);
    memcpy(tmp.obdPollPids, defPids, sizeof(defPids));
  }

  if (jsonGetInt(jsonText, "obdPollIntervalMs", iv)) {
    if (iv < 50) iv = 50;
    if (iv > 10000) iv = 10000;
    tmp.obdPollIntervalMs = (uint32_t)iv;
  }

  dst = tmp;
  return true;
}

static String buildRulesJsonString(const RulesConfig& r) {
  String s = "{\n";
  s += "  \"filterMode\": " + String(r.filterMode) + ",\n";
  s += "  \"filterIds\": [";
  for (size_t i = 0; i < r.filterCount; i++) {
    if (i) s += ", ";
    char buf[16];
    snprintf(buf, sizeof(buf), "\"0x%03lX\"", (unsigned long)r.filterIds[i]);
    s += buf;
  }
  s += "],\n";
  s += "  \"txWhitelistEnabled\": " + String(r.txWhitelistEnabled ? "true" : "false") + ",\n";
  s += "  \"txWhitelistIds\": [";
  for (size_t i = 0; i < r.txWhitelistCount; i++) {
    if (i) s += ", ";
    char buf[16];
    snprintf(buf, sizeof(buf), "\"0x%03lX\"", (unsigned long)r.txWhitelistIds[i]);
    s += buf;
  }
  s += "],\n";
  s += "  \"txBlacklistIds\": [";
  for (size_t i = 0; i < r.txBlacklistCount; i++) {
    if (i) s += ", ";
    char buf[16];
    snprintf(buf, sizeof(buf), "\"0x%03lX\"", (unsigned long)r.txBlacklistIds[i]);
    s += buf;
  }
  s += "],\n";
  s += "  \"obdPollPids\": [";
  for (size_t i = 0; i < r.obdPollPidCount; i++) {
    if (i) s += ", ";
    char buf[12];
    snprintf(buf, sizeof(buf), "\"0x%02X\"", r.obdPollPids[i]);
    s += buf;
  }
  s += "],\n";
  s += "  \"obdPollIntervalMs\": " + String(r.obdPollIntervalMs) + "\n";
  s += "}\n";
  return s;
}

bool rulesLoad() {
  if (!LittleFS.exists(RULES_PATH)) {
    String def = buildRulesJsonString(g_rules);
    File f = LittleFS.open(RULES_PATH, FILE_WRITE);
    if (f) {
      f.print(def);
      f.close();
    }
    return true;
  }
  File f = LittleFS.open(RULES_PATH, FILE_READ);
  if (!f) return false;
  String raw = f.readString();
  f.close();

  String err;
  if (!parseRulesJson(raw, g_rules, err)) {
    logf("W", "CFG", "Invalid rules.json (%s), keeping defaults", err.c_str());
    return false;
  }
  logf("I", "CFG", "Loaded rules.json: filterMode=%u ids=%u obdPids=%u",
       g_rules.filterMode, (unsigned)g_rules.filterCount, (unsigned)g_rules.obdPollPidCount);
  return true;
}

bool rulesSaveRawJson(const String& jsonText, String& errOut) {
  RulesConfig parsed;
  if (!parseRulesJson(jsonText, parsed, errOut)) return false;

  File f = LittleFS.open(RULES_PATH, FILE_WRITE);
  if (!f) {
    errOut = "Failed to open /rules.json for write";
    return false;
  }
  String normalized = buildRulesJsonString(parsed);
  f.print(normalized);
  f.close();
  g_rules = parsed;
  logf("I", "CFG", "Hot-reloaded rules.json (filterMode=%u, ids=%u, pids=%u)",
       g_rules.filterMode, (unsigned)g_rules.filterCount, (unsigned)g_rules.obdPollPidCount);
  return true;
}

String rulesGetRawJson() {
  return buildRulesJsonString(g_rules);
}

String configToPublicJson() {
  String s = "{";
  s += "\"macSuffix\":\"" + jsonEscape(configGetMacSuffixLower()) + "\",";
  s += "\"apSsid\":\"" + jsonEscape(g_cfg.apSsid) + "\",";
  s += "\"apPassSet\":" + String(strlen(g_cfg.apPass) >= 8 ? "true" : "false") + ",";
  s += "\"apPassDefault\":\"" + jsonEscape(configGetDefaultApPass()) + "\",";
  s += "\"pinDefault\":\"" + jsonEscape(configGetDefaultPin()) + "\",";
  s += "\"captivePortalEnabled\":" + String(g_cfg.captivePortalEnabled ? "true" : "false") + ",";
  s += "\"staSsid\":\"" + jsonEscape(g_cfg.staSsid) + "\",";
  s += "\"staPassSet\":" + String(strlen(g_cfg.staPass) > 0 ? "true" : "false") + ",";
  s += "\"otaManifestUrl\":\"" + jsonEscape(g_cfg.otaManifestUrl) + "\",";
  s += "\"wifiIdleTimeoutSec\":" + String(g_cfg.wifiIdleTimeoutSec) + ",";
  s += "\"canBitrate\":" + String(g_cfg.canBitrate) + ",";
  s += "\"writeLockTimeoutSec\":" + String(g_cfg.writeLockTimeoutSec) + ",";
  s += "\"txRateLimitPerSec\":" + String(g_cfg.txRateLimitPerSec) + ",";
  s += "\"sleepSilenceSec\":" + String(g_cfg.sleepSilenceSec) + ",";
  s += "\"bleCanSniffDefault\":" + String(g_cfg.bleCanSniffDefault ? "true" : "false") + ",";
  s += "\"bleRssiDetectDefault\":" + String(g_cfg.bleRssiDetectDefault ? "true" : "false") + ",";
  s += "\"bleTelemetryDefault\":" + String(g_cfg.bleTelemetryDefault ? "true" : "false") + ",";
  s += "\"canWriteAllowedConfig\":" + String(g_cfg.canWriteAllowedConfig ? "true" : "false") + ",";
  s += "\"obdPollEnabled\":" + String(g_cfg.obdPollEnabled ? "true" : "false") + ",";
  s += "\"rgbLedPin\":" + String((int)g_cfg.rgbLedPin) + ",";
  s += "\"rgbBrightness\":" + String((int)g_cfg.rgbBrightness) + ",";
  s += "\"canRsPin\":" + String((int)g_cfg.canRsPin);
  s += "}";
  return s;
}

bool configApplyJsonPatch(const String& jsonText, String& errOut, bool* apChangedOut) {
  String sv;
  int32_t iv = 0;
  bool bv = false;
  bool apChanged = false;

  if (jsonGetString(jsonText, "apSsid", sv) && sv.length() > 0 && sv.length() <= 32) {
    if (strcmp(g_cfg.apSsid, sv.c_str()) != 0) apChanged = true;
    strncpy(g_cfg.apSsid, sv.c_str(), sizeof(g_cfg.apSsid) - 1);
    g_cfg.apSsid[32] = '\0';
  }
  if (jsonGetBool(jsonText, "resetApPassByMac", bv) && bv) {
    String macAp = configGetDefaultApPass();
    if (strcmp(g_cfg.apPass, macAp.c_str()) != 0) apChanged = true;
    strncpy(g_cfg.apPass, macAp.c_str(), sizeof(g_cfg.apPass) - 1);
    g_cfg.apPass[64] = '\0';
  } else if (jsonGetString(jsonText, "apPass", sv) && sv.length() > 0) {
    if (sv.length() < 8 || sv.length() > 63) {
      errOut = "apPass must be 8..63 chars";
      return false;
    }
    if (strcmp(g_cfg.apPass, sv.c_str()) != 0) apChanged = true;
    strncpy(g_cfg.apPass, sv.c_str(), sizeof(g_cfg.apPass) - 1);
    g_cfg.apPass[64] = '\0';
  }
  if (jsonGetBool(jsonText, "captivePortalEnabled", bv)) {
    if (g_cfg.captivePortalEnabled != bv) apChanged = true;
    g_cfg.captivePortalEnabled = bv;
  }
  if (jsonGetString(jsonText, "staSsid", sv)) {
    strncpy(g_cfg.staSsid, sv.c_str(), sizeof(g_cfg.staSsid) - 1);
    g_cfg.staSsid[32] = '\0';
  }
  if (jsonGetString(jsonText, "staPass", sv)) {
    if (sv.length() > 0 || strlen(g_cfg.staSsid) == 0) {
      strncpy(g_cfg.staPass, sv.c_str(), sizeof(g_cfg.staPass) - 1);
      g_cfg.staPass[64] = '\0';
    }
  }
  if (jsonGetString(jsonText, "otaManifestUrl", sv)) {
    sv.trim();
    if (sv.length() == 0) sv = DEFAULT_OTA_MANIFEST_URL;
    strncpy(g_cfg.otaManifestUrl, sv.c_str(), sizeof(g_cfg.otaManifestUrl) - 1);
    g_cfg.otaManifestUrl[sizeof(g_cfg.otaManifestUrl) - 1] = '\0';
  }
  if (jsonGetBool(jsonText, "resetPinByMac", bv) && bv) {
    String h = hwSha256Hex(configGetDefaultPin());
    strncpy(g_cfg.pinHash, h.c_str(), sizeof(g_cfg.pinHash) - 1);
    g_cfg.pinHash[64] = '\0';
  } else if (jsonGetString(jsonText, "newPin", sv) && sv.length() > 0) {
    if (sv.length() < 4 || sv.length() > 32) {
      errOut = "newPin must be 4..32 chars";
      return false;
    }
    String h = hwSha256Hex(sv);
    strncpy(g_cfg.pinHash, h.c_str(), sizeof(g_cfg.pinHash) - 1);
    g_cfg.pinHash[64] = '\0';
  }

  if (jsonGetInt(jsonText, "wifiIdleTimeoutSec", iv)) {
    if (iv < 60) iv = 60;
    if (iv > 7200) iv = 7200;
    g_cfg.wifiIdleTimeoutSec = (uint32_t)iv;
  }
  if (jsonGetInt(jsonText, "canBitrate", iv)) {
    if (iv == 125000 || iv == 250000 || iv == 500000 || iv == 1000000) {
      g_cfg.canBitrate = (uint32_t)iv;
    } else {
      errOut = "canBitrate must be 125000/250000/500000/1000000";
      return false;
    }
  }
  if (jsonGetInt(jsonText, "writeLockTimeoutSec", iv)) {
    if (iv < 30) iv = 30;
    if (iv > 3600) iv = 3600;
    g_cfg.writeLockTimeoutSec = (uint32_t)iv;
  }
  if (jsonGetInt(jsonText, "txRateLimitPerSec", iv)) {
    if (iv < 1) iv = 1;
    if (iv > 200) iv = 200;
    g_cfg.txRateLimitPerSec = (uint32_t)iv;
  }
  if (jsonGetInt(jsonText, "sleepSilenceSec", iv)) {
    if (iv < 0) iv = 0;
    if (iv > 3600) iv = 3600;
    g_cfg.sleepSilenceSec = (uint32_t)iv;
  }

  if (jsonGetBool(jsonText, "bleCanSniffDefault", bv))   g_cfg.bleCanSniffDefault = bv;
  if (jsonGetBool(jsonText, "bleRssiDetectDefault", bv)) g_cfg.bleRssiDetectDefault = bv;
  if (jsonGetBool(jsonText, "bleTelemetryDefault", bv))  g_cfg.bleTelemetryDefault = bv;
  if (jsonGetBool(jsonText, "canWriteAllowedConfig", bv)) {
    g_cfg.canWriteAllowedConfig = bv;
    if (!bv) g_rt.canWriteUnlocked = false;
  }
  if (jsonGetBool(jsonText, "obdPollEnabled", bv)) g_cfg.obdPollEnabled = bv;

  if (jsonGetInt(jsonText, "rgbLedPin", iv)) {
    if (iv >= -1 && iv <= 48) g_cfg.rgbLedPin = (int8_t)iv;
  }
  if (jsonGetInt(jsonText, "rgbBrightness", iv)) {
    if (iv < 0) iv = 0;
    if (iv > 255) iv = 255;
    g_cfg.rgbBrightness = (uint8_t)iv;
  }
  if (jsonGetInt(jsonText, "canRsPin", iv)) {
    if (iv >= -1 && iv <= 48) g_cfg.canRsPin = (int8_t)iv;
  }

  hwIoSetRgbConfig(g_cfg.rgbLedPin, g_cfg.rgbBrightness);
  if (apChangedOut) *apChangedOut = apChanged;
  return configSave();
}
