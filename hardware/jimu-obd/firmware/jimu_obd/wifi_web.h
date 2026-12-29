#pragma once

#include <Arduino.h>

enum class WifiBackendMode : uint8_t {
  OFF = 0,
  AP,
  STA_CONNECTING,
  STA,
  APSTA
};

void wifiWebInit();
void wifiWebTick();

bool wifiStartAp(bool rescue, String& errOut);
bool wifiStartSta(bool fallbackAp, String& errOut);
bool wifiStartApSta(String& errOut);
void wifiStop();
void wifiExtendIdleTimer();

bool wifiIsActive();
WifiBackendMode wifiGetMode();
String wifiGetStatusJson();
