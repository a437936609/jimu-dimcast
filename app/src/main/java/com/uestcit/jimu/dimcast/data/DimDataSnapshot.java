package com.uestcit.jimu.dimcast.data;

/**
 * Immutable data snapshot fed into template binding, condition checks, safety gates, and Canvas rendering.
 */
public final class DimDataSnapshot {
    public final String title;
    public final String artist;
    public final String album;
    public final String sourcePkg;
    public final boolean musicActive;
    public final boolean playing;
    public final long positionMs;
    public final long durationMs;
    public final float playbackSpeed;
    public final long positionUpdatedElapsedMs;

    public final String lyricPrev;
    public final String lyricCurr;
    public final String lyricTrans;
    public final String lyricNext;
    public final float lyricLineProgress; // 0..1 when timed

    public final boolean navigating;
    public final boolean cruising;
    public final boolean crossViewShowing;
    public final boolean presentationReady;
    public final boolean amapPresenting;
    public final String naviRoadName;
    public final String naviCurRoadName;
    public final int naviNextTurnDistM;
    public final int naviRemainDistM;
    public final int naviRemainTimeSec;
    public final int naviTurnId;
    public final String naviArrowSvg;
    public final int naviCameraType;
    public final int naviCameraDistM;
    public final int naviCameraSpeed;
    public final String naviSapaName;
    public final int naviSapaDistM;
    public final boolean naviLaneEnabled;
    public final int naviLaneCount;
    public final String naviLaneIcons;

    public final boolean nightMode;
    public final float speedKmh;
    public final String gear; // "P", "R", "N", "D", "1".."10", ""
    public final String driveMode;
    public final String driveModeLabel;

    // Phase 3 verified 820A telemetry (NaN / empty when unavailable on device)
    public final float rpm;
    public final float fuelPct;
    public final float evPct;
    public final float rangeKm;
    public final float odometerKm;
    public final float tempAmbientC;
    public final float tempIndoorC;
    public final float coolantTempC;
    public final String handbrake; // "拉起", "松开", ""
    public final float tireFLKpa;
    public final float tireFRKpa;
    public final float tireRLKpa;
    public final float tireRRKpa;
    public final int tireWarnLevel; // -1 unknown, 0 normal, 1 soft, 2 hard, 3 fault
    public final boolean doorOpen;
    public final String doorLabel;

    // Phase 4 verified 820A cabin / body / HVAC / AQI telemetry
    public final float aqiAmbient;
    public final float aqiIndoor;
    public final int aqiAmbientLevel;
    public final int aqiIndoorLevel;
    public final String hvacPower;
    public final String hvacAuto;
    public final int hvacFan;
    public final String hvacCirc;
    public final float hvacTempDriver;
    public final float hvacTempPass;
    public final boolean allLocked;
    public final String lockLabel;
    public final float winFL;
    public final float winFR;
    public final float winRL;
    public final float winRR;
    public final boolean windowOpen;
    public final String windowLabel;

    // Phase 5 verified HEV trip / energy / VHAL oil temp / autotask expanded signals
    public final float rangeFuelKm;
    public final float rangeEvKm;
    public final float avgFuel;         // L/100km (ITripData.IAvgEnergyInfo)
    public final float avgEle;          // kWh/100km (ITripData.IAvgEnergyInfo)
    public final float avgFeedback;     // Energy regeneration (ITripData.IAvgEnergyInfo)
    public final float tripFuel;        // Trip fuel consumption (ITripData.IDrivingInfo)
    public final float tripEle;         // Trip ele consumption (ITripData.IDrivingInfo)
    public final float tripDistKm;      // Trip distance km
    public final float tripDistDayKm;   // Distance today km
    public final float tripElePct;      // Pure EV driving percentage 0..100
    public final float oilTempC;        // Engine oil temp ℃ (VHAL ENGINE_OIL_TEMP 0x11600304, ≠ coolant)
    public final float chargeRate;      // EV instantaneous charge rate (VHAL)
    public final boolean chargeConnected; // Charge port connected (VHAL)
    public final float pm25Ambient;
    public final float pm25Indoor;
    public final float co2Indoor;
    public final float rain;
    public final float acceleratorPct;
    public final float brakePct;
    public final float steeringAngle;
    public final float accelMps2;
    public final String engineState;    // "熄火" | "起动中" | "停机中" | "运行" | "故障" | ""
    public final String ignitionState;  // "锁车" | "OFF" | "ACC" | "ON" | "START" | "行驶" | ""
    public final String oilLevel;       // "正常" | "偏低" | "过低" | "过高" | ""
    public final String beltDriver;     // "已系" | "未系" | ""
    public final String beltPassenger;  // "已系" | "未系" | ""
    public final boolean beltUnbuckled; // true when driver belt explicitly unbuckled
    public final boolean warnFuelLow;
    public final boolean warnEvLow;
    public final boolean warnOilPressure;
    public final boolean warnCoolantHigh;
    public final boolean warnTransTempHigh;
    public final boolean warnActive;    // true when any warning flag above is active

