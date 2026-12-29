#include "hw_io.h"
#include "version.h"

#include <stdarg.h>
#include <esp_system.h>
#include <esp_heap_caps.h>
#include <esp_partition.h>
#include <mbedtls/sha256.h>

// -------- Ring Log Buffer (PSRAM preferred, fallback SRAM) --------
static char* s_logBuf = nullptr;
static size_t s_logCap = 0;
static size_t s_logHead = 0;
static size_t s_logLen = 0;
static SemaphoreHandle_t s_logMux = nullptr;

// -------- RGB LED & BOOT Button --------
static int8_t s_rgbPin = PIN_RGB_LED_DEFAULT;
static uint8_t s_rgbBright = 24;
static LedMode s_ledMode = LedMode::IDLE_SAFE;
static uint32_t s_lastLedUpdateMs = 0;

static bool s_btnPressed = false;
static bool s_btnLongFired = false;
static bool s_btnFactoryFired = false;
static bool s_btnWaitRelease = false;
static uint32_t s_btnDownMs = 0;

static uint8_t s_lastR = 255, s_lastG = 255, s_lastB = 255;
static bool s_ledDirty = true;

static void writeRgbIfChanged(uint8_t r, uint8_t g, uint8_t b) {
  if (s_rgbPin < 0) return;
  if (!s_ledDirty && r == s_lastR && g == s_lastG && b == s_lastB) return;
  s_lastR = r; s_lastG = g; s_lastB = b;
  s_ledDirty = false;
  rgbLedWrite((uint8_t)s_rgbPin, r, g, b);
}

void logInit() {
  if (!s_logMux) {
    s_logMux = xSemaphoreCreateMutex();
  }
  if (!s_logBuf) {
    if (psramFound()) {
      s_logCap = 65536;  // 64KB in PSRAM
      s_logBuf = (char*)heap_caps_malloc(s_logCap, MALLOC_CAP_SPIRAM | MALLOC_CAP_8BIT);
    }
    if (!s_logBuf) {
      s_logCap = 8192;   // 8KB fallback in internal RAM
      s_logBuf = (char*)malloc(s_logCap);
    }
    s_logHead = 0;
    s_logLen = 0;
  }
}

static void logAppendRaw(const char* data, size_t len) {
  if (!s_logBuf || s_logCap == 0 || len == 0) return;
  for (size_t i = 0; i < len; i++) {
    s_logBuf[s_logHead] = data[i];
    s_logHead = (s_logHead + 1) % s_logCap;
    if (s_logLen < s_logCap) s_logLen++;
  }
}

void logf(const char* level, const char* tag, const char* fmt, ...) {
  char msg[320];
  va_list ap;
  va_start(ap, fmt);
  vsnprintf(msg, sizeof(msg), fmt, ap);
  va_end(ap);

  char line[384];
  int n = snprintf(line, sizeof(line), "[%10lu][%s][%s] %s\n",
                   (unsigned long)millis(), level, tag, msg);
  if (n <= 0) return;
  size_t len = (size_t)n < sizeof(line) ? (size_t)n : sizeof(line) - 1;

  if (s_logMux && xSemaphoreTake(s_logMux, pdMS_TO_TICKS(20)) == pdTRUE) {
    Serial.write((const uint8_t*)line, len);
    logAppendRaw(line, len);
    xSemaphoreGive(s_logMux);
  } else {
    Serial.write((const uint8_t*)line, len);
  }
}

String logGetRecentText(size_t maxBytes) {
  String out;
  if (!s_logBuf || !s_logMux) return out;
  if (xSemaphoreTake(s_logMux, pdMS_TO_TICKS(100)) != pdTRUE) return out;

  size_t count = s_logLen;
  if (count > maxBytes) count = maxBytes;
  out.reserve(count + 1);

  size_t start = (s_logHead + s_logCap - count) % s_logCap;
  for (size_t i = 0; i < count; i++) {
    out += s_logBuf[(start + i) % s_logCap];
  }

  xSemaphoreGive(s_logMux);
  return out;
}

void logClear() {
  if (!s_logMux) return;
  if (xSemaphoreTake(s_logMux, pdMS_TO_TICKS(50)) == pdTRUE) {
    s_logHead = 0;
    s_logLen = 0;
    xSemaphoreGive(s_logMux);
  }
}

void hwIoInit(int8_t rgbPin, uint8_t brightness) {
  s_rgbPin = rgbPin;
  s_rgbBright = brightness;
  pinMode(PIN_BOOT_BTN, INPUT_PULLUP);
  // If BOOT is held at power-on (to enter Rescue Mode), require release first before handling long-press
  s_btnWaitRelease = (digitalRead(PIN_BOOT_BTN) == LOW);
  s_ledDirty = true;
  writeRgbIfChanged(0, 0, s_rgbBright);
}

void hwIoSetRgbConfig(int8_t rgbPin, uint8_t brightness) {
  if (s_rgbPin >= 0 && (s_rgbPin != rgbPin || brightness == 0)) {
    rgbLedWrite((uint8_t)s_rgbPin, 0, 0, 0);
  }
  s_rgbPin = rgbPin;
  s_rgbBright = brightness;
  s_ledDirty = true;
}

void hwIoSetLedMode(LedMode mode) {
  s_ledMode = mode;
}

LedMode hwIoGetLedMode() {
  return s_ledMode;
}

