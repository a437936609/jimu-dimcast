#include "ble_service.h"
#include "app_config.h"
#include "ota_manager.h"
#include "hw_io.h"
#include "version.h"
#include "mini_json.h"

#include <BLEDevice.h>
#include <BLEServer.h>
#include <BLEUtils.h>
#if defined(CONFIG_BLUEDROID_ENABLED)
#include <BLE2902.h>
#include <esp_gap_ble_api.h>
#endif
#if defined(CONFIG_NIMBLE_ENABLED)
#include <host/ble_gap.h>
#endif
#include <esp_heap_caps.h>
#include <esp_mac.h>
#include <miniz.h>

static BleWifiCallbacks s_wifiCbs = {};
static BLEServer* s_server = nullptr;

static BLECharacteristic* s_chrAuth      = nullptr;
static BLECharacteristic* s_chrWifiCtrl  = nullptr;
static BLECharacteristic* s_chrSysStatus = nullptr;
static BLECharacteristic* s_chrFeatCtrl  = nullptr;

static BLECharacteristic* s_chrCanRx     = nullptr;
static BLECharacteristic* s_chrCanTx     = nullptr;
static BLECharacteristic* s_chrTelemetry = nullptr;

static BLECharacteristic* s_chrOtaCtrl   = nullptr;
static BLECharacteristic* s_chrOtaData   = nullptr;

static volatile bool s_bleReady = false;
static volatile bool s_connected = false;
static volatile bool s_authed = false;
static uint8_t s_authFailCount = 0;
static uint32_t s_authLockUntilMs = 0;

#if defined(CONFIG_BLUEDROID_ENABLED)
static esp_bd_addr_t s_peerAddr = {0};
static volatile bool s_hasPeerAddr = false;
#endif
#if defined(CONFIG_NIMBLE_ENABLED)
static volatile uint16_t s_connHandle = BLE_HS_CONN_HANDLE_NONE;
#endif
static volatile uint16_t s_peerMtu = 23;
static volatile int8_t s_peerRssi = 0;
static volatile uint32_t s_nearbyScanCount = 0;
static uint32_t s_lastRssiPollMs = 0;
static uint32_t s_lastTelePushMs = 0;

// -------- BLE OTA v1 (legacy raw stream) + BLE OTA v2 (4KB CRC32 + Zlib + 120s Resume) --------
static constexpr size_t BLE_OTA_RING_SIZE     = 32768;  // V1 staging ring
static constexpr size_t BLE_OTA_ACK_WINDOW    = 8192;   // V1 ACK window
static constexpr size_t BLE_V2_BLOCK_SIZE     = 4096;   // V2 flash-sector aligned block
static constexpr uint32_t BLE_V2_RESUME_MS    = 120000; // 120s disconnect resume hold window

static uint8_t* s_otaRing = nullptr;
static volatile size_t s_otaRingHead = 0;
static volatile size_t s_otaRingTail = 0;
static volatile bool s_bleOtaActive = false;       // V1 active
static volatile bool s_bleOtaEndRequested = false;
static volatile bool s_bleOtaAbortRequested = false;
static size_t s_bleOtaFlushedTotal = 0;
static size_t s_bleOtaNextAckAt = BLE_OTA_ACK_WINDOW;
static SemaphoreHandle_t s_otaRingMux = nullptr;

// V2 session state
static uint8_t* s_v2BlockBuf = nullptr;                 // 4096B block staging RAM
static uint8_t  s_v2BlockMap[BLE_V2_BLOCK_SIZE / 8];    // 512B exact byte-coverage bitmap
static volatile bool s_v2Active = false;
static volatile bool s_v2Parked = false;
static volatile bool s_v2Committing = false;
static uint32_t s_v2ParkedAtMs = 0;
static size_t   s_v2TransferSize = 0;
static size_t   s_v2RawSize = 0;
static size_t   s_v2Transferred = 0;
static uint16_t s_v2BlockIdx = 0;
static bool     s_v2Zlib = false;
static char     s_v2RawSha[65] = {0};

// Deferred command queue from BLE callbacks to main/Core0 loop
static constexpr size_t CMD_QUEUE_LEN = 8;
struct DeferredCmd {
  uint8_t kind;  // 1=WIFI, 2=FEAT, 3=CAN_TX, 4=OTA_V1_BEGIN, 5=OTA_V2_BEGIN, 6=OTA_V2_COMMIT, 7=OTA_END, 8=OTA_CONFIRM
  char    payload[512];
};
static QueueHandle_t s_cmdQueue = nullptr;

// Thread-safe Core1 -> Core0 CAN-over-BLE queue (prevents calling NimBLE notify() from Core 1!)
static constexpr size_t BLE_CAN_Q_LEN = 64;
static QueueHandle_t s_bleCanQueue = nullptr;

static void bleNotifyText(BLECharacteristic* chr, const String& txt) {
  if (!chr || !s_connected) return;
  chr->setValue((uint8_t*)txt.c_str(), txt.length());
  chr->notify();
}

static String buildSysStatusJson() {
  CanStats cs = canGetStats();
  OtaStatusInfo os = otaGetStatus();
  String s = "{";
  s += "\"ver\":\"" + String(JIMU_FW_VERSION) + "\",";
  s += "\"slot\":\"" + jsonEscape(os.runningSlot) + "\",";
  s += "\"auth\":" + String(s_authed ? "true" : "false") + ",";
  s += "\"rescue\":" + String(g_rt.rescueMode ? "true" : "false") + ",";
  s += "\"canMode\":\"" + String(cs.normalMode ? "NORMAL" : "LISTEN_ONLY") + "\",";
  s += "\"rx\":" + String((unsigned long)cs.rxTotal) + ",";
  s += "\"tx\":" + String((unsigned long)cs.txTotal) + ",";
  s += "\"sniff\":" + String(g_rt.bleCanSniffActive ? "true" : "false") + ",";
  s += "\"rssiDet\":" + String(g_rt.bleRssiDetectActive ? "true" : "false") + ",";
  s += "\"tele\":" + String(g_rt.bleTelemetryActive ? "true" : "false") + ",";
  s += "\"wrCfg\":" + String(g_cfg.canWriteAllowedConfig ? "true" : "false") + ",";
  s += "\"wrLock\":" + String(g_rt.canWriteUnlocked ? "true" : "false") + ",";
  s += "\"cap\":" + String(cs.capturing ? "true" : "false") + ",";
  s += "\"rssi\":" + String((int)s_peerRssi) + ",";
  s += "\"rst\":\"" + String(hwGetResetReasonStr()) + "\"";
  s += "}";
  return s;
}