    public final int offsetX;
    public final int offsetY;
    public final float fontScale;
    public final float nightDimFactor;
    public final float pillAlpha;
    public final boolean showCalibrator;
    public final long nowWallMs;

    public DimDataSnapshot(
            String title,
            String artist,
            String album,
            String sourcePkg,
            boolean musicActive,
            boolean playing,
            long positionMs,
            long durationMs,
            float playbackSpeed,
            long positionUpdatedElapsedMs,
            String lyricPrev,
            String lyricCurr,
            String lyricTrans,
            String lyricNext,
            float lyricLineProgress,
            boolean navigating,
            boolean cruising,
            boolean crossViewShowing,
            boolean presentationReady,
            String naviRoadName,
            boolean nightMode,
            float speedKmh,
            String gear,
            String driveMode,
            String driveModeLabel,
            int offsetX,
            int offsetY,
            float fontScale,
            float nightDimFactor,
            float pillAlpha,
            boolean showCalibrator,
            long nowWallMs) {
        this(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs,
                playbackSpeed, positionUpdatedElapsedMs, lyricPrev, lyricCurr, lyricTrans, lyricNext,
                lyricLineProgress, navigating, cruising, crossViewShowing, presentationReady, naviRoadName,
                nightMode, speedKmh, gear, driveMode, driveModeLabel,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, "",
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1,
                false, "",
                offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, nowWallMs);
    }

    public DimDataSnapshot(
            String title,
            String artist,
            String album,
            String sourcePkg,
            boolean musicActive,
            boolean playing,
            long positionMs,
            long durationMs,
            float playbackSpeed,
            long positionUpdatedElapsedMs,
            String lyricPrev,
            String lyricCurr,
            String lyricTrans,
            String lyricNext,
            float lyricLineProgress,
            boolean navigating,
            boolean cruising,
            boolean crossViewShowing,
            boolean presentationReady,
            String naviRoadName,
            boolean nightMode,
            float speedKmh,
            String gear,
            String driveMode,
            String driveModeLabel,
            float rpm,
            float fuelPct,
            float evPct,
            float rangeKm,
            float odometerKm,
            float tempAmbientC,
            float tempIndoorC,
            float coolantTempC,
            String handbrake,
            float tireFLKpa,
            float tireFRKpa,
            float tireRLKpa,
            float tireRRKpa,
            int tireWarnLevel,
            boolean doorOpen,
            String doorLabel,
            int offsetX,
            int offsetY,
            float fontScale,
            float nightDimFactor,
            float pillAlpha,
            boolean showCalibrator,
            long nowWallMs) {
        this(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs,
                playbackSpeed, positionUpdatedElapsedMs, lyricPrev, lyricCurr, lyricTrans, lyricNext,
                lyricLineProgress, navigating, cruising, crossViewShowing, presentationReady,
                naviRoadName, "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "",
                nightMode, speedKmh, gear, driveMode, driveModeLabel,
                rpm, fuelPct, evPct, rangeKm, odometerKm,
                tempAmbientC, tempIndoorC, coolantTempC, handbrake,
                tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel,
                doorOpen, doorLabel,
                Float.NaN, Float.NaN, -1, -1, "", "", -1, "", Float.NaN, Float.NaN,
                false, "", Float.NaN, Float.NaN, Float.NaN, Float.NaN, false, "",
                offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, nowWallMs);
    }

