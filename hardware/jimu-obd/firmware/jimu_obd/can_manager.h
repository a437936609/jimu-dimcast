#pragma once

#include <Arduino.h>
#include <driver/twai.h>

static constexpr uint8_t CAN_FLAG_EXT    = 0x01;
static constexpr uint8_t CAN_FLAG_RTR    = 0x02;
static constexpr uint8_t CAN_FLAG_TX     = 0x04;
static constexpr uint8_t CAN_FLAG_MARKER = 0x08;

struct __attribute__((packed)) CanFrameRecord {
  uint32_t seq;
  uint32_t tsMs;
  uint32_t id;
  uint8_t  dlc;
  uint8_t  flags;
  uint8_t  reserved[2];
  uint8_t  data[8];
  uint32_t extra;
  uint32_t pad;
};
static_assert(sizeof(CanFrameRecord) == 32, "CanFrameRecord must be 32 bytes");

struct TelemetrySnapshot {
  float    rpm;
  float    speedKmh;
  float    coolantC;
  float    throttlePct;
  float    intakeC;
  float    oilTempC;
  float    voltageV;
  uint32_t validMask;  // bit0=rpm,1=spd,2=coolant,3=thr,4=intake,5=oil,6=volt
  uint32_t lastUpdateMs;
};

struct CanStats {
  bool     driverReady;
  bool     normalMode;  // false=LISTEN_ONLY, true=NORMAL
  uint32_t bitrate;
  uint64_t rxTotal;
  uint64_t txTotal;
  uint32_t rxDropped;
  uint32_t rxRatePerSec;
  uint32_t lastRxMs;
  uint32_t busErrCount;
  uint32_t tec;
  uint32_t rec;
  uint32_t twaiState;
  uint32_t uniqueIds;
  bool     capturing;
  uint32_t captureFrames;
  char     captureFile[48];
  size_t   ringCapacity;
  size_t   ringUsed;
};

typedef void (*CanBlePushFn)(const CanFrameRecord* frames, size_t count);

bool canManagerInit();
bool canReconfigureBitrate(uint32_t bitrate, String& errOut);
bool canSetWriteGate(bool unlock, String& errOut);
bool canSendFrame(uint32_t id, bool ext, uint8_t dlc, const uint8_t* data,
                  const char* sourceTag, String& errOut);
bool canSendObdMode01Probe(uint8_t pid, const char* sourceTag, String& errOut);
void canSetOtaPaused(bool paused);
void canSetBleRxCallback(CanBlePushFn fn);

// Capture, Blackbox & Markers
bool canStartCapture(const String& tag, String& fileOut, String& errOut);
bool canStopCapture(String& fileOut, uint32_t& framesOut);
bool canSaveBlackbox(uint32_t seconds, const String& tag, String& fileOut, uint32_t& framesOut, String& errOut);
bool canStartBlackboxAsync(uint32_t seconds, const String& tag, String& errOut);
String canGetBlackboxJobJson();
uint32_t canGetFsMutationGen();
void canAddMarker(const String& label);
void canResetDelta();

// Query helpers for Web UI & BLE
CanStats canGetStats();
TelemetrySnapshot canGetTelemetry();
String canGetTelemetryJson();
String canGetDeltaJson(size_t maxEntries = 128);
String canGetRecentFramesJson(uint32_t sinceSeq, size_t maxFrames = 60);
String canGetRecentMarkersJson();