static bool enqueueCmd(uint8_t kind, const String& text) {
  if (!s_cmdQueue) return false;
  DeferredCmd cmd = {};
  cmd.kind = kind;
  strncpy(cmd.payload, text.c_str(), sizeof(cmd.payload) - 1);
  return xQueueSend(s_cmdQueue, &cmd, 0) == pdTRUE;
}

// -------- GAP RSSI Callback (Bluedroid only; NimBLE queries ble_gap_conn_rssi directly) --------
#if defined(CONFIG_BLUEDROID_ENABLED)
static void gapEventHandler(esp_gap_ble_cb_event_t event, esp_ble_gap_cb_param_t* param) {
  if (event == ESP_GAP_BLE_READ_RSSI_COMPLETE_EVT) {
    if (param->read_rssi_cmpl.status == ESP_BT_STATUS_SUCCESS) {
      s_peerRssi = param->read_rssi_cmpl.rssi;
    }
  }
}
#endif

// -------- GATT Server Callbacks --------
class JimuServerCallbacks : public BLEServerCallbacks {
#if defined(CONFIG_NIMBLE_ENABLED)
  void onConnect(BLEServer* pServer, ble_gap_conn_desc* desc) override {
    s_connected = true;
    s_authed = false;
    s_connHandle = desc ? desc->conn_handle : BLE_HS_CONN_HANDLE_NONE;
    uint16_t m = (pServer && s_connHandle != BLE_HS_CONN_HANDLE_NONE) ? pServer->getPeerMTU(s_connHandle) : 23;
    s_peerMtu = (m >= 23) ? m : 23;
    logf("I", "BLE", "Client connected (NimBLE handle=%u, mtu=%u, auth reset)",
         (unsigned)s_connHandle, (unsigned)s_peerMtu);
  }

  void onMtuChanged(BLEServer* pServer, ble_gap_conn_desc* desc, uint16_t mtu) override {
    (void)pServer; (void)desc;
    if (mtu >= 23) s_peerMtu = mtu;
    logf("I", "BLE", "MTU negotiated -> %u bytes", (unsigned)s_peerMtu);
  }

  void onDisconnect(BLEServer* pServer, ble_gap_conn_desc* desc) override {
    (void)desc;
    s_connected = false;
    s_authed = false;
    s_connHandle = BLE_HS_CONN_HANDLE_NONE;
    s_peerMtu = 23;
    s_peerRssi = 0;
    if (s_v2Active) {
      s_v2Parked = true;
      s_v2ParkedAtMs = millis();
      logf("W", "BLE", "Disconnected mid-OTA v2 -> parked at offset %u/%u (120s resume window)",
           (unsigned)s_v2Transferred, (unsigned)s_v2TransferSize);
    } else if (s_bleOtaActive) {
      s_bleOtaAbortRequested = true;
    }
    logf("I", "BLE", "Client disconnected -> restarting advertising");
    pServer->getAdvertising()->start();
  }
#elif defined(CONFIG_BLUEDROID_ENABLED)
  void onConnect(BLEServer* pServer, esp_ble_gatts_cb_param_t* param) override {
    (void)pServer;
    s_connected = true;
    s_authed = false;
    s_peerMtu = 23;
    if (param) {
      memcpy(s_peerAddr, param->connect.remote_bda, sizeof(esp_bd_addr_t));
      s_hasPeerAddr = true;
    }
    logf("I", "BLE", "Client connected (Bluedroid, auth reset)");
  }

  void onMtuChanged(BLEServer* pServer, esp_ble_gatts_cb_param_t* param) override {
    (void)pServer;
    if (param && param->mtu.mtu >= 23) s_peerMtu = param->mtu.mtu;
    logf("I", "BLE", "MTU negotiated -> %u bytes", (unsigned)s_peerMtu);
  }

  void onDisconnect(BLEServer* pServer) override {
    s_connected = false;
    s_authed = false;
    s_hasPeerAddr = false;
    s_peerMtu = 23;
    s_peerRssi = 0;
    if (s_v2Active) {
      s_v2Parked = true;
      s_v2ParkedAtMs = millis();
      logf("W", "BLE", "Disconnected mid-OTA v2 -> parked (120s resume window)");
    } else if (s_bleOtaActive) {
      s_bleOtaAbortRequested = true;
    }
    logf("I", "BLE", "Client disconnected -> restarting advertising");
    pServer->getAdvertising()->start();
  }
#endif
};

class AuthCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* chr) override {
    uint32_t now = millis();
    if ((int32_t)(s_authLockUntilMs - now) > 0) {
      bleNotifyText(chr, "ERR:LOCKED_" + String((s_authLockUntilMs - now) / 1000UL + 1) + "S");
      return;
    }
    String val((const char*)chr->getData(), chr->getLength());
    val.trim();
    if (val.startsWith("PIN:") || val.startsWith("pin:")) {
      val = val.substring(4);
      val.trim();
    }
    if (configVerifyPin(val)) {
      s_authed = true;
      s_authFailCount = 0;
      bleNotifyText(chr, "OK:AUTHED");
      logf("I", "BLE", "Session PIN authenticated");
    } else {
      s_authed = false;
      s_authFailCount++;
      if (s_authFailCount >= 5) {
        s_authLockUntilMs = now + 30000;
        s_authFailCount = 0;
        bleNotifyText(chr, "ERR:LOCKED_30S");
        logf("W", "BLE", "PIN failed 5x -> locked 30s");
      } else {
        bleNotifyText(chr, "ERR:PIN_INVALID");
        logf("W", "BLE", "PIN invalid (%u/5)", (unsigned)s_authFailCount);
      }
    }
  }
};

class WifiCtrlCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic* chr) override {
    String st = s_wifiCbs.getWifiStatusJson ? s_wifiCbs.getWifiStatusJson() : "{}";
    chr->setValue((uint8_t*)st.c_str(), st.length());
  }

  void onWrite(BLECharacteristic* chr) override {
    if (!s_authed) {
      bleNotifyText(chr, "{\"ok\":false,\"err\":\"AUTH_REQUIRED\"}");
      return;
    }
    const uint8_t* raw = chr->getData();
    size_t len = chr->getLength();
    if (len == 0) return;

    String cmd;
    if (len == 1 && raw[0] <= 0x03) {
      if (raw[0] == 0x00) cmd = "OFF";
      else if (raw[0] == 0x01) cmd = "AP";
      else if (raw[0] == 0x02) cmd = "STA";
      else if (raw[0] == 0x03) cmd = "APSTA";
    } else {
      cmd = String((const char*)raw, len);
      cmd.trim();
    }
    if (!enqueueCmd(1, cmd)) {
      bleNotifyText(chr, "{\"ok\":false,\"err\":\"QUEUE_BUSY\"}");
    }
  }
};

class SysStatusCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic* chr) override {
    String st = buildSysStatusJson();
    chr->setValue((uint8_t*)st.c_str(), st.length());
  }
};

class FeatCtrlCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic* chr) override {
    String st = buildSysStatusJson();
    chr->setValue((uint8_t*)st.c_str(), st.length());
  }

  void onWrite(BLECharacteristic* chr) override {
    if (!s_authed) {
      bleNotifyText(chr, "ERR:AUTH_REQUIRED");
      return;
    }
    String cmd((const char*)chr->getData(), chr->getLength());
    cmd.trim();
    if (cmd.length() > 0 && !enqueueCmd(2, cmd)) {
      bleNotifyText(chr, "ERR:QUEUE_BUSY");
    }
  }
};

class CanTxCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* chr) override {
    if (!s_authed) {
      bleNotifyText(chr, "ERR:AUTH_REQUIRED");
      return;
    }
    const uint8_t* raw = chr->getData();
    size_t len = chr->getLength();
    if (len == 0) return;

    // Support ASCII "7DF#02010C0000000000" or compact binary [id:4][flags:1][dlc:1][data:0..8]
    String text;
    bool isAscii = false;
    for (size_t i = 0; i < len; i++) {
      if (raw[i] == '#') { isAscii = true; break; }
    }
    if (isAscii) {
      text = String((const char*)raw, len);
      text.trim();
    } else if (len >= 6) {
      uint32_t id = (uint32_t)raw[0] | ((uint32_t)raw[1] << 8) |
                    ((uint32_t)raw[2] << 16) | ((uint32_t)raw[3] << 24);
      uint8_t flags = raw[4];
      uint8_t dlc = raw[5];
      if (dlc > 8) dlc = 8;
      char buf[48];
      int pos = snprintf(buf, sizeof(buf), "%s%lX#", (flags & 1) ? "X" : "", (unsigned long)id);
      for (uint8_t i = 0; i < dlc && (size_t)(6 + i) < len; i++) {
        pos += snprintf(buf + pos, sizeof(buf) - pos, "%02X", raw[6 + i]);
      }
      text = buf;
    } else {
      bleNotifyText(chr, "ERR:BAD_TX_FORMAT");
      return;
    }
    if (!enqueueCmd(3, text)) {
      bleNotifyText(chr, "ERR:QUEUE_BUSY");
    }
  }
};

class TeleCallbacks : public BLECharacteristicCallbacks {
  void onRead(BLECharacteristic* chr) override {
    String j = canGetTelemetryJson();
    chr->setValue((uint8_t*)j.c_str(), j.length());
  }
};

class OtaCtrlCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* chr) override {
    if (!s_authed) {
      bleNotifyText(chr, "ERR:AUTH_REQUIRED");
      return;
    }
    String cmd((const char*)chr->getData(), chr->getLength());
    cmd.trim();
    if (cmd == "INFO") {
      String info = "INFO proto=2 mtu=" + String((unsigned)s_peerMtu) +
                    " block=" + String((unsigned)BLE_V2_BLOCK_SIZE) +
                    " zlib=1 resume=" + String(s_v2Parked ? 1 : 0) +
                    " ver=" + String(JIMU_FW_VERSION);
      bleNotifyText(chr, info);
    } else if (cmd.startsWith("BEGIN2 ")) {
      if (!enqueueCmd(5, cmd)) bleNotifyText(chr, "ERR:QUEUE_BUSY");
    } else if (cmd.startsWith("COMMIT ")) {
      if (!enqueueCmd(6, cmd)) bleNotifyText(chr, "ERR:QUEUE_BUSY");
    } else if (cmd.startsWith("BEGIN ")) {
      if (!enqueueCmd(4, cmd)) bleNotifyText(chr, "ERR:QUEUE_BUSY");
    } else if (cmd == "END") {
      if (s_v2Active) {
        if (!enqueueCmd(7, cmd)) bleNotifyText(chr, "ERR:QUEUE_BUSY");
      } else {
        s_bleOtaEndRequested = true;
      }
    } else if (cmd == "ABORT") {
      s_bleOtaAbortRequested = true;
    } else if (cmd == "CONFIRM") {
      if (!enqueueCmd(8, cmd)) bleNotifyText(chr, "ERR:QUEUE_BUSY");
    } else {
      bleNotifyText(chr, "ERR:UNKNOWN_OTA_CMD");
    }
  }
};

class OtaDataCallbacks : public BLECharacteristicCallbacks {
  void onWrite(BLECharacteristic* chr) override {
    if (!s_authed) return;
    const uint8_t* raw = chr->getData();
    size_t len = chr->getLength();
    if (len == 0) return;

    // BLE OTA v2 framed packet: [blockIdx:u16_le][offsetInBlock:u16_le][payload...]
    if (s_v2Active && !s_v2Parked && !s_v2Committing && s_v2BlockBuf) {
      if (len < 5) return;
      uint16_t blkIdx = (uint16_t)raw[0] | ((uint16_t)raw[1] << 8);
      uint16_t off    = (uint16_t)raw[2] | ((uint16_t)raw[3] << 8);
      size_t payLen   = len - 4;
      if (blkIdx != s_v2BlockIdx) return;
      if ((size_t)off + payLen > BLE_V2_BLOCK_SIZE) return;

      if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(50)) == pdTRUE) {
        memcpy(s_v2BlockBuf + off, raw + 4, payLen);
        for (size_t i = 0; i < payLen; i++) {
          size_t pos = (size_t)off + i;
          s_v2BlockMap[pos >> 3] |= (uint8_t)(1U << (pos & 7));
        }
        xSemaphoreGive(s_otaRingMux);
      }
      return;
    }

    // BLE OTA v1 legacy raw stream
    if (!s_bleOtaActive || !s_otaRing) return;
    if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(50)) == pdTRUE) {
      size_t used = (s_otaRingHead + BLE_OTA_RING_SIZE - s_otaRingTail) % BLE_OTA_RING_SIZE;
      size_t freeSpace = BLE_OTA_RING_SIZE - 1 - used;
      if (len <= freeSpace) {
        for (size_t i = 0; i < len; i++) {
          s_otaRing[s_otaRingHead] = raw[i];
          s_otaRingHead = (s_otaRingHead + 1) % BLE_OTA_RING_SIZE;
        }
      } else {
        s_bleOtaAbortRequested = true;
      }
      xSemaphoreGive(s_otaRingMux);
    }
  }
};

