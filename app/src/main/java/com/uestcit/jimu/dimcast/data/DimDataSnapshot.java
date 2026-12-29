package com.uestcit.jimu.dimcast.data;

/**
 * Immutable data snapshot fed into template binding, condition checks, safety gates, and Canvas rendering.
 * Prefer {@link #builder()} for new call sites; legacy constructors remain for backward compatibility.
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
    public final int naviCurSpeed;
    public final int naviLimitedSpeed;
    public final int overspeedAlertLevel;            // 0=none, 1=mild, 2=severe/interval
    public final int overspeedAlertLimitKmh;
    public final String overspeedAlertSource;        // NONE / PREVIEW / AMAP_NATIVE / FALLBACK_10001
    public final String overspeedAlertPolicy;        // CAMERA_ANY / CAMERA_OVER_9_PCT / AMAP_STRICT / OFF
    public final boolean overspeedNativeFresh;
    public final boolean overspeedPreviewActive;
    public final boolean overspeedPreviewNightSim;
    public final long overspeedAlertExpiresElapsedMs;
    public final boolean overspeedAllowInTheme;
    public final String overspeedColorStyle;         // CRIMSON / AMBER_RED
    public final String overspeedEdgeScope;          // FULL_CURVE / SIDES_ONLY
    public final int overspeedIntensityPct;          // 40..150 (default 115)
    public final int overspeedWidthPct;              // 50..160 (default 110)
    public final int overspeedPulseSpeedPct;         // 0=steady, 50..180 (default 120)
    public final int overspeedNightIntensityPct;     // 30..100 (default 65)
    public final int overspeedCanOffsetKmh;          // 0..15 (default 5)
    public final String naviSapaName;
    public final int naviSapaDistM;
    public final boolean naviLaneEnabled;
    public final int naviLaneCount;
    public final String naviLaneIcons;
    public final int naviTrafficLightCount;
    public final int naviTrafficLightStatus; // -1=none, 0=red, 1=green, 2=greenAlt
    public final int naviTrafficLightDir;    // 0=none, 1=left, 2=straight, 3=right, 4=uturn
    public final int naviTrafficLightSeconds;
    public final int naviTrafficLightWaitRound;
    public final String naviTrafficLightsJson;

    public final boolean nightMode;
    /** {@code Float.NaN} when vehicle speed is unknown/unavailable (fails closed in safety gate). */
    public final float speedKmh;
    public final String gear; // "P", "R", "N", "D", "1".."10", ""
    public final String driveMode;
    public final String driveModeLabel;
    /** Monotonic timestamp of this snapshot ({@code SystemClock.elapsedRealtime()}); 0 in synthetic tests. */
    public final long nowElapsedMs;
    public final long speedTimestampElapsedMs;
    public final long gearTimestampElapsedMs;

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
    public final float tripFuel;        // Total trip fuel L (ITripData.IDrivingInfo; avg * distKm / 100)
    public final float tripEle;         // Total trip ele kWh (ITripData.IDrivingInfo; avg * distKm / 100)
    public final float tripDistKm;      // Trip distance km (converted from meters)
    public final float tripDistDayKm;   // Distance today km (0 on DCY11-753 OEM impl)
    public final float tripElePct;      // Pure EV driving percentage 0..100
    public final float tripDistEleKm;   // Trip distance by EV km (0 on DCY11-753 OEM impl)
    public final float tripDistFuelKm;  // Trip distance by fuel km (0 on DCY11-753 OEM impl)
    public final long tripDurationSec;  // Trip duration seconds (converted from ms)
    public final float oilTempC;        // Engine oil temp ℃ (VHAL ENGINE_OIL_TEMP 0x11600304)
    public final float chargeRate;      // EV instantaneous charge rate (VHAL)
    public final boolean chargeConnected;
    public final float pm25Ambient;
    public final float pm25Indoor;
    public final float co2Indoor;
    public final float rain;
    public final float acceleratorPct;
    public final float brakePct;
    public final float steeringAngle;
    public final float accelMps2;
    public final String engineState;
    public final String ignitionState;
    public final String oilLevel;
    public final String beltDriver;
    public final String beltPassenger;
    public final boolean passengerOccupied;
    public final String beltRow2Left;
    public final String beltRow2Center;
    public final String beltRow2Right;
    public final boolean beltUnbuckled; // driver OR occupied passenger unbuckled
    public final boolean warnFuelLow;
    public final boolean warnEvLow;
    public final boolean warnOilPressure;
    public final boolean warnCoolantHigh;
    public final boolean warnTransTempHigh;
    public final boolean warnSteeringFault;
    public final boolean warnTransmissionFault;
    public final boolean warnActive;

    // Phase 6 verified lighting / tell-tales / chassis / comfort / TSR / connectivity
    public final boolean lightLeftTurn;
    public final boolean lightRightTurn;
    public final boolean hazard;
    public final boolean lightHighBeam;
    public final boolean lightLowBeam;
    public final boolean lightPosition;
    public final boolean lightFogFront;
    public final boolean lightFogRear;
    public final boolean lightsAvailable;

    public final int autoHold;          // -1=未知/无源, 0=关, 1=待命, 2=保持
    public final String escMode;        // "正常" | "运动" | "关闭" | ""
    public final boolean hdc;

    public final int seatHeatDriver;    // 0..3, 4=AUTO
    public final int seatHeatPass;      // 0..3, 4=AUTO
    public final int seatVentDriver;    // 0..3, 4=AUTO
    public final int seatVentPass;      // 0..3, 4=AUTO
    public final boolean steeringHeat;
    public final int steeringHeatLevel; // 0=关, 1=低, 2=中, 3=高, 4=AUTO
    public final float sunroofPos;      // 0..100%
    public final boolean sunroofOpen;
    public final int wpcState;          // -1=未探测/关, 0=待机, 1=充电中, 2=充满, 3=异物/异常

    public final int speedLimit;        // km/h, 0 when unavailable
    public final boolean speeding;      // true when speedKmh > speedLimit + 2.0f

    public final int cellularSignal;    // 0..4, -1=unknown
    public final boolean phoneConnected;
    public final int phoneBatteryPct;   // 0..100, -1=unknown

    // Weather service enrichment (ecarx.smartcloud)
    public final String weatherPhenomena;
    public final float weatherHumidityPct;
    public final String weatherCode;
    public final String weatherCity;

    public final int offsetX;
    public final int offsetY;
    public final float fontScale;
    public final float nightDimFactor;
    public final float pillAlpha;
    public final boolean showCalibrator;
    public final boolean showDebugHud;
    public final long nowWallMs;

    private DimDataSnapshot(Builder b) {
        this.title = safe(b.title);
        this.artist = safe(b.artist);
        this.album = safe(b.album);
        this.sourcePkg = safe(b.sourcePkg);
        this.musicActive = b.musicActive;
        this.playing = b.playing;
        this.positionMs = Math.max(0L, b.positionMs);
        this.durationMs = Math.max(0L, b.durationMs);
        this.playbackSpeed = b.playbackSpeed <= 0f ? 1f : b.playbackSpeed;
        this.positionUpdatedElapsedMs = b.positionUpdatedElapsedMs;
        this.lyricPrev = safe(b.lyricPrev);
        this.lyricCurr = safe(b.lyricCurr);
        this.lyricTrans = safe(b.lyricTrans);
        this.lyricNext = safe(b.lyricNext);
        this.lyricLineProgress = Math.max(0f, Math.min(1f, b.lyricLineProgress));
        this.navigating = b.navigating;
        this.cruising = b.cruising;
        this.crossViewShowing = b.crossViewShowing;
        this.presentationReady = b.presentationReady;
        this.amapPresenting = b.amapPresenting;
        this.naviRoadName = safe(b.naviRoadName);
        this.naviCurRoadName = safe(b.naviCurRoadName);
        this.naviNextTurnDistM = Math.max(0, b.naviNextTurnDistM);
        this.naviRemainDistM = Math.max(0, b.naviRemainDistM);
        this.naviRemainTimeSec = Math.max(0, b.naviRemainTimeSec);
        this.naviTurnId = Math.max(0, b.naviTurnId);
        this.naviArrowSvg = safe(b.naviArrowSvg);
        this.naviCameraType = Math.max(0, b.naviCameraType);
        this.naviCameraDistM = Math.max(0, b.naviCameraDistM);
        this.naviCameraSpeed = Math.max(0, b.naviCameraSpeed);
        this.naviCurSpeed = Math.max(0, b.naviCurSpeed);
        this.naviLimitedSpeed = Math.max(0, b.naviLimitedSpeed);
        this.overspeedAlertLevel = Math.max(0, Math.min(2, b.overspeedAlertLevel));
        this.overspeedAlertLimitKmh = Math.max(0, b.overspeedAlertLimitKmh);
        this.overspeedAlertSource = safe(b.overspeedAlertSource);
        this.overspeedAlertPolicy = safe(b.overspeedAlertPolicy);
        this.overspeedNativeFresh = b.overspeedNativeFresh;
        this.overspeedPreviewActive = b.overspeedPreviewActive;
        this.overspeedPreviewNightSim = b.overspeedPreviewNightSim;
        this.overspeedAlertExpiresElapsedMs = Math.max(0L, b.overspeedAlertExpiresElapsedMs);
        this.overspeedAllowInTheme = b.overspeedAllowInTheme;
        this.overspeedColorStyle = safe(b.overspeedColorStyle);
        this.overspeedEdgeScope = safe(b.overspeedEdgeScope);
        this.overspeedIntensityPct = Math.max(40, Math.min(150, b.overspeedIntensityPct));
        this.overspeedWidthPct = Math.max(50, Math.min(160, b.overspeedWidthPct));
        this.overspeedPulseSpeedPct = b.overspeedPulseSpeedPct <= 0
                ? 0 : Math.max(50, Math.min(180, b.overspeedPulseSpeedPct));
        this.overspeedNightIntensityPct = Math.max(30, Math.min(100, b.overspeedNightIntensityPct));
        this.overspeedCanOffsetKmh = Math.max(0, Math.min(15, b.overspeedCanOffsetKmh));
        this.naviSapaName = safe(b.naviSapaName);
        this.naviSapaDistM = Math.max(0, b.naviSapaDistM);
        this.naviLaneEnabled = b.naviLaneEnabled;
        this.naviLaneCount = Math.max(0, b.naviLaneCount);
        this.naviLaneIcons = safe(b.naviLaneIcons);
        this.naviTrafficLightCount = Math.max(0, b.naviTrafficLightCount);
        this.naviTrafficLightStatus = b.naviTrafficLightStatus;
        this.naviTrafficLightDir = b.naviTrafficLightDir;
        this.naviTrafficLightSeconds = b.naviTrafficLightSeconds;
        this.naviTrafficLightWaitRound = Math.max(0, b.naviTrafficLightWaitRound);
        this.naviTrafficLightsJson = safe(b.naviTrafficLightsJson);
        this.nightMode = b.nightMode;
        this.speedKmh = Float.isFinite(b.speedKmh) ? Math.max(0f, b.speedKmh) : Float.NaN;
        this.gear = safe(b.gear);
        this.driveMode = safe(b.driveMode);
        this.driveModeLabel = safe(b.driveModeLabel);
        this.nowElapsedMs = Math.max(0L, b.nowElapsedMs);
        this.speedTimestampElapsedMs = Math.max(0L, b.speedTimestampElapsedMs);
        this.gearTimestampElapsedMs = Math.max(0L, b.gearTimestampElapsedMs);
        this.rpm = b.rpm;
        this.fuelPct = b.fuelPct;
        this.evPct = b.evPct;
        this.rangeKm = b.rangeKm;
        this.odometerKm = b.odometerKm;
        this.tempAmbientC = b.tempAmbientC;
        this.tempIndoorC = b.tempIndoorC;
        this.coolantTempC = b.coolantTempC;
        this.handbrake = safe(b.handbrake);
        this.tireFLKpa = b.tireFLKpa;
        this.tireFRKpa = b.tireFRKpa;
        this.tireRLKpa = b.tireRLKpa;
        this.tireRRKpa = b.tireRRKpa;
        this.tireWarnLevel = b.tireWarnLevel;
        this.doorOpen = b.doorOpen;
        this.doorLabel = safe(b.doorLabel);
        this.aqiAmbient = b.aqiAmbient;
        this.aqiIndoor = b.aqiIndoor;
        this.aqiAmbientLevel = b.aqiAmbientLevel;
        this.aqiIndoorLevel = b.aqiIndoorLevel;
        this.hvacPower = safe(b.hvacPower);
        this.hvacAuto = safe(b.hvacAuto);
        this.hvacFan = b.hvacFan;
        this.hvacCirc = safe(b.hvacCirc);
        this.hvacTempDriver = b.hvacTempDriver;
        this.hvacTempPass = b.hvacTempPass;
        this.allLocked = b.allLocked;
        this.lockLabel = safe(b.lockLabel);
        this.winFL = b.winFL;
        this.winFR = b.winFR;
        this.winRL = b.winRL;
        this.winRR = b.winRR;
        this.windowOpen = b.windowOpen;
        this.windowLabel = safe(b.windowLabel);
        this.rangeFuelKm = b.rangeFuelKm;
        this.rangeEvKm = b.rangeEvKm;
        this.avgFuel = b.avgFuel;
        this.avgEle = b.avgEle;
        this.avgFeedback = b.avgFeedback;
        this.tripFuel = b.tripFuel;
        this.tripEle = b.tripEle;
        this.tripDistKm = b.tripDistKm;
        this.tripDistDayKm = b.tripDistDayKm;
        this.tripElePct = b.tripElePct;
        this.tripDistEleKm = b.tripDistEleKm;
        this.tripDistFuelKm = b.tripDistFuelKm;
        this.tripDurationSec = Math.max(0L, b.tripDurationSec);
        this.oilTempC = b.oilTempC;
        this.chargeRate = b.chargeRate;
        this.chargeConnected = b.chargeConnected;
        this.pm25Ambient = b.pm25Ambient;
        this.pm25Indoor = b.pm25Indoor;
        this.co2Indoor = b.co2Indoor;
        this.rain = b.rain;
        this.acceleratorPct = b.acceleratorPct;
        this.brakePct = b.brakePct;
        this.steeringAngle = b.steeringAngle;
        this.accelMps2 = b.accelMps2;
        this.engineState = safe(b.engineState);
        this.ignitionState = safe(b.ignitionState);
        this.oilLevel = safe(b.oilLevel);
        this.beltDriver = safe(b.beltDriver);
        this.beltPassenger = safe(b.beltPassenger);
        this.passengerOccupied = b.passengerOccupied;
        this.beltRow2Left = safe(b.beltRow2Left);
        this.beltRow2Center = safe(b.beltRow2Center);
        this.beltRow2Right = safe(b.beltRow2Right);
        this.beltUnbuckled = b.beltUnbuckled;
        this.warnFuelLow = b.warnFuelLow;
        this.warnEvLow = b.warnEvLow;
        this.warnOilPressure = b.warnOilPressure;
        this.warnCoolantHigh = b.warnCoolantHigh;
        this.warnTransTempHigh = b.warnTransTempHigh;
        this.warnSteeringFault = b.warnSteeringFault;
        this.warnTransmissionFault = b.warnTransmissionFault;
        this.warnActive = b.warnFuelLow || b.warnEvLow || b.warnOilPressure
                || b.warnCoolantHigh || b.warnTransTempHigh
                || b.warnSteeringFault || b.warnTransmissionFault;
        this.lightLeftTurn = b.lightLeftTurn;
        this.lightRightTurn = b.lightRightTurn;
        this.hazard = b.hazard;
        this.lightHighBeam = b.lightHighBeam;
        this.lightLowBeam = b.lightLowBeam;
        this.lightPosition = b.lightPosition;
        this.lightFogFront = b.lightFogFront;
        this.lightFogRear = b.lightFogRear;
        this.lightsAvailable = b.lightsAvailable;
        this.autoHold = b.autoHold;
        this.escMode = safe(b.escMode);
        this.hdc = b.hdc;
        this.seatHeatDriver = b.seatHeatDriver;
        this.seatHeatPass = b.seatHeatPass;
        this.seatVentDriver = b.seatVentDriver;
        this.seatVentPass = b.seatVentPass;
        this.steeringHeatLevel = b.steeringHeatLevel > 0 ? b.steeringHeatLevel : (b.steeringHeat ? 1 : 0);
        this.steeringHeat = b.steeringHeat || this.steeringHeatLevel > 0;
        this.sunroofPos = b.sunroofPos;
        this.sunroofOpen = b.sunroofOpen;
        this.wpcState = b.wpcState;
        this.speedLimit = Math.max(0, b.speedLimit);
        this.speeding = this.speedLimit > 0 && Float.isFinite(this.speedKmh)
                && (this.speedKmh > (this.speedLimit + 2.0f)
                || (b.speeding && this.speedKmh > this.speedLimit));
        this.cellularSignal = b.cellularSignal;
        this.phoneConnected = b.phoneConnected;
        this.phoneBatteryPct = b.phoneBatteryPct;
        this.weatherPhenomena = safe(b.weatherPhenomena);
        this.weatherHumidityPct = b.weatherHumidityPct;
        this.weatherCode = safe(b.weatherCode);
        this.weatherCity = safe(b.weatherCity);
        this.offsetX = b.offsetX;
        this.offsetY = b.offsetY;
        this.fontScale = b.fontScale <= 0f ? 1f
                : Math.max(DimPreferences.MIN_FONT_SCALE, Math.min(DimPreferences.MAX_FONT_SCALE, b.fontScale));
        this.nightDimFactor = Math.max(DimPreferences.MIN_NIGHT_DIM, Math.min(DimPreferences.MAX_NIGHT_DIM, b.nightDimFactor));
        this.pillAlpha = Math.max(DimPreferences.MIN_PILL_ALPHA, Math.min(DimPreferences.MAX_PILL_ALPHA, b.pillAlpha));
        this.showCalibrator = b.showCalibrator;
        this.showDebugHud = b.showDebugHud;
        this.nowWallMs = b.nowWallMs;
    }

    public static Builder builder() {
        return new Builder();
    }

    // Legacy compatibility constructors (delegating to Builder)
    public DimDataSnapshot(
            String title, String artist, String album, String sourcePkg,
            boolean musicActive, boolean playing, long positionMs, long durationMs,
            float playbackSpeed, long positionUpdatedElapsedMs,
            String lyricPrev, String lyricCurr, String lyricTrans, String lyricNext, float lyricLineProgress,
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady, String naviRoadName,
            boolean nightMode, float speedKmh, String gear, String driveMode, String driveModeLabel,
            int offsetX, int offsetY, float fontScale, float nightDimFactor, float pillAlpha,
            boolean showCalibrator, long nowWallMs) {
        this(builder()
                .media(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs, playbackSpeed, positionUpdatedElapsedMs)
                .lyric(lyricPrev, lyricCurr, lyricTrans, lyricNext, lyricLineProgress)
                .naviBasic(navigating, cruising, crossViewShowing, presentationReady, presentationReady, naviRoadName)
                .vehicle(nightMode, speedKmh, gear, driveMode, driveModeLabel)
                .prefs(offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, false, nowWallMs));
    }

    public DimDataSnapshot(
            String title, String artist, String album, String sourcePkg,
            boolean musicActive, boolean playing, long positionMs, long durationMs,
            float playbackSpeed, long positionUpdatedElapsedMs,
            String lyricPrev, String lyricCurr, String lyricTrans, String lyricNext, float lyricLineProgress,
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady, String naviRoadName,
            boolean nightMode, float speedKmh, String gear, String driveMode, String driveModeLabel,
            float rpm, float fuelPct, float evPct, float rangeKm, float odometerKm,
            float tempAmbientC, float tempIndoorC, float coolantTempC, String handbrake,
            float tireFLKpa, float tireFRKpa, float tireRLKpa, float tireRRKpa, int tireWarnLevel,
            boolean doorOpen, String doorLabel,
            int offsetX, int offsetY, float fontScale, float nightDimFactor, float pillAlpha,
            boolean showCalibrator, long nowWallMs) {
        this(builder()
                .media(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs, playbackSpeed, positionUpdatedElapsedMs)
                .lyric(lyricPrev, lyricCurr, lyricTrans, lyricNext, lyricLineProgress)
                .naviBasic(navigating, cruising, crossViewShowing, presentationReady, presentationReady, naviRoadName)
                .vehicle(nightMode, speedKmh, gear, driveMode, driveModeLabel)
                .extended(rpm, fuelPct, evPct, rangeKm, odometerKm, tempAmbientC, tempIndoorC, coolantTempC,
                        handbrake, tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel, doorOpen, doorLabel)
                .prefs(offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, false, nowWallMs));
    }

    public DimDataSnapshot(
            String title, String artist, String album, String sourcePkg,
            boolean musicActive, boolean playing, long positionMs, long durationMs,
            float playbackSpeed, long positionUpdatedElapsedMs,
            String lyricPrev, String lyricCurr, String lyricTrans, String lyricNext, float lyricLineProgress,
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady,
            String naviRoadName, String naviCurRoadName, int naviNextTurnDistM, int naviRemainDistM, int naviRemainTimeSec,
            int naviTurnId, String naviArrowSvg, int naviCameraType, int naviCameraDistM, int naviCameraSpeed,
            String naviSapaName, int naviSapaDistM, boolean naviLaneEnabled, int naviLaneCount, String naviLaneIcons,
            boolean nightMode, float speedKmh, String gear, String driveMode, String driveModeLabel,
            float rpm, float fuelPct, float evPct, float rangeKm, float odometerKm,
            float tempAmbientC, float tempIndoorC, float coolantTempC, String handbrake,
            float tireFLKpa, float tireFRKpa, float tireRLKpa, float tireRRKpa, int tireWarnLevel,
            boolean doorOpen, String doorLabel,
            float aqiAmbient, float aqiIndoor, int aqiAmbientLevel, int aqiIndoorLevel,
            String hvacPower, String hvacAuto, int hvacFan, String hvacCirc,
            float hvacTempDriver, float hvacTempPass, boolean allLocked, String lockLabel,
            float winFL, float winFR, float winRL, float winRR, boolean windowOpen, String windowLabel,
            int offsetX, int offsetY, float fontScale, float nightDimFactor, float pillAlpha,
            boolean showCalibrator, long nowWallMs) {
        this(builder()
                .media(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs, playbackSpeed, positionUpdatedElapsedMs)
                .lyric(lyricPrev, lyricCurr, lyricTrans, lyricNext, lyricLineProgress)
                .navi(navigating, cruising, crossViewShowing, presentationReady, presentationReady,
                        naviRoadName, naviCurRoadName, naviNextTurnDistM, naviRemainDistM, naviRemainTimeSec,
                        naviTurnId, naviArrowSvg, naviCameraType, naviCameraDistM, naviCameraSpeed,
                        naviSapaName, naviSapaDistM, naviLaneEnabled, naviLaneCount, naviLaneIcons)
                .vehicle(nightMode, speedKmh, gear, driveMode, driveModeLabel)
                .extended(rpm, fuelPct, evPct, rangeKm, odometerKm, tempAmbientC, tempIndoorC, coolantTempC,
                        handbrake, tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel, doorOpen, doorLabel)
                .cabin(aqiAmbient, aqiIndoor, aqiAmbientLevel, aqiIndoorLevel, hvacPower, hvacAuto, hvacFan, hvacCirc,
                        hvacTempDriver, hvacTempPass, allLocked, lockLabel, winFL, winFR, winRL, winRR, windowOpen, windowLabel)
                .prefs(offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, false, nowWallMs));
    }

    public DimDataSnapshot(
            String title, String artist, String album, String sourcePkg,
            boolean musicActive, boolean playing, long positionMs, long durationMs,
            float playbackSpeed, long positionUpdatedElapsedMs,
            String lyricPrev, String lyricCurr, String lyricTrans, String lyricNext, float lyricLineProgress,
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady,
            String naviRoadName, String naviCurRoadName, int naviNextTurnDistM, int naviRemainDistM, int naviRemainTimeSec,
            int naviTurnId, String naviArrowSvg, int naviCameraType, int naviCameraDistM, int naviCameraSpeed,
            String naviSapaName, int naviSapaDistM, boolean naviLaneEnabled, int naviLaneCount, String naviLaneIcons,
            boolean nightMode, float speedKmh, String gear, String driveMode, String driveModeLabel,
            float rpm, float fuelPct, float evPct, float rangeKm, float odometerKm,
            float tempAmbientC, float tempIndoorC, float coolantTempC, String handbrake,
            float tireFLKpa, float tireFRKpa, float tireRLKpa, float tireRRKpa, int tireWarnLevel,
            boolean doorOpen, String doorLabel,
            float aqiAmbient, float aqiIndoor, int aqiAmbientLevel, int aqiIndoorLevel,
            String hvacPower, String hvacAuto, int hvacFan, String hvacCirc,
            float hvacTempDriver, float hvacTempPass, boolean allLocked, String lockLabel,
            float winFL, float winFR, float winRL, float winRR, boolean windowOpen, String windowLabel,
            float rangeFuelKm, float rangeEvKm, float avgFuel, float avgEle, float avgFeedback,
            float tripFuel, float tripEle, float tripDistKm, float tripDistDayKm, float tripElePct,
            float oilTempC, float chargeRate, boolean chargeConnected,
            float pm25Ambient, float pm25Indoor, float co2Indoor, float rain,
            float acceleratorPct, float brakePct, float steeringAngle, float accelMps2,
            String engineState, String ignitionState, String oilLevel,
            String beltDriver, String beltPassenger, boolean beltUnbuckled,
            boolean warnFuelLow, boolean warnEvLow, boolean warnOilPressure,
            boolean warnCoolantHigh, boolean warnTransTempHigh,
            int offsetX, int offsetY, float fontScale, float nightDimFactor, float pillAlpha,
            boolean showCalibrator, long nowWallMs) {
        this(builder()
                .media(title, artist, album, sourcePkg, musicActive, playing, positionMs, durationMs, playbackSpeed, positionUpdatedElapsedMs)
                .lyric(lyricPrev, lyricCurr, lyricTrans, lyricNext, lyricLineProgress)
                .navi(navigating, cruising, crossViewShowing, presentationReady, presentationReady,
                        naviRoadName, naviCurRoadName, naviNextTurnDistM, naviRemainDistM, naviRemainTimeSec,
                        naviTurnId, naviArrowSvg, naviCameraType, naviCameraDistM, naviCameraSpeed,
                        naviSapaName, naviSapaDistM, naviLaneEnabled, naviLaneCount, naviLaneIcons)
                .vehicle(nightMode, speedKmh, gear, driveMode, driveModeLabel)
                .extended(rpm, fuelPct, evPct, rangeKm, odometerKm, tempAmbientC, tempIndoorC, coolantTempC,
                        handbrake, tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel, doorOpen, doorLabel)
                .cabin(aqiAmbient, aqiIndoor, aqiAmbientLevel, aqiIndoorLevel, hvacPower, hvacAuto, hvacFan, hvacCirc,
                        hvacTempDriver, hvacTempPass, allLocked, lockLabel, winFL, winFR, winRL, winRR, windowOpen, windowLabel)
                .powerTrip(rangeFuelKm, rangeEvKm, avgFuel, avgEle, avgFeedback, tripFuel, tripEle,
                        tripDistKm, tripDistDayKm, tripElePct, oilTempC, chargeRate, chargeConnected,
                        pm25Ambient, pm25Indoor, co2Indoor, rain, acceleratorPct, brakePct, steeringAngle, accelMps2,
                        engineState, ignitionState, oilLevel, beltDriver, beltPassenger, beltUnbuckled,
                        warnFuelLow, warnEvLow, warnOilPressure, warnCoolantHigh, warnTransTempHigh)
                .prefs(offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, false, nowWallMs));
    }

    public boolean isMovingOrNotParked() {
        if (!Float.isFinite(speedKmh) || speedKmh > 0.5f) {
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

    public static final class Builder {
        public String title = "", artist = "", album = "", sourcePkg = "";
        public boolean musicActive, playing;
        public long positionMs, durationMs, positionUpdatedElapsedMs;
        public float playbackSpeed = 1f;
        public String lyricPrev = "", lyricCurr = "", lyricTrans = "", lyricNext = "";
        public float lyricLineProgress;
        public boolean navigating, cruising, crossViewShowing, presentationReady, amapPresenting;
        public String naviRoadName = "", naviCurRoadName = "", naviArrowSvg = "", naviSapaName = "", naviLaneIcons = "";
        public int naviNextTurnDistM, naviRemainDistM, naviRemainTimeSec, naviTurnId;
        public int naviCameraType, naviCameraDistM, naviCameraSpeed, naviSapaDistM, naviLaneCount;
        public int naviCurSpeed, naviLimitedSpeed;
        public int overspeedAlertLevel, overspeedAlertLimitKmh;
        public String overspeedAlertSource = "NONE";
        public String overspeedAlertPolicy = DimPreferences.DEFAULT_OVERSPEED_ALERT_POLICY.name();
        public boolean overspeedNativeFresh, overspeedPreviewActive, overspeedPreviewNightSim;
        public long overspeedAlertExpiresElapsedMs;
        public boolean overspeedAllowInTheme = true;
        public String overspeedColorStyle = "CRIMSON";
        public String overspeedEdgeScope = "FULL_CURVE";
        public int overspeedIntensityPct =
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_INTENSITY_PCT;
        public int overspeedWidthPct =
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_WIDTH_PCT;
        public int overspeedPulseSpeedPct =
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_PULSE_SPEED_PCT;
        public int overspeedNightIntensityPct =
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT;
        public int overspeedCanOffsetKmh =
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.DEFAULT_OVERSPEED_CAN_OFFSET_KMH;
        public boolean naviLaneEnabled;
        public int naviTrafficLightCount;
        public int naviTrafficLightStatus = -1;
        public int naviTrafficLightDir;
        public int naviTrafficLightSeconds = -1;
        public int naviTrafficLightWaitRound;
        public String naviTrafficLightsJson = "";
        public boolean nightMode;
        public float speedKmh = Float.NaN;
        public String gear = "", driveMode = "", driveModeLabel = "";
        public long nowElapsedMs, speedTimestampElapsedMs, gearTimestampElapsedMs;
        public float rpm = Float.NaN, fuelPct = Float.NaN, evPct = Float.NaN, rangeKm = Float.NaN, odometerKm = Float.NaN;
        public float tempAmbientC = Float.NaN, tempIndoorC = Float.NaN, coolantTempC = Float.NaN;
        public String handbrake = "", doorLabel = "";
        public float tireFLKpa = Float.NaN, tireFRKpa = Float.NaN, tireRLKpa = Float.NaN, tireRRKpa = Float.NaN;
        public int tireWarnLevel = -1;
        public boolean doorOpen;
        public float aqiAmbient = Float.NaN, aqiIndoor = Float.NaN;
        public int aqiAmbientLevel = -1, aqiIndoorLevel = -1, hvacFan = -1;
        public String hvacPower = "", hvacAuto = "", hvacCirc = "", lockLabel = "", windowLabel = "";
        public float hvacTempDriver = Float.NaN, hvacTempPass = Float.NaN;
        public boolean allLocked, windowOpen;
        public float winFL = Float.NaN, winFR = Float.NaN, winRL = Float.NaN, winRR = Float.NaN;
        public float rangeFuelKm = Float.NaN, rangeEvKm = Float.NaN;
        public float avgFuel = Float.NaN, avgEle = Float.NaN, avgFeedback = Float.NaN;
        public float tripFuel = Float.NaN, tripEle = Float.NaN, tripDistKm = Float.NaN, tripDistDayKm = Float.NaN, tripElePct = Float.NaN;
        public float tripDistEleKm = Float.NaN, tripDistFuelKm = Float.NaN;
        public long tripDurationSec;
        public float oilTempC = Float.NaN, chargeRate = Float.NaN;
        public boolean chargeConnected;
        public float pm25Ambient = Float.NaN, pm25Indoor = Float.NaN, co2Indoor = Float.NaN, rain = Float.NaN;
        public float acceleratorPct = Float.NaN, brakePct = Float.NaN, steeringAngle = Float.NaN, accelMps2 = Float.NaN;
        public String engineState = "", ignitionState = "", oilLevel = "", beltDriver = "", beltPassenger = "";
        public boolean passengerOccupied;
        public String beltRow2Left = "", beltRow2Center = "", beltRow2Right = "";
        public boolean beltUnbuckled, warnFuelLow, warnEvLow, warnOilPressure, warnCoolantHigh, warnTransTempHigh;
        public boolean warnSteeringFault, warnTransmissionFault;
        public boolean lightLeftTurn, lightRightTurn, hazard, lightHighBeam, lightLowBeam, lightPosition, lightFogFront, lightFogRear;
        public boolean lightsAvailable;
        public int autoHold = -1;
        public String escMode = "";
        public boolean hdc;
        public int seatHeatDriver, seatHeatPass, seatVentDriver, seatVentPass;
        public boolean steeringHeat;
        public int steeringHeatLevel;
        public float sunroofPos = Float.NaN;
        public boolean sunroofOpen;
        public int wpcState = -1;
        public int speedLimit;
        public boolean speeding;
        public int cellularSignal = -1;
        public boolean phoneConnected;
        public int phoneBatteryPct = -1;
        public String weatherPhenomena = "", weatherCode = "", weatherCity = "";
        public float weatherHumidityPct = Float.NaN;
        public int offsetX, offsetY;
        public float fontScale = 1f, nightDimFactor = 0.58f, pillAlpha = 0.9f;
        public boolean showCalibrator, showDebugHud;
        public long nowWallMs;

        public Builder media(String title, String artist, String album, String sourcePkg,
                             boolean musicActive, boolean playing, long posMs, long durMs, float speed, long updMs) {
            this.title = title; this.artist = artist; this.album = album; this.sourcePkg = sourcePkg;
            this.musicActive = musicActive; this.playing = playing; this.positionMs = posMs;
            this.durationMs = durMs; this.playbackSpeed = speed; this.positionUpdatedElapsedMs = updMs;
            return this;
        }

        public Builder lyric(String prev, String curr, String trans, String next, float prog) {
            this.lyricPrev = prev; this.lyricCurr = curr; this.lyricTrans = trans;
            this.lyricNext = next; this.lyricLineProgress = prog;
            return this;
        }

        public Builder naviBasic(boolean nav, boolean cruise, boolean cross, boolean ready, boolean amap, String road) {
            this.navigating = nav; this.cruising = cruise; this.crossViewShowing = cross;
            this.presentationReady = ready; this.amapPresenting = amap; this.naviRoadName = road;
            return this;
        }

        public Builder navi(boolean nav, boolean cruise, boolean cross, boolean ready, boolean amap,
                            String road, String curRoad, int turnDist, int remDist, int remTime,
                            int turnId, String arrowSvg, int camType, int camDist, int camSpd,
                            String sapaName, int sapaDist, boolean laneEn, int laneCnt, String laneIcons) {
            naviBasic(nav, cruise, cross, ready, amap, road);
            this.naviCurRoadName = curRoad; this.naviNextTurnDistM = turnDist;
            this.naviRemainDistM = remDist; this.naviRemainTimeSec = remTime;
            this.naviTurnId = turnId; this.naviArrowSvg = arrowSvg;
            this.naviCameraType = camType; this.naviCameraDistM = camDist; this.naviCameraSpeed = camSpd;
            this.naviSapaName = sapaName; this.naviSapaDistM = sapaDist;
            this.naviLaneEnabled = laneEn; this.naviLaneCount = laneCnt; this.naviLaneIcons = laneIcons;
            return this;
        }

        public Builder trafficLights(int count, int status, int dir, int seconds, int waitRound, String json) {
            this.naviTrafficLightCount = Math.max(0, count);
            this.naviTrafficLightStatus = status;
            this.naviTrafficLightDir = (dir >= 0 && dir <= 4) ? dir : 0;
            this.naviTrafficLightSeconds = seconds;
            this.naviTrafficLightWaitRound = Math.max(0, waitRound);
            this.naviTrafficLightsJson = json == null ? "" : json;
            return this;
        }

        public Builder naviSpeeds(int curSpeed, int limitedSpeed) {
            this.naviCurSpeed = Math.max(0, curSpeed);
            this.naviLimitedSpeed = Math.max(0, limitedSpeed);
            return this;
        }

        public Builder overspeedAlert(
                int level, int limitKmh, String source, String policy,
                boolean nativeFresh, boolean previewActive, long expiresAtElapsedMs) {
            this.overspeedAlertLevel = Math.max(0, Math.min(2, level));
            this.overspeedAlertLimitKmh = Math.max(0, limitKmh);
            this.overspeedAlertSource = source == null ? "NONE" : source;
            this.overspeedAlertPolicy = policy == null ? DimPreferences.DEFAULT_OVERSPEED_ALERT_POLICY.name() : policy;
            this.overspeedNativeFresh = nativeFresh;
            this.overspeedPreviewActive = previewActive;
            this.overspeedAlertExpiresElapsedMs = Math.max(0L, expiresAtElapsedMs);
            return this;
        }

        public Builder overspeedConfig(
                boolean allowInTheme, String colorStyle, String edgeScope,
                int intensityPct, int widthPct, int pulseSpeedPct,
                int nightIntensityPct, int canOffsetKmh, boolean previewNightSim) {
            this.overspeedAllowInTheme = allowInTheme;
            this.overspeedColorStyle = colorStyle == null ? "CRIMSON" : colorStyle;
            this.overspeedEdgeScope = edgeScope == null ? "FULL_CURVE" : edgeScope;
            this.overspeedIntensityPct = intensityPct;
            this.overspeedWidthPct = widthPct;
            this.overspeedPulseSpeedPct = pulseSpeedPct;
            this.overspeedNightIntensityPct = nightIntensityPct;
            this.overspeedCanOffsetKmh = canOffsetKmh;
            this.overspeedPreviewNightSim = previewNightSim;
            return this;
        }

        public Builder vehicle(boolean night, float speedKmh, String gear, String dm, String dmLabel) {
            this.nightMode = night; this.speedKmh = speedKmh; this.gear = gear;
            this.driveMode = dm; this.driveModeLabel = dmLabel;
            return this;
        }

        public Builder timestamps(long nowElapsedMs, long speedTsMs, long gearTsMs) {
            this.nowElapsedMs = nowElapsedMs;
            this.speedTimestampElapsedMs = speedTsMs;
            this.gearTimestampElapsedMs = gearTsMs;
            return this;
        }

        public Builder extended(float rpm, float fuelPct, float evPct, float rangeKm, float odoKm,
                                float tempAmb, float tempInd, float coolant, String handbrake,
                                float tFL, float tFR, float tRL, float tRR, int tireWarn,
                                boolean doorOpen, String doorLabel) {
            this.rpm = rpm; this.fuelPct = fuelPct; this.evPct = evPct; this.rangeKm = rangeKm; this.odometerKm = odoKm;
            this.tempAmbientC = tempAmb; this.tempIndoorC = tempInd; this.coolantTempC = coolant;
            this.handbrake = handbrake; this.tireFLKpa = tFL; this.tireFRKpa = tFR; this.tireRLKpa = tRL; this.tireRRKpa = tRR;
            this.tireWarnLevel = tireWarn; this.doorOpen = doorOpen; this.doorLabel = doorLabel;
            return this;
        }

        public Builder cabin(float aqiAmb, float aqiInd, int aqiAmbLvl, int aqiIndLvl,
                             String hvacPwr, String hvacAuto, int hvacFan, String hvacCirc,
                             float hvacTempDrv, float hvacTempPass, boolean allLocked, String lockLabel,
                             float wFL, float wFR, float wRL, float wRR, boolean winOpen, String winLabel) {
            this.aqiAmbient = aqiAmb; this.aqiIndoor = aqiInd;
            this.aqiAmbientLevel = aqiAmbLvl; this.aqiIndoorLevel = aqiIndLvl;
            this.hvacPower = hvacPwr; this.hvacAuto = hvacAuto; this.hvacFan = hvacFan; this.hvacCirc = hvacCirc;
            this.hvacTempDriver = hvacTempDrv; this.hvacTempPass = hvacTempPass;
            this.allLocked = allLocked; this.lockLabel = lockLabel;
            this.winFL = wFL; this.winFR = wFR; this.winRL = wRL; this.winRR = wRR;
            this.windowOpen = winOpen; this.windowLabel = winLabel;
            return this;
        }

        public Builder powerTrip(float rangeFuelKm, float rangeEvKm,
                                 float avgFuel, float avgEle, float avgFeedback,
                                 float tripFuel, float tripEle, float tripDistKm, float tripDistDayKm, float tripElePct,
                                 float oilTempC, float chargeRate, boolean chargeConnected,
                                 float pm25Amb, float pm25Ind, float co2Ind, float rain,
                                 float accelPct, float brakePct, float steerAngle, float accelMps2,
                                 String engineState, String ignitionState, String oilLevel,
                                 String beltDriver, String beltPassenger, boolean beltUnbuckled,
                                 boolean warnFuelLow, boolean warnEvLow, boolean warnOilPressure,
                                 boolean warnCoolantHigh, boolean warnTransTempHigh) {
            this.rangeFuelKm = rangeFuelKm; this.rangeEvKm = rangeEvKm;
            this.avgFuel = avgFuel; this.avgEle = avgEle; this.avgFeedback = avgFeedback;
            this.tripFuel = tripFuel; this.tripEle = tripEle; this.tripDistKm = tripDistKm;
            this.tripDistDayKm = tripDistDayKm; this.tripElePct = tripElePct;
            this.oilTempC = oilTempC; this.chargeRate = chargeRate; this.chargeConnected = chargeConnected;
            this.pm25Ambient = pm25Amb; this.pm25Indoor = pm25Ind; this.co2Indoor = co2Ind; this.rain = rain;
            this.acceleratorPct = accelPct; this.brakePct = brakePct; this.steeringAngle = steerAngle; this.accelMps2 = accelMps2;
            this.engineState = engineState; this.ignitionState = ignitionState; this.oilLevel = oilLevel;
            this.beltDriver = beltDriver; this.beltPassenger = beltPassenger; this.beltUnbuckled = beltUnbuckled;
            this.warnFuelLow = warnFuelLow; this.warnEvLow = warnEvLow; this.warnOilPressure = warnOilPressure;
            this.warnCoolantHigh = warnCoolantHigh; this.warnTransTempHigh = warnTransTempHigh;
            return this;
        }

        public Builder extraSafetyAndTrip(float distEleKm, float distFuelKm, long durationSec,
                                          boolean passOccupied, String r2l, String r2c, String r2r,
                                          boolean warnSteerFault, boolean warnTransFault) {
            this.tripDistEleKm = distEleKm; this.tripDistFuelKm = distFuelKm; this.tripDurationSec = durationSec;
            this.passengerOccupied = passOccupied;
            this.beltRow2Left = r2l; this.beltRow2Center = r2c; this.beltRow2Right = r2r;
            this.warnSteeringFault = warnSteerFault; this.warnTransmissionFault = warnTransFault;
            return this;
        }

        public Builder lights(boolean lTurn, boolean rTurn, boolean haz, boolean hi, boolean lo,
                              boolean pos, boolean fFog, boolean rFog) {
            return lights(lTurn, rTurn, haz, hi, lo, pos, fFog, rFog, true);
        }

        public Builder lights(boolean lTurn, boolean rTurn, boolean haz, boolean hi, boolean lo,
                              boolean pos, boolean fFog, boolean rFog, boolean available) {
            this.lightLeftTurn = lTurn; this.lightRightTurn = rTurn; this.hazard = haz;
            this.lightHighBeam = hi; this.lightLowBeam = lo; this.lightPosition = pos;
            this.lightFogFront = fFog; this.lightFogRear = rFog;
            this.lightsAvailable = available;
            return this;
        }

        public Builder chassisComfort(int autoHold, String escMode, boolean hdc,
                                      int shD, int shP, int svD, int svP, int steerHeatLvl,
                                      float sunroofPos, boolean sunroofOpen, int wpcState) {
            this.autoHold = autoHold; this.escMode = escMode; this.hdc = hdc;
            this.seatHeatDriver = shD; this.seatHeatPass = shP;
            this.seatVentDriver = svD; this.seatVentPass = svP;
            this.steeringHeatLevel = steerHeatLvl;
            this.steeringHeat = steerHeatLvl > 0;
            this.sunroofPos = sunroofPos; this.sunroofOpen = sunroofOpen;
            this.wpcState = wpcState;
            return this;
        }

        public Builder adasConnectivity(int speedLimit, boolean speeding,
                                        int cellularSignal, boolean phoneConnected, int phoneBatteryPct) {
            this.speedLimit = speedLimit; this.speeding = speeding;
            this.cellularSignal = cellularSignal; this.phoneConnected = phoneConnected; this.phoneBatteryPct = phoneBatteryPct;
            return this;
        }

        public Builder weather(String phenomena, float humidityPct, String code, String city) {
            this.weatherPhenomena = phenomena; this.weatherHumidityPct = humidityPct;
            this.weatherCode = code; this.weatherCity = city;
            return this;
        }

        public Builder prefs(int ox, int oy, float fontScale, float nightDim, float pillAlpha,
                             boolean showCal, boolean showDebug, long nowWallMs) {
            this.offsetX = ox; this.offsetY = oy; this.fontScale = fontScale;
            this.nightDimFactor = nightDim; this.pillAlpha = pillAlpha;
            this.showCalibrator = showCal; this.showDebugHud = showDebug;
            this.nowWallMs = nowWallMs;
            return this;
        }

        public DimDataSnapshot build() {
            return new DimDataSnapshot(this);
        }
    }
}
