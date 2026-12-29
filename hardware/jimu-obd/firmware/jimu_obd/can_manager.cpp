#include "can_manager.h"
#include "app_config.h"
#include "version.h"
#include "hw_io.h"
#include "mini_json.h"

#include <LittleFS.h>
#include <esp_heap_caps.h>
#include <esp_task_wdt.h>

// -------- PSRAM Ring Buffer --------
static CanFrameRecord* s_ring = nullptr;
static size_t s_ringCap = 0;
static volatile uint32_t s_ringWriteIdx = 0;
static volatile uint32_t s_ringSeq = 0;
static volatile size_t s_ringCount = 0;

// -------- Delta Diff Table --------
static constexpr size_t MAX_DELTA_IDS = 256;
struct DeltaEntry {
  uint32_t id;
  uint8_t  dlc;
  uint8_t  ext;
  uint8_t  lastData[8];
  uint8_t  prevData[8];
  uint32_t byteChangeMs[8];
  uint32_t count;
  uint32_t lastTsMs;
  float    periodMs;
};
static DeltaEntry* s_delta = nullptr;
static size_t s_deltaCount = 0;

// -------- Event Markers Ring --------
static constexpr size_t MAX_MARKERS = 64;
struct MarkerItem {
  uint32_t tsMs;
  uint32_t seq;
  char     label[32];
};
static MarkerItem s_markers[MAX_MARKERS];
static size_t s_markerHead = 0;
static size_t s_markerCount = 0;

// -------- Capture State --------
static volatile bool s_capturing = false;
static File     s_capFile;
static char     s_capPath[48] = {0};
static uint32_t s_capStartSeq = 0;
static uint32_t s_capWriteSeq = 0;
static uint32_t s_capFrames = 0;
static uint32_t s_lastHeadroomCheckMs = 0;
static volatile uint32_t s_fsMutationGen = 1;

// -------- Async Blackbox Export Job --------
struct BlackboxJobState {
  bool     running;
  bool     done;
  bool     ok;
  uint8_t  percent;
  uint32_t frames;
  char     file[48];
  char     error[96];
};
struct BlackboxJobArgs {
  uint32_t seconds;
  char     tag[20];
};
static BlackboxJobState s_bbJob = {};
static volatile bool s_bbAbortRequested = false;

// -------- Stats & Concurrency --------
static SemaphoreHandle_t s_canMux = nullptr;
static SemaphoreHandle_t s_markerMux = nullptr;
static SemaphoreHandle_t s_fsMux = nullptr;
static SemaphoreHandle_t s_bbMux = nullptr;
static bool     s_driverReady = false;
static bool     s_normalMode = false;
static uint32_t s_curBitrate = 500000;
static volatile bool s_otaPaused = false;

static uint64_t s_rxTotal = 0;
static uint64_t s_txTotal = 0;
static uint32_t s_rxDropped = 0;
static uint32_t s_rxSecCount = 0;
static uint32_t s_rxRatePerSec = 0;
static uint32_t s_lastRateMs = 0;
static uint32_t s_lastRxMs = 0;
static uint32_t s_busErrCount = 0;

// TX rate limiter (1s sliding window)
static uint32_t s_txWindowStartMs = 0;
static uint32_t s_txWindowCount = 0;

// Telemetry & OBD polling
static TelemetrySnapshot s_tele = {};
static uint32_t s_lastObdPollMs = 0;
static size_t   s_obdPollIdx = 0;

// BLE push callback & mini batch
static CanBlePushFn s_blePushFn = nullptr;
static CanFrameRecord s_bleBatch[12];
static size_t s_bleBatchLen = 0;
static uint32_t s_lastBleFlushMs = 0;

// -------- Helpers --------
static twai_timing_config_t makeTiming(uint32_t bps) {
  switch (bps) {
    case 125000:  return TWAI_TIMING_CONFIG_125KBITS();
    case 250000:  return TWAI_TIMING_CONFIG_250KBITS();
    case 1000000: return TWAI_TIMING_CONFIG_1MBITS();
    case 500000:
    default:      return TWAI_TIMING_CONFIG_500KBITS();
  }
}

static bool passesRxFilter(uint32_t id) {
  if (g_rules.filterMode == 0 || g_rules.filterCount == 0) return true;
  bool found = false;
  for (size_t i = 0; i < g_rules.filterCount; i++) {
    if (g_rules.filterIds[i] == id) { found = true; break; }
  }
  return (g_rules.filterMode == 1) ? found : !found;
}

static bool passesTxGuard(uint32_t id, String& errOut) {
  for (size_t i = 0; i < g_rules.txBlacklistCount; i++) {
    if (g_rules.txBlacklistIds[i] == id) {
      errOut = "CAN ID blocked by txBlacklistIds";
      return false;
    }
  }
  if (g_rules.txWhitelistEnabled) {
    bool ok = false;
    for (size_t i = 0; i < g_rules.txWhitelistCount; i++) {
      if (g_rules.txWhitelistIds[i] == id) { ok = true; break; }
    }
    if (!ok) {
      errOut = "CAN ID not in txWhitelistIds";
      return false;
    }
  }
  return true;
}

static void parseObdResponseIfAny(uint32_t id, uint8_t dlc, const uint8_t* d, uint32_t nowMs) {
  // Standard 11-bit OBD-II ECU response: 0x7E8..0x7EF
  if (id < 0x7E8 || id > 0x7EF || dlc < 4) return;
  uint8_t mode = d[1];
  uint8_t pid  = d[2];
  if (mode != 0x41) return;  // Mode 01 response = 0x41

  uint8_t A = d[3];
  uint8_t B = (dlc >= 5) ? d[4] : 0;
  switch (pid) {
    case 0x0C:  // RPM
      s_tele.rpm = ((float)((uint16_t)A * 256U + B)) / 4.0f;
      s_tele.validMask |= (1U << 0);
      break;
    case 0x0D:  // Speed km/h
      s_tele.speedKmh = (float)A;
      s_tele.validMask |= (1U << 1);
      break;
    case 0x05:  // Coolant temp
      s_tele.coolantC = (float)A - 40.0f;
      s_tele.validMask |= (1U << 2);
      break;
    case 0x11:  // Throttle %
      s_tele.throttlePct = ((float)A * 100.0f) / 255.0f;
      s_tele.validMask |= (1U << 3);
      break;
    case 0x0F:  // Intake air temp
      s_tele.intakeC = (float)A - 40.0f;
      s_tele.validMask |= (1U << 4);
      break;
    case 0x5C:  // Engine oil temp
      s_tele.oilTempC = (float)A - 40.0f;
      s_tele.validMask |= (1U << 5);
      break;
    case 0x42:  // Control module voltage
      s_tele.voltageV = ((float)((uint16_t)A * 256U + B)) / 1000.0f;
      s_tele.validMask |= (1U << 6);
      break;
    default:
      return;
  }
  s_tele.lastUpdateMs = nowMs;
}

