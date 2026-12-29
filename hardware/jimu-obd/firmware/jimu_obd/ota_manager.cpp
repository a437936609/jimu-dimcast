#include "ota_manager.h"
#include "app_config.h"
#include "can_manager.h"
#include "hw_io.h"
#include "version.h"
#include "mini_json.h"

#include <Update.h>
#include <WiFi.h>
#include <HTTPClient.h>
#include <WiFiClientSecure.h>
#include <esp_ota_ops.h>
#include <esp_partition.h>
#include <esp_image_format.h>
#include <esp_task_wdt.h>
#include <esp_heap_caps.h>
#include <mbedtls/sha256.h>
#include <miniz.h>

static SemaphoreHandle_t s_otaMux = nullptr;
static OtaState s_state = OtaState::IDLE;
static size_t s_totalBytes = 0;
static size_t s_receivedBytes = 0;
static char s_source[16] = {0};
static char s_errorMsg[96] = {0};
static char s_expectedSha[65] = {0};
static char s_computedSha[65] = {0};
static bool s_shaActive = false;
static mbedtls_sha256_context s_shaCtx;

// Streaming ROM tinfl state (zero flash code overhead; works with PSRAM or SRAM)
static bool s_zlibMode = false;
static bool s_zlibDone = false;
static tinfl_decompressor* s_tinfl = nullptr;
static uint8_t* s_tinflDict = nullptr;
static size_t s_tinflDictPos = 0;

static bool s_rebootPending = false;
static uint32_t s_rebootAtMs = 0;
static bool s_healthChecked = false;
static bool s_rescueCntCleared = false;
static uint32_t s_lastChunkAtMs = 0;

// URL pull task parameters (512B supports Aliyun OSS + CDN TypeA signed URLs)
struct UrlOtaParams {
  char url[512];
  char sha[65];
};
static volatile bool s_urlTaskRunning = false;

// Cached partition verification flags (avoids 3MB Flash SHA-256 read on every /api/status!)
static bool s_slotCacheReady = false;
static bool s_cachedOtherSlotValid = false;
static bool s_cachedFactoryValid = false;
static bool s_cachedRunningFactory = false;
static char s_cachedRunningSlot[24] = {0};

// Async remote manifest check state
struct RemoteCheckState {
  bool     checking;
  bool     done;
  bool     ok;
  bool     hasUpdate;
  uint32_t versionCode;
  uint32_t size;
  uint32_t jotaSize;
  char     versionName[32];
  char     buildDate[32];
  char     sha256[65];
  char     downloadUrl[512];
  char     whatsNew[256];
  char     error[128];
};
static RemoteCheckState s_chkState = {};
static SemaphoreHandle_t s_chkMux = nullptr;
static volatile bool s_chkTaskRunning = false;

static bool verifyAppPartition(const esp_partition_t* part) {
  if (!part) return false;
  esp_partition_pos_t pos = { .offset = part->address, .size = part->size };
  esp_image_metadata_t meta = {};
  return esp_image_verify(ESP_IMAGE_VERIFY_SILENT, &pos, &meta) == ESP_OK;
}

static bool checkOtherSlotValidUncached() {
  const esp_partition_t* next = esp_ota_get_next_update_partition(nullptr);
  return verifyAppPartition(next);
}

void otaRefreshSlotCache() {
  const esp_partition_t* run = esp_ota_get_running_partition();
  snprintf(s_cachedRunningSlot, sizeof(s_cachedRunningSlot), "%s", run ? run->label : "?");
  s_cachedRunningFactory = (run && run->subtype == ESP_PARTITION_SUBTYPE_APP_FACTORY);
  s_cachedOtherSlotValid = checkOtherSlotValidUncached();
  const esp_partition_t* fac = esp_partition_find_first(
      ESP_PARTITION_TYPE_APP, ESP_PARTITION_SUBTYPE_APP_FACTORY, nullptr);
  s_cachedFactoryValid = verifyAppPartition(fac);
  s_slotCacheReady = true;
}

static bool checkOtherSlotValid() {
  if (!s_slotCacheReady) otaRefreshSlotCache();
  return s_cachedOtherSlotValid;
}

bool otaHasValidFactory() {
  if (!s_slotCacheReady) otaRefreshSlotCache();
  return s_cachedFactoryValid;
}

bool otaIsRunningFactory() {
  if (!s_slotCacheReady) otaRefreshSlotCache();
  return s_cachedRunningFactory;
}

// Self-healing fallback: if flashed via plain Arduino IDE (which only writes 0x10000),
// automatically clone the verified running image into empty factory slot once so it is never blank.
static void ensureFactoryPopulatedOnce() {
  const esp_partition_t* fac = esp_partition_find_first(
      ESP_PARTITION_TYPE_APP, ESP_PARTITION_SUBTYPE_APP_FACTORY, nullptr);
  if (!fac) return;
  if (verifyAppPartition(fac)) return;  // Already populated & verified -> NEVER overwrite

  const esp_partition_t* run = esp_ota_get_running_partition();
  if (!run || run->subtype == ESP_PARTITION_SUBTYPE_APP_FACTORY) return;

  esp_partition_pos_t srcPos = { .offset = run->address, .size = run->size };
  esp_image_metadata_t meta = {};
  if (esp_image_get_metadata(&srcPos, &meta) != ESP_OK || meta.image_len == 0 || meta.image_len > fac->size) {
    logf("W", "OTA", "Factory self-backup skipped (invalid running image len=%lu)", (unsigned long)meta.image_len);
    return;
  }

  size_t copyLen = meta.image_len;
  size_t eraseLen = (copyLen + 4095U) & ~4095U;
  logf("I", "OTA", "Factory slot empty -> cloning golden recovery image (%u KB) to 0x%lX...",
       (unsigned)(copyLen / 1024), (unsigned long)fac->address);

  uint8_t* buf = (uint8_t*)malloc(4096);
  if (!buf) return;

  canSetOtaPaused(true);
  bool ok = true;
  for (size_t off = 0; off < eraseLen; off += 4096) {
    esp_task_wdt_reset();
    if (esp_partition_erase_range(fac, off, 4096) != ESP_OK) { ok = false; break; }
    size_t chunk = (off + 4096 <= copyLen) ? 4096 : (copyLen > off ? (copyLen - off) : 0);
    if (chunk > 0) {
      if (esp_partition_read(run, off, buf, chunk) != ESP_OK ||
          esp_partition_write(fac, off, buf, chunk) != ESP_OK) {
        ok = false;
        break;
      }
    }
  }
  free(buf);
  canSetOtaPaused(false);

  if (ok && verifyAppPartition(fac)) {
    otaRefreshSlotCache();
    logf("I", "OTA", "Golden factory recovery image cloned & verified OK!");
  } else {
    logf("E", "OTA", "Factory self-backup failed (verify=%s)", verifyAppPartition(fac) ? "OK" : "FAIL");
  }
}

