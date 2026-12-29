#pragma once

#include <Arduino.h>

enum class OtaState : uint8_t {
  IDLE = 0,
  RECEIVING,
  DOWNLOADING_URL,
  VERIFYING,
  SUCCESS_REBOOTING,
  ERROR
};

struct OtaStatusInfo {
  OtaState state;
  size_t   totalBytes;
  size_t   receivedBytes;
  uint8_t  percent;
  char     source[16];
  char     errorMsg[96];
  char     computedSha256[65];
  char     runningSlot[24];
  bool     pendingVerify;
  bool     canRollback;
  bool     hasFactory;
  bool     runningFactory;
};

void otaManagerInit();
void otaManagerTick();  // Handles delayed reboot, 15s health confirm & factory self-backup
void otaRefreshSlotCache();

// Streaming OTA API (shared by Wi-Fi upload, URL pull, and BLE OTA v1/v2)
bool otaBegin(size_t totalSize, const String& expectedSha256, const char* source, String& errOut);
bool otaBeginEx(size_t rawSize, const String& expectedRawSha256, bool zlibCompressed,
                const char* source, String& errOut);
bool otaWriteChunk(const uint8_t* data, size_t len, String& errOut);
bool otaWriteZlibChunk(const uint8_t* data, size_t len, bool isFinal, String& errOut);
bool otaFinish(bool autoReboot, String& errOut);
void otaAbort(const char* reason);

// Remote URL pull (supports direct .bin, .jota, OR Aliyun OSS / manifest.json / latest.json)
bool otaStartUrlPull(const String& url, const String& expectedSha256, String& errOut);

// Async remote manifest check (non-blocking 12KB-stack TLS task for WebUI preview)
bool otaStartRemoteCheck(const String& url, String& errOut);
String otaGetRemoteCheckJson();

// Anti-brick verification, OTA rollback & golden Factory restore
bool otaIsPendingVerify();
bool otaHasValidFactory();
bool otaIsRunningFactory();
bool otaConfirmRunningImage();
bool otaRollbackAndReboot(String& errOut);
bool otaRestoreFactoryAndReboot(bool resetConfig, bool enterRescueAfterReboot, String& errOut);
void otaScheduleReboot(uint32_t delayMs = 800);

OtaStatusInfo otaGetStatus();
String otaGetStatusJson();