static void updateDeltaEntry(const CanFrameRecord& rec) {
  if (!s_delta) return;
  uint8_t ext = (rec.flags & CAN_FLAG_EXT) ? 1 : 0;
  DeltaEntry* entry = nullptr;
  for (size_t i = 0; i < s_deltaCount; i++) {
    if (s_delta[i].id == rec.id && s_delta[i].ext == ext) {
      entry = &s_delta[i];
      break;
    }
  }
  if (!entry) {
    if (s_deltaCount >= MAX_DELTA_IDS) return;
    entry = &s_delta[s_deltaCount++];
    memset(entry, 0, sizeof(DeltaEntry));
    entry->id = rec.id;
    entry->ext = ext;
    entry->dlc = rec.dlc;
    memcpy(entry->lastData, rec.data, 8);
    memcpy(entry->prevData, rec.data, 8);
    entry->count = 1;
    entry->lastTsMs = rec.tsMs;
    entry->periodMs = 0;
    return;
  }

  uint32_t dt = rec.tsMs - entry->lastTsMs;
  if (dt > 0 && dt < 60000) {
    entry->periodMs = (entry->periodMs <= 0.1f) ? (float)dt : (entry->periodMs * 0.8f + (float)dt * 0.2f);
  }
  entry->lastTsMs = rec.tsMs;
  entry->count++;
  entry->dlc = rec.dlc;

  for (uint8_t i = 0; i < 8 && i < rec.dlc; i++) {
    if (entry->lastData[i] != rec.data[i]) {
      entry->prevData[i] = entry->lastData[i];
      entry->lastData[i] = rec.data[i];
      entry->byteChangeMs[i] = rec.tsMs;
    }
  }
}

static void pushRingRecord(const CanFrameRecord& recIn) {
  if (!s_ring || s_ringCap == 0) return;
  CanFrameRecord rec = recIn;
  uint32_t nextSeq = s_ringSeq + 1;
  s_ringSeq = nextSeq;
  rec.seq = nextSeq;
  s_ring[s_ringWriteIdx] = rec;
  s_ringWriteIdx = (s_ringWriteIdx + 1) % s_ringCap;
  if (s_ringCount < s_ringCap) s_ringCount = s_ringCount + 1;

  if (!(rec.flags & CAN_FLAG_MARKER)) {
    updateDeltaEntry(rec);
  }
}

static void formatSavvyCanCsvLine(const CanFrameRecord& r, char* out, size_t outSize) {
  // SavvyCAN Native CSV: Time Stamp,ID,Extended,Dir,Bus,LEN,D1,D2,D3,D4,D5,D6,D7,D8
  uint64_t tsUs = (uint64_t)r.tsMs * 1000ULL;
  bool ext = (r.flags & CAN_FLAG_EXT) != 0;
  bool tx  = (r.flags & CAN_FLAG_TX) != 0;
  snprintf(out, outSize,
           "%llu,%08lX,%s,%s,0,%u,%02X,%02X,%02X,%02X,%02X,%02X,%02X,%02X\n",
           (unsigned long long)tsUs,
           (unsigned long)r.id,
           ext ? "true" : "false",
           tx ? "Tx" : "Rx",
           (unsigned)r.dlc,
           r.dlc > 0 ? r.data[0] : 0,
           r.dlc > 1 ? r.data[1] : 0,
           r.dlc > 2 ? r.data[2] : 0,
           r.dlc > 3 ? r.data[3] : 0,
           r.dlc > 4 ? r.data[4] : 0,
           r.dlc > 5 ? r.data[5] : 0,
           r.dlc > 6 ? r.data[6] : 0,
           r.dlc > 7 ? r.data[7] : 0);
}

static void writeMarkersSidecar(const char* csvPath, uint32_t minSeq, uint32_t maxSeq) {
  String metaPath = String(csvPath) + ".marks.json";
  String json = "[\n";
  bool first = true;
  if (s_markerMux && xSemaphoreTake(s_markerMux, pdMS_TO_TICKS(100)) == pdTRUE) {
    size_t total = s_markerCount;
    size_t start = (s_markerHead + MAX_MARKERS - total) % MAX_MARKERS;
    for (size_t i = 0; i < total; i++) {
      const MarkerItem& m = s_markers[(start + i) % MAX_MARKERS];
      if (m.seq >= minSeq && m.seq <= maxSeq) {
        if (!first) json += ",\n";
        first = false;
        json += "  {\"tsMs\":" + String(m.tsMs) + ",\"seq\":" + String(m.seq) +
                ",\"label\":\"" + jsonEscape(m.label) + "\"}";
      }
    }
    xSemaphoreGive(s_markerMux);
  }
  json += "\n]\n";
  File mf = LittleFS.open(metaPath, FILE_WRITE);
  if (mf) {
    mf.print(json);
    mf.close();
  }
}