// -------- Deferred Command Processor (runs safely outside BTC callback) --------
static bool parseCanTxText(const String& txt, uint32_t& idOut, bool& extOut, uint8_t& dlcOut, uint8_t* dataOut) {
  int hash = txt.indexOf('#');
  if (hash <= 0) return false;
  String idPart = txt.substring(0, hash);
  String dataPart = txt.substring(hash + 1);
  idPart.trim();
  dataPart.trim();

  extOut = false;
  if (idPart.startsWith("X") || idPart.startsWith("x")) {
    extOut = true;
    idPart = idPart.substring(1);
  }
  if (idPart.startsWith("0x") || idPart.startsWith("0X")) idPart = idPart.substring(2);
  idOut = (uint32_t)strtoul(idPart.c_str(), nullptr, 16);
  if (idOut > 0x7FF) extOut = true;

  // Strip spaces from data hex
  String hex;
  for (size_t i = 0; i < dataPart.length(); i++) {
    if (isxdigit((unsigned char)dataPart[i])) hex += dataPart[i];
  }
  if (hex.length() % 2 != 0 || hex.length() > 16) return false;
  dlcOut = (uint8_t)(hex.length() / 2);
  for (uint8_t i = 0; i < dlcOut; i++) {
    char b[3] = { hex[i * 2], hex[i * 2 + 1], '\0' };
    dataOut[i] = (uint8_t)strtoul(b, nullptr, 16);
  }
  return true;
}

static uint16_t getLivePeerMtu() {
  uint16_t m = s_peerMtu;
#if defined(CONFIG_NIMBLE_ENABLED)
  if (s_server && s_connHandle != BLE_HS_CONN_HANDLE_NONE) {
    uint16_t live = s_server->getPeerMTU(s_connHandle);
    if (live > m) m = live;
  }
#endif
  if (m < 23) m = 23;
  if (m > 517) m = 517;
  return m;
}

static void optimizeBleLinkForOta() {
  // Silence Wi-Fi so BLE gets 100% 2.4GHz antenna airtime (zero coexistence drops)
  if (s_wifiCbs.stopWifi) s_wifiCbs.stopWifi();
#if defined(CONFIG_NIMBLE_ENABLED)
  if (s_server && s_connHandle != BLE_HS_CONN_HANDLE_NONE) {
    // 7.5ms..15ms interval, latency=0, 5000ms supervision timeout
    s_server->requestConnParams(s_connHandle, 6, 12, 0, 500);
  }
#elif defined(CONFIG_BLUEDROID_ENABLED)
  if (s_server && s_hasPeerAddr) {
    s_server->requestConnParams(s_peerAddr, 6, 12, 0, 500);
  }
#endif
}

static void resetV2Session() {
  s_v2Active = false;
  s_v2Parked = false;
  s_v2Committing = false;
  s_v2TransferSize = 0;
  s_v2RawSize = 0;
  s_v2Transferred = 0;
  s_v2BlockIdx = 0;
  s_v2Zlib = false;
  s_v2RawSha[0] = '\0';
  memset(s_v2BlockMap, 0, sizeof(s_v2BlockMap));
}