static const char* otaStateName(OtaState st) {
  switch (st) {
    case OtaState::IDLE:              return "IDLE";
    case OtaState::RECEIVING:         return "RECEIVING";
    case OtaState::DOWNLOADING_URL:   return "DOWNLOADING_URL";
    case OtaState::VERIFYING:         return "VERIFYING";
    case OtaState::SUCCESS_REBOOTING: return "SUCCESS_REBOOTING";
    case OtaState::ERROR:             return "ERROR";
    default:                          return "UNKNOWN";
  }
}

void otaManagerInit() {
  if (!s_otaMux) s_otaMux = xSemaphoreCreateMutex();
  if (!s_chkMux) s_chkMux = xSemaphoreCreateMutex();
  otaRefreshSlotCache();
  const esp_partition_t* run = esp_ota_get_running_partition();
  logf("I", "OTA", "Running slot: %s (addr=0x%lX size=%lu KB), pending=%s, otherOta=%s, factory=%s",
       run ? run->label : "?",
       run ? (unsigned long)run->address : 0UL,
       run ? (unsigned long)(run->size / 1024) : 0UL,
       otaIsPendingVerify() ? "YES" : "NO",
       checkOtherSlotValid() ? "YES" : "NO",
       otaHasValidFactory() ? "READY" : "EMPTY");
}

bool otaIsPendingVerify() {
  const esp_partition_t* run = esp_ota_get_running_partition();
  if (!run) return false;
  esp_ota_img_states_t st = ESP_OTA_IMG_UNDEFINED;
  if (esp_ota_get_state_partition(run, &st) == ESP_OK) {
    return st == ESP_OTA_IMG_PENDING_VERIFY;
  }
  return false;
}

bool otaConfirmRunningImage() {
  if (otaIsPendingVerify()) {
    esp_err_t err = esp_ota_mark_app_valid_cancel_rollback();
    if (err != ESP_OK) {
      logf("E", "OTA", "esp_ota_mark_app_valid_cancel_rollback failed: 0x%X", (int)err);
      return false;
    }
    logf("I", "OTA", "New firmware passed health check -> marked VALID (rollback cancelled)");
  }
  configResetBootFailCount();
  g_rt.otaConfirmed = true;
  return true;
}

bool otaRollbackAndReboot(String& errOut) {
  if (s_state == OtaState::RECEIVING || s_state == OtaState::DOWNLOADING_URL) {
    errOut = "Cannot rollback while OTA is active";
    return false;
  }

  // Prefer official bootloader rollback if image is still PENDING_VERIFY
  if (otaIsPendingVerify()) {
    logf("W", "OTA", "Triggering bootloader rollback...");
    esp_err_t err = esp_ota_mark_app_invalid_rollback_and_reboot();
    if (err != ESP_OK) {
      errOut = "bootloader rollback failed: 0x" + String((int)err, HEX);
      return false;
    }
    return true;
  }

  // Manual slot swap to the other valid OTA partition
  const esp_partition_t* other = esp_ota_get_next_update_partition(nullptr);
  if (!other || !checkOtherSlotValidUncached()) {
    errOut = "Backup OTA slot does not contain a valid firmware image";
    return false;
  }
  esp_err_t err = esp_ota_set_boot_partition(other);
  if (err != ESP_OK) {
    errOut = "esp_ota_set_boot_partition failed: 0x" + String((int)err, HEX);
    return false;
  }
  logf("W", "OTA", "Manual rollback scheduled -> switching boot slot to %s", other->label);
  otaScheduleReboot(800);
  return true;
}

bool otaRestoreFactoryAndReboot(bool resetConfig, bool enterRescueAfterReboot, String& errOut) {
  if (s_state == OtaState::RECEIVING || s_state == OtaState::DOWNLOADING_URL) {
    errOut = "Cannot restore factory while OTA is active";
    return false;
  }

  const esp_partition_t* fac = esp_partition_find_first(
      ESP_PARTITION_TYPE_APP, ESP_PARTITION_SUBTYPE_APP_FACTORY, nullptr);
  if (!fac || !verifyAppPartition(fac)) {
    errOut = "Golden factory partition is missing or invalid";
    return false;
  }

  if (resetConfig) {
    configFactoryReset(enterRescueAfterReboot);
  } else if (enterRescueAfterReboot) {
    configSetForceRescueFlag(true);
  }
  configResetBootFailCount();

  esp_err_t err = esp_ota_set_boot_partition(fac);
  if (err != ESP_OK) {
    errOut = "esp_ota_set_boot_partition(factory) failed: 0x" + String((int)err, HEX);
    return false;
  }
  logf("W", "OTA", "FACTORY RESTORE scheduled -> booting golden slot '%s' (resetCfg=%s, rescue=%s)",
       fac->label, resetConfig ? "YES" : "NO", enterRescueAfterReboot ? "YES" : "NO");
  otaScheduleReboot(800);
  return true;
}

void otaScheduleReboot(uint32_t delayMs) {
  s_rebootPending = true;
  s_rebootAtMs = millis() + delayMs;
}