    public DimDataSnapshot(
            String title,
            String artist,
            String album,
            String sourcePkg,
            boolean musicActive,
            boolean playing,
            long positionMs,
            long durationMs,
            float playbackSpeed,
            long positionUpdatedElapsedMs,
            String lyricPrev,
            String lyricCurr,
            String lyricTrans,
            String lyricNext,
            float lyricLineProgress,
            boolean navigating,
            boolean cruising,
            boolean crossViewShowing,
            boolean presentationReady,
            String naviRoadName,
            String naviCurRoadName,
            int naviNextTurnDistM,
            int naviRemainDistM,
            int naviRemainTimeSec,
            int naviTurnId,
            String naviArrowSvg,
            int naviCameraType,
            int naviCameraDistM,
            int naviCameraSpeed,
            String naviSapaName,
            int naviSapaDistM,
            boolean naviLaneEnabled,
            int naviLaneCount,
            String naviLaneIcons,
            boolean nightMode,
            float speedKmh,
            String gear,
            String driveMode,
            String driveModeLabel,
            float rpm,
            float fuelPct,
            float evPct,
            float rangeKm,
            float odometerKm,
            float tempAmbientC,
            float tempIndoorC,
            float coolantTempC,
            String handbrake,
            float tireFLKpa,
            float tireFRKpa,
            float tireRLKpa,
            float tireRRKpa,
            int tireWarnLevel,
            boolean doorOpen,
            String doorLabel,
            float aqiAmbient,
            float aqiIndoor,
            int aqiAmbientLevel,
            int aqiIndoorLevel,
            String hvacPower,
            String hvacAuto,
            int hvacFan,
            String hvacCirc,
            float hvacTempDriver,
            float hvacTempPass,
            boolean allLocked,
            String lockLabel,
            float winFL,
            float winFR,
            float winRL,
            float winRR,
            boolean windowOpen,
            String windowLabel,
            int offsetX,
            int offsetY,
            float fontScale,
            float nightDimFactor,
            float pillAlpha,
            boolean showCalibrator,
            long nowWallMs) {
        this(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs,
                playbackSpeed, positionUpdatedElapsedMs, lyricPrev, lyricCurr, lyricTrans, lyricNext,
                lyricLineProgress, navigating, cruising, crossViewShowing, presentationReady,
                naviRoadName, naviCurRoadName, naviNextTurnDistM, naviRemainDistM, naviRemainTimeSec,
                naviTurnId, naviArrowSvg, naviCameraType, naviCameraDistM, naviCameraSpeed,
                naviSapaName, naviSapaDistM, naviLaneEnabled, naviLaneCount, naviLaneIcons,
                nightMode, speedKmh, gear, driveMode, driveModeLabel,
                rpm, fuelPct, evPct, rangeKm, odometerKm,
                tempAmbientC, tempIndoorC, coolantTempC, handbrake,
                tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel,
                doorOpen, doorLabel,
                aqiAmbient, aqiIndoor, aqiAmbientLevel, aqiIndoorLevel,
                hvacPower, hvacAuto, hvacFan, hvacCirc, hvacTempDriver, hvacTempPass,
                allLocked, lockLabel, winFL, winFR, winRL, winRR, windowOpen, windowLabel,
                Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, false,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                "", "", "", "", "", false,
                false, false, false, false, false,
                offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, nowWallMs);
    }