static void processDeferredCmd(const DeferredCmd& cmd) {
  String p(cmd.payload);
  String err;

  if (cmd.kind == 1) {
    // Wi-Fi control
    logf("I", "BLE", "Wi-Fi cmd: %s", p.c_str());
    if (p.equalsIgnoreCase("AP")) {
      if (s_wifiCbs.startAp) s_wifiCbs.startAp(false, err);
    } else if (p.equalsIgnoreCase("STA")) {
      if (s_wifiCbs.startSta) s_wifiCbs.startSta(true, err);
    } else if (p.equalsIgnoreCase("APSTA")) {
      if (s_wifiCbs.startApSta) s_wifiCbs.startApSta(err);
    } else if (p.equalsIgnoreCase("OFF")) {
      if (s_wifiCbs.stopWifi) s_wifiCbs.stopWifi();
    } else if (p.startsWith("OTA_URL:")) {
      String rest = p.substring(8);
      String url = rest, sha = "";
      int sep = rest.indexOf('|');
      if (sep > 0) {
        url = rest.substring(0, sep);
        sha = rest.substring(sep + 1);
      }
      if (s_wifiCbs.startSta) s_wifiCbs.startSta(false, err);
      if (!otaStartUrlPull(url, sha, err)) {
        bleNotifyText(s_chrWifiCtrl, "{\"ok\":false,\"err\":\"" + jsonEscape(err) + "\"}");
        return;
      }
    } else {
      bleNotifyText(s_chrWifiCtrl, "{\"ok\":false,\"err\":\"UNKNOWN_WIFI_CMD\"}");
      return;
    }
    bleNotifyWifiStatus();
    return;
  }

  if (cmd.kind == 2) {
    // Feature control
    logf("I", "BLE", "Feat cmd: %s", p.c_str());
    if (p == "SNIFF:1") {
      g_rt.bleCanSniffActive = true;
      bleNotifyText(s_chrFeatCtrl, "OK:SNIFF=1");
    } else if (p == "SNIFF:0") {
      g_rt.bleCanSniffActive = false;
      bleNotifyText(s_chrFeatCtrl, "OK:SNIFF=0");
    } else if (p == "RSSI_DET:1") {
      g_rt.bleRssiDetectActive = true;
      bleNotifyText(s_chrFeatCtrl, "OK:RSSI_DET=1");
    } else if (p == "RSSI_DET:0") {
      g_rt.bleRssiDetectActive = false;
      bleNotifyText(s_chrFeatCtrl, "OK:RSSI_DET=0");
    } else if (p == "TELE:1") {
      g_rt.bleTelemetryActive = true;
      bleNotifyText(s_chrFeatCtrl, "OK:TELE=1");
    } else if (p == "TELE:0") {
      g_rt.bleTelemetryActive = false;
      bleNotifyText(s_chrFeatCtrl, "OK:TELE=0");
    } else if (p == "WRITE_CFG:1") {
      g_cfg.canWriteAllowedConfig = true;
      configSave();
      bleNotifyText(s_chrFeatCtrl, "OK:WRITE_CFG=1");
    } else if (p == "WRITE_CFG:0") {
      g_cfg.canWriteAllowedConfig = false;
      configSave();
      canSetWriteGate(false, err);
      bleNotifyText(s_chrFeatCtrl, "OK:WRITE_CFG=0");
    } else if (p == "WRITE_GATE:1") {
      if (canSetWriteGate(true, err)) bleNotifyText(s_chrFeatCtrl, "OK:WRITE_GATE=1");
      else bleNotifyText(s_chrFeatCtrl, "ERR:" + err);
    } else if (p == "WRITE_GATE:0") {
      canSetWriteGate(false, err);
      bleNotifyText(s_chrFeatCtrl, "OK:WRITE_GATE=0");
    } else if (p.startsWith("CAP:START")) {
      String tag = (p.length() > 10 && p[9] == ':') ? p.substring(10) : "ble";
      String f;
      if (canStartCapture(tag, f, err)) bleNotifyText(s_chrFeatCtrl, "OK:CAP=" + f);
      else bleNotifyText(s_chrFeatCtrl, "ERR:" + err);
    } else if (p == "CAP:STOP") {
      String f; uint32_t cnt = 0;
      if (canStopCapture(f, cnt)) bleNotifyText(s_chrFeatCtrl, "OK:STOP=" + f + ":" + String(cnt));
      else bleNotifyText(s_chrFeatCtrl, "ERR:NOT_CAPTURING");
    } else if (p == "CAP:SAVE60") {
      String f; uint32_t cnt = 0;
      if (canSaveBlackbox(60, "ble", f, cnt, err)) bleNotifyText(s_chrFeatCtrl, "OK:BB=" + f + ":" + String(cnt));
      else bleNotifyText(s_chrFeatCtrl, "ERR:" + err);
    } else if (p.startsWith("MARK:")) {
      canAddMarker(p.substring(5));
      bleNotifyText(s_chrFeatCtrl, "OK:MARKED");
    } else if (p == "CONFIRM_OTA") {
      otaConfirmRunningImage();
      bleNotifyText(s_chrFeatCtrl, "OK:OTA_CONFIRMED");
    } else if (p == "ROLLBACK") {
      if (otaRollbackAndReboot(err)) bleNotifyText(s_chrFeatCtrl, "OK:ROLLBACK_REBOOT");
      else bleNotifyText(s_chrFeatCtrl, "ERR:" + err);
    } else if (p == "FACTORY_FW") {
      if (otaRestoreFactoryAndReboot(false, true, err)) bleNotifyText(s_chrFeatCtrl, "OK:FACTORY_FW_REBOOT");
      else bleNotifyText(s_chrFeatCtrl, "ERR:" + err);
    } else if (p == "FACTORY_ALL") {
      if (otaRestoreFactoryAndReboot(true, true, err)) bleNotifyText(s_chrFeatCtrl, "OK:FACTORY_ALL_REBOOT");
      else bleNotifyText(s_chrFeatCtrl, "ERR:" + err);
    } else if (p == "FACTORY_CFG") {
      configFactoryReset(false);
      canSetWriteGate(false, err);
      bleNotifyText(s_chrFeatCtrl, "OK:FACTORY_CFG");
    } else if (p == "REBOOT") {
      bleNotifyText(s_chrFeatCtrl, "OK:REBOOTING");
      otaScheduleReboot(500);
    } else {
      bleNotifyText(s_chrFeatCtrl, "ERR:UNKNOWN_CMD");
    }
    return;
  }

  if (cmd.kind == 3) {
    // Controlled BLE CAN TX
    uint32_t id = 0; bool ext = false; uint8_t dlc = 0; uint8_t data[8] = {0};
    if (!parseCanTxText(p, id, ext, dlc, data)) {
      bleNotifyText(s_chrCanTx, "ERR:PARSE_FAIL");
      return;
    }
    if (canSendFrame(id, ext, dlc, data, "BLE", err)) {
      bleNotifyText(s_chrCanTx, "OK:TX");
    } else {
      bleNotifyText(s_chrCanTx, "ERR:" + err);
    }
    return;
  }

  if (cmd.kind == 4) {
    // BLE OTA v1 legacy: BEGIN <size> [sha256]
    if (s_v2Active) { resetV2Session(); otaAbort("Switched to BLE OTA v1"); }
    optimizeBleLinkForOta();

    String rest = p.substring(6);
    rest.trim();
    int sp = rest.indexOf(' ');
    size_t sz = (sp > 0) ? (size_t)strtoul(rest.substring(0, sp).c_str(), nullptr, 10)
                         : (size_t)strtoul(rest.c_str(), nullptr, 10);
    String sha = (sp > 0) ? rest.substring(sp + 1) : "";
    sha.trim();
    if (sz == 0) {
      bleNotifyText(s_chrOtaCtrl, "ERR:BAD_SIZE");
      return;
    }

    if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(200)) == pdTRUE) {
      s_otaRingHead = 0;
      s_otaRingTail = 0;
      xSemaphoreGive(s_otaRingMux);
    }
    s_bleOtaFlushedTotal = 0;
    s_bleOtaNextAckAt = BLE_OTA_ACK_WINDOW;
    s_bleOtaEndRequested = false;
    s_bleOtaAbortRequested = false;

    uint16_t mtu = getLivePeerMtu();
    uint16_t chunk = (mtu > 3) ? (mtu - 3) : 20;
    if (chunk > 496) chunk = 496;

    if (otaBegin(sz, sha, "BLE_V1", err)) {
      s_bleOtaActive = true;
      bleNotifyText(s_chrOtaCtrl, "READY " + String(chunk) + " " + String(BLE_OTA_ACK_WINDOW));
    } else {
      s_bleOtaActive = false;
      bleNotifyText(s_chrOtaCtrl, "ERR:" + err);
    }
    return;
  }

  if (cmd.kind == 5) {
    // BLE OTA v2: BEGIN2 <transferSize> <rawSize> <rawSha256> <RAW|ZLIB>
    String rest = p.substring(7);
    rest.trim();
    int s1 = rest.indexOf(' ');
    int s2 = (s1 > 0) ? rest.indexOf(' ', s1 + 1) : -1;
    int s3 = (s2 > 0) ? rest.indexOf(' ', s2 + 1) : -1;
    if (s1 <= 0 || s2 <= 0) {
      bleNotifyText(s_chrOtaCtrl, "ERR:BAD_BEGIN2_ARGS");
      return;
    }

    size_t xferSz = (size_t)strtoul(rest.substring(0, s1).c_str(), nullptr, 10);
    size_t rawSz  = (size_t)strtoul(rest.substring(s1 + 1, s2).c_str(), nullptr, 10);
    if (xferSz == 0 || rawSz == 0) {
      bleNotifyText(s_chrOtaCtrl, "ERR:BAD_BEGIN2_SIZE");
      return;
    }
    String sha    = (s3 > 0) ? rest.substring(s2 + 1, s3) : rest.substring(s2 + 1);
    String mode   = (s3 > 0) ? rest.substring(s3 + 1) : "RAW";
    sha.trim(); sha.toLowerCase();
    mode.trim(); mode.toUpperCase();
    bool isZlib = (mode == "ZLIB");

    optimizeBleLinkForOta();
    uint16_t mtu = getLivePeerMtu();
    uint16_t chunkPayload = (mtu > 7) ? (mtu - 7) : 16;
    if (chunkPayload > 492) chunkPayload = 492;

    // Check 120s breakpoint resume match
    if (s_v2Active && s_v2Parked &&
        s_v2TransferSize == xferSz && s_v2RawSize == rawSz &&
        s_v2Zlib == isZlib && sha.equalsIgnoreCase(String(s_v2RawSha))) {
      if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(200)) == pdTRUE) {
        memset(s_v2BlockMap, 0, sizeof(s_v2BlockMap));
        xSemaphoreGive(s_otaRingMux);
      }
      s_v2Parked = false;
      logf("I", "BLE_OTA", "RESUMED v2 at block=%u offset=%u/%u (mtu=%u chunk=%u)",
           (unsigned)s_v2BlockIdx, (unsigned)s_v2Transferred, (unsigned)s_v2TransferSize,
           (unsigned)mtu, (unsigned)chunkPayload);
      bleNotifyText(s_chrOtaCtrl,
                    "READY " + String(chunkPayload) + " " + String(BLE_V2_BLOCK_SIZE) + " " +
                    String(s_v2Transferred) + " " + String(s_v2BlockIdx));
      return;
    }

    // Fresh V2 session: clear any previous incomplete session first
    if (s_v2Active || s_bleOtaActive) {
      s_bleOtaActive = false;
      resetV2Session();
      otaAbort("Restarted new BLE OTA v2 session");
    }

    if (!s_v2BlockBuf) {
      uint32_t caps = psramFound() ? (MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT) : MALLOC_CAP_8BIT;
      s_v2BlockBuf = (uint8_t*)heap_caps_malloc(BLE_V2_BLOCK_SIZE, caps);
      if (!s_v2BlockBuf) {
        bleNotifyText(s_chrOtaCtrl, "ERR:NO_BLOCK_MEM");
        return;
      }
    }

    if (!otaBeginEx(rawSz, sha, isZlib, isZlib ? "BLE_V2_ZLIB" : "BLE_V2_RAW", err)) {
      bleNotifyText(s_chrOtaCtrl, "ERR:" + err);
      return;
    }

    if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(200)) == pdTRUE) {
      memset(s_v2BlockMap, 0, sizeof(s_v2BlockMap));
      xSemaphoreGive(s_otaRingMux);
    }
    s_v2Active = true;
    s_v2Parked = false;
    s_v2TransferSize = xferSz;
    s_v2RawSize = rawSz;
    s_v2Transferred = 0;
    s_v2BlockIdx = 0;
    s_v2Zlib = isZlib;
    strncpy(s_v2RawSha, sha.c_str(), sizeof(s_v2RawSha) - 1);
    s_v2RawSha[64] = '\0';

    logf("I", "BLE_OTA", "Started v2 (%s): xfer=%u raw=%u mtu=%u chunk=%u",
         isZlib ? "ZLIB" : "RAW", (unsigned)xferSz, (unsigned)rawSz,
         (unsigned)mtu, (unsigned)chunkPayload);
    bleNotifyText(s_chrOtaCtrl,
                  "READY " + String(chunkPayload) + " " + String(BLE_V2_BLOCK_SIZE) + " 0 0");
    return;
  }

  if (cmd.kind == 6) {
    // BLE OTA v2: COMMIT <blockIdx> <blockLen> <crc32Hex>
    if (!s_v2Active || !s_v2BlockBuf) {
      bleNotifyText(s_chrOtaCtrl, "ERR:NOT_ACTIVE");
      return;
    }
    String rest = p.substring(7);
    rest.trim();
    int s1 = rest.indexOf(' ');
    int s2 = (s1 > 0) ? rest.indexOf(' ', s1 + 1) : -1;
    if (s1 <= 0 || s2 <= 0) {
      bleNotifyText(s_chrOtaCtrl, "ERR:BAD_COMMIT_ARGS");
      return;
    }

    uint16_t blkIdx = (uint16_t)strtoul(rest.substring(0, s1).c_str(), nullptr, 10);
    size_t   blkLen = (size_t)strtoul(rest.substring(s1 + 1, s2).c_str(), nullptr, 10);
    uint32_t expCrc = (uint32_t)strtoul(rest.substring(s2 + 1).c_str(), nullptr, 16);

    if (blkIdx != s_v2BlockIdx) {
      bleNotifyText(s_chrOtaCtrl, "NAK " + String(s_v2BlockIdx) + " SEQ");
      return;
    }
    if (blkLen == 0 || blkLen > BLE_V2_BLOCK_SIZE || s_v2Transferred + blkLen > s_v2TransferSize) {
      bleNotifyText(s_chrOtaCtrl, "NAK " + String(blkIdx) + " LEN");
      return;
    }

    bool complete = true;
    uint32_t calcCrc = 0;
    if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(200)) == pdTRUE) {
      size_t fullBytes = blkLen / 8;
      for (size_t i = 0; i < fullBytes; i++) {
        if (s_v2BlockMap[i] != 0xFF) { complete = false; break; }
      }
      if (complete && (blkLen & 7)) {
        uint8_t tailMask = (uint8_t)((1U << (blkLen & 7)) - 1U);
        if ((s_v2BlockMap[fullBytes] & tailMask) != tailMask) complete = false;
      }
      if (complete) {
        calcCrc = (uint32_t)mz_crc32(MZ_CRC32_INIT, s_v2BlockBuf, blkLen);
      }
      if (!complete || calcCrc != expCrc) {
        memset(s_v2BlockMap, 0, sizeof(s_v2BlockMap));
      }
      xSemaphoreGive(s_otaRingMux);
    } else {
      bleNotifyText(s_chrOtaCtrl, "NAK " + String(blkIdx) + " BUSY");
      return;
    }

    if (!complete) {
      logf("W", "BLE_OTA", "Block %u missing bytes -> NAK (retransmit)", (unsigned)blkIdx);
      bleNotifyText(s_chrOtaCtrl, "NAK " + String(blkIdx) + " MISSING");
      return;
    }
    if (calcCrc != expCrc) {
      logf("W", "BLE_OTA", "Block %u CRC mismatch (got %08lX exp %08lX) -> NAK",
           (unsigned)blkIdx, (unsigned long)calcCrc, (unsigned long)expCrc);
      bleNotifyText(s_chrOtaCtrl, "NAK " + String(blkIdx) + " CRC");
      return;
    }

    bool isFinal = (s_v2Transferred + blkLen == s_v2TransferSize);
    s_v2Committing = true;
    bool writeOk = s_v2Zlib
        ? otaWriteZlibChunk(s_v2BlockBuf, blkLen, isFinal, err)
        : otaWriteChunk(s_v2BlockBuf, blkLen, err);
    s_v2Committing = false;
    if (!writeOk) {
      resetV2Session();
      bleNotifyText(s_chrOtaCtrl, "ERR:" + err);
      return;
    }

    if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(100)) == pdTRUE) {
      memset(s_v2BlockMap, 0, sizeof(s_v2BlockMap));
      xSemaphoreGive(s_otaRingMux);
    }
    s_v2Transferred += blkLen;
    s_v2BlockIdx++;
    bleNotifyText(s_chrOtaCtrl, "ACK " + String(blkIdx) + " " + String(s_v2Transferred));
    return;
  }

  if (cmd.kind == 7) {
    // BLE OTA v2: END
    if (!s_v2Active) {
      bleNotifyText(s_chrOtaCtrl, "ERR:NOT_ACTIVE");
      return;
    }
    if (s_v2Transferred != s_v2TransferSize) {
      bleNotifyText(s_chrOtaCtrl, "ERR:INCOMPLETE_" + String(s_v2Transferred) + "_" + String(s_v2TransferSize));
      return;
    }
    resetV2Session();
    if (otaFinish(true, err)) {
      bleNotifyText(s_chrOtaCtrl, "OK:REBOOTING");
    } else {
      bleNotifyText(s_chrOtaCtrl, "ERR:" + err);
    }
    return;
  }

  if (cmd.kind == 8) {
    // Run OTA confirm on Core 0 main loop (never inside NimBLE host callback stack)
    if (otaConfirmRunningImage()) bleNotifyText(s_chrOtaCtrl, "OK:CONFIRMED");
    else bleNotifyText(s_chrOtaCtrl, "ERR:CONFIRM_FAILED");
    return;
  }
}