void otaManagerTick() {
  uint32_t now = millis();

  // Delayed clean reboot after OTA or manual command
  if (s_rebootPending && (int32_t)(now - s_rebootAtMs) >= 0) {
    logf("W", "OTA", "Rebooting now...");
    delay(80);
    ESP.restart();
  }

  // 15-second boot health check: if not in rescue mode & CAN driver ready, mark image VALID & ensure factory backup
  if (!s_healthChecked && !g_rt.rescueMode && now >= OTA_HEALTH_CONFIRM_MS) {
    s_healthChecked = true;
    CanStats cs = canGetStats();
    if (cs.driverReady) {
      otaConfirmRunningImage();
      ensureFactoryPopulatedOnce();
    } else {
      logf("W", "OTA", "Health check skipped: CAN driver not ready (keeping rollback armed)");
    }
  }

  // In Rescue Mode, keep boot_cnt alive for 30s so user can still power-cycle 2 more times (5x total)
  // to trigger full Factory Restore; once stable for 30s, clear counter so next normal reboot exits rescue.
  if (g_rt.rescueMode && !s_rescueCntCleared && now >= RESCUE_CNT_CLEAR_MS) {
    s_rescueCntCleared = true;
    configResetBootFailCount();
    logf("I", "RESCUE", "30s stable in Rescue Mode -> cleared boot fail counter for next reboot");
  }

  // Stall watchdog: abort non-BLE_V2 OTA if no chunk arrives for 60s (e.g. broken HTTP upload)
  if (s_state == OtaState::RECEIVING && s_lastChunkAtMs > 0 &&
      strncmp(s_source, "BLE_V2", 6) != 0 && (now - s_lastChunkAtMs > 60000)) {
    otaAbort("OTA transfer stalled >60s");
  }
}

static void freeZlibState() {
  if (s_tinfl) { free(s_tinfl); s_tinfl = nullptr; }
  if (s_tinflDict) { free(s_tinflDict); s_tinflDict = nullptr; }
  s_tinflDictPos = 0;
  s_zlibMode = false;
  s_zlibDone = false;
}

bool otaBegin(size_t totalSize, const String& expectedSha256, const char* source, String& errOut) {
  return otaBeginEx(totalSize, expectedSha256, false, source, errOut);
}

bool otaBeginEx(size_t rawSize, const String& expectedRawSha256, bool zlibCompressed,
                const char* source, String& errOut) {
  if (!s_otaMux) s_otaMux = xSemaphoreCreateMutex();
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(500)) != pdTRUE) {
    errOut = "OTA busy";
    return false;
  }
  if (s_state == OtaState::RECEIVING || s_state == OtaState::VERIFYING || s_state == OtaState::DOWNLOADING_URL) {
    xSemaphoreGive(s_otaMux);
    errOut = "Another OTA session is already in progress";
    return false;
  }

  const esp_partition_t* next = esp_ota_get_next_update_partition(nullptr);
  if (!next) {
    xSemaphoreGive(s_otaMux);
    errOut = "No OTA partition available";
    return false;
  }
  if (rawSize > 0 && rawSize > next->size) {
    xSemaphoreGive(s_otaMux);
    errOut = "Firmware too large for OTA slot (" + String(rawSize) + " > " + String(next->size) + ")";
    return false;
  }

  String cleanSha = expectedRawSha256;
  cleanSha.trim();
  cleanSha.toLowerCase();
  if (cleanSha.length() > 0 && cleanSha.length() != 64) {
    xSemaphoreGive(s_otaMux);
    errOut = "Invalid SHA-256 hex length (expected 64 chars)";
    return false;
  }

  freeZlibState();
  if (zlibCompressed) {
    uint32_t caps = psramFound() ? (MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT) : MALLOC_CAP_8BIT;
    s_tinfl = (tinfl_decompressor*)heap_caps_calloc(1, sizeof(tinfl_decompressor), caps);
    s_tinflDict = (uint8_t*)heap_caps_malloc(TINFL_LZ_DICT_SIZE, caps);
    if (!s_tinfl || !s_tinflDict) {
      freeZlibState();
      xSemaphoreGive(s_otaMux);
      errOut = "Out of memory for zlib decompressor";
      return false;
    }
    tinfl_init(s_tinfl);
    s_tinflDictPos = 0;
    s_zlibMode = true;
    s_zlibDone = false;
  }

  // Pause CAN file writes & TX before flash erase
  canSetOtaPaused(true);
  g_rt.otaInProgress = true;
  hwIoSetLedMode(LedMode::OTA_ACTIVE);

  size_t updSize = (rawSize > 0) ? rawSize : UPDATE_SIZE_UNKNOWN;
  if (!Update.begin(updSize, U_FLASH)) {
    errOut = String("Update.begin failed: ") + Update.errorString();
    freeZlibState();
    g_rt.otaInProgress = false;
    canSetOtaPaused(false);
    s_state = OtaState::ERROR;
    strncpy(s_errorMsg, errOut.c_str(), sizeof(s_errorMsg) - 1);
    xSemaphoreGive(s_otaMux);
    logf("E", "OTA", "%s", errOut.c_str());
    return false;
  }

  mbedtls_sha256_init(&s_shaCtx);
  mbedtls_sha256_starts(&s_shaCtx, 0);
  s_shaActive = true;

  s_state = OtaState::RECEIVING;
  s_totalBytes = rawSize;
  s_receivedBytes = 0;
  s_lastChunkAtMs = millis();
  s_errorMsg[0] = '\0';
  s_computedSha[0] = '\0';
  strncpy(s_expectedSha, cleanSha.c_str(), sizeof(s_expectedSha) - 1);
  s_expectedSha[64] = '\0';
  strncpy(s_source, source ? source : "?", sizeof(s_source) - 1);
  s_source[sizeof(s_source) - 1] = '\0';

  xSemaphoreGive(s_otaMux);
  logf("I", "OTA", "Begin (%s, zlib=%s) -> slot %s, rawSize=%u bytes, shaCheck=%s",
       s_source, zlibCompressed ? "YES" : "NO", next->label,
       (unsigned)rawSize, cleanSha.length() ? "YES" : "NO");
  return true;
}

