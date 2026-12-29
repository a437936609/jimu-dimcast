#pragma once

#include <Arduino.h>

enum class LedMode : uint8_t {
  IDLE_SAFE = 0,       // Blue slow breath: LISTEN_ONLY, Wi-Fi OFF
  WIFI_ON,             // Cyan solid: Wi-Fi active, LISTEN_ONLY
  RECORDING,           // Green blink: active capture to LittleFS
  WRITE_UNLOCKED,      // Orange blink: WARNING - CAN write gate unlocked (NORMAL)
  OTA_ACTIVE,          // Purple fast blink: OTA flashing in progress
  ERROR_RESCUE         // Red fast blink: Rescue mode or CAN bus error
};

typedef void (*ButtonCallback)();

void hwIoInit(int8_t rgbPin, uint8_t brightness);
void hwIoSetRgbConfig(int8_t rgbPin, uint8_t brightness);
void hwIoSetLedMode(LedMode mode);
LedMode hwIoGetLedMode();
void hwIoTick(ButtonCallback onShortPress, ButtonCallback onLongPress3s,
              ButtonCallback onFactoryPress10s = nullptr);

// Thread-safe ring log (writes to Serial + PSRAM ring buffer)
void logInit();
void logf(const char* level, const char* tag, const char* fmt, ...);
String logGetRecentText(size_t maxBytes = 16384);
void logClear();

// System diagnostics
const char* hwGetResetReasonStr();
String hwGetCoredumpSummary();
String hwSha256Hex(const uint8_t* data, size_t len);
String hwSha256Hex(const String& text);