    public DimDataSnapshot(
            String title,
            String artist,
            String album,
            String sourcePkg,
            boolean musicActive,
            boolean playing,
            long positionMs,
            long durationMs,
            float playbackSpeed,
            long positionUpdatedElapsedMs,
            String lyricPrev,
            String lyricCurr,
            String lyricTrans,
            String lyricNext,
            float lyricLineProgress,
            boolean navigating,
            boolean cruising,
            boolean crossViewShowing,
            boolean presentationReady,
            String naviRoadName,
            String naviCurRoadName,
            int naviNextTurnDistM,
            int naviRemainDistM,
            int naviRemainTimeSec,
            int naviTurnId,
            String naviArrowSvg,
            int naviCameraType,
            int naviCameraDistM,
            int naviCameraSpeed,
            String naviSapaName,
            int naviSapaDistM,
            boolean naviLaneEnabled,
            int naviLaneCount,
            String naviLaneIcons,
            boolean nightMode,
            float speedKmh,
            String gear,
            String driveMode,
            String driveModeLabel,
            float rpm,
            float fuelPct,
            float evPct,
            float rangeKm,
            float odometerKm,
            float tempAmbientC,
            float tempIndoorC,
            float coolantTempC,
            String handbrake,
            float tireFLKpa,
            float tireFRKpa,
            float tireRLKpa,
            float tireRRKpa,
            int tireWarnLevel,
            boolean doorOpen,
            String doorLabel,
            float aqiAmbient,
            float aqiIndoor,
            int aqiAmbientLevel,
            int aqiIndoorLevel,
            String hvacPower,
            String hvacAuto,
            int hvacFan,
            String hvacCirc,
            float hvacTempDriver,
            float hvacTempPass,
            boolean allLocked,
            String lockLabel,
            float winFL,
            float winFR,
            float winRL,
            float winRR,
            boolean windowOpen,
            String windowLabel,
            float rangeFuelKm,
            float rangeEvKm,
            float avgFuel,
            float avgEle,
            float avgFeedback,
            float tripFuel,
            float tripEle,
            float tripDistKm,
            float tripDistDayKm,
            float tripElePct,
            float oilTempC,
            float chargeRate,
            boolean chargeConnected,
            float pm25Ambient,
            float pm25Indoor,
            float co2Indoor,
            float rain,
            float acceleratorPct,
            float brakePct,
            float steeringAngle,
            float accelMps2,
            String engineState,
            String ignitionState,
            String oilLevel,
            String beltDriver,
            String beltPassenger,
            boolean beltUnbuckled,
            boolean warnFuelLow,
            boolean warnEvLow,
            boolean warnOilPressure,
            boolean warnCoolantHigh,
            boolean warnTransTempHigh,
            int offsetX,
            int offsetY,
            float fontScale,
            float nightDimFactor,
            float pillAlpha,
            boolean showCalibrator,
            long nowWallMs) {
        this(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs,
                playbackSpeed, positionUpdatedElapsedMs, lyricPrev, lyricCurr, lyricTrans, lyricNext,
                lyricLineProgress, navigating, cruising, crossViewShowing, presentationReady, presentationReady,
                naviRoadName, naviCurRoadName, naviNextTurnDistM, naviRemainDistM, naviRemainTimeSec,
                naviTurnId, naviArrowSvg, naviCameraType, naviCameraDistM, naviCameraSpeed,
                naviSapaName, naviSapaDistM, naviLaneEnabled, naviLaneCount, naviLaneIcons,
                nightMode, speedKmh, gear, driveMode, driveModeLabel,
                rpm, fuelPct, evPct, rangeKm, odometerKm,
                tempAmbientC, tempIndoorC, coolantTempC, handbrake,
                tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel,
                doorOpen, doorLabel,
                aqiAmbient, aqiIndoor, aqiAmbientLevel, aqiIndoorLevel,
                hvacPower, hvacAuto, hvacFan, hvacCirc, hvacTempDriver, hvacTempPass,
                allLocked, lockLabel, winFL, winFR, winRL, winRR, windowOpen, windowLabel,
                rangeFuelKm, rangeEvKm,
                avgFuel, avgEle, avgFeedback,
                tripFuel, tripEle, tripDistKm, tripDistDayKm, tripElePct,
                oilTempC, chargeRate, chargeConnected,
                pm25Ambient, pm25Indoor, co2Indoor, rain,
                acceleratorPct, brakePct, steeringAngle, accelMps2,
                engineState, ignitionState, oilLevel, beltDriver, beltPassenger, beltUnbuckled,
                warnFuelLow, warnEvLow, warnOilPressure, warnCoolantHigh, warnTransTempHigh,
                offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, nowWallMs);
    }