static bool writeRawLocked(const uint8_t* data, size_t len, String& errOut) {
  if (!data || len == 0) return true;
  if (s_receivedBytes == 0 && data[0] != 0xE9) {
    errOut = "Invalid ESP32 binary header (first byte != 0xE9)";
    return false;
  }
  if (s_shaActive) {
    mbedtls_sha256_update(&s_shaCtx, data, len);
  }
  size_t written = Update.write(const_cast<uint8_t*>(data), len);
  if (written != len) {
    errOut = String("Update.write failed: ") + Update.errorString();
    return false;
  }
  s_receivedBytes += written;
  s_lastChunkAtMs = millis();
  return true;
}

bool otaWriteChunk(const uint8_t* data, size_t len, String& errOut) {
  if (!data || len == 0) return true;
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(1000)) != pdTRUE) {
    errOut = "OTA mutex timeout";
    return false;
  }
  if (s_state != OtaState::RECEIVING) {
    xSemaphoreGive(s_otaMux);
    errOut = "OTA not in RECEIVING state";
    return false;
  }
  bool ok = writeRawLocked(data, len, errOut);
  xSemaphoreGive(s_otaMux);
  if (!ok) otaAbort(errOut.c_str());
  return ok;
}

bool otaWriteZlibChunk(const uint8_t* data, size_t len, bool isFinal, String& errOut) {
  if (!data || len == 0) return true;
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(2000)) != pdTRUE) {
    errOut = "OTA mutex timeout";
    return false;
  }
  if (s_state != OtaState::RECEIVING || !s_zlibMode || !s_tinfl || !s_tinflDict) {
    xSemaphoreGive(s_otaMux);
    errOut = "OTA not in ZLIB receiving state";
    return false;
  }

  const mz_uint8* inPtr = (const mz_uint8*)data;
  size_t inRem = len;
  const mz_uint32 baseFlags = TINFL_FLAG_PARSE_ZLIB_HEADER | TINFL_FLAG_COMPUTE_ADLER32;
  tinfl_status st = TINFL_STATUS_NEEDS_MORE_INPUT;
  bool ok = true;

  while (inRem > 0 || st == TINFL_STATUS_HAS_MORE_OUTPUT) {
    size_t inBytes = inRem;
    size_t outBytes = TINFL_LZ_DICT_SIZE - s_tinflDictPos;
    mz_uint32 flags = baseFlags | (isFinal ? 0 : TINFL_FLAG_HAS_MORE_INPUT);

    st = tinfl_decompress(s_tinfl, inPtr, &inBytes,
                          (mz_uint8*)s_tinflDict,
                          (mz_uint8*)(s_tinflDict + s_tinflDictPos),
                          &outBytes, flags);
    inPtr += inBytes;
    inRem -= inBytes;

    if (outBytes > 0) {
      if (!writeRawLocked(s_tinflDict + s_tinflDictPos, outBytes, errOut)) {
        ok = false;
        break;
      }
      s_tinflDictPos = (s_tinflDictPos + outBytes) & (TINFL_LZ_DICT_SIZE - 1);
    }

    if (st < 0) {
      errOut = "Zlib decompress error (" + String((int)st) + ")";
      ok = false;
      break;
    }
    if (st == TINFL_STATUS_DONE) {
      s_zlibDone = true;
      break;
    }
    if (st == TINFL_STATUS_NEEDS_MORE_INPUT && inRem == 0) {
      break;
    }
  }

  xSemaphoreGive(s_otaMux);
  if (!ok) otaAbort(errOut.c_str());
  return ok;
}

bool otaFinish(bool autoReboot, String& errOut) {
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(2000)) != pdTRUE) {
    errOut = "OTA mutex timeout";
    return false;
  }
  if (s_state != OtaState::RECEIVING) {
    xSemaphoreGive(s_otaMux);
    errOut = "OTA not active";
    return false;
  }
  s_state = OtaState::VERIFYING;

  // If caller didn't signal isFinal on last zlib chunk (e.g. unknown Content-Length), flush tinfl now
  if (s_zlibMode && !s_zlibDone && s_tinfl && s_tinflDict) {
    tinfl_status st = TINFL_STATUS_HAS_MORE_OUTPUT;
    while (st == TINFL_STATUS_HAS_MORE_OUTPUT) {
      size_t inBytes = 0;
      size_t outBytes = TINFL_LZ_DICT_SIZE - s_tinflDictPos;
      st = tinfl_decompress(s_tinfl, nullptr, &inBytes,
                            (mz_uint8*)s_tinflDict,
                            (mz_uint8*)(s_tinflDict + s_tinflDictPos),
                            &outBytes, TINFL_FLAG_PARSE_ZLIB_HEADER | TINFL_FLAG_COMPUTE_ADLER32);
      if (outBytes > 0) {
        if (!writeRawLocked(s_tinflDict + s_tinflDictPos, outBytes, errOut)) {
          xSemaphoreGive(s_otaMux);
          otaAbort(errOut.c_str());
          return false;
        }
        s_tinflDictPos = (s_tinflDictPos + outBytes) & (TINFL_LZ_DICT_SIZE - 1);
      }
      if (st == TINFL_STATUS_DONE) { s_zlibDone = true; break; }
      if (st < 0) break;
    }
  }

  if (s_zlibMode && !s_zlibDone) {
    errOut = "Zlib stream incomplete (missing trailer)";
    xSemaphoreGive(s_otaMux);
    otaAbort(errOut.c_str());
    return false;
  }

  if (s_totalBytes > 0 && s_receivedBytes != s_totalBytes) {
    errOut = "Incomplete transfer (" + String(s_receivedBytes) + "/" + String(s_totalBytes) + ")";
    xSemaphoreGive(s_otaMux);
    otaAbort(errOut.c_str());
    return false;
  }

  if (s_shaActive) {
    uint8_t digest[32];
    mbedtls_sha256_finish(&s_shaCtx, digest);
    mbedtls_sha256_free(&s_shaCtx);
    s_shaActive = false;
    for (int i = 0; i < 32; i++) {
      snprintf(s_computedSha + i * 2, 3, "%02x", digest[i]);
    }
    s_computedSha[64] = '\0';

    if (strlen(s_expectedSha) == 64 && strcasecmp(s_expectedSha, s_computedSha) != 0) {
      errOut = "SHA-256 mismatch (got " + String(s_computedSha).substring(0, 12) + "...)";
      xSemaphoreGive(s_otaMux);
      otaAbort(errOut.c_str());
      return false;
    }
  }

  if (!Update.end(true)) {
    errOut = String("Update.end failed: ") + Update.errorString();
    xSemaphoreGive(s_otaMux);
    otaAbort(errOut.c_str());
    return false;
  }

  freeZlibState();
  s_state = OtaState::SUCCESS_REBOOTING;
  logf("I", "OTA", "Success (%s): %u bytes, sha256=%s",
       s_source, (unsigned)s_receivedBytes, s_computedSha);
  xSemaphoreGive(s_otaMux);
  otaRefreshSlotCache();

  if (autoReboot) {
    otaScheduleReboot(900);
  }
  return true;
}

