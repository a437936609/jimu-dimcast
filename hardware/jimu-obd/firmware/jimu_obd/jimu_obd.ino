// JimuOBD Firmware — ESP32-S3 N16R8 Dual-Channel BLE/Wi-Fi OBD Gateway & Sniffer
// Hardware: ESP32-S3 DevKitC-1 N16R8 (16MB Flash, 8MB OPI PSRAM) + SN65HVD230DR (GPIO4=TX, GPIO5=RX)
// Zero third-party library dependencies — pure Arduino-ESP32 3.3.x + ESP-IDF 5.x components.

#include <Arduino.h>
#include <LittleFS.h>
#include <esp_task_wdt.h>
#include <esp_sleep.h>

#include "version.h"
#include "hw_io.h"
#include "app_config.h"
#include "can_manager.h"
#include "ota_manager.h"
#include "ble_service.h"
#include "wifi_web.h"

static void onBootBtnShortPress() {
  canAddMarker("BTN_MARK");
}

static void onBootBtnLongPress3s() {
  if (wifiIsActive()) {
    logf("W", "BTN", "BOOT long-press (3s) -> stopping Wi-Fi");
    wifiStop();
  } else {
    logf("W", "BTN", "BOOT long-press (3s) -> forcing Rescue Wi-Fi AP!");
    String err;
    wifiStartAp(true, err);
  }
}

static void onBootBtnFactory10s() {
  logf("W", "BTN", "BOOT held 10s -> FULL FACTORY RESTORE (golden firmware + default config)!");
  String err;
  if (!otaRestoreFactoryAndReboot(true, true, err)) {
    // Even if factory slot somehow unavailable, reset config & enter rescue AP
    logf("E", "BTN", "Factory slot switch failed (%s) -> resetting config & rebooting", err.c_str());
    configFactoryReset(true);
    otaScheduleReboot(500);
  }
}

static void updateLedPriority() {
  if (g_rt.otaInProgress) {
    hwIoSetLedMode(LedMode::OTA_ACTIVE);
    return;
  }
  CanStats cs = canGetStats();
  if (g_rt.rescueMode || !cs.driverReady) {
    hwIoSetLedMode(LedMode::ERROR_RESCUE);
    return;
  }
  if (g_rt.canWriteUnlocked) {
    hwIoSetLedMode(LedMode::WRITE_UNLOCKED);
    return;
  }
  if (cs.capturing) {
    hwIoSetLedMode(LedMode::RECORDING);
    return;
  }
  if (wifiIsActive()) {
    hwIoSetLedMode(LedMode::WIFI_ON);
    return;
  }
  hwIoSetLedMode(LedMode::IDLE_SAFE);
}

static void initWatchdog() {
#if ESP_IDF_VERSION_MAJOR >= 5
  esp_task_wdt_config_t wdtCfg = {
    .timeout_ms = 15000,
    .idle_core_mask = 0,
    .trigger_panic = true
  };
  esp_err_t err = esp_task_wdt_reconfigure(&wdtCfg);
  if (err == ESP_ERR_INVALID_STATE) {
    esp_task_wdt_init(&wdtCfg);
  }
#else
  esp_task_wdt_init(15, true);
#endif
  esp_task_wdt_add(NULL);
}

static void checkOptionalSleep() {
  // Optional long-term parking sleep (disabled when sleepSilenceSec == 0, default during Phase 0)
  if (g_cfg.sleepSilenceSec == 0) return;
  if (g_rt.rescueMode || g_rt.otaInProgress || wifiIsActive()) return;
  BleStats bs = bleGetStats();
  if (bs.connected) return;
  CanStats cs = canGetStats();
  if (cs.capturing) return;

  uint32_t now = millis();
  uint32_t lastActivity = cs.lastRxMs;
  if (now > g_cfg.sleepSilenceSec * 1000UL && (now - lastActivity) > g_cfg.sleepSilenceSec * 1000UL) {
    logf("I", "PWR", "CAN silent for %lus -> entering Deep Sleep (wake on CAN_RX GPIO%d)",
         (unsigned long)g_cfg.sleepSilenceSec, PIN_CAN_RX_DEFAULT);
    if (g_cfg.canRsPin >= 0) {
      digitalWrite(g_cfg.canRsPin, HIGH);  // Put CAN transceiver into standby
    }
    delay(50);
    // Wake on CAN RX falling edge (dominant pulse) + fallback 5s timer if needed
    esp_sleep_enable_ext0_wakeup((gpio_num_t)PIN_CAN_RX_DEFAULT, 0);
    esp_deep_sleep_start();
  }
}