    public DimDataSnapshot(
            String title,
            String artist,
            String album,
            String sourcePkg,
            boolean musicActive,
            boolean playing,
            long positionMs,
            long durationMs,
            float playbackSpeed,
            long positionUpdatedElapsedMs,
            String lyricPrev,
            String lyricCurr,
            String lyricTrans,
            String lyricNext,
            float lyricLineProgress,
            boolean navigating,
            boolean cruising,
            boolean crossViewShowing,
            boolean presentationReady,
            boolean amapPresenting,
            String naviRoadName,
            String naviCurRoadName,
            int naviNextTurnDistM,
            int naviRemainDistM,
            int naviRemainTimeSec,
            int naviTurnId,
            String naviArrowSvg,
            int naviCameraType,
            int naviCameraDistM,
            int naviCameraSpeed,
            String naviSapaName,
            int naviSapaDistM,
            boolean naviLaneEnabled,
            int naviLaneCount,
            String naviLaneIcons,
            boolean nightMode,
            float speedKmh,
            String gear,
            String driveMode,
            String driveModeLabel,
            float rpm,
            float fuelPct,
            float evPct,
            float rangeKm,
            float odometerKm,
            float tempAmbientC,
            float tempIndoorC,
            float coolantTempC,
            String handbrake,
            float tireFLKpa,
            float tireFRKpa,
            float tireRLKpa,
            float tireRRKpa,
            int tireWarnLevel,
            boolean doorOpen,
            String doorLabel,
            float aqiAmbient,
            float aqiIndoor,
            int aqiAmbientLevel,
            int aqiIndoorLevel,
            String hvacPower,
            String hvacAuto,
            int hvacFan,
            String hvacCirc,
            float hvacTempDriver,
            float hvacTempPass,
            boolean allLocked,
            String lockLabel,
            float winFL,
            float winFR,
            float winRL,
            float winRR,
            boolean windowOpen,
            String windowLabel,
            float rangeFuelKm,
            float rangeEvKm,
            float avgFuel,
            float avgEle,
            float avgFeedback,
            float tripFuel,
            float tripEle,
            float tripDistKm,
            float tripDistDayKm,
            float tripElePct,
            float oilTempC,
            float chargeRate,
            boolean chargeConnected,
            float pm25Ambient,
            float pm25Indoor,
            float co2Indoor,
            float rain,
            float acceleratorPct,
            float brakePct,
            float steeringAngle,
            float accelMps2,
            String engineState,
            String ignitionState,
            String oilLevel,
            String beltDriver,
            String beltPassenger,
            boolean beltUnbuckled,
            boolean warnFuelLow,
            boolean warnEvLow,
            boolean warnOilPressure,
            boolean warnCoolantHigh,
            boolean warnTransTempHigh,
            int offsetX,
            int offsetY,
            float fontScale,
            float nightDimFactor,
            float pillAlpha,
            boolean showCalibrator,
            long nowWallMs) {
        this.title = safe(title);
        this.artist = safe(artist);
        this.album = safe(album);
        this.sourcePkg = safe(sourcePkg);
        this.musicActive = musicActive;
        this.playing = playing;
        this.positionMs = Math.max(0L, positionMs);
        this.durationMs = Math.max(0L, durationMs);
        this.playbackSpeed = playbackSpeed <= 0f ? 1f : playbackSpeed;
        this.positionUpdatedElapsedMs = positionUpdatedElapsedMs;
        this.lyricPrev = safe(lyricPrev);
        this.lyricCurr = safe(lyricCurr);
        this.lyricTrans = safe(lyricTrans);
        this.lyricNext = safe(lyricNext);
        this.lyricLineProgress = Math.max(0f, Math.min(1f, lyricLineProgress));
        this.navigating = navigating;
        this.cruising = cruising;
        this.crossViewShowing = crossViewShowing;
        this.presentationReady = presentationReady;
        this.amapPresenting = amapPresenting;
        this.naviRoadName = safe(naviRoadName);
        this.naviCurRoadName = safe(naviCurRoadName);
        this.naviNextTurnDistM = Math.max(0, naviNextTurnDistM);
        this.naviRemainDistM = Math.max(0, naviRemainDistM);
        this.naviRemainTimeSec = Math.max(0, naviRemainTimeSec);
        this.naviTurnId = Math.max(0, naviTurnId);
        this.naviArrowSvg = safe(naviArrowSvg);
        this.naviCameraType = Math.max(0, naviCameraType);
        this.naviCameraDistM = Math.max(0, naviCameraDistM);
        this.naviCameraSpeed = Math.max(0, naviCameraSpeed);
        this.naviSapaName = safe(naviSapaName);
        this.naviSapaDistM = Math.max(0, naviSapaDistM);
        this.naviLaneEnabled = naviLaneEnabled;
        this.naviLaneCount = Math.max(0, naviLaneCount);
        this.naviLaneIcons = safe(naviLaneIcons);
        this.nightMode = nightMode;
        this.speedKmh = Math.max(0f, speedKmh);
        this.gear = safe(gear);
        this.driveMode = safe(driveMode);
        this.driveModeLabel = safe(driveModeLabel);
        this.rpm = rpm;
        this.fuelPct = fuelPct;
        this.evPct = evPct;
        this.rangeKm = rangeKm;
        this.odometerKm = odometerKm;
        this.tempAmbientC = tempAmbientC;
        this.tempIndoorC = tempIndoorC;
        this.coolantTempC = coolantTempC;
        this.handbrake = safe(handbrake);
        this.tireFLKpa = tireFLKpa;
        this.tireFRKpa = tireFRKpa;
        this.tireRLKpa = tireRLKpa;
        this.tireRRKpa = tireRRKpa;
        this.tireWarnLevel = tireWarnLevel;
        this.doorOpen = doorOpen;
        this.doorLabel = safe(doorLabel);
        this.aqiAmbient = aqiAmbient;
        this.aqiIndoor = aqiIndoor;
        this.aqiAmbientLevel = aqiAmbientLevel;
        this.aqiIndoorLevel = aqiIndoorLevel;
        this.hvacPower = safe(hvacPower);
        this.hvacAuto = safe(hvacAuto);
        this.hvacFan = hvacFan;
        this.hvacCirc = safe(hvacCirc);
        this.hvacTempDriver = hvacTempDriver;
        this.hvacTempPass = hvacTempPass;
        this.allLocked = allLocked;
        this.lockLabel = safe(lockLabel);
        this.winFL = winFL;
        this.winFR = winFR;
        this.winRL = winRL;
        this.winRR = winRR;
        this.windowOpen = windowOpen;
        this.windowLabel = safe(windowLabel);
        this.rangeFuelKm = rangeFuelKm;
        this.rangeEvKm = rangeEvKm;
        this.avgFuel = avgFuel;
        this.avgEle = avgEle;
        this.avgFeedback = avgFeedback;
        this.tripFuel = tripFuel;
        this.tripEle = tripEle;
        this.tripDistKm = tripDistKm;
        this.tripDistDayKm = tripDistDayKm;
        this.tripElePct = tripElePct;
        this.oilTempC = oilTempC;
        this.chargeRate = chargeRate;
        this.chargeConnected = chargeConnected;
        this.pm25Ambient = pm25Ambient;
        this.pm25Indoor = pm25Indoor;
        this.co2Indoor = co2Indoor;
        this.rain = rain;
        this.acceleratorPct = acceleratorPct;
        this.brakePct = brakePct;
        this.steeringAngle = steeringAngle;
        this.accelMps2 = accelMps2;
        this.engineState = safe(engineState);
        this.ignitionState = safe(ignitionState);
        this.oilLevel = safe(oilLevel);
        this.beltDriver = safe(beltDriver);
        this.beltPassenger = safe(beltPassenger);
        this.beltUnbuckled = beltUnbuckled;
        this.warnFuelLow = warnFuelLow;
        this.warnEvLow = warnEvLow;
        this.warnOilPressure = warnOilPressure;
        this.warnCoolantHigh = warnCoolantHigh;
        this.warnTransTempHigh = warnTransTempHigh;
        this.warnActive = warnFuelLow || warnEvLow || warnOilPressure || warnCoolantHigh || warnTransTempHigh;
        this.offsetX = offsetX;
        this.offsetY = offsetY;
        this.fontScale = fontScale <= 0f ? 1f : fontScale;
        this.nightDimFactor = Math.max(0.25f, Math.min(1f, nightDimFactor));
        this.pillAlpha = Math.max(0.2f, Math.min(1f, pillAlpha));
        this.showCalibrator = showCalibrator;
        this.nowWallMs = nowWallMs;
    }

    public boolean isMovingOrNotParked() {
        if (speedKmh > 0.5f) {
            return true;
        }
        return !gear.isEmpty() && !"P".equalsIgnoreCase(gear);
    }

    public int progressPercent() {
        if (durationMs <= 0L) {
            return 0;
        }
        long pct = (positionMs * 100L) / durationMs;
        return (int) Math.max(0L, Math.min(100L, pct));
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