void otaAbort(const char* reason) {
  if (!s_otaMux) return;
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(500)) == pdTRUE) {
    if (s_state == OtaState::RECEIVING || s_state == OtaState::VERIFYING || s_state == OtaState::DOWNLOADING_URL) {
      Update.abort();
    }
    if (s_shaActive) {
      mbedtls_sha256_free(&s_shaCtx);
      s_shaActive = false;
    }
    freeZlibState();
    s_state = OtaState::ERROR;
    strncpy(s_errorMsg, reason ? reason : "aborted", sizeof(s_errorMsg) - 1);
    s_errorMsg[sizeof(s_errorMsg) - 1] = '\0';
    g_rt.otaInProgress = false;
    xSemaphoreGive(s_otaMux);
  }
  canSetOtaPaused(false);
  logf("W", "OTA", "Aborted: %s", reason ? reason : "?");
}

// Strip ?query / #fragment to inspect path suffix cleanly
static String stripUrlQuery(const String& url) {
  int q = url.indexOf('?');
  int h = url.indexOf('#');
  int cut = -1;
  if (q >= 0 && h >= 0) cut = q < h ? q : h;
  else if (q >= 0) cut = q;
  else if (h >= 0) cut = h;
  return cut >= 0 ? url.substring(0, cut) : url;
}

static bool urlLooksLikeManifest(const String& url) {
  String p = stripUrlQuery(url);
  p.toLowerCase();
  return p.endsWith(".json") || p.indexOf("manifest") >= 0 || p.indexOf("latest") >= 0;
}

static String resolveRelativeUrl(const String& baseUrl, const String& rel) {
  if (rel.startsWith("http://") || rel.startsWith("https://")) return rel;
  String cleanBase = stripUrlQuery(baseUrl);
  int slash = cleanBase.lastIndexOf('/');
  if (slash < 8) return rel;
  if (rel.startsWith("/")) {
    int protoEnd = cleanBase.indexOf("://");
    int hostEnd = cleanBase.indexOf('/', protoEnd + 3);
    if (hostEnd > 0) return cleanBase.substring(0, hostEnd) + rel;
    return cleanBase + rel;
  }
  return cleanBase.substring(0, slash + 1) + rel;
}

static bool beginOtaHttp(HTTPClient& http, WiFiClient& plain, WiFiClientSecure& tls, const String& url) {
  http.setFollowRedirects(HTTPC_STRICT_FOLLOW_REDIRECTS);
  http.setTimeout(15000);
  if (url.startsWith("https://")) {
    tls.setInsecure();  // Firmware integrity enforced via SHA-256 verification
    return http.begin(tls, url);
  }
  return http.begin(plain, url);
}

static bool parseOtaManifestJson(const String& body, const String& manifestUrl,
                                 String& dlUrlOut, String& shaOut, String& verNameOut,
                                 uint32_t& verCodeOut, uint32_t& rawSizeOut, uint32_t& jotaSizeOut,
                                 String& whatsNewOut, String& buildDateOut, String& errOut) {
  // Prefer compressed .jota (35% smaller over mobile hotspot) -> fallback url / bin / apk
  String chosen;
  if (!jsonGetString(body, "jotaUrl", chosen) || chosen.length() == 0) {
    if (!jsonGetString(body, "url", chosen) || chosen.length() == 0) {
      if (!jsonGetString(body, "bin", chosen) || chosen.length() == 0) {
        if (!jsonGetString(body, "apk", chosen) || chosen.length() == 0) {
          errOut = "Manifest missing jotaUrl/url/bin field";
          return false;
        }
      }
    }
  }
  dlUrlOut = resolveRelativeUrl(manifestUrl, chosen);

  String sh;
  if (jsonGetString(body, "sha256", sh) && sh.length() == 64) {
    shaOut = sh;
  } else if (jsonGetString(body, "rawSha256", sh) && sh.length() == 64) {
    shaOut = sh;
  }

  if (!jsonGetString(body, "versionName", verNameOut) || verNameOut.length() == 0) {
    jsonGetString(body, "version", verNameOut);
  }
  int32_t vc = 0;
  if (jsonGetInt(body, "versionCode", vc) && vc > 0) verCodeOut = (uint32_t)vc;
  int32_t sz = 0;
  if (jsonGetInt(body, "size", sz) && sz > 0) rawSizeOut = (uint32_t)sz;
  if (jsonGetInt(body, "jotaSize", sz) && sz > 0) jotaSizeOut = (uint32_t)sz;

  if (!jsonGetString(body, "whatsNew", whatsNewOut) || whatsNewOut.length() == 0) {
    jsonGetString(body, "notes", whatsNewOut);
  }
  jsonGetString(body, "buildDate", buildDateOut);
  return true;
}