void setup() {
  Serial.begin(115200);
  delay(250);
  logInit();

  logf("I", "BOOT", "==========================================");
  logf("I", "BOOT", "JimuOBD v%s (built %s)", JIMU_FW_VERSION, JIMU_FW_BUILD_DATE);
  logf("I", "BOOT", "Reset reason: %s | PSRAM: %u KB | Flash: %u MB",
       hwGetResetReasonStr(),
       (unsigned)(ESP.getPsramSize() / 1024),
       (unsigned)(ESP.getFlashChipSize() / (1024 * 1024)));

  // 1. Mount LittleFS (9.81MB data partition labeled 'spiffs' in partitions.csv)
  if (!LittleFS.begin(true, "/littlefs", 10, "spiffs")) {
    logf("E", "FS", "LittleFS mount failed!");
  } else {
    logf("I", "FS", "LittleFS mounted: %u / %u KB used",
         (unsigned)(LittleFS.usedBytes() / 1024),
         (unsigned)(LittleFS.totalBytes() / 1024));
  }

  // 2. Load NVS config & hot-reloadable rules.json
  configInit();
  rulesLoad();

  // 3. Hardware IO (RGB LED + BOOT button)
  hwIoInit(g_cfg.rgbLedPin, g_cfg.rgbBrightness);

  // 4. Multi-level Anti-Brick Detector:
  //    - 3x rapid power cycles (or BOOT held at power-on, or forced rescue flag) -> Rescue Wi-Fi AP (keeps config)
  //    - 5x rapid power cycles -> FULL FACTORY RESTORE (golden factory firmware + reset PIN=753050 + Rescue AP)
  uint8_t fails = configIncrementBootFailCount();
  bool bootHeld = (digitalRead(PIN_BOOT_BTN) == LOW);
  bool forcedRescue = configConsumeForceRescueFlag();

  if (fails >= BOOT_FACTORY_THRESHOLD) {
    logf("W", "RESCUE", "5x RAPID POWER-CYCLE DETECTED (%u) -> FULL FACTORY RESTORE!", (unsigned)fails);
    String err;
    if (!otaIsRunningFactory() && otaHasValidFactory()) {
      otaRestoreFactoryAndReboot(true, true, err);
      delay(900);
      ESP.restart();
    } else {
      // Already on golden factory slot (or no separate factory): reset config & force rescue AP now
      configFactoryReset(false);
      g_rt.rescueMode = true;
    }
  } else if (fails >= BOOT_RESCUE_THRESHOLD || bootHeld || forcedRescue) {
    g_rt.rescueMode = true;
    // Note: keep boot_cnt alive for 30s (cleared in otaManagerTick) so 2 more power cycles reach 5x Factory Restore
    if (bootHeld || forcedRescue) configResetBootFailCount();
    logf("W", "RESCUE", "RESCUE MODE TRIGGERED (bootFails=%u, bootBtn=%s, forced=%s)!",
         (unsigned)fails, bootHeld ? "HELD" : "no", forcedRescue ? "YES" : "no");
  }

  // 5. Watchdog + OTA Manager
  initWatchdog();
  otaManagerInit();

  // 6. Core 1 Real-Time CAN Engine (ALWAYS cold-starts in LISTEN_ONLY!)
  canManagerInit();

  // 7. Wi-Fi Backend (default OFF unless Rescue Mode)
  wifiWebInit();

  // 8. BLE GATT Server (always ready for on-demand Wi-Fi wake & BLE OTA)
  BleWifiCallbacks cbs = {
    .startAp = wifiStartAp,
    .startSta = wifiStartSta,
    .startApSta = wifiStartApSta,
    .stopWifi = wifiStop,
    .getWifiStatusJson = wifiGetStatusJson
  };
  bleServiceInit(cbs);

  // If Rescue Mode triggered -> immediately force Rescue Wi-Fi AP ON
  if (g_rt.rescueMode) {
    String err;
    wifiStartAp(true, err);
  }

  logf("I", "BOOT", "System ready (Mode=%s, WiFi=%s, Sniff=%s, Write=LOCKED)",
       g_rt.rescueMode ? "RESCUE" : "NORMAL_SAFE",
       wifiIsActive() ? "ON" : "OFF",
       g_rt.bleCanSniffActive ? "ON" : "OFF");
}

void loop() {
  esp_task_wdt_reset();

  bleServiceTick();
  wifiWebTick();
  otaManagerTick();
  hwIoTick(onBootBtnShortPress, onBootBtnLongPress3s, onBootBtnFactory10s);
  updateLedPriority();
  checkOptionalSleep();

  delay(2);
}
