package com.uestcit.jimu.dimcast.bridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.lyric.LyricDocModel;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Central state hub merging standard protocol sources:
 * <ul>
 *   <li>Priority 1: {@code ecarx.xsf.mediacenter.lrc.*} (UPDATE / DOC / SYNC)</li>
 *   <li>Priority 2: Android {@code MediaSession} / {@code NotificationListenerService}</li>
 *   <li>Priority 3: Legacy {@code com.android.music.*} broadcasts</li>
 * </ul>
 * Plus navigation status from {@code ecarx.naviservice.dim.STATE} and vehicle signals.
 */
public final class DimDataHub {
    public interface Listener {
        void onDataChanged(boolean naviChanged);
    }

    private static final DimDataHub INSTANCE = new DimDataHub();
    private static final long PROTOCOL_FRESH_WINDOW_MS = 12_000L;

    public static DimDataHub get() {
        return INSTANCE;
    }

    private final Object lock = new Object();
    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();

    // Music metadata (generic)
    private String title = "";
    private String artist = "";
    private String album = "";
    private String sourcePkg = "";
    private boolean playing;
    private long durationMs;
    private long basePositionMs;
    private long baseElapsedMs;
    private float speed = 1f;
    private Bitmap coverArt;
    private long coverVersion;

    // Lyric state (Priority 1: standard lrc.* protocol)
    private LyricDocModel doc;
    private String protoTrackKey = "";
    private String protoPkg = "";
    private String protoPrev = "";
    private String protoCurr = "";
    private String protoTrans = "";
    private String protoNext = "";
    private boolean protoPlaying;
    private long protoBasePosMs;
    private long protoBaseElapsedMs;
    private float protoSpeed = 1f;
    private long protoLastUpdateElapsedMs;

    // Lyric fallback (Priority 2: MediaSession extra / notification lyric)
    private String genericLyric = "";
    private String genericLyricPkg = "";

    // Navigation state
    private boolean navigating;
    private boolean cruising;
    private boolean crossViewShowing;
    private boolean presentationReady;
    private boolean amapPresenting;
    private boolean naviForceOff;
    private String naviRoadName = "";
    private String naviCurRoadName = "";
    private int naviNextTurnDistM;
    private int naviRemainDistM;
    private int naviRemainTimeSec;
    private int naviTurnId;
    private String naviArrowSvg = "";
    private int naviCameraType;
    private int naviCameraDistM;
    private int naviCameraSpeed;
    private String naviSapaName = "";
    private int naviSapaDistM;
    private boolean naviLaneEnabled;
    private int naviLaneCount;
    private String naviLaneIcons = "";

    // Vehicle / system state
    private boolean nightMode;
    private float speedKmh;
    private String gear = "";
    private String driveMode = "";
    private String driveModeLabel = "";
    private float rpm = Float.NaN;
    private float fuelPct = Float.NaN;
    private float evPct = Float.NaN;
    private float rangeKm = Float.NaN;
    private float odometerKm = Float.NaN;
    private float tempAmbientC = Float.NaN;
    private float tempIndoorC = Float.NaN;
    private float coolantTempC = Float.NaN;
    private String handbrake = "";
    private float tireFLKpa = Float.NaN;
    private float tireFRKpa = Float.NaN;
    private float tireRLKpa = Float.NaN;
    private float tireRRKpa = Float.NaN;
    private int tireWarnLevel = -1;
    private boolean doorOpen;
    private String doorLabel = "";
    private float aqiAmbient = Float.NaN;
    private float aqiIndoor = Float.NaN;
    private int aqiAmbientLevel = -1;
    private int aqiIndoorLevel = -1;
    private String hvacPower = "";
    private String hvacAuto = "";
    private int hvacFan = -1;
    private String hvacCirc = "";
    private float hvacTempDriver = Float.NaN;
    private float hvacTempPass = Float.NaN;
    private boolean allLocked;
    private String lockLabel = "";
    private float winFL = Float.NaN;
    private float winFR = Float.NaN;
    private float winRL = Float.NaN;
    private float winRR = Float.NaN;
    private boolean windowOpen;
    private String windowLabel = "";