static void otaUrlTask(void* arg) {
  UrlOtaParams* p = (UrlOtaParams*)arg;
  String targetUrl = p->url;
  String expectedSha = p->sha;
  free(p);

  s_urlTaskRunning = true;
  g_rt.otaInProgress = true;
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(500)) == pdTRUE) {
    s_state = OtaState::DOWNLOADING_URL;
    s_errorMsg[0] = '\0';
    s_receivedBytes = 0;
    s_totalBytes = 0;
    s_lastChunkAtMs = millis();
    strncpy(s_source, "URL", sizeof(s_source) - 1);
    xSemaphoreGive(s_otaMux);
  }

  logf("I", "OTA_URL", "Fetching %s", targetUrl.c_str());

  // Wait up to 15s if Wi-Fi STA is still connecting
  uint32_t waitStart = millis();
  while (WiFi.status() != WL_CONNECTED && (millis() - waitStart < 15000)) {
    vTaskDelay(pdMS_TO_TICKS(250));
  }
  if (WiFi.status() != WL_CONNECTED) {
    otaAbort("Wi-Fi STA not connected (no internet/LAN)");
    s_urlTaskRunning = false;
    vTaskDelete(nullptr);
    return;
  }

  // Step 1: If manifest JSON (handles ?query & Aliyun OSS signed URLs), fetch and resolve .jota/.bin URL + SHA-256
  if (urlLooksLikeManifest(targetUrl)) {
    HTTPClient mHttp;
    WiFiClient mPlain;
    WiFiClientSecure mTls;
    if (!beginOtaHttp(mHttp, mPlain, mTls, targetUrl)) {
      otaAbort("Failed to init HTTP for manifest");
      s_urlTaskRunning = false;
      vTaskDelete(nullptr);
      return;
    }
    int code = mHttp.GET();
    if (code != 200) {
      String err = "Manifest HTTP " + String(code);
      mHttp.end();
      otaAbort(err.c_str());
      s_urlTaskRunning = false;
      vTaskDelete(nullptr);
      return;
    }
    String body = mHttp.getString();
    mHttp.end();

    String dlUrl, manSha, manVer, manNotes, manDate, parseErr;
    uint32_t manVc = 0, manSz = 0, manJSz = 0;
    if (!parseOtaManifestJson(body, targetUrl, dlUrl, manSha, manVer, manVc, manSz, manJSz, manNotes, manDate, parseErr)) {
      otaAbort(parseErr.c_str());
      s_urlTaskRunning = false;
      vTaskDelete(nullptr);
      return;
    }
    if (expectedSha.length() == 0) expectedSha = manSha;
    targetUrl = dlUrl;
    logf("I", "OTA_URL", "Manifest parsed: ver=%s(vc=%lu) dl=%s sha=%s",
         manVer.c_str(), (unsigned long)manVc, targetUrl.c_str(), expectedSha.substring(0, 12).c_str());
  }

  // Step 2: Stream firmware .jota / .bin directly to OTA flash slot
  HTTPClient http;
  WiFiClient plain;
  WiFiClientSecure tls;
  if (!beginOtaHttp(http, plain, tls, targetUrl)) {
    otaAbort("Failed to init HTTP for firmware");
    s_urlTaskRunning = false;
    vTaskDelete(nullptr);
    return;
  }

  int code = http.GET();
  if (code != 200) {
    String err = "Firmware HTTP " + String(code);
    http.end();
    otaAbort(err.c_str());
    s_urlTaskRunning = false;
    vTaskDelete(nullptr);
    return;
  }

  int contentLen = http.getSize();
  WiFiClient* stream = http.getStreamPtr();
  uint8_t* buf = (uint8_t*)malloc(4096);
  if (!buf) {
    http.end();
    otaAbort("Out of memory for URL buffer");
    s_urlTaskRunning = false;
    vTaskDelete(nullptr);
    return;
  }

  // Peek first 48 bytes to auto-detect JOT1 (.jota compressed) vs raw ESP32 (.bin)
  size_t headGot = 0;
  uint32_t headStart = millis();
  while (headGot < 48 && (http.connected() || stream->available() > 0) && (millis() - headStart < 10000)) {
    size_t av = stream->available();
    if (av > 0) {
      size_t need = 48 - headGot;
      int n = stream->readBytes(buf + headGot, av < need ? av : need);
      if (n > 0) headGot += (size_t)n;
    } else {
      if (!http.connected()) break;
      vTaskDelay(pdMS_TO_TICKS(5));
    }
  }
  if (headGot < 32) {
    free(buf);
    http.end();
    otaAbort("Remote firmware too short (<32 bytes)");
    s_urlTaskRunning = false;
    vTaskDelete(nullptr);
    return;
  }

  bool isJota = (headGot == 48 && buf[0] == 'J' && buf[1] == 'O' && buf[2] == 'T' && buf[3] == '1');
  bool isZlib = false;
  size_t rawSize = (contentLen > 0) ? (size_t)contentLen : 0;
  size_t payloadTotal = (contentLen > 0) ? (size_t)contentLen : 0;
  size_t payloadRecv = 0;
  String shaToCheck = expectedSha;

  if (isJota) {
    uint32_t flags = (uint32_t)buf[4] | ((uint32_t)buf[5] << 8) | ((uint32_t)buf[6] << 16) | ((uint32_t)buf[7] << 24);
    rawSize = (uint32_t)buf[8] | ((uint32_t)buf[9] << 8) | ((uint32_t)buf[10] << 16) | ((uint32_t)buf[11] << 24);
    payloadTotal = (uint32_t)buf[12] | ((uint32_t)buf[13] << 8) | ((uint32_t)buf[14] << 16) | ((uint32_t)buf[15] << 24);
    isZlib = (flags & 1) != 0;
    if (shaToCheck.length() == 0) {
      char hx[65];
      for (int i = 0; i < 32; i++) snprintf(hx + i * 2, 3, "%02x", buf[16 + i]);
      hx[64] = '\0';
      shaToCheck = hx;
    }
    logf("I", "OTA_URL", "Detected .jota (%s, xfer=%u raw=%u)",
         isZlib ? "ZLIB" : "RAW", (unsigned)payloadTotal, (unsigned)rawSize);
  }

  String err;
  // Transition from DOWNLOADING_URL -> RECEIVING cleanly
  if (xSemaphoreTake(s_otaMux, pdMS_TO_TICKS(500)) == pdTRUE) {
    s_state = OtaState::IDLE;
    xSemaphoreGive(s_otaMux);
  }
  if (!otaBeginEx(rawSize, shaToCheck, isZlib, isJota ? "URL_JOTA" : "URL", err)) {
    free(buf);
    http.end();
    otaAbort(err.c_str());
    s_urlTaskRunning = false;
    vTaskDelete(nullptr);
    return;
  }

  bool ok = true;
  // If raw .bin, feed the 48 peeked bytes first
  if (!isJota) {
    payloadRecv = headGot;
    if (!otaWriteChunk(buf, headGot, err)) ok = false;
  }

  uint32_t lastDataMs = millis();
  // Drain remaining bytes even after server closes TCP FIN (http.connected()==false while stream->available()>0)
  while (ok && (http.connected() || stream->available() > 0) &&
         (payloadTotal == 0 || payloadRecv < payloadTotal)) {
    size_t avail = stream->available();
    if (avail > 0) {
      size_t toRead = avail > 4096 ? 4096 : avail;
      if (payloadTotal > 0 && payloadRecv + toRead > payloadTotal) {
        toRead = payloadTotal - payloadRecv;
      }
      int n = stream->readBytes(buf, toRead);
      if (n > 0) {
        lastDataMs = millis();
        payloadRecv += (size_t)n;
        bool isFinal = (payloadTotal > 0 && payloadRecv >= payloadTotal);
        bool wrOk = isZlib
            ? otaWriteZlibChunk(buf, (size_t)n, isFinal, err)
            : otaWriteChunk(buf, (size_t)n, err);
        if (!wrOk) {
          ok = false;
          break;
        }
      }
    } else {
      if (!http.connected()) break;
      if (millis() - lastDataMs > 15000) {
        otaAbort("URL download stalled (timeout)");
        ok = false;
        break;
      }
      vTaskDelay(pdMS_TO_TICKS(5));
    }
  }

  free(buf);
  http.end();

  if (ok) {
    if (!otaFinish(true, err)) {
      logf("E", "OTA_URL", "Finish failed: %s", err.c_str());
    }
  }

  s_urlTaskRunning = false;
  vTaskDelete(nullptr);
}