// Copies up to 64 frames out of PSRAM ring under short s_canMux (<0.2ms),
// then formats & writes to LittleFS under s_fsMux WITHOUT holding s_canMux!
static size_t flushCaptureSlice(bool forceDrainAll) {
  if (s_otaPaused || !s_ring || !s_canMux || !s_fsMux) return 0;

  static CanFrameRecord s_sliceBuf[64];
  size_t totalWritten = 0;

  do {
    size_t copied = 0;
    bool active = false;
    if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(15)) == pdTRUE) {
      active = s_capturing || forceDrainAll;
      if (active) {
        uint32_t latest = s_ringSeq;
        if (s_capWriteSeq < latest && s_ringCount > 0) {
          uint32_t available = latest - s_capWriteSeq;
          if (available > s_ringCount) {
            s_rxDropped += (available - (uint32_t)s_ringCount);
            s_capWriteSeq = latest - (uint32_t)s_ringCount;
          }
          uint32_t batch = latest - s_capWriteSeq;
          if (batch > 64) batch = 64;
          uint32_t oldestSeq = latest - (uint32_t)s_ringCount + 1;
          size_t oldestIdx = (s_ringWriteIdx + s_ringCap - s_ringCount) % s_ringCap;
          for (uint32_t i = 0; i < batch; i++) {
            uint32_t targetSeq = s_capWriteSeq + 1 + i;
            if (targetSeq < oldestSeq) continue;
            size_t offset = (size_t)(targetSeq - oldestSeq);
            const CanFrameRecord& r = s_ring[(oldestIdx + offset) % s_ringCap];
            if (r.flags & CAN_FLAG_MARKER) continue;
            s_sliceBuf[copied++] = r;
          }
          s_capWriteSeq += batch;
        }
      }
      xSemaphoreGive(s_canMux);
    }

    if (copied == 0) break;

    if (xSemaphoreTake(s_fsMux, pdMS_TO_TICKS(200)) == pdTRUE) {
      if (s_capFile) {
        uint32_t now = millis();
        if (now - s_lastHeadroomCheckMs >= 5000) {
          s_lastHeadroomCheckMs = now;
          size_t fsTotal = LittleFS.totalBytes();
          size_t fsUsed  = LittleFS.usedBytes();
          if (fsTotal > 262144 && (fsTotal - fsUsed) < 262144) {
            s_capFile.close();
            s_capturing = false;
            s_fsMutationGen = s_fsMutationGen + 1;
            xSemaphoreGive(s_fsMux);
            logf("W", "CAP", "LittleFS headroom <256KB -> auto-stopped capture %s (%lu frames)",
                 s_capPath, (unsigned long)s_capFrames);
            return totalWritten;
          }
        }

        char line[96];
        for (size_t i = 0; i < copied; i++) {
          formatSavvyCanCsvLine(s_sliceBuf[i], line, sizeof(line));
          if (s_capFile.print(line) == 0) {
            s_capFile.close();
            s_capturing = false;
            s_fsMutationGen = s_fsMutationGen + 1;
            xSemaphoreGive(s_fsMux);
            logf("E", "CAP", "LittleFS write failed (disk full?) -> auto-stopped %s", s_capPath);
            return totalWritten;
          }
          s_capFrames++;
          totalWritten++;
        }
      }
      xSemaphoreGive(s_fsMux);
    }
    if (!forceDrainAll) break;
  } while (totalWritten < 2048);

  return totalWritten;
}

static bool installTwaiLocked(uint32_t bitrate, bool normalMode, String& errOut) {
  if (s_driverReady) {
    twai_stop();
    twai_driver_uninstall();
    s_driverReady = false;
  }

  if (g_cfg.canRsPin >= 0) {
    pinMode(g_cfg.canRsPin, OUTPUT);
    digitalWrite(g_cfg.canRsPin, LOW);  // Normal active transceiver mode
  }

  twai_mode_t mode = normalMode ? TWAI_MODE_NORMAL : TWAI_MODE_LISTEN_ONLY;
  twai_general_config_t g = TWAI_GENERAL_CONFIG_DEFAULT(
      (gpio_num_t)PIN_CAN_TX_DEFAULT,
      (gpio_num_t)PIN_CAN_RX_DEFAULT,
      mode);
  g.rx_queue_len = 128;
  g.tx_queue_len = 16;

  twai_timing_config_t t = makeTiming(bitrate);
  twai_filter_config_t f = TWAI_FILTER_CONFIG_ACCEPT_ALL();

  esp_err_t e1 = twai_driver_install(&g, &t, &f);
  if (e1 != ESP_OK) {
    errOut = "twai_driver_install failed: 0x" + String((int)e1, HEX);
    logf("E", "CAN", "%s", errOut.c_str());
    return false;
  }
  esp_err_t e2 = twai_start();
  if (e2 != ESP_OK) {
    twai_driver_uninstall();
    errOut = "twai_start failed: 0x" + String((int)e2, HEX);
    logf("E", "CAN", "%s", errOut.c_str());
    return false;
  }

  s_driverReady = true;
  s_normalMode = normalMode;
  s_curBitrate = bitrate;
  logf("I", "CAN", "TWAI started (%s, %lu bps, TX=GPIO%d RX=GPIO%d)",
       normalMode ? "NORMAL" : "LISTEN_ONLY",
       (unsigned long)bitrate, PIN_CAN_TX_DEFAULT, PIN_CAN_RX_DEFAULT);
  return true;
}

static void appendTxAudit(uint32_t id, bool ext, uint8_t dlc, const uint8_t* data,
                          const char* sourceTag, const char* result) {
  if (s_otaPaused) return;
  // Skip high-frequency periodic Mode 01 polls to prevent LittleFS flash wear
  if (sourceTag && strcmp(sourceTag, "POLL") == 0 && strcmp(result, "OK") == 0) return;

  // Auto-rotate audit log if > 256 KB
  if (LittleFS.exists("/tx_audit.log")) {
    File chk = LittleFS.open("/tx_audit.log", FILE_READ);
    size_t sz = chk ? chk.size() : 0;
    if (chk) chk.close();
    if (sz > 262144) {
      LittleFS.remove("/tx_audit.prev.log");
      LittleFS.rename("/tx_audit.log", "/tx_audit.prev.log");
    }
  }

  File f = LittleFS.open("/tx_audit.log", FILE_APPEND);
  if (!f) return;
  char line[140];
  int pos = snprintf(line, sizeof(line), "%lu,%s,%s,%08lX,%u,",
                     (unsigned long)millis(), sourceTag ? sourceTag : "?",
                     ext ? "EXT" : "STD", (unsigned long)id, (unsigned)dlc);
  for (uint8_t i = 0; i < dlc && i < 8; i++) {
    pos += snprintf(line + pos, sizeof(line) - pos, "%02X", data[i]);
  }
  snprintf(line + pos, sizeof(line) - pos, ",%s\n", result);
  f.print(line);
  f.close();
}

