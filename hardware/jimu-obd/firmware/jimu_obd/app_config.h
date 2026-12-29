#pragma once

#include <Arduino.h>

static constexpr size_t MAX_FILTER_IDS = 64;
static constexpr size_t MAX_TX_GUARD_IDS = 32;
static constexpr size_t MAX_OBD_PIDS = 16;

struct AppConfig {
  char     pinHash[65];
  char     apSsid[33];
  char     apPass[65];
  char     staSsid[33];
  char     staPass[65];
  char     otaManifestUrl[256];

  uint32_t wifiIdleTimeoutSec;
  uint32_t canBitrate;
  uint32_t writeLockTimeoutSec;
  uint32_t txRateLimitPerSec;
  uint32_t sleepSilenceSec;

  // Feature flags (ALL default OFF for safety and low power)
  bool     captivePortalEnabled;
  bool     bleCanSniffDefault;
  bool     bleRssiDetectDefault;
  bool     bleTelemetryDefault;
  bool     canWriteAllowedConfig;
  bool     obdPollEnabled;

  int8_t   rgbLedPin;
  uint8_t  rgbBrightness;
  int8_t   canRsPin;
};

struct RulesConfig {
  uint8_t  filterMode;  // 0=ALL, 1=WHITELIST, 2=BLACKLIST
  uint32_t filterIds[MAX_FILTER_IDS];
  size_t   filterCount;

  bool     txWhitelistEnabled;
  uint32_t txWhitelistIds[MAX_TX_GUARD_IDS];
  size_t   txWhitelistCount;

  uint32_t txBlacklistIds[MAX_TX_GUARD_IDS];
  size_t   txBlacklistCount;

  uint8_t  obdPollPids[MAX_OBD_PIDS];
  size_t   obdPollPidCount;
  uint32_t obdPollIntervalMs;
};

struct RuntimeState {
  bool     rescueMode;
  uint8_t  bootFailCount;
  bool     otaConfirmed;

  // Ephemeral runtime toggles (NEVER persist write-unlock across reboots!)
  bool     bleCanSniffActive;
  bool     bleRssiDetectActive;
  bool     bleTelemetryActive;
  bool     canWriteUnlocked;
  uint32_t canWriteUnlockUntilMs;
  bool     otaInProgress;
};

extern AppConfig g_cfg;
extern RulesConfig g_rules;
extern RuntimeState g_rt;

void configInit();
bool configSave();
String configGetMacSuffixLower();
String configGetDefaultApPass();
String configGetDefaultPin();
bool configVerifyPin(const String& pin);
bool configSetPin(const String& newPin);
void configResetBootFailCount();
uint8_t configIncrementBootFailCount();
uint32_t configNextCaptureSeq();
bool configFactoryReset(bool setForceRescueOnce = false);
void configSetForceRescueFlag(bool enabled);
bool configConsumeForceRescueFlag();

// Hot-reloadable rules JSON on LittleFS (/rules.json)
bool rulesLoad();
bool rulesSaveRawJson(const String& jsonText, String& errOut);
String rulesGetRawJson();
String configToPublicJson();
bool configApplyJsonPatch(const String& jsonText, String& errOut, bool* apChangedOut = nullptr);