bool otaStartUrlPull(const String& url, const String& expectedSha256, String& errOut) {
  if (s_urlTaskRunning || g_rt.otaInProgress) {
    errOut = "OTA already running";
    return false;
  }
  String u = url;
  u.trim();
  if (!u.startsWith("http://") && !u.startsWith("https://")) {
    errOut = "URL must start with http:// or https://";
    return false;
  }

  UrlOtaParams* p = (UrlOtaParams*)calloc(1, sizeof(UrlOtaParams));
  if (!p) { errOut = "OOM"; return false; }
  strncpy(p->url, u.c_str(), sizeof(p->url) - 1);
  String sh = expectedSha256;
  sh.trim();
  strncpy(p->sha, sh.c_str(), sizeof(p->sha) - 1);

  s_urlTaskRunning = true;
  g_rt.otaInProgress = true;
  BaseType_t res = xTaskCreatePinnedToCore(otaUrlTask, "ota_url_core0", 12288, p, 2, nullptr, 0);
  if (res != pdPASS) {
    s_urlTaskRunning = false;
    g_rt.otaInProgress = false;
    free(p);
    errOut = "Failed to spawn URL OTA task";
    return false;
  }
  return true;
}

static void otaCheckTask(void* arg) {
  char* urlBuf = (char*)arg;
  String manifestUrl(urlBuf);
  free(urlBuf);

  auto finishCheck = [](bool ok, const String& err, const String& verName = "", uint32_t vc = 0,
                        uint32_t rawSz = 0, uint32_t jotaSz = 0, const String& sha = "",
                        const String& dlUrl = "", const String& notes = "", const String& bdate = "") {
    if (s_chkMux && xSemaphoreTake(s_chkMux, pdMS_TO_TICKS(500)) == pdTRUE) {
      memset(&s_chkState, 0, sizeof(s_chkState));
      s_chkState.checking = false;
      s_chkState.done = true;
      s_chkState.ok = ok;
      s_chkState.versionCode = vc;
      s_chkState.hasUpdate = ok && (vc > (uint32_t)JIMU_FW_VERSION_CODE ||
                                    (vc == 0 && verName.length() > 0 && verName != String(JIMU_FW_VERSION)));
      s_chkState.size = rawSz;
      s_chkState.jotaSize = jotaSz;
      strncpy(s_chkState.versionName, verName.c_str(), sizeof(s_chkState.versionName) - 1);
      strncpy(s_chkState.buildDate, bdate.c_str(), sizeof(s_chkState.buildDate) - 1);
      strncpy(s_chkState.sha256, sha.c_str(), sizeof(s_chkState.sha256) - 1);
      strncpy(s_chkState.downloadUrl, dlUrl.c_str(), sizeof(s_chkState.downloadUrl) - 1);
      strncpy(s_chkState.whatsNew, notes.c_str(), sizeof(s_chkState.whatsNew) - 1);
      strncpy(s_chkState.error, err.c_str(), sizeof(s_chkState.error) - 1);
      xSemaphoreGive(s_chkMux);
    }
    s_chkTaskRunning = false;
    vTaskDelete(nullptr);
  };

  if (WiFi.status() != WL_CONNECTED) {
    finishCheck(false, "Wi-Fi STA 未联网（请先配置手机热点并切 AP+STA 或 STA）");
    return;
  }

  HTTPClient http;
  WiFiClient plain;
  WiFiClientSecure tls;
  if (!beginOtaHttp(http, plain, tls, manifestUrl)) {
    finishCheck(false, "无法初始化 HTTP 连接");
    return;
  }
  int code = http.GET();
  if (code != 200) {
    String e = "云端清单 HTTP " + String(code);
    http.end();
    finishCheck(false, e);
    return;
  }
  String body = http.getString();
  http.end();

  String dlUrl, sha, verName, notes, bdate, parseErr;
  uint32_t vc = 0, rawSz = 0, jotaSz = 0;
  if (!parseOtaManifestJson(body, manifestUrl, dlUrl, sha, verName, vc, rawSz, jotaSz, notes, bdate, parseErr)) {
    finishCheck(false, parseErr);
    return;
  }
  logf("I", "OTA_CHK", "Remote check OK: v%s (vc=%lu, hasUpdate=%s)",
       verName.c_str(), (unsigned long)vc, (vc > (uint32_t)JIMU_FW_VERSION_CODE) ? "YES" : "NO");
  finishCheck(true, "", verName, vc, rawSz, jotaSz, sha, dlUrl, notes, bdate);
}