// -------- Core 1 Real-Time CAN Task --------
static void canTask(void* arg) {
  (void)arg;
  esp_task_wdt_add(NULL);
  s_lastRateMs = millis();

  uint32_t lastFlushMs = 0;
  uint32_t lastHealthMs = 0;

  for (;;) {
    esp_task_wdt_reset();
    uint32_t now = millis();

    if (s_otaPaused) {
      vTaskDelay(pdMS_TO_TICKS(50));
      continue;
    }

    // 1. Auto-relock write gate when timer expires
    if (g_rt.canWriteUnlocked && (int32_t)(now - g_rt.canWriteUnlockUntilMs) >= 0) {
      logf("W", "CAN", "Write gate timer expired -> auto-relocking to LISTEN_ONLY");
      String err;
      canSetWriteGate(false, err);
    }

    // 2. Drain TWAI hardware RX FIFO into PSRAM ring
    if (s_driverReady) {
      twai_message_t rx;
      int burst = 0;
      while (burst < 64 && twai_receive(&rx, 0) == ESP_OK) {
        burst++;
        s_rxTotal++;
        s_rxSecCount++;
        s_lastRxMs = now;

        if (!passesRxFilter(rx.identifier)) continue;

        CanFrameRecord rec = {};
        rec.tsMs = now;
        rec.id = rx.identifier;
        rec.dlc = rx.data_length_code > 8 ? 8 : rx.data_length_code;
        rec.flags = (rx.extd ? CAN_FLAG_EXT : 0) | (rx.rtr ? CAN_FLAG_RTR : 0);
        memcpy(rec.data, rx.data, rec.dlc);

        if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(5)) == pdTRUE) {
          pushRingRecord(rec);
          parseObdResponseIfAny(rec.id, rec.dlc, rec.data, now);
          xSemaphoreGive(s_canMux);
        }

        if (g_rt.bleCanSniffActive && s_blePushFn) {
          if (s_bleBatchLen < 12) {
            s_bleBatch[s_bleBatchLen++] = rec;
          }
          if (s_bleBatchLen >= 10) {
            s_blePushFn(s_bleBatch, s_bleBatchLen);
            s_bleBatchLen = 0;
            s_lastBleFlushMs = now;
          }
        }
      }
    }

    // Flush remaining BLE CAN batch every 40ms
    if (s_bleBatchLen > 0 && (now - s_lastBleFlushMs >= 40)) {
      if (g_rt.bleCanSniffActive && s_blePushFn) {
        s_blePushFn(s_bleBatch, s_bleBatchLen);
      }
      s_bleBatchLen = 0;
      s_lastBleFlushMs = now;
    }

    // 3. Optional OBD-II Mode 01 auto-poll (ONLY when write-gate unlocked & enabled)
    if (g_rt.canWriteUnlocked && g_cfg.obdPollEnabled && !g_rt.rescueMode &&
        g_rules.obdPollPidCount > 0 && (now - s_lastObdPollMs >= g_rules.obdPollIntervalMs)) {
      s_lastObdPollMs = now;
      uint8_t pid = g_rules.obdPollPids[s_obdPollIdx % g_rules.obdPollPidCount];
      s_obdPollIdx++;
      String err;
      canSendObdMode01Probe(pid, "POLL", err);
    }

    // 4. Flush LittleFS capture buffer periodically (copies briefly under s_canMux, writes outside lock)
    if (s_capturing && (now - lastFlushMs >= 100)) {
      lastFlushMs = now;
      flushCaptureSlice(false);
    }

    // 5. Update RX rate & recover Bus-Off every 1 second
    if (now - s_lastRateMs >= 1000) {
      s_rxRatePerSec = s_rxSecCount;
      s_rxSecCount = 0;
      s_lastRateMs = now;
    }
    if (s_driverReady && (now - lastHealthMs >= 1000)) {
      lastHealthMs = now;
      twai_status_info_t st;
      if (twai_get_status_info(&st) == ESP_OK) {
        s_busErrCount = st.bus_error_count;
        if (st.state == TWAI_STATE_BUS_OFF) {
          logf("W", "CAN", "TWAI BUS_OFF detected, initiating recovery...");
          twai_initiate_recovery();
        } else if (st.state == TWAI_STATE_STOPPED) {
          twai_start();
        }
      }
    }

    vTaskDelay(pdMS_TO_TICKS(2));
  }
}

// -------- Public API --------
bool canManagerInit() {
  if (!s_canMux) s_canMux = xSemaphoreCreateMutex();
  if (!s_markerMux) s_markerMux = xSemaphoreCreateMutex();
  if (!s_fsMux) s_fsMux = xSemaphoreCreateMutex();
  if (!s_bbMux) s_bbMux = xSemaphoreCreateMutex();

  // Allocate 4MB PSRAM ring buffer (131,072 * 32B) with graceful SRAM fallback
  if (!s_ring) {
    if (psramFound()) {
      s_ringCap = 131072;
      s_ring = (CanFrameRecord*)heap_caps_malloc(
          s_ringCap * sizeof(CanFrameRecord), MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    }
    if (!s_ring) {
      s_ringCap = 1024;
      s_ring = (CanFrameRecord*)malloc(s_ringCap * sizeof(CanFrameRecord));
    }
  }
  if (!s_delta) {
    s_delta = (DeltaEntry*)calloc(MAX_DELTA_IDS, sizeof(DeltaEntry));
  }

  logf("I", "CAN", "Ring buffer: %u frames (%u KB, PSRAM=%s)",
       (unsigned)s_ringCap,
       (unsigned)((s_ringCap * sizeof(CanFrameRecord)) / 1024),
       psramFound() ? "YES" : "NO");

  // Cold boot ALWAYS starts in TWAI_MODE_LISTEN_ONLY!
  String err;
  bool ok = false;
  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(200)) == pdTRUE) {
    ok = installTwaiLocked(g_cfg.canBitrate, false, err);
    xSemaphoreGive(s_canMux);
  }

  // Launch real-time CAN task pinned to Core 1 (8KB stack for safe LittleFS + logf headroom)
  xTaskCreatePinnedToCore(canTask, "can_rx_core1", 8192, nullptr, 3, nullptr, 1);
  return ok;
}

bool canReconfigureBitrate(uint32_t bitrate, String& errOut) {
  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(500)) != pdTRUE) {
    errOut = "CAN mutex busy";
    return false;
  }
  bool ok = installTwaiLocked(bitrate, s_normalMode, errOut);
  xSemaphoreGive(s_canMux);
  return ok;
}

bool canSetWriteGate(bool unlock, String& errOut) {
  if (unlock) {
    if (g_rt.rescueMode) {
      errOut = "Write blocked in RESCUE mode";
      return false;
    }
    if (!g_cfg.canWriteAllowedConfig) {
      errOut = "Write disabled in config (enable canWriteAllowedConfig first)";
      return false;
    }
  }

  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(500)) != pdTRUE) {
    errOut = "CAN mutex busy";
    return false;
  }
  bool ok = installTwaiLocked(s_curBitrate, unlock, errOut);
  if (ok) {
    g_rt.canWriteUnlocked = unlock;
    g_rt.canWriteUnlockUntilMs = unlock ? (millis() + g_cfg.writeLockTimeoutSec * 1000UL) : 0;
    logf("W", "CAN", "Write gate %s (ttl=%lus)",
         unlock ? "UNLOCKED [NORMAL]" : "LOCKED [LISTEN_ONLY]",
         unlock ? (unsigned long)g_cfg.writeLockTimeoutSec : 0UL);
  }
  xSemaphoreGive(s_canMux);
  return ok;
}

