#pragma once

#include <Arduino.h>
#include "can_manager.h"

struct BleWifiCallbacks {
  bool (*startAp)(bool rescue, String& errOut);
  bool (*startSta)(bool fallbackAp, String& errOut);
  bool (*startApSta)(String& errOut);
  void (*stopWifi)();
  String (*getWifiStatusJson)();
};

struct BleStats {
  bool   ready;
  bool   connected;
  bool   authenticated;
  int8_t peerRssi;
  uint32_t nearbyScanCount;
};

bool bleServiceInit(const BleWifiCallbacks& wifiCbs);
void bleServiceTick();  // Drains BLE OTA ring buffer, CAN-over-BLE queue, RSSI/telemetry
void blePushCanBatch(const CanFrameRecord* frames, size_t count);
void bleAbortParkedOtaIfAny();
void bleNotifyWifiStatus();
BleStats bleGetStats();