    // Phase 5 verified HEV trip / energy / VHAL oil temp / autotask expanded signals
    private float rangeFuelKm = Float.NaN;
    private float rangeEvKm = Float.NaN;
    private float avgFuel = Float.NaN;
    private float avgEle = Float.NaN;
    private float avgFeedback = Float.NaN;
    private float tripFuel = Float.NaN;
    private float tripEle = Float.NaN;
    private float tripDistKm = Float.NaN;
    private float tripDistDayKm = Float.NaN;
    private float tripElePct = Float.NaN;
    private float oilTempC = Float.NaN;
    private float chargeRate = Float.NaN;
    private boolean chargeConnected;
    private float pm25Ambient = Float.NaN;
    private float pm25Indoor = Float.NaN;
    private float co2Indoor = Float.NaN;
    private float rain = Float.NaN;
    private float acceleratorPct = Float.NaN;
    private float brakePct = Float.NaN;
    private float steeringAngle = Float.NaN;
    private float accelMps2 = Float.NaN;
    private String engineState = "";
    private String ignitionState = "";
    private String oilLevel = "";
    private String beltDriver = "";
    private String beltPassenger = "";
    private boolean beltUnbuckled;
    private boolean warnFuelLow;
    private boolean warnEvLow;
    private boolean warnOilPressure;
    private boolean warnCoolantHigh;
    private boolean warnTransTempHigh;

    // Calibration / user settings cache
    private int offsetX;
    private int offsetY;
    private float fontScale = 1f;
    private float nightDimFactor = 0.58f;
    private float pillAlpha = 0.90f;
    private boolean showCalibrator;

    private DimDataHub() {}

    public void addListener(Listener l) {
        if (l != null) listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void reloadPrefs(Context context) {
        DimPreferences prefs = new DimPreferences(context);
        synchronized (lock) {
            offsetX = prefs.getOffsetX();
            offsetY = prefs.getOffsetY();
            fontScale = prefs.getFontScale();
            nightDimFactor = prefs.getNightDimFactor();
            pillAlpha = prefs.getPillAlpha();
            showCalibrator = prefs.isShowCalibrator();
        }
        notifyListeners(false);
    }

    public void updateMediaSession(
            String pkg,
            String title,
            String artist,
            String album,
            long durationMs,
            boolean playing,
            long positionMs,
            float speed,
            Bitmap art,
            boolean artChanged,
            String optionalLyric) {
        synchronized (lock) {
            this.sourcePkg = safe(pkg);
            this.title = safe(title);
            this.artist = safe(artist);
            this.album = safe(album);
            this.durationMs = Math.max(0L, durationMs);
            this.playing = playing;
            this.basePositionMs = Math.max(0L, positionMs);
            this.baseElapsedMs = SystemClock.elapsedRealtime();
            this.speed = speed <= 0f ? 1f : speed;
            if (artChanged) {
                this.coverArt = art;
                this.coverVersion++;
            }
            if (optionalLyric != null) {
                this.genericLyric = optionalLyric.trim();
                this.genericLyricPkg = this.sourcePkg;
            }
        }
        notifyListeners(false);
    }

    public void updateGenericLyric(String pkg, String lyricLine) {
        String clean = safe(lyricLine).trim();
        boolean changed;
        synchronized (lock) {
            changed = !clean.equals(genericLyric) || !safe(pkg).equals(genericLyricPkg);
            genericLyric = clean;
            genericLyricPkg = safe(pkg);
        }
        if (changed) notifyListeners(false);
    }

    public void clearMediaFrom(String pkg) {
        boolean cleared = false;
        synchronized (lock) {
            if (pkg == null || pkg.equals(sourcePkg) || sourcePkg.isEmpty()) {
                title = "";
                artist = "";
                album = "";
                playing = false;
                durationMs = 0L;
                basePositionMs = 0L;
                coverArt = null;
                coverVersion++;
                genericLyric = "";
                cleared = true;
            }
        }
        if (cleared) notifyListeners(false);
    }

    public void onLyricWindowUpdate(
            String pkg, String trackKey, String prev1, String curr, String trans, String next1, int status) {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            protoPkg = safe(pkg);
            protoLastUpdateElapsedMs = now;
            if (status == 3 /* CLEARED */) {
                protoTrackKey = "";
                protoPrev = "";
                protoCurr = "";
                protoTrans = "";
                protoNext = "";
                doc = null;
            } else if (status == 1 || status == 2 /* LOADING / EMPTY */) {
                protoTrackKey = safe(trackKey);
                protoPrev = "";
                protoCurr = "";
                protoTrans = "";
                protoNext = "";
                if (status == 2) doc = null;
            } else {
                protoTrackKey = safe(trackKey);
                protoPrev = safe(prev1);
                protoCurr = safe(curr);
                protoTrans = safe(trans);
                protoNext = safe(next1);
            }
        }
        notifyListeners(false);
    }