bool canSendFrame(uint32_t id, bool ext, uint8_t dlc, const uint8_t* data,
                  const char* sourceTag, String& errOut) {
  if (g_rt.rescueMode) { errOut = "Blocked in RESCUE mode"; return false; }
  if (s_otaPaused) { errOut = "Paused during OTA"; return false; }
  if (!g_cfg.canWriteAllowedConfig || !g_rt.canWriteUnlocked || !s_normalMode) {
    errOut = "CAN write gate locked (LISTEN_ONLY)";
    return false;
  }
  if (dlc > 8) { errOut = "Invalid DLC (>8)"; return false; }
  if (!passesTxGuard(id, errOut)) {
    appendTxAudit(id, ext, dlc, data, sourceTag, "BLOCKED_RULE");
    return false;
  }

  // Sliding 1-second rate limiter
  uint32_t now = millis();
  if (now - s_txWindowStartMs >= 1000) {
    s_txWindowStartMs = now;
    s_txWindowCount = 0;
  }
  if (s_txWindowCount >= g_cfg.txRateLimitPerSec) {
    errOut = "TX rate limit exceeded";
    appendTxAudit(id, ext, dlc, data, sourceTag, "RATE_LIMIT");
    return false;
  }
  s_txWindowCount++;

  // Extend write-lock idle window on active authorized TX
  g_rt.canWriteUnlockUntilMs = now + g_cfg.writeLockTimeoutSec * 1000UL;

  twai_message_t tx = {};
  tx.identifier = id;
  tx.extd = ext ? 1 : 0;
  tx.data_length_code = dlc;
  if (data && dlc > 0) memcpy(tx.data, data, dlc);

  esp_err_t res = twai_transmit(&tx, pdMS_TO_TICKS(100));
  if (res != ESP_OK) {
    errOut = "twai_transmit err 0x" + String((int)res, HEX);
    appendTxAudit(id, ext, dlc, data, sourceTag, errOut.c_str());
    return false;
  }

  s_txTotal++;
  CanFrameRecord rec = {};
  rec.tsMs = now;
  rec.id = id;
  rec.dlc = dlc;
  rec.flags = CAN_FLAG_TX | (ext ? CAN_FLAG_EXT : 0);
  if (data && dlc > 0) memcpy(rec.data, data, dlc);

  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(10)) == pdTRUE) {
    pushRingRecord(rec);
    xSemaphoreGive(s_canMux);
  }
  appendTxAudit(id, ext, dlc, data, sourceTag, "OK");
  return true;
}

bool canSendObdMode01Probe(uint8_t pid, const char* sourceTag, String& errOut) {
  uint8_t payload[8] = { 0x02, 0x01, pid, 0x00, 0x00, 0x00, 0x00, 0x00 };
  return canSendFrame(0x7DF, false, 8, payload, sourceTag, errOut);
}

void canSetOtaPaused(bool paused) {
  if (paused) {
    // Abort any running async blackbox export before flash erase
    s_bbAbortRequested = true;
    uint32_t w0 = millis();
    while (s_bbJob.running && (millis() - w0 < 2000)) {
      vTaskDelay(pdMS_TO_TICKS(10));
    }
    // Flush & close active capture BEFORE setting s_otaPaused=true so final buffered frames aren't skipped!
    if (s_capturing) {
      String f; uint32_t cnt = 0;
      canStopCapture(f, cnt);
    }
    if (g_rt.canWriteUnlocked) {
      String err;
      canSetWriteGate(false, err);
    }
    // Synchronize with Core 1 canTask so no LittleFS write is in-flight when flash erase begins
    if (s_canMux && xSemaphoreTake(s_canMux, pdMS_TO_TICKS(500)) == pdTRUE) {
      s_otaPaused = true;
      xSemaphoreGive(s_canMux);
    } else {
      s_otaPaused = true;
    }
    logf("I", "CAN", "Paused CAN file/TX operations for OTA");
  } else {
    s_bbAbortRequested = false;
    s_otaPaused = false;
    logf("I", "CAN", "Resumed CAN operations after OTA");
  }
}

void canSetBleRxCallback(CanBlePushFn fn) {
  s_blePushFn = fn;
}

static String sanitizeTag(const String& tag) {
  String out;
  for (size_t i = 0; i < tag.length() && out.length() < 16; i++) {
    char c = tag[i];
    if (isalnum((unsigned char)c) || c == '_' || c == '-') out += c;
  }
  if (out.length() == 0) out = "rec";
  return out;
}

bool canStartCapture(const String& tag, String& fileOut, String& errOut) {
  if (s_otaPaused) { errOut = "OTA in progress"; return false; }
  if (s_capturing) { errOut = "Already capturing"; fileOut = s_capPath; return false; }

  // Allocate sequence & open LittleFS file OUTSIDE s_canMux so Core 1 CAN RX never stalls!
  uint32_t fileSeq = configNextCaptureSeq();
  String clean = sanitizeTag(tag);
  char nextPath[48];
  snprintf(nextPath, sizeof(nextPath), "/cap_%04lu_%s.csv",
           (unsigned long)fileSeq, clean.c_str());

  if (xSemaphoreTake(s_fsMux, pdMS_TO_TICKS(500)) != pdTRUE) {
    errOut = "LittleFS busy";
    return false;
  }
  File newFile = LittleFS.open(nextPath, FILE_WRITE);
  if (!newFile) {
    xSemaphoreGive(s_fsMux);
    errOut = "Failed to create capture file in LittleFS";
    return false;
  }
  newFile.print("Time Stamp,ID,Extended,Dir,Bus,LEN,D1,D2,D3,D4,D5,D6,D7,D8\n");

  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(200)) != pdTRUE) {
    newFile.close();
    LittleFS.remove(nextPath);
    xSemaphoreGive(s_fsMux);
    errOut = "CAN mutex busy";
    return false;
  }
  s_capFile = newFile;
  strncpy(s_capPath, nextPath, sizeof(s_capPath) - 1);
  s_capPath[sizeof(s_capPath) - 1] = '\0';
  s_capStartSeq = s_ringSeq;
  s_capWriteSeq = s_ringSeq;
  s_capFrames = 0;
  s_lastHeadroomCheckMs = millis();
  s_capturing = true;
  fileOut = s_capPath;
  xSemaphoreGive(s_canMux);
  xSemaphoreGive(s_fsMux);

  s_fsMutationGen = s_fsMutationGen + 1;
  logf("I", "CAP", "Capture started -> %s", s_capPath);
  return true;
}