static void updateRgbLed() {
  if (s_rgbPin < 0) return;
  uint32_t now = millis();
  if (now - s_lastLedUpdateMs < 80) return;
  s_lastLedUpdateMs = now;

  uint8_t b = s_rgbBright;
  uint8_t r = 0, g = 0, bl = 0;

  switch (s_ledMode) {
    case LedMode::IDLE_SAFE: {
      // Slow blue breathing (period ~3.2s)
      uint32_t phase = (now / 25) % 128;
      uint32_t tri = phase < 64 ? phase : (127 - phase);
      uint8_t val = (uint8_t)((tri * b) / 64);
      if (val < 2 && b >= 4) val = 2;
      bl = val;
      break;
    }
    case LedMode::WIFI_ON: {
      // Solid cyan
      g = b;
      bl = b;
      break;
    }
    case LedMode::RECORDING: {
      // Green blink 1Hz
      bool on = ((now / 350) % 2) == 0;
      g = on ? b : (uint8_t)(b / 6);
      break;
    }
    case LedMode::WRITE_UNLOCKED: {
      // Amber/Orange warning blink
      bool on = ((now / 250) % 2) == 0;
      r = on ? b : 0;
      g = on ? (uint8_t)(b / 2) : 0;
      break;
    }
    case LedMode::OTA_ACTIVE: {
      // Purple fast blink
      bool on = ((now / 140) % 2) == 0;
      r = on ? b : 0;
      bl = on ? b : 0;
      break;
    }
    case LedMode::ERROR_RESCUE: {
      // Red fast double blink
      bool on = ((now / 150) % 2) == 0;
      r = on ? b : 0;
      break;
    }
  }
  writeRgbIfChanged(r, g, bl);
}

void hwIoTick(ButtonCallback onShortPress, ButtonCallback onLongPress3s,
              ButtonCallback onFactoryPress10s) {
  bool low = (digitalRead(PIN_BOOT_BTN) == LOW);
  uint32_t now = millis();

  if (s_btnWaitRelease) {
    updateRgbLed();
    if (!low) s_btnWaitRelease = false;
    return;
  }

  // Visual countdown warning when holding BOOT 5s..10s toward full factory restore
  if (low && s_btnPressed && !s_btnFactoryFired && onFactoryPress10s && (now - s_btnDownMs >= 5000)) {
    uint8_t b = s_rgbBright;
    bool alt = ((now / 100) % 2) == 0;
    writeRgbIfChanged(b, 0, alt ? b : 0);  // Fast red/purple warning strobe
  } else {
    updateRgbLed();
  }

  if (low && !s_btnPressed) {
    s_btnPressed = true;
    s_btnLongFired = false;
    s_btnFactoryFired = false;
    s_btnDownMs = now;
  } else if (low && s_btnPressed) {
    uint32_t held = now - s_btnDownMs;
    if (!s_btnFactoryFired && onFactoryPress10s && held >= 10000) {
      s_btnFactoryFired = true;
      onFactoryPress10s();
    } else if (!s_btnLongFired && held >= 3000) {
      s_btnLongFired = true;
      if (onLongPress3s) onLongPress3s();
    }
  } else if (!low && s_btnPressed) {
    uint32_t held = now - s_btnDownMs;
    s_btnPressed = false;
    if (!s_btnLongFired && !s_btnFactoryFired && held >= 40 && held < 1500) {
      if (onShortPress) onShortPress();
    }
  }
}

const char* hwGetResetReasonStr() {
  switch (esp_reset_reason()) {
    case ESP_RST_POWERON:   return "POWERON";
    case ESP_RST_EXT:       return "EXT_PIN";
    case ESP_RST_SW:        return "SW_REBOOT";
    case ESP_RST_PANIC:     return "PANIC_CRASH";
    case ESP_RST_INT_WDT:   return "INT_WDT";
    case ESP_RST_TASK_WDT:  return "TASK_WDT";
    case ESP_RST_WDT:       return "OTHER_WDT";
    case ESP_RST_DEEPSLEEP: return "DEEPSLEEP_WAKE";
    case ESP_RST_BROWNOUT:  return "BROWNOUT_12V_DROP";
    case ESP_RST_SDIO:      return "SDIO";
    case ESP_RST_USB:       return "USB_RESET";
    default:                return "UNKNOWN";
  }
}

String hwGetCoredumpSummary() {
  const esp_partition_t* part = esp_partition_find_first(
      ESP_PARTITION_TYPE_DATA, ESP_PARTITION_SUBTYPE_DATA_COREDUMP, nullptr);
  if (!part) return "no_coredump_partition";

  uint32_t header[4] = {0};
  if (esp_partition_read(part, 0, header, sizeof(header)) != ESP_OK) {
    return "read_error";
  }
  if (header[0] == 0xFFFFFFFF && header[1] == 0xFFFFFFFF) {
    return "clean";
  }
  char buf[96];
  snprintf(buf, sizeof(buf), "present (hdr=%08lX %08lX, size=%lu)",
           (unsigned long)header[0], (unsigned long)header[1],
           (unsigned long)part->size);
  return String(buf);
}

String hwSha256Hex(const uint8_t* data, size_t len) {
  uint8_t digest[32];
  mbedtls_sha256_context ctx;
  mbedtls_sha256_init(&ctx);
  mbedtls_sha256_starts(&ctx, 0);
  mbedtls_sha256_update(&ctx, data, len);
  mbedtls_sha256_finish(&ctx, digest);
  mbedtls_sha256_free(&ctx);

  char hex[65];
  for (int i = 0; i < 32; i++) {
    snprintf(hex + i * 2, 3, "%02x", digest[i]);
  }
  hex[64] = '\0';
  return String(hex);
}

String hwSha256Hex(const String& text) {
  return hwSha256Hex((const uint8_t*)text.c_str(), text.length());
}