static void drainBleOtaRing() {
  if (s_bleOtaAbortRequested) {
    s_bleOtaAbortRequested = false;
    s_bleOtaActive = false;
    s_bleOtaEndRequested = false;
    if (s_v2Active) resetV2Session();
    otaAbort("BLE OTA aborted or overflow");
    bleNotifyText(s_chrOtaCtrl, "ERR:ABORTED");
    return;
  }

  // Expire parked BLE OTA v2 resume window after 120s (even if client reconnected without resuming)
  if (s_v2Active && s_v2Parked && (millis() - s_v2ParkedAtMs >= BLE_V2_RESUME_MS)) {
    logf("W", "BLE_OTA", "Parked v2 resume window expired (120s) -> aborting & resuming CAN");
    resetV2Session();
    otaAbort("BLE OTA v2 resume timeout (120s)");
    return;
  }

  if (!s_bleOtaActive || !s_otaRing) return;

  uint8_t chunk[1024];
  size_t popped = 0;

  while (true) {
    popped = 0;
    if (xSemaphoreTake(s_otaRingMux, pdMS_TO_TICKS(20)) == pdTRUE) {
      while (popped < sizeof(chunk) && s_otaRingTail != s_otaRingHead) {
        chunk[popped++] = s_otaRing[s_otaRingTail];
        s_otaRingTail = (s_otaRingTail + 1) % BLE_OTA_RING_SIZE;
      }
      xSemaphoreGive(s_otaRingMux);
    }
    if (popped == 0) break;

    String err;
    if (!otaWriteChunk(chunk, popped, err)) {
      s_bleOtaActive = false;
      bleNotifyText(s_chrOtaCtrl, "ERR:" + err);
      return;
    }
    s_bleOtaFlushedTotal += popped;

    if (s_bleOtaFlushedTotal >= s_bleOtaNextAckAt) {
      bleNotifyText(s_chrOtaCtrl, "ACK " + String(s_bleOtaFlushedTotal));
      while (s_bleOtaNextAckAt <= s_bleOtaFlushedTotal) {
        s_bleOtaNextAckAt += BLE_OTA_ACK_WINDOW;
      }
    }
  }

  if (s_bleOtaEndRequested) {
    s_bleOtaEndRequested = false;
    s_bleOtaActive = false;
    String err;
    if (otaFinish(true, err)) {
      bleNotifyText(s_chrOtaCtrl, "OK:REBOOTING");
    } else {
      bleNotifyText(s_chrOtaCtrl, "ERR:" + err);
    }
  }
}