bool canStopCapture(String& fileOut, uint32_t& framesOut) {
  if (!s_capturing) return false;

  uint32_t startSeq = 0;
  uint32_t endSeq = 0;
  char pathCopy[48] = {0};

  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(300)) != pdTRUE) return false;
  if (!s_capturing) { xSemaphoreGive(s_canMux); return false; }
  s_capturing = false;
  startSeq = s_capStartSeq;
  endSeq = s_ringSeq;
  strncpy(pathCopy, s_capPath, sizeof(pathCopy) - 1);
  xSemaphoreGive(s_canMux);

  // Drain any tail frames without holding s_canMux across Flash I/O
  flushCaptureSlice(true);

  if (xSemaphoreTake(s_fsMux, pdMS_TO_TICKS(500)) == pdTRUE) {
    if (s_capFile) s_capFile.close();
    writeMarkersSidecar(pathCopy, startSeq, endSeq);
    framesOut = s_capFrames;
    xSemaphoreGive(s_fsMux);
  } else {
    framesOut = s_capFrames;
  }

  fileOut = pathCopy;
  s_fsMutationGen = s_fsMutationGen + 1;
  logf("I", "CAP", "Capture stopped -> %s (%lu frames)", fileOut.c_str(), (unsigned long)framesOut);
  return true;
}

// Chunked blackbox export core (never holds s_canMux across LittleFS I/O!)
static bool executeBlackboxExport(uint32_t seconds, const String& tag, bool updateJobState,
                                  String& fileOut, uint32_t& framesOut, String& errOut) {
  if (s_otaPaused || s_bbAbortRequested) { errOut = "OTA in progress"; return false; }
  if (!s_ring || s_ringCount == 0) { errOut = "Blackbox ring is empty"; return false; }
  if (seconds < 5) seconds = 5;
  if (seconds > 600) seconds = 600;

  uint32_t now = millis();
  uint32_t cutoff = (now > seconds * 1000UL) ? (now - seconds * 1000UL) : 0;

  uint32_t startSeq = 0, endSeq = 0;
  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(300)) != pdTRUE) {
    errOut = "CAN mutex busy";
    return false;
  }
  if (s_ringCount == 0) {
    xSemaphoreGive(s_canMux);
    errOut = "Blackbox ring is empty";
    return false;
  }
  endSeq = s_ringSeq;
  startSeq = endSeq - (uint32_t)s_ringCount + 1;
  xSemaphoreGive(s_canMux);

  uint32_t fileSeq = configNextCaptureSeq();
  String clean = sanitizeTag(tag);
  char path[48];
  snprintf(path, sizeof(path), "/bb_%04lu_%lus_%s.csv",
           (unsigned long)fileSeq, (unsigned long)seconds, clean.c_str());

  if (xSemaphoreTake(s_fsMux, pdMS_TO_TICKS(500)) != pdTRUE) {
    errOut = "LittleFS busy";
    return false;
  }
  File f = LittleFS.open(path, FILE_WRITE);
  if (!f) {
    xSemaphoreGive(s_fsMux);
    errOut = "Failed to open LittleFS file for blackbox";
    return false;
  }
  f.print("Time Stamp,ID,Extended,Dir,Bus,LEN,D1,D2,D3,D4,D5,D6,D7,D8\n");
  xSemaphoreGive(s_fsMux);

  uint32_t totalSpan = (endSeq >= startSeq) ? (endSeq - startSeq + 1) : 1;
  uint32_t cursor = startSeq;
  uint32_t written = 0;
  uint32_t minSeq = 0xFFFFFFFF;
  uint32_t maxSeq = 0;
  CanFrameRecord chunk[64];
  char line[96];

  while (cursor <= endSeq && !s_otaPaused && !s_bbAbortRequested) {
    size_t got = 0;
    if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(50)) == pdTRUE) {
      uint32_t latest = s_ringSeq;
      size_t cnt = s_ringCount;
      if (cnt > 0) {
        uint32_t oldestSeq = latest - (uint32_t)cnt + 1;
        if (cursor < oldestSeq) cursor = oldestSeq;
        size_t oldestIdx = (s_ringWriteIdx + s_ringCap - cnt) % s_ringCap;
        while (got < 64 && cursor <= endSeq && cursor <= latest) {
          size_t off = (size_t)(cursor - oldestSeq);
          chunk[got++] = s_ring[(oldestIdx + off) % s_ringCap];
          cursor++;
        }
      } else {
        cursor = endSeq + 1;
      }
      xSemaphoreGive(s_canMux);
    } else {
      vTaskDelay(pdMS_TO_TICKS(2));
      continue;
    }

    if (got == 0) break;

    if (xSemaphoreTake(s_fsMux, pdMS_TO_TICKS(500)) == pdTRUE) {
      bool writeOk = true;
      for (size_t i = 0; i < got; i++) {
        const CanFrameRecord& r = chunk[i];
        if (r.tsMs < cutoff) continue;
        if (r.seq < minSeq) minSeq = r.seq;
        if (r.seq > maxSeq) maxSeq = r.seq;
        if (r.flags & CAN_FLAG_MARKER) continue;
        formatSavvyCanCsvLine(r, line, sizeof(line));
        if (f.print(line) == 0) {
          writeOk = false;
          logf("W", "CAP", "Blackbox truncated at %lu frames (LittleFS full)", (unsigned long)written);
          break;
        }
        written++;
      }
      xSemaphoreGive(s_fsMux);
      if (!writeOk) break;
    }

    if (updateJobState && s_bbMux && xSemaphoreTake(s_bbMux, pdMS_TO_TICKS(20)) == pdTRUE) {
      uint32_t doneSpan = (cursor > startSeq) ? (cursor - startSeq) : 0;
      uint32_t pct = (doneSpan * 100UL) / totalSpan;
      if (pct > 99) pct = 99;
      s_bbJob.percent = (uint8_t)pct;
      s_bbJob.frames = written;
      strncpy(s_bbJob.file, path, sizeof(s_bbJob.file) - 1);
      xSemaphoreGive(s_bbMux);
    }
    vTaskDelay(pdMS_TO_TICKS(2));  // Yield so HTTP & BLE stay silky smooth
  }

  if (xSemaphoreTake(s_fsMux, pdMS_TO_TICKS(500)) == pdTRUE) {
    f.close();
    if (minSeq <= maxSeq) {
      writeMarkersSidecar(path, minSeq, maxSeq);
    }
    xSemaphoreGive(s_fsMux);
  }

  s_fsMutationGen = s_fsMutationGen + 1;
  fileOut = path;
  framesOut = written;
  logf("I", "CAP", "Saved blackbox (%lus) -> %s (%lu frames)",
       (unsigned long)seconds, path, (unsigned long)written);
  return true;
}