    public void onLyricDoc(String pkg, String trackKey, String json, boolean untimed, boolean wordByWord, int status) {
        long now = SystemClock.elapsedRealtime();
        LyricDocModel parsed = status == 0 ? LyricDocModel.parse(trackKey, json, untimed, wordByWord) : null;
        synchronized (lock) {
            protoPkg = safe(pkg);
            protoTrackKey = safe(trackKey);
            protoLastUpdateElapsedMs = now;
            this.doc = (parsed != null && !parsed.isEmpty()) ? parsed : null;
            if (status != 0) {
                protoCurr = "";
                protoPrev = "";
                protoNext = "";
                protoTrans = "";
            }
        }
        notifyListeners(false);
    }

    public void onLyricSync(String pkg, String trackKey, boolean playing, long posMs, float speed, long updatedElapsed, int status) {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            protoPkg = safe(pkg);
            protoLastUpdateElapsedMs = now;
            if (status == 3 /* CLEARED */) {
                protoPlaying = false;
                protoTrackKey = "";
                protoPrev = "";
                protoCurr = "";
                protoTrans = "";
                protoNext = "";
                doc = null;
            } else {
                protoTrackKey = safe(trackKey);
                protoPlaying = playing;
                protoBasePosMs = Math.max(0L, posMs);
                protoBaseElapsedMs = updatedElapsed > 0L ? updatedElapsed : now;
                protoSpeed = speed <= 0f ? 1f : speed;
            }
        }
        notifyListeners(false);
    }

    public void updateNaviCastFlags(boolean amapPresenting, boolean forceOff) {
        boolean changed;
        synchronized (lock) {
            changed = this.amapPresenting != amapPresenting || this.naviForceOff != forceOff;
            this.amapPresenting = amapPresenting;
            this.naviForceOff = forceOff;
        }
        if (changed) notifyListeners(true);
    }

    public boolean isAmapPresenting() {
        synchronized (lock) {
            return amapPresenting;
        }
    }

    public boolean isNaviForceOff() {
        synchronized (lock) {
            return naviForceOff;
        }
    }

    public void updateNaviState(boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady, String roadName) {
        updateNaviState(navigating, cruising, crossViewShowing, presentationReady, roadName,
                "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "");
    }

    public void updateNaviState(
            boolean navigating,
            boolean cruising,
            boolean crossViewShowing,
            boolean presentationReady,
            String roadName,
            String curRoadName,
            int nextTurnDistM,
            int remainDistM,
            int remainTimeSec,
            int turnId,
            String arrowSvg,
            int cameraType,
            int cameraDistM,
            int cameraSpeed,
            String sapaName,
            int sapaDistM,
            boolean laneEnabled,
            int laneCount,
            String laneIcons) {
        boolean changed;
        synchronized (lock) {
            changed = this.navigating != navigating
                    || this.cruising != cruising
                    || this.crossViewShowing != crossViewShowing
                    || this.presentationReady != presentationReady
                    || !safe(roadName).equals(this.naviRoadName)
                    || !safe(curRoadName).equals(this.naviCurRoadName)
                    || this.naviNextTurnDistM != nextTurnDistM
                    || this.naviRemainDistM != remainDistM
                    || this.naviRemainTimeSec != remainTimeSec
                    || this.naviTurnId != turnId
                    || !safe(arrowSvg).equals(this.naviArrowSvg)
                    || this.naviCameraType != cameraType
                    || this.naviCameraDistM != cameraDistM
                    || this.naviCameraSpeed != cameraSpeed
                    || !safe(sapaName).equals(this.naviSapaName)
                    || this.naviSapaDistM != sapaDistM
                    || this.naviLaneEnabled != laneEnabled
                    || this.naviLaneCount != laneCount
                    || !safe(laneIcons).equals(this.naviLaneIcons);
            this.navigating = navigating;
            this.cruising = cruising;
            this.crossViewShowing = crossViewShowing;
            this.presentationReady = presentationReady;
            this.naviRoadName = safe(roadName);
            this.naviCurRoadName = safe(curRoadName);
            this.naviNextTurnDistM = Math.max(0, nextTurnDistM);
            this.naviRemainDistM = Math.max(0, remainDistM);
            this.naviRemainTimeSec = Math.max(0, remainTimeSec);
            this.naviTurnId = Math.max(0, turnId);
            this.naviArrowSvg = safe(arrowSvg);
            this.naviCameraType = Math.max(0, cameraType);
            this.naviCameraDistM = Math.max(0, cameraDistM);
            this.naviCameraSpeed = Math.max(0, cameraSpeed);
            this.naviSapaName = safe(sapaName);
            this.naviSapaDistM = Math.max(0, sapaDistM);
            this.naviLaneEnabled = laneEnabled;
            this.naviLaneCount = Math.max(0, laneCount);
            this.naviLaneIcons = safe(laneIcons);
        }
        if (changed) notifyListeners(true);
    }

    public void updateNightMode(boolean night) {
        boolean changed;
        synchronized (lock) {
            changed = this.nightMode != night;
            this.nightMode = night;
        }
        if (changed) notifyListeners(false);
    }

    public void updateVehicleSignals(float speedKmh, String gear, String driveMode, String driveModeLabel) {
        boolean changed;
        synchronized (lock) {
            changed = Math.abs(this.speedKmh - speedKmh) > 0.5f
                    || !safe(gear).equals(this.gear)
                    || !safe(driveMode).equals(this.driveMode)
                    || !safe(driveModeLabel).equals(this.driveModeLabel);
            this.speedKmh = Math.max(0f, speedKmh);
            this.gear = safe(gear);
            this.driveMode = safe(driveMode);
            this.driveModeLabel = safe(driveModeLabel);
        }
        if (changed) notifyListeners(false);
    }

    public void updateExtendedTelemetry(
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
            String doorLabel) {
        boolean changed;
        synchronized (lock) {
            changed = numChanged(this.rpm, rpm, 25f)
                    || numChanged(this.fuelPct, fuelPct, 0.5f)
                    || numChanged(this.evPct, evPct, 0.5f)
                    || numChanged(this.rangeKm, rangeKm, 0.5f)
                    || numChanged(this.odometerKm, odometerKm, 0.5f)
                    || numChanged(this.tempAmbientC, tempAmbientC, 0.4f)
                    || numChanged(this.tempIndoorC, tempIndoorC, 0.4f)
                    || numChanged(this.coolantTempC, coolantTempC, 0.5f)
                    || !safe(handbrake).equals(this.handbrake)
                    || numChanged(this.tireFLKpa, tireFLKpa, 1f)
                    || numChanged(this.tireFRKpa, tireFRKpa, 1f)
                    || numChanged(this.tireRLKpa, tireRLKpa, 1f)
                    || numChanged(this.tireRRKpa, tireRRKpa, 1f)
                    || this.tireWarnLevel != tireWarnLevel
                    || this.doorOpen != doorOpen
                    || !safe(doorLabel).equals(this.doorLabel);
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
        }
        if (changed) notifyListeners(false);
    }

    public void updateCabinTelemetry(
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
            String windowLabel) {
        boolean changed;
        synchronized (lock) {
            changed = numChanged(this.aqiAmbient, aqiAmbient, 1f)
                    || numChanged(this.aqiIndoor, aqiIndoor, 1f)
                    || this.aqiAmbientLevel != aqiAmbientLevel
                    || this.aqiIndoorLevel != aqiIndoorLevel
                    || !safe(hvacPower).equals(this.hvacPower)
                    || !safe(hvacAuto).equals(this.hvacAuto)
                    || this.hvacFan != hvacFan
                    || !safe(hvacCirc).equals(this.hvacCirc)
                    || numChanged(this.hvacTempDriver, hvacTempDriver, 0.2f)
                    || numChanged(this.hvacTempPass, hvacTempPass, 0.2f)
                    || this.allLocked != allLocked
                    || !safe(lockLabel).equals(this.lockLabel)
                    || numChanged(this.winFL, winFL, 2f)
                    || numChanged(this.winFR, winFR, 2f)
                    || numChanged(this.winRL, winRL, 2f)
                    || numChanged(this.winRR, winRR, 2f)
                    || this.windowOpen != windowOpen
                    || !safe(windowLabel).equals(this.windowLabel);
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
        }
        if (changed) notifyListeners(false);
    }

    public void updatePowerAndTripTelemetry(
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
            boolean warnTransTempHigh) {
        boolean changed;
        synchronized (lock) {
            changed = numChanged(this.rangeFuelKm, rangeFuelKm, 0.5f)
                    || numChanged(this.rangeEvKm, rangeEvKm, 0.5f)
                    || numChanged(this.avgFuel, avgFuel, 0.05f)
                    || numChanged(this.avgEle, avgEle, 0.05f)
                    || numChanged(this.avgFeedback, avgFeedback, 0.1f)
                    || numChanged(this.tripFuel, tripFuel, 0.05f)
                    || numChanged(this.tripEle, tripEle, 0.05f)
                    || numChanged(this.tripDistKm, tripDistKm, 0.5f)
                    || numChanged(this.tripDistDayKm, tripDistDayKm, 0.5f)
                    || numChanged(this.tripElePct, tripElePct, 0.5f)
                    || numChanged(this.oilTempC, oilTempC, 0.5f)
                    || numChanged(this.chargeRate, chargeRate, 0.1f)
                    || this.chargeConnected != chargeConnected
                    || numChanged(this.pm25Ambient, pm25Ambient, 1f)
                    || numChanged(this.pm25Indoor, pm25Indoor, 1f)
                    || numChanged(this.co2Indoor, co2Indoor, 5f)
                    || numChanged(this.rain, rain, 0.5f)
                    || numChanged(this.acceleratorPct, acceleratorPct, 1f)
                    || numChanged(this.brakePct, brakePct, 1f)
                    || numChanged(this.steeringAngle, steeringAngle, 1f)
                    || numChanged(this.accelMps2, accelMps2, 0.1f)
                    || !safe(engineState).equals(this.engineState)
                    || !safe(ignitionState).equals(this.ignitionState)
                    || !safe(oilLevel).equals(this.oilLevel)
                    || !safe(beltDriver).equals(this.beltDriver)
                    || !safe(beltPassenger).equals(this.beltPassenger)
                    || this.beltUnbuckled != beltUnbuckled
                    || this.warnFuelLow != warnFuelLow
                    || this.warnEvLow != warnEvLow
                    || this.warnOilPressure != warnOilPressure
                    || this.warnCoolantHigh != warnCoolantHigh
                    || this.warnTransTempHigh != warnTransTempHigh;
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
        }
        if (changed) notifyListeners(false);
    }

    private static boolean numChanged(float a, float b, float eps) {
        if (Float.isNaN(a) && Float.isNaN(b)) return false;
        if (Float.isNaN(a) || Float.isNaN(b)) return true;
        return Math.abs(a - b) > eps;
    }

    public Bitmap getCoverArt() {
        synchronized (lock) {
            return coverArt;
        }
    }

    public long getCoverVersion() {
        synchronized (lock) {
            return coverVersion;
        }
    }

    public boolean needsFastTick() {
        synchronized (lock) {
            long now = SystemClock.elapsedRealtime();
            boolean protoActive = protoPlaying && doc != null && (now - protoLastUpdateElapsedMs) < 300_000L;
            return protoActive || playing;
        }
    }

    public boolean isPresentationReady() {
        synchronized (lock) {
            return presentationReady;
        }
    }

    public boolean isNavigating() {
        synchronized (lock) {
            return navigating;
        }
    }

    public DimDataSnapshot snapshot() {
        long nowElapsed = SystemClock.elapsedRealtime();
        long nowWall = System.currentTimeMillis();
        synchronized (lock) {
            long estPos = basePositionMs;
            if (playing && baseElapsedMs > 0L) {
                estPos += Math.round(Math.max(0L, nowElapsed - baseElapsedMs) * speed);
            }
            if (durationMs > 0L && estPos > durationMs) {
                estPos = durationMs;
            }

            boolean useProto = protoLastUpdateElapsedMs > 0L
                    && (sourcePkg.isEmpty() || protoPkg.isEmpty() || sourcePkg.equals(protoPkg)
                        || (nowElapsed - protoLastUpdateElapsedMs) < PROTOCOL_FRESH_WINDOW_MS
                        || protoPlaying);

            String lp = "", lc = "", lt = "", ln = "";
            float lProg = 0f;
            if (useProto && doc != null && !doc.isEmpty()) {
                long docPos = protoBasePosMs;
                if (protoPlaying && protoBaseElapsedMs > 0L) {
                    docPos += Math.round(Math.max(0L, nowElapsed - protoBaseElapsedMs) * protoSpeed);
                } else if (!protoPlaying && estPos > 0L && protoBasePosMs == 0L) {
                    docPos = estPos;
                }
                LyricDocModel.Cursor cur = doc.locate(docPos);
                lp = cur.prev;
                lc = cur.curr;
                lt = cur.trans;
                ln = cur.next;
                lProg = cur.lineProgress;
            } else if (useProto && !protoCurr.isEmpty()) {
                lp = protoPrev;
                lc = protoCurr;
                lt = protoTrans;
                ln = protoNext;
            } else if (!genericLyric.isEmpty()) {
                lc = genericLyric;
            }

            boolean active = playing || !title.isEmpty() || !lc.isEmpty() || protoPlaying;
            return new DimDataSnapshot(
                    title, artist, album, sourcePkg, active, playing || protoPlaying,
                    estPos, durationMs, speed, nowElapsed,
                    lp, lc, lt, ln, lProg,
                    navigating, cruising, crossViewShowing, presentationReady, amapPresenting,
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
                    offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, nowWall);
        }
    }

    private void notifyListeners(boolean naviChanged) {
        for (Listener l : listeners) {
            try {
                l.onDataChanged(naviChanged);
            } catch (Throwable ignored) {
            }
        }
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