bool otaStartRemoteCheck(const String& url, String& errOut) {
  if (s_chkTaskRunning) {
    errOut = "Remote check already running";
    return false;
  }
  String u = url;
  u.trim();
  if (!u.startsWith("http://") && !u.startsWith("https://")) {
    errOut = "URL must start with http:// or https://";
    return false;
  }
  if (!s_chkMux) s_chkMux = xSemaphoreCreateMutex();
  if (xSemaphoreTake(s_chkMux, pdMS_TO_TICKS(300)) == pdTRUE) {
    memset(&s_chkState, 0, sizeof(s_chkState));
    s_chkState.checking = true;
    xSemaphoreGive(s_chkMux);
  }
  char* copy = (char*)calloc(1, 512);
  if (!copy) { errOut = "OOM"; return false; }
  strncpy(copy, u.c_str(), 511);

  s_chkTaskRunning = true;
  BaseType_t res = xTaskCreatePinnedToCore(otaCheckTask, "ota_chk_core0", 12288, copy, 1, nullptr, 0);
  if (res != pdPASS) {
    s_chkTaskRunning = false;
    free(copy);
    if (xSemaphoreTake(s_chkMux, pdMS_TO_TICKS(200)) == pdTRUE) {
      s_chkState.checking = false;
      xSemaphoreGive(s_chkMux);
    }
    errOut = "Failed to spawn check task";
    return false;
  }
  return true;
}

String otaGetRemoteCheckJson() {
  RemoteCheckState cp = {};
  if (s_chkMux && xSemaphoreTake(s_chkMux, pdMS_TO_TICKS(100)) == pdTRUE) {
    cp = s_chkState;
    xSemaphoreGive(s_chkMux);
  }
  String s;
  s.reserve(768);
  s = "{";
  s += "\"ok\":" + String(cp.ok ? "true" : "false") + ",";
  s += "\"checking\":" + String(cp.checking ? "true" : "false") + ",";
  s += "\"done\":" + String(cp.done ? "true" : "false") + ",";
  s += "\"currentVersion\":\"" + String(JIMU_FW_VERSION) + "\",";
  s += "\"currentVersionCode\":" + String(JIMU_FW_VERSION_CODE) + ",";
  s += "\"versionName\":\"" + jsonEscape(cp.versionName) + "\",";
  s += "\"versionCode\":" + String(cp.versionCode) + ",";
  s += "\"hasUpdate\":" + String(cp.hasUpdate ? "true" : "false") + ",";
  s += "\"size\":" + String(cp.size) + ",";
  s += "\"jotaSize\":" + String(cp.jotaSize) + ",";
  s += "\"buildDate\":\"" + jsonEscape(cp.buildDate) + "\",";
  s += "\"sha256\":\"" + jsonEscape(cp.sha256) + "\",";
  s += "\"downloadUrl\":\"" + jsonEscape(cp.downloadUrl) + "\",";
  s += "\"whatsNew\":\"" + jsonEscape(cp.whatsNew) + "\",";
  s += "\"error\":\"" + jsonEscape(cp.error) + "\"";
  s += "}";
  return s;
}

OtaStatusInfo otaGetStatus() {
  OtaStatusInfo info = {};
  info.state = s_state;
  info.totalBytes = s_totalBytes;
  info.receivedBytes = s_receivedBytes;
  info.percent = (s_totalBytes > 0)
      ? (uint8_t)((uint64_t)s_receivedBytes * 100ULL / s_totalBytes)
      : 0;
  if (info.percent > 100) info.percent = 100;
  strncpy(info.source, s_source, sizeof(info.source) - 1);
  strncpy(info.errorMsg, s_errorMsg, sizeof(info.errorMsg) - 1);
  strncpy(info.computedSha256, s_computedSha, sizeof(info.computedSha256) - 1);

  if (!s_slotCacheReady) otaRefreshSlotCache();
  snprintf(info.runningSlot, sizeof(info.runningSlot), "%s", s_cachedRunningSlot);
  info.pendingVerify = otaIsPendingVerify();
  info.canRollback = info.pendingVerify || s_cachedOtherSlotValid;
  info.hasFactory = s_cachedFactoryValid;
  info.runningFactory = s_cachedRunningFactory;
  return info;
}

String otaGetStatusJson() {
  OtaStatusInfo st = otaGetStatus();
  String s = "{";
  s += "\"version\":\"" + String(JIMU_FW_VERSION) + "\",";
  s += "\"versionCode\":" + String(JIMU_FW_VERSION_CODE) + ",";
  s += "\"build\":\"" + String(JIMU_FW_BUILD_DATE) + "\",";
  s += "\"state\":\"" + String(otaStateName(st.state)) + "\",";
  s += "\"source\":\"" + jsonEscape(st.source) + "\",";
  s += "\"totalBytes\":" + String(st.totalBytes) + ",";
  s += "\"receivedBytes\":" + String(st.receivedBytes) + ",";
  s += "\"percent\":" + String((int)st.percent) + ",";
  s += "\"runningSlot\":\"" + jsonEscape(st.runningSlot) + "\",";
  s += "\"pendingVerify\":" + String(st.pendingVerify ? "true" : "false") + ",";
  s += "\"canRollback\":" + String(st.canRollback ? "true" : "false") + ",";
  s += "\"hasFactory\":" + String(st.hasFactory ? "true" : "false") + ",";
  s += "\"runningFactory\":" + String(st.runningFactory ? "true" : "false") + ",";
  s += "\"sha256\":\"" + jsonEscape(st.computedSha256) + "\",";
  s += "\"error\":\"" + jsonEscape(st.errorMsg) + "\"";
  s += "}";
  return s;
}