bool canSaveBlackbox(uint32_t seconds, const String& tag, String& fileOut,
                     uint32_t& framesOut, String& errOut) {
  return executeBlackboxExport(seconds, tag, false, fileOut, framesOut, errOut);
}

static void blackboxWorkerTask(void* arg) {
  BlackboxJobArgs* a = (BlackboxJobArgs*)arg;
  uint32_t secs = a->seconds;
  String tag(a->tag);
  free(a);

  String fileOut, errOut;
  uint32_t frames = 0;
  bool ok = executeBlackboxExport(secs, tag, true, fileOut, frames, errOut);

  if (s_bbMux && xSemaphoreTake(s_bbMux, pdMS_TO_TICKS(200)) == pdTRUE) {
    s_bbJob.running = false;
    s_bbJob.done = true;
    s_bbJob.ok = ok;
    s_bbJob.percent = ok ? 100 : s_bbJob.percent;
    s_bbJob.frames = frames;
    strncpy(s_bbJob.file, fileOut.c_str(), sizeof(s_bbJob.file) - 1);
    strncpy(s_bbJob.error, errOut.c_str(), sizeof(s_bbJob.error) - 1);
    xSemaphoreGive(s_bbMux);
  }
  vTaskDelete(nullptr);
}

bool canStartBlackboxAsync(uint32_t seconds, const String& tag, String& errOut) {
  if (s_otaPaused) { errOut = "OTA in progress"; return false; }
  if (!s_ring || s_ringCount == 0) { errOut = "Blackbox ring is empty"; return false; }
  if (!s_bbMux) s_bbMux = xSemaphoreCreateMutex();

  if (xSemaphoreTake(s_bbMux, pdMS_TO_TICKS(200)) != pdTRUE) {
    errOut = "Blackbox job busy";
    return false;
  }
  if (s_bbJob.running) {
    xSemaphoreGive(s_bbMux);
    errOut = "Blackbox export already in progress";
    return false;
  }
  memset(&s_bbJob, 0, sizeof(s_bbJob));
  s_bbJob.running = true;
  xSemaphoreGive(s_bbMux);

  BlackboxJobArgs* a = (BlackboxJobArgs*)calloc(1, sizeof(BlackboxJobArgs));
  if (!a) {
    s_bbJob.running = false;
    errOut = "OOM";
    return false;
  }
  a->seconds = seconds;
  strncpy(a->tag, tag.c_str(), sizeof(a->tag) - 1);

  BaseType_t res = xTaskCreatePinnedToCore(blackboxWorkerTask, "bb_save_core0", 6144, a, 1, nullptr, 0);
  if (res != pdPASS) {
    free(a);
    s_bbJob.running = false;
    errOut = "Failed to spawn blackbox task";
    return false;
  }
  return true;
}

String canGetBlackboxJobJson() {
  BlackboxJobState cp = {};
  if (s_bbMux && xSemaphoreTake(s_bbMux, pdMS_TO_TICKS(50)) == pdTRUE) {
    cp = s_bbJob;
    xSemaphoreGive(s_bbMux);
  }
  String s = "{";
  s += "\"running\":" + String(cp.running ? "true" : "false") + ",";
  s += "\"done\":" + String(cp.done ? "true" : "false") + ",";
  s += "\"ok\":" + String(cp.ok ? "true" : "false") + ",";
  s += "\"percent\":" + String((int)cp.percent) + ",";
  s += "\"frames\":" + String((unsigned long)cp.frames) + ",";
  s += "\"file\":\"" + jsonEscape(cp.file) + "\",";
  s += "\"error\":\"" + jsonEscape(cp.error) + "\"";
  s += "}";
  return s;
}

uint32_t canGetFsMutationGen() {
  return s_fsMutationGen;
}

void canAddMarker(const String& label) {
  String clean = label;
  clean.trim();
  if (clean.length() == 0) clean = "MARK";

  uint32_t curSeq = s_ringSeq;
  if (s_markerMux && xSemaphoreTake(s_markerMux, pdMS_TO_TICKS(50)) == pdTRUE) {
    MarkerItem& m = s_markers[s_markerHead];
    m.tsMs = millis();
    m.seq = curSeq;
    strncpy(m.label, clean.c_str(), sizeof(m.label) - 1);
    m.label[sizeof(m.label) - 1] = '\0';
    s_markerHead = (s_markerHead + 1) % MAX_MARKERS;
    if (s_markerCount < MAX_MARKERS) s_markerCount++;
    xSemaphoreGive(s_markerMux);
  }
  logf("I", "MARK", "Event marker @seq=%lu: %s", (unsigned long)curSeq, clean.c_str());
}

void canResetDelta() {
  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(100)) == pdTRUE) {
    s_deltaCount = 0;
    xSemaphoreGive(s_canMux);
  }
}

CanStats canGetStats() {
  CanStats st = {};
  st.driverReady = s_driverReady;
  st.normalMode = s_normalMode;
  st.bitrate = s_curBitrate;
  st.rxTotal = s_rxTotal;
  st.txTotal = s_txTotal;
  st.rxDropped = s_rxDropped;
  st.rxRatePerSec = s_rxRatePerSec;
  st.lastRxMs = s_lastRxMs;
  st.busErrCount = s_busErrCount;
  st.uniqueIds = (uint32_t)s_deltaCount;
  st.capturing = s_capturing;
  st.captureFrames = s_capFrames;
  strncpy(st.captureFile, s_capPath, sizeof(st.captureFile) - 1);
  st.ringCapacity = s_ringCap;
  st.ringUsed = s_ringCount;

  if (s_driverReady) {
    twai_status_info_t ti;
    if (twai_get_status_info(&ti) == ESP_OK) {
      st.tec = ti.tx_error_counter;
      st.rec = ti.rx_error_counter;
      st.twaiState = (uint32_t)ti.state;
      st.busErrCount = ti.bus_error_count;
    }
  }
  return st;
}