// -------- Public API --------
bool bleServiceInit(const BleWifiCallbacks& wifiCbs) {
  s_wifiCbs = wifiCbs;
  if (!s_otaRingMux) s_otaRingMux = xSemaphoreCreateMutex();
  if (!s_cmdQueue) s_cmdQueue = xQueueCreate(CMD_QUEUE_LEN, sizeof(DeferredCmd));
  if (!s_bleCanQueue) s_bleCanQueue = xQueueCreate(BLE_CAN_Q_LEN, sizeof(CanFrameRecord));
  if (!s_otaRing) {
    if (psramFound()) {
      s_otaRing = (uint8_t*)heap_caps_malloc(BLE_OTA_RING_SIZE, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    }
    if (!s_otaRing) {
      s_otaRing = (uint8_t*)malloc(BLE_OTA_RING_SIZE);
    }
  }

  String devName = String(g_cfg.apSsid);
  if (devName.length() == 0) devName = JIMU_DEVICE_PREFIX;

  BLEDevice::init(devName.c_str());
  BLEDevice::setMTU(517);
#if defined(CONFIG_BLUEDROID_ENABLED)
  BLEDevice::setCustomGapHandler(gapEventHandler);
#endif

  s_server = BLEDevice::createServer();
  s_server->setCallbacks(new JimuServerCallbacks());

  auto addCccd = [](BLECharacteristic* c) {
#if defined(CONFIG_BLUEDROID_ENABLED)
    c->addDescriptor(new BLE2902());
#else
    (void)c;  // NimBLE auto-creates CCCDs for PROPERTY_NOTIFY characteristics
#endif
  };

  // Service 1: System Control & Wi-Fi Wake (keep total Notify CCCDs <= 7 for NimBLE MAX_CCCDS=8)
  BLEService* svcCtrl = s_server->createService(BLEUUID(BLE_SVC_CTRL_UUID), 20);
  s_chrAuth = svcCtrl->createCharacteristic(
      BLE_CHR_AUTH_UUID, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrAuth);
  s_chrAuth->setCallbacks(new AuthCallbacks());

  s_chrWifiCtrl = svcCtrl->createCharacteristic(
      BLE_CHR_WIFI_CTRL_UUID,
      BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrWifiCtrl);
  s_chrWifiCtrl->setCallbacks(new WifiCtrlCallbacks());

  // Read-only status characteristic (saves 1 CCCD slot under NimBLE)
  s_chrSysStatus = svcCtrl->createCharacteristic(
      BLE_CHR_SYS_STATUS_UUID, BLECharacteristic::PROPERTY_READ);
  s_chrSysStatus->setCallbacks(new SysStatusCallbacks());

  s_chrFeatCtrl = svcCtrl->createCharacteristic(
      BLE_CHR_FEAT_CTRL_UUID,
      BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrFeatCtrl);
  s_chrFeatCtrl->setCallbacks(new FeatCtrlCallbacks());
  svcCtrl->start();

  // Service 2: CAN Sniff / Controlled TX / dimcast Telemetry (all OFF by default)
  BLEService* svcCan = s_server->createService(BLEUUID(BLE_SVC_CAN_UUID), 16);
  s_chrCanRx = svcCan->createCharacteristic(BLE_CHR_CAN_RX_UUID, BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrCanRx);

  s_chrCanTx = svcCan->createCharacteristic(
      BLE_CHR_CAN_TX_UUID, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrCanTx);
  s_chrCanTx->setCallbacks(new CanTxCallbacks());

  s_chrTelemetry = svcCan->createCharacteristic(
      BLE_CHR_TELEMETRY_UUID, BLECharacteristic::PROPERTY_READ | BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrTelemetry);
  s_chrTelemetry->setCallbacks(new TeleCallbacks());
  svcCan->start();

  // Service 3: BLE OTA Channel
  BLEService* svcOta = s_server->createService(BLEUUID(BLE_SVC_OTA_UUID), 12);
  s_chrOtaCtrl = svcOta->createCharacteristic(
      BLE_CHR_OTA_CTRL_UUID, BLECharacteristic::PROPERTY_WRITE | BLECharacteristic::PROPERTY_NOTIFY);
  addCccd(s_chrOtaCtrl);
  s_chrOtaCtrl->setCallbacks(new OtaCtrlCallbacks());

  s_chrOtaData = svcOta->createCharacteristic(
      BLE_CHR_OTA_DATA_UUID, BLECharacteristic::PROPERTY_WRITE_NR | BLECharacteristic::PROPERTY_WRITE);
  s_chrOtaData->setCallbacks(new OtaDataCallbacks());
  svcOta->start();

  BLEAdvertising* adv = BLEDevice::getAdvertising();
  adv->addServiceUUID(BLE_SVC_CTRL_UUID);
  adv->setScanResponse(true);
  adv->setMinPreferred(0x06);  // iOS friendly connection interval hint
  adv->setMaxPreferred(0x12);
  BLEDevice::startAdvertising();

  canSetBleRxCallback(blePushCanBatch);
  s_bleReady = true;
  logf("I", "BLE", "GATT server advertising as '%s' (MTU=517, OTAv2+Zlib+Resume, Sniff=OFF, Write=LOCKED)",
       devName.c_str());
  return true;
}

static void flushBleCanQueueCore0() {
  if (!s_bleCanQueue) return;
  if (!s_connected || !s_authed || !g_rt.bleCanSniffActive || s_bleOtaActive || s_v2Active || !s_chrCanRx) {
    // Discard queued frames while sniffing/BLE is inactive
    CanFrameRecord drop;
    while (xQueueReceive(s_bleCanQueue, &drop, 0) == pdTRUE) {}
    return;
  }

  CanFrameRecord batch[12];
  size_t count = 0;
  while (count < 12 && xQueueReceive(s_bleCanQueue, &batch[count], 0) == pdTRUE) {
    count++;
  }
  if (count == 0) return;

  uint8_t pkt[2 + 12 * 17];
  pkt[0] = 0xCA;
  pkt[1] = (uint8_t)count;
  size_t off = 2;
  for (size_t i = 0; i < count; i++) {
    const CanFrameRecord& f = batch[i];
    memcpy(pkt + off, &f.tsMs, 4); off += 4;
    memcpy(pkt + off, &f.id, 4);   off += 4;
    uint8_t df = (f.dlc & 0x0F) |
                 ((f.flags & CAN_FLAG_EXT) ? 0x10 : 0) |
                 ((f.flags & CAN_FLAG_RTR) ? 0x20 : 0) |
                 ((f.flags & CAN_FLAG_TX)  ? 0x40 : 0);
    pkt[off++] = df;
    memcpy(pkt + off, f.data, 8);  off += 8;
  }
  s_chrCanRx->setValue(pkt, off);
  s_chrCanRx->notify();
}

void bleServiceTick() {
  // 1. Drain deferred control commands
  DeferredCmd cmd;
  while (s_cmdQueue && xQueueReceive(s_cmdQueue, &cmd, 0) == pdTRUE) {
    processDeferredCmd(cmd);
  }

  // 2. Drain BLE OTA chunk buffer & resume timeout
  drainBleOtaRing();

  // 3. Drain Core1 -> Core0 CAN-over-BLE notification queue safely on Core 0
  flushBleCanQueueCore0();

  if (!s_connected || s_bleOtaActive || s_v2Active) return;
  uint32_t now = millis();

  // 4. Optional BLE RSSI / proximity monitor (default OFF)
  if (g_rt.bleRssiDetectActive && (now - s_lastRssiPollMs >= 1000)) {
    s_lastRssiPollMs = now;
#if defined(CONFIG_NIMBLE_ENABLED)
    if (s_connHandle != BLE_HS_CONN_HANDLE_NONE) {
      int8_t rssi = 0;
      if (ble_gap_conn_rssi(s_connHandle, &rssi) == 0) {
        s_peerRssi = rssi;
      }
    }
#elif defined(CONFIG_BLUEDROID_ENABLED)
    if (s_hasPeerAddr) esp_ble_gap_read_rssi(s_peerAddr);
#endif
  }

  // 5. Optional dimcast BLE telemetry push (default OFF, max 5Hz)
  if (g_rt.bleTelemetryActive && (now - s_lastTelePushMs >= 200)) {
    s_lastTelePushMs = now;
    String j = canGetTelemetryJson();
    bleNotifyText(s_chrTelemetry, j);
  }
}

void blePushCanBatch(const CanFrameRecord* frames, size_t count) {
  // Safe to invoke from Core 1 canTask: only enqueues to FreeRTOS queue
  if (!s_bleCanQueue || !s_connected || !s_authed || !g_rt.bleCanSniffActive || s_bleOtaActive || s_v2Active) return;
  if (!frames || count == 0) return;
  for (size_t i = 0; i < count; i++) {
    xQueueSend(s_bleCanQueue, &frames[i], 0);
  }
}

void bleAbortParkedOtaIfAny() {
  if (s_v2Active && s_v2Parked) {
    logf("W", "BLE_OTA", "Aborting parked BLE OTA v2 due to external OTA request");
    resetV2Session();
    otaAbort("Superseded by Wi-Fi OTA");
  }
}

void bleNotifyWifiStatus() {
  if (!s_connected || !s_chrWifiCtrl) return;
  String st = s_wifiCbs.getWifiStatusJson ? s_wifiCbs.getWifiStatusJson() : "{}";
  bleNotifyText(s_chrWifiCtrl, st);
}

BleStats bleGetStats() {
  BleStats st = {};
  st.ready = s_bleReady;
  st.connected = s_connected;
  st.authenticated = s_authed;
  st.peerRssi = s_peerRssi;
  st.nearbyScanCount = s_nearbyScanCount;
  return st;
}
