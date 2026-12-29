#pragma once

#include <Arduino.h>

#define JIMU_FW_VERSION       "1.1.0"
#define JIMU_FW_VERSION_CODE  10100
#define JIMU_FW_BUILD_DATE    __DATE__ " " __TIME__
#define JIMU_DEVICE_PREFIX    "JimuOBD"

// Hardware pin mapping (matches bench-verified ESP32-S3 DevKitC-1 N16R8 + SN65HVD230)
#define PIN_CAN_TX_DEFAULT    4
#define PIN_CAN_RX_DEFAULT    5
#define PIN_CAN_RS_DEFAULT    -1   // Optional standby pin (e.g., GPIO6); -1 = tied to GND
#define PIN_BOOT_BTN          0    // Onboard BOOT button (active LOW)
#define PIN_RGB_LED_DEFAULT   48   // ESP32-S3 DevKitC-1 v1.0 WS2812 (some boards use 38)

// Safety defaults & Aliyun OSS OTA spec
// Default credentials are deterministically derived from SoftAP MAC last 4 hex chars (lowercase):
//   - Wi-Fi AP WPA2 password : "jimu" + <mac4hex>  (8 chars, e.g. "jimub8b5")
//   - Web Admin / BLE PIN    : "obd"  + <mac4hex>  (7 chars, e.g. "obdb8b5")
// Both can be freely modified in WebUI config or regenerated from MAC.
#define DEFAULT_PIN_PREFIX        "obd"
#define DEFAULT_AP_PASS_PREFIX    "jimu"
#define DEFAULT_PIN_CODE_FALLBACK "753050"
#define DEFAULT_AP_PASS_FALLBACK  "75305088"
#define DEFAULT_CAPTIVE_PORTAL    false
#define DEFAULT_OTA_MANIFEST_URL  "https://jimu.uestcit.com/api/ota/obd/latest.json"
#define DEFAULT_WIFI_IDLE_SEC     900     // 15 minutes auto-off
#define DEFAULT_WRITE_LOCK_SEC    300     // 5 minutes auto-relock
#define DEFAULT_TX_RATE_LIMIT     20      // frames/sec
#define OTA_HEALTH_CONFIRM_MS     15000   // 15s healthy uptime before marking OTA valid
#define BOOT_RESCUE_THRESHOLD     3       // 3 rapid power cycles -> Rescue Wi-Fi AP (keeps config)
#define BOOT_FACTORY_THRESHOLD    5       // 5 rapid power cycles -> Factory firmware + default config
#define RESCUE_CNT_CLEAR_MS       30000   // 30s uptime clears boot fail counter even in Rescue Mode

// BLE GATT UUIDs (Base: A1B2XXXX-4A49-4D55-4F42-443030310000, ASCII "JIMUOBD001")
#define BLE_SVC_CTRL_UUID         "a1b20001-4a49-4d55-4f42-443030310000"
#define BLE_CHR_AUTH_UUID         "a1b21001-4a49-4d55-4f42-443030310000"
#define BLE_CHR_WIFI_CTRL_UUID    "a1b21002-4a49-4d55-4f42-443030310000"
#define BLE_CHR_SYS_STATUS_UUID   "a1b21003-4a49-4d55-4f42-443030310000"
#define BLE_CHR_FEAT_CTRL_UUID    "a1b21004-4a49-4d55-4f42-443030310000"

#define BLE_SVC_CAN_UUID          "a1b20002-4a49-4d55-4f42-443030310000"
#define BLE_CHR_CAN_RX_UUID       "a1b22001-4a49-4d55-4f42-443030310000"
#define BLE_CHR_CAN_TX_UUID       "a1b22002-4a49-4d55-4f42-443030310000"
#define BLE_CHR_TELEMETRY_UUID    "a1b22003-4a49-4d55-4f42-443030310000"

#define BLE_SVC_OTA_UUID          "a1b20003-4a49-4d55-4f42-443030310000"
#define BLE_CHR_OTA_CTRL_UUID     "a1b23001-4a49-4d55-4f42-443030310000"
#define BLE_CHR_OTA_DATA_UUID     "a1b23002-4a49-4d55-4f42-443030310000"