TelemetrySnapshot canGetTelemetry() {
  TelemetrySnapshot copy = {};
  if (s_canMux && xSemaphoreTake(s_canMux, pdMS_TO_TICKS(20)) == pdTRUE) {
    copy = s_tele;
    xSemaphoreGive(s_canMux);
  }
  return copy;
}

String canGetTelemetryJson() {
  TelemetrySnapshot t = canGetTelemetry();
  String s = "{";
  s += "\"validMask\":" + String(t.validMask) + ",";
  s += "\"ts\":" + String(t.lastUpdateMs) + ",";
  s += "\"rpm\":" + ((t.validMask & 1) ? String(t.rpm, 1) : "null") + ",";
  s += "\"speed\":" + ((t.validMask & 2) ? String(t.speedKmh, 1) : "null") + ",";
  s += "\"coolant\":" + ((t.validMask & 4) ? String(t.coolantC, 1) : "null") + ",";
  s += "\"throttle\":" + ((t.validMask & 8) ? String(t.throttlePct, 1) : "null") + ",";
  s += "\"intake\":" + ((t.validMask & 16) ? String(t.intakeC, 1) : "null") + ",";
  s += "\"oilTemp\":" + ((t.validMask & 32) ? String(t.oilTempC, 1) : "null") + ",";
  s += "\"voltage\":" + ((t.validMask & 64) ? String(t.voltageV, 2) : "null");
  s += "}";
  return s;
}

String canGetDeltaJson(size_t maxEntries) {
  String s = "[";
  if (!s_delta || !s_canMux) return "[]";
  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(80)) != pdTRUE) return "[]";

  uint32_t now = millis();
  size_t limit = s_deltaCount < maxEntries ? s_deltaCount : maxEntries;
  s.reserve(limit * 116 + 16);
  for (size_t i = 0; i < limit; i++) {
    const DeltaEntry& e = s_delta[i];
    if (i) s += ",";
    uint8_t hotMask = 0;
    for (uint8_t b = 0; b < 8 && b < e.dlc; b++) {
      if (e.byteChangeMs[b] > 0 && (now - e.byteChangeMs[b]) < 3000) {
        hotMask |= (1U << b);
      }
    }
    char hex[24] = {0};
    int pos = 0;
    for (uint8_t b = 0; b < e.dlc && b < 8; b++) {
      pos += snprintf(hex + pos, sizeof(hex) - pos, b ? " %02X" : "%02X", e.lastData[b]);
    }
    char idStr[12];
    snprintf(idStr, sizeof(idStr), e.ext ? "%08lX" : "%03lX", (unsigned long)e.id);
    s += "{\"id\":\"";
    s += idStr;
    s += "\",\"ext\":";
    s += e.ext ? "true" : "false";
    s += ",\"dlc\":";
    s += String(e.dlc);
    s += ",\"data\":\"";
    s += hex;
    s += "\",\"hot\":";
    s += String(hotMask);
    s += ",\"cnt\":";
    s += String(e.count);
    s += ",\"ms\":";
    s += String((uint32_t)e.periodMs);
    s += ",\"age\":";
    s += String(now - e.lastTsMs);
    s += "}";
  }

  xSemaphoreGive(s_canMux);
  s += "]";
  return s;
}

String canGetRecentFramesJson(uint32_t sinceSeq, size_t maxFrames) {
  String s = "{\"latestSeq\":";
  if (!s_ring || !s_canMux) return "{\"latestSeq\":0,\"frames\":[]}";
  if (xSemaphoreTake(s_canMux, pdMS_TO_TICKS(80)) != pdTRUE) {
    return "{\"latestSeq\":0,\"frames\":[]}";
  }

  uint32_t latest = s_ringSeq;
  s.reserve(maxFrames * 96 + 64);
  s += String(latest) + ",\"frames\":[";

  size_t count = s_ringCount;
  if (count > 0) {
    uint32_t oldestSeq = latest - (uint32_t)count + 1;
    uint32_t startSeq = (sinceSeq + 1 > oldestSeq) ? (sinceSeq + 1) : oldestSeq;
    if (latest >= startSeq) {
      uint32_t totalNew = latest - startSeq + 1;
      if (totalNew > maxFrames) {
        startSeq = latest - (uint32_t)maxFrames + 1;
      }
      size_t oldestIdx = (s_ringWriteIdx + s_ringCap - count) % s_ringCap;
      bool first = true;
      for (uint32_t seq = startSeq; seq <= latest; seq++) {
        size_t off = (size_t)(seq - oldestSeq);
        const CanFrameRecord& r = s_ring[(oldestIdx + off) % s_ringCap];
        if (!first) s += ",";
        first = false;
        char hex[24] = {0};
        int pos = 0;
        for (uint8_t b = 0; b < r.dlc && b < 8; b++) {
          pos += snprintf(hex + pos, sizeof(hex) - pos, b ? " %02X" : "%02X", r.data[b]);
        }
        char idStr[12];
        snprintf(idStr, sizeof(idStr), (r.flags & CAN_FLAG_EXT) ? "%08lX" : "%03lX", (unsigned long)r.id);
        s += "{\"seq\":" + String(r.seq) + ",\"ts\":" + String(r.tsMs) +
             ",\"id\":\"" + String(idStr) + "\",\"dir\":\"" +
             ((r.flags & CAN_FLAG_TX) ? "TX" : "RX") + "\",\"dlc\":" +
             String(r.dlc) + ",\"data\":\"" + String(hex) + "\"}";
      }
    }
  }

  xSemaphoreGive(s_canMux);
  s += "]}";
  return s;
}

String canGetRecentMarkersJson() {
  String s = "[";
  if (!s_markerMux) return "[]";
  if (xSemaphoreTake(s_markerMux, pdMS_TO_TICKS(50)) != pdTRUE) return "[]";
  size_t total = s_markerCount;
  size_t start = (s_markerHead + MAX_MARKERS - total) % MAX_MARKERS;
  for (size_t i = 0; i < total; i++) {
    const MarkerItem& m = s_markers[(start + i) % MAX_MARKERS];
    if (i) s += ",";
    s += "{\"tsMs\":" + String(m.tsMs) + ",\"seq\":" + String(m.seq) +
         ",\"label\":\"" + jsonEscape(m.label) + "\"}";
  }
  xSemaphoreGive(s_markerMux);
  s += "]";
  return s;
}
