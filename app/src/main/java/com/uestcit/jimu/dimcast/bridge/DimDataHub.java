package com.uestcit.jimu.dimcast.bridge;

import android.content.Context;
import android.graphics.Bitmap;
import android.os.SystemClock;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.lyric.LyricDocModel;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import com.uestcit.jimu.dimcast.signal.VehicleProfile;
import java.util.Collections;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import org.json.JSONObject;

/**
 * Central state hub merging standard protocol sources, navigation state, and vehicle signals.
 * Supports atomic batch updates via {@link #applyBatch(Consumer)} so a single telemetry tick
 * acquires the lock once and emits at most one listener notification.
 */
public final class DimDataHub {
    public interface Listener {
        void onDataChanged(boolean naviChanged);
    }

    /** Scoped writer passed to {@link #applyBatch(Consumer)}; only valid during the callback. */
    public final class BatchWriter {
        boolean active = true;
        boolean changed;
        boolean naviChanged;

        public void setNightMode(boolean night) {
            if (!active) return;
            if (nightMode != night) { nightMode = night; changed = true; }
        }

        public void setVehicleSignals(float speedVal, String gearVal, String dm, String dmLabel, long elapsedMs) {
            setVehicleSignals(speedVal, gearVal, dm, dmLabel, elapsedMs, elapsedMs);
        }

        public void setVehicleSignals(float speedVal, String gearVal, String dm, String dmLabel,
                                      long speedTsElapsedMs, long gearTsElapsedMs) {
            if (!active) return;
            float normSpeed = Float.isFinite(speedVal) ? Math.max(0f, speedVal) : Float.NaN;
            boolean nextSpeeding = speedLimit > 0 && Float.isFinite(normSpeed)
                    && (normSpeed > (speedLimit + 2.0f) || (speeding && normSpeed > speedLimit));
            if (numChanged(speedKmh, normSpeed, 0.5f)
                    || speeding != nextSpeeding
                    || !safe(gearVal).equals(gear)
                    || !safe(dm).equals(driveMode)
                    || !safe(dmLabel).equals(driveModeLabel)) {
                changed = true;
            }
            speedKmh = normSpeed;
            speeding = nextSpeeding;
            if (Float.isFinite(speedKmh) && speedTsElapsedMs > 0L) {
                speedTimestampElapsedMs = speedTsElapsedMs;
            } else if (!Float.isFinite(speedKmh)) {
                speedTimestampElapsedMs = 0L;
            }
            gear = safe(gearVal);
            if (!gear.isEmpty() && gearTsElapsedMs > 0L) {
                gearTimestampElapsedMs = gearTsElapsedMs;
            } else if (gear.isEmpty()) {
                gearTimestampElapsedMs = 0L;
            }
            driveMode = safe(dm);
            driveModeLabel = safe(dmLabel);
        }

        public void setFastDynamics(float rpmVal, float accP, float brkP, float stAng, float accM) {
            if (!active) return;
            if (numChanged(rpm, rpmVal, 25f)
                    || numChanged(acceleratorPct, accP, 1f)
                    || numChanged(brakePct, brkP, 1f)
                    || numChanged(steeringAngle, stAng, 1f)
                    || numChanged(accelMps2, accM, 0.1f)) {
                changed = true;
            }
            rpm = rpmVal;
            acceleratorPct = accP;
            brakePct = brkP;
            steeringAngle = stAng;
            accelMps2 = accM;
        }

        public void setThermalTemps(float coolantVal, float oilVal) {
            if (!active) return;
            if (numChanged(coolantTempC, coolantVal, 0.5f)
                    || numChanged(oilTempC, oilVal, 0.5f)) {
                changed = true;
            }
            coolantTempC = coolantVal;
            oilTempC = oilVal;
        }

        public void setMediumExtended(float tFL, float tFR, float tRL, float tRR, int tWarn,
                                      boolean dOpen, String dLabel) {
            if (numChanged(tireFLKpa, tFL, 1f) || numChanged(tireFRKpa, tFR, 1f)
                    || numChanged(tireRLKpa, tRL, 1f) || numChanged(tireRRKpa, tRR, 1f)
                    || tireWarnLevel != tWarn || doorOpen != dOpen || !safe(dLabel).equals(doorLabel)) {
                changed = true;
            }
            tireFLKpa = tFL; tireFRKpa = tFR; tireRLKpa = tRL; tireRRKpa = tRR;
            tireWarnLevel = tWarn; doorOpen = dOpen; doorLabel = safe(dLabel);
        }

        public void setMediumCabin(String hPwr, String hAuto, int hFan, String hCirc, float hTDrv, float hTPass,
                                   boolean locked, String lLabel,
                                   float wFL, float wFR, float wRL, float wRR, boolean wOpen, String wLabel) {
            if (!safe(hPwr).equals(hvacPower) || !safe(hAuto).equals(hvacAuto)
                    || hvacFan != hFan || !safe(hCirc).equals(hvacCirc)
                    || numChanged(hvacTempDriver, hTDrv, 0.2f) || numChanged(hvacTempPass, hTPass, 0.2f)
                    || allLocked != locked || !safe(lLabel).equals(lockLabel)
                    || numChanged(winFL, wFL, 2f) || numChanged(winFR, wFR, 2f)
                    || numChanged(winRL, wRL, 2f) || numChanged(winRR, wRR, 2f)
                    || windowOpen != wOpen || !safe(wLabel).equals(windowLabel)) {
                changed = true;
            }
            hvacPower = safe(hPwr); hvacAuto = safe(hAuto); hvacFan = hFan; hvacCirc = safe(hCirc);
            hvacTempDriver = hTDrv; hvacTempPass = hTPass;
            allLocked = locked; lockLabel = safe(lLabel);
            winFL = wFL; winFR = wFR; winRL = wRL; winRR = wRR;
            windowOpen = wOpen; windowLabel = safe(wLabel);
        }

        public void setSlowPowertrain(float rpmVal, float fuelVal, float evVal, float rangeVal, float odoVal,
                                      float tempAmbVal, float tempIndVal, float coolantVal, String hbVal) {
            if (numChanged(rpm, rpmVal, 25f) || numChanged(fuelPct, fuelVal, 0.5f)
                    || numChanged(evPct, evVal, 0.5f) || numChanged(rangeKm, rangeVal, 0.5f)
                    || numChanged(odometerKm, odoVal, 0.5f) || numChanged(tempAmbientC, tempAmbVal, 0.4f)
                    || numChanged(tempIndoorC, tempIndVal, 0.4f) || numChanged(coolantTempC, coolantVal, 0.5f)
                    || !safe(hbVal).equals(handbrake)) {
                changed = true;
            }
            rpm = rpmVal; fuelPct = fuelVal; evPct = evVal; rangeKm = rangeVal; odometerKm = odoVal;
            tempAmbientC = tempAmbVal; tempIndoorC = tempIndVal; coolantTempC = coolantVal;
            handbrake = safe(hbVal);
        }

        public void setSlowAqi(float aAmb, float aInd, int aAmbLvl, int aIndLvl) {
            if (numChanged(aqiAmbient, aAmb, 1f) || numChanged(aqiIndoor, aInd, 1f)
                    || aqiAmbientLevel != aAmbLvl || aqiIndoorLevel != aIndLvl) {
                changed = true;
            }
            aqiAmbient = aAmb; aqiIndoor = aInd; aqiAmbientLevel = aAmbLvl; aqiIndoorLevel = aIndLvl;
        }

        public void setExtendedTelemetry(
                float rpmVal, float fuelVal, float evVal, float rangeVal, float odoVal,
                float tempAmbVal, float tempIndVal, float coolantVal, String hbVal,
                float tFL, float tFR, float tRL, float tRR, int tWarn,
                boolean dOpen, String dLabel) {
            if (numChanged(rpm, rpmVal, 25f) || numChanged(fuelPct, fuelVal, 0.5f)
                    || numChanged(evPct, evVal, 0.5f) || numChanged(rangeKm, rangeVal, 0.5f)
                    || numChanged(odometerKm, odoVal, 0.5f) || numChanged(tempAmbientC, tempAmbVal, 0.4f)
                    || numChanged(tempIndoorC, tempIndVal, 0.4f) || numChanged(coolantTempC, coolantVal, 0.5f)
                    || !safe(hbVal).equals(handbrake)
                    || numChanged(tireFLKpa, tFL, 1f) || numChanged(tireFRKpa, tFR, 1f)
                    || numChanged(tireRLKpa, tRL, 1f) || numChanged(tireRRKpa, tRR, 1f)
                    || tireWarnLevel != tWarn || doorOpen != dOpen || !safe(dLabel).equals(doorLabel)) {
                changed = true;
            }
            rpm = rpmVal; fuelPct = fuelVal; evPct = evVal; rangeKm = rangeVal; odometerKm = odoVal;
            tempAmbientC = tempAmbVal; tempIndoorC = tempIndVal; coolantTempC = coolantVal;
            handbrake = safe(hbVal);
            tireFLKpa = tFL; tireFRKpa = tFR; tireRLKpa = tRL; tireRRKpa = tRR;
            tireWarnLevel = tWarn; doorOpen = dOpen; doorLabel = safe(dLabel);
        }

        public void setCabinTelemetry(
                float aAmb, float aInd, int aAmbLvl, int aIndLvl,
                String hPwr, String hAuto, int hFan, String hCirc, float hTDrv, float hTPass,
                boolean locked, String lLabel,
                float wFL, float wFR, float wRL, float wRR, boolean wOpen, String wLabel) {
            if (numChanged(aqiAmbient, aAmb, 1f) || numChanged(aqiIndoor, aInd, 1f)
                    || aqiAmbientLevel != aAmbLvl || aqiIndoorLevel != aIndLvl
                    || !safe(hPwr).equals(hvacPower) || !safe(hAuto).equals(hvacAuto)
                    || hvacFan != hFan || !safe(hCirc).equals(hvacCirc)
                    || numChanged(hvacTempDriver, hTDrv, 0.2f) || numChanged(hvacTempPass, hTPass, 0.2f)
                    || allLocked != locked || !safe(lLabel).equals(lockLabel)
                    || numChanged(winFL, wFL, 2f) || numChanged(winFR, wFR, 2f)
                    || numChanged(winRL, wRL, 2f) || numChanged(winRR, wRR, 2f)
                    || windowOpen != wOpen || !safe(wLabel).equals(windowLabel)) {
                changed = true;
            }
            aqiAmbient = aAmb; aqiIndoor = aInd; aqiAmbientLevel = aAmbLvl; aqiIndoorLevel = aIndLvl;
            hvacPower = safe(hPwr); hvacAuto = safe(hAuto); hvacFan = hFan; hvacCirc = safe(hCirc);
            hvacTempDriver = hTDrv; hvacTempPass = hTPass;
            allLocked = locked; lockLabel = safe(lLabel);
            winFL = wFL; winFR = wFR; winRL = wRL; winRR = wRR;
            windowOpen = wOpen; windowLabel = safe(wLabel);
        }

        public void setPowerAndTripTelemetry(
                float rFuel, float rEv, float aFuel, float aEle, float aFb,
                float tFuel, float tEle, float tDist, float tDistDay, float tElePct,
                float tDistEle, float tDistFuel, long tDurSec,
                float oTemp, float cRate, boolean cConn,
                float p25A, float p25I, float co2I, float rVal,
                float accP, float brkP, float stAng, float accM,
                String eng, String ign, String oil, String bDrv, String bPass,
                boolean passOcc, String r2l, String r2c, String r2r, boolean bUnb,
                boolean wFuel, boolean wEv, boolean wOil, boolean wCool, boolean wTransT,
                boolean wSteerFault, boolean wTransFault) {
            if (numChanged(rangeFuelKm, rFuel, 0.5f) || numChanged(rangeEvKm, rEv, 0.5f)
                    || numChanged(avgFuel, aFuel, 0.05f) || numChanged(avgEle, aEle, 0.05f)
                    || numChanged(avgFeedback, aFb, 0.1f) || numChanged(tripFuel, tFuel, 0.05f)
                    || numChanged(tripEle, tEle, 0.05f) || numChanged(tripDistKm, tDist, 0.1f)
                    || numChanged(tripDistDayKm, tDistDay, 0.1f) || numChanged(tripElePct, tElePct, 0.5f)
                    || numChanged(tripDistEleKm, tDistEle, 0.1f) || numChanged(tripDistFuelKm, tDistFuel, 0.1f)
                    || tripDurationSec != tDurSec
                    || numChanged(oilTempC, oTemp, 0.5f) || numChanged(chargeRate, cRate, 0.1f)
                    || chargeConnected != cConn
                    || numChanged(pm25Ambient, p25A, 1f) || numChanged(pm25Indoor, p25I, 1f)
                    || numChanged(co2Indoor, co2I, 5f) || numChanged(rain, rVal, 0.5f)
                    || numChanged(acceleratorPct, accP, 1f) || numChanged(brakePct, brkP, 1f)
                    || numChanged(steeringAngle, stAng, 1f) || numChanged(accelMps2, accM, 0.1f)
                    || !safe(eng).equals(engineState) || !safe(ign).equals(ignitionState)
                    || !safe(oil).equals(oilLevel) || !safe(bDrv).equals(beltDriver)
                    || !safe(bPass).equals(beltPassenger) || passengerOccupied != passOcc
                    || !safe(r2l).equals(beltRow2Left) || !safe(r2c).equals(beltRow2Center)
                    || !safe(r2r).equals(beltRow2Right) || beltUnbuckled != bUnb
                    || warnFuelLow != wFuel || warnEvLow != wEv || warnOilPressure != wOil
                    || warnCoolantHigh != wCool || warnTransTempHigh != wTransT
                    || warnSteeringFault != wSteerFault || warnTransmissionFault != wTransFault) {
                changed = true;
            }
            rangeFuelKm = rFuel; rangeEvKm = rEv;
            avgFuel = aFuel; avgEle = aEle; avgFeedback = aFb;
            tripFuel = tFuel; tripEle = tEle; tripDistKm = tDist; tripDistDayKm = tDistDay; tripElePct = tElePct;
            tripDistEleKm = tDistEle; tripDistFuelKm = tDistFuel; tripDurationSec = Math.max(0L, tDurSec);
            oilTempC = oTemp; chargeRate = cRate; chargeConnected = cConn;
            pm25Ambient = p25A; pm25Indoor = p25I; co2Indoor = co2I; rain = rVal;
            acceleratorPct = accP; brakePct = brkP; steeringAngle = stAng; accelMps2 = accM;
            engineState = safe(eng); ignitionState = safe(ign); oilLevel = safe(oil);
            beltDriver = safe(bDrv); beltPassenger = safe(bPass); passengerOccupied = passOcc;
            beltRow2Left = safe(r2l); beltRow2Center = safe(r2c); beltRow2Right = safe(r2r);
            beltUnbuckled = bUnb;
            warnFuelLow = wFuel; warnEvLow = wEv; warnOilPressure = wOil;
            warnCoolantHigh = wCool; warnTransTempHigh = wTransT;
            warnSteeringFault = wSteerFault; warnTransmissionFault = wTransFault;
        }

        public void setLighting(boolean lt, boolean rt, boolean haz, boolean hi, boolean lo,
                                boolean pos, boolean ff, boolean rf) {
            setLighting(lt, rt, haz, hi, lo, pos, ff, rf, true);
        }

        public void setLighting(boolean lt, boolean rt, boolean haz, boolean hi, boolean lo,
                                boolean pos, boolean ff, boolean rf, boolean available) {
            if (lightLeftTurn != lt || lightRightTurn != rt || hazard != haz
                    || lightHighBeam != hi || lightLowBeam != lo || lightPosition != pos
                    || lightFogFront != ff || lightFogRear != rf
                    || lightsAvailable != available) {
                changed = true;
            }
            lightLeftTurn = lt; lightRightTurn = rt; hazard = haz;
            lightHighBeam = hi; lightLowBeam = lo; lightPosition = pos;
            lightFogFront = ff; lightFogRear = rf;
            lightsAvailable = available;
        }

        public void setChassisAndComfort(int ah, String esc, boolean h,
                                         int shD, int shP, int svD, int svP, int stHeatLvl,
                                         float srPos, boolean srOpen, int wpc) {
            boolean stHeat = stHeatLvl > 0;
            if (autoHold != ah || !safe(esc).equals(escMode) || hdc != h
                    || seatHeatDriver != shD || seatHeatPass != shP
                    || seatVentDriver != svD || seatVentPass != svP
                    || steeringHeat != stHeat || steeringHeatLevel != stHeatLvl
                    || numChanged(sunroofPos, srPos, 0.5f) || sunroofOpen != srOpen || wpcState != wpc) {
                changed = true;
            }
            autoHold = ah; escMode = safe(esc); hdc = h;
            seatHeatDriver = shD; seatHeatPass = shP; seatVentDriver = svD; seatVentPass = svP;
            steeringHeatLevel = Math.max(0, stHeatLvl); steeringHeat = stHeat;
            sunroofPos = srPos; sunroofOpen = srOpen; wpcState = wpc;
        }

        public void setAdasAndConnectivity(int lim, boolean spd, int cell, boolean pConn, int pBat) {
            if (!active) return;
            int normLim = Math.max(0, lim);
            boolean nextSpeeding = normLim > 0 && Float.isFinite(speedKmh)
                    && (speedKmh > (normLim + 2.0f) || ((speeding || spd) && speedKmh > normLim));
            if (speedLimit != normLim || speeding != nextSpeeding || cellularSignal != cell
                    || phoneConnected != pConn || phoneBatteryPct != pBat) {
                changed = true;
            }
            speedLimit = normLim; speeding = nextSpeeding;
            cellularSignal = cell; phoneConnected = pConn; phoneBatteryPct = pBat;
        }

        public void setWeather(String phen, float humidityPct, String code, String city) {
            if (!safe(phen).equals(weatherPhenomena) || numChanged(weatherHumidityPct, humidityPct, 1f)
                    || !safe(code).equals(weatherCode) || !safe(city).equals(weatherCity)) {
                changed = true;
            }
            weatherPhenomena = safe(phen); weatherHumidityPct = humidityPct;
            weatherCode = safe(code); weatherCity = safe(city);
        }

        public void setProvenance(Map<SignalKey, SignalSample> prov, VehicleProfile profile) {
            if (!active) return;
            if (prov != null) {
                provenanceSnapshot = prov;
            }
            if (profile != null) {
                vehicleProfile = profile;
            }
        }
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

    // Lyric fallback (Priority 2: MediaSession parsed LRC / sessionEvent window / single-line extra)
    private LyricDocModel sessionDoc;
    private String sessionDocPkg = "";
    private int sessionDocRawHash;
    private String sessionWindowPkg = "";
    private String sessionWindowPrev = "";
    private String sessionWindowCurr = "";
    private String sessionWindowTrans = "";
    private String sessionWindowNext = "";
    private String genericLyric = "";
    private String genericLyricPkg = "";

    // Navigation state
    private boolean navigating;
    private boolean cruising;
    private boolean crossViewShowing;
    private boolean presentationReady;
    private boolean amapPresenting;
    private boolean naviForceOff;
    private int showPresentationOption = -1;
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
    private int naviCurSpeed;
    private int naviLimitedSpeed;
    private String naviSapaName = "";
    private int naviSapaDistM;
    private boolean naviLaneEnabled;
    private int naviLaneCount;
    private String naviLaneIcons = "";

    // Vehicle / system state
    private boolean nightMode;
    private float speedKmh = Float.NaN;
    private long speedTimestampElapsedMs;
    private long gearTimestampElapsedMs;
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
    private float tripDistEleKm = Float.NaN;
    private float tripDistFuelKm = Float.NaN;
    private long tripDurationSec;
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
    private boolean passengerOccupied;
    private String beltRow2Left = "";
    private String beltRow2Center = "";
    private String beltRow2Right = "";
    private boolean beltUnbuckled;
    private boolean warnFuelLow;
    private boolean warnEvLow;
    private boolean warnOilPressure;
    private boolean warnCoolantHigh;
    private boolean warnTransTempHigh;
    private boolean warnSteeringFault;
    private boolean warnTransmissionFault;

    // Phase 6 lighting / chassis / comfort / TSR / connectivity / weather
    private boolean lightLeftTurn;
    private boolean lightRightTurn;
    private boolean hazard;
    private boolean lightHighBeam;
    private boolean lightLowBeam;
    private boolean lightPosition;
    private boolean lightFogFront;
    private boolean lightFogRear;
    private boolean lightsAvailable;

    private int autoHold = -1;
    private String escMode = "";
    private boolean hdc;

    private int seatHeatDriver;
    private int seatHeatPass;
    private int seatVentDriver;
    private int seatVentPass;
    private boolean steeringHeat;
    private int steeringHeatLevel;
    private float sunroofPos = Float.NaN;
    private boolean sunroofOpen;
    private int wpcState = -1;

    private int speedLimit;
    private boolean speeding;

    private int cellularSignal = -1;
    private boolean phoneConnected;
    private int phoneBatteryPct = -1;

    private String weatherPhenomena = "";
    private float weatherHumidityPct = Float.NaN;
    private String weatherCode = "";
    private String weatherCity = "";

    private static final long TRAFFIC_LIGHT_EXPIRE_MS = 5000L;
    private int trafficLightCount;
    private int trafficLightStatus = -1;
    private int trafficLightDir;
    private int trafficLightSeconds = -1;
    private int trafficLightWaitRound;
    private String trafficLightsJson = "";
    private long trafficLightUpdatedElapsedMs;

    // Native Amap 9.5 overspeed state (KEY_TYPE=60074) + policy & local preview
    private int nativeOverSpeedCamType;
    private int nativeOverSpeedInterval;
    private int nativeOverSpeedRoad;
    private int nativeOverSpeedFullScreen;
    private int nativeOverSpeedLimitCam;
    private int nativeOverSpeedIntervalLim;
    private int nativeOverSpeedAvgSpeed;
    private long nativeOverSpeedUpdatedElapsedMs;
    private com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy overspeedAlertPolicy =
            DimPreferences.DEFAULT_OVERSPEED_ALERT_POLICY;
    private boolean overspeedAllowInTheme = DimPreferences.DEFAULT_OVERSPEED_ALLOW_IN_THEME;
    private com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.ColorStyle overspeedColorStyle =
            DimPreferences.DEFAULT_OVERSPEED_COLOR_STYLE;
    private com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.EdgeScope overspeedEdgeScope =
            DimPreferences.DEFAULT_OVERSPEED_EDGE_SCOPE;
    private int overspeedIntensityPct = DimPreferences.DEFAULT_OVERSPEED_INTENSITY_PCT;
    private int overspeedWidthPct = DimPreferences.DEFAULT_OVERSPEED_WIDTH_PCT;
    private int overspeedPulseSpeedPct = DimPreferences.DEFAULT_OVERSPEED_PULSE_SPEED_PCT;
    private int overspeedNightIntensityPct = DimPreferences.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT;
    private int overspeedCanOffsetKmh = DimPreferences.DEFAULT_OVERSPEED_CAN_OFFSET_KMH;
    private long overspeedPreviewUntilElapsedMs;
    private int overspeedPreviewLevel = com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_SEVERE;
    private boolean overspeedPreviewNightSim;
    private static final long NAVI_SPEED_FRESH_MS = 6_000L;
    private long naviCurSpeedUpdatedElapsedMs;
    private boolean overspeedPreviewContinuous;
    private boolean fallbackOverspeedLatched;
    private boolean nativeOverspeedLatched;
    private int prevOverspeedLevel;

    // Calibration / user settings cache
    private volatile Map<SignalKey, SignalSample> provenanceSnapshot = Collections.emptyMap();
    private volatile VehicleProfile vehicleProfile = VehicleProfile.unknown();
    private int offsetX;
    private int offsetY;
    private float fontScale = 1f;
    private float nightDimFactor = 0.58f;
    private float pillAlpha = 0.90f;
    private boolean showCalibrator;
    private boolean showDebugHud;

    private DimDataHub() {}

    public void addListener(Listener l) {
        if (l != null) listeners.addIfAbsent(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public void applyBatch(Consumer<BatchWriter> updater) {
        if (updater == null) return;
        boolean changed;
        boolean naviChanged;
        synchronized (lock) {
            BatchWriter w = new BatchWriter();
            try {
                updater.accept(w);
            } finally {
                w.active = false;
            }
            changed = w.changed;
            naviChanged = w.naviChanged;
        }
        if (changed) notifyListeners(naviChanged);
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
            showDebugHud = prefs.isShowDebugHud();
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy nextPolicy =
                    prefs.getOverspeedAlertPolicy();
            if (overspeedAlertPolicy != nextPolicy) {
                fallbackOverspeedLatched = false;
                nativeOverspeedLatched = false;
                prevOverspeedLevel = 0;
            }
            overspeedAlertPolicy = nextPolicy;
            overspeedAllowInTheme = prefs.isOverspeedAllowInTheme();
            overspeedColorStyle = prefs.getOverspeedColorStyle();
            overspeedEdgeScope = prefs.getOverspeedEdgeScope();
            overspeedIntensityPct = prefs.getOverspeedIntensityPct();
            overspeedWidthPct = prefs.getOverspeedWidthPct();
            overspeedPulseSpeedPct = prefs.getOverspeedPulseSpeedPct();
            overspeedNightIntensityPct = prefs.getOverspeedNightIntensityPct();
            overspeedCanOffsetKmh = prefs.getOverspeedCanOffsetKmh();
        }
        notifyListeners(false);
    }

    public void setOverspeedAlertPolicy(com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy policy) {
        com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy next =
                policy == null ? DimPreferences.DEFAULT_OVERSPEED_ALERT_POLICY : policy;
        boolean changed;
        synchronized (lock) {
            changed = this.overspeedAlertPolicy != next;
            this.overspeedAlertPolicy = next;
            if (changed) {
                this.fallbackOverspeedLatched = false;
                this.nativeOverspeedLatched = false;
                this.prevOverspeedLevel = 0;
            }
        }
        if (changed) notifyListeners(false);
    }

    public com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy getOverspeedAlertPolicy() {
        synchronized (lock) { return overspeedAlertPolicy; }
    }

    /** Triggers a local preview flash on Display 1 for {@code durationMs} (clamped to 1..15s). */
    public long triggerOverspeedPreview(long durationMs) {
        return triggerOverspeedPreview(
                durationMs,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_SEVERE,
                false,
                false);
    }

    /**
     * Triggers a local overspeed preview on Display 1 with explicit level (L1/L2), optional simulated
     * night brightness, and optional continuous mode (max 120s failsafe, auto-blocked when driving).
     * Returns monotonic deadline (>0) or {@code 0L} if blocked by the driving safety guardrail.
     */
    public long triggerOverspeedPreview(long durationMs, int level, boolean nightSim, boolean continuous) {
        long maxDur = continuous
                ? com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_CONTINUOUS_PREVIEW_MS
                : 15_000L;
        long clamped = Math.max(1_000L, Math.min(maxDur, durationMs));
        int safeLevel = level == com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_MILD
                ? com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_MILD
                : com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_SEVERE;
        long until;
        synchronized (lock) {
            if (continuous && com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator
                    .isContinuousPreviewBlockedByDriving(speedKmh, gear)) {
                this.overspeedPreviewUntilElapsedMs = 0L;
                this.overspeedPreviewContinuous = false;
                this.overspeedPreviewNightSim = false;
                until = 0L;
            } else {
                until = SystemClock.elapsedRealtime() + clamped;
                this.overspeedPreviewUntilElapsedMs = until;
                this.overspeedPreviewLevel = safeLevel;
                this.overspeedPreviewNightSim = nightSim;
                this.overspeedPreviewContinuous = continuous;
            }
        }
        notifyListeners(false);
        return until;
    }

    public boolean isOverspeedContinuousPreviewActive() {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            if (!overspeedPreviewContinuous || overspeedPreviewUntilElapsedMs <= now) {
                return false;
            }
            return !com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator
                    .isContinuousPreviewBlockedByDriving(speedKmh, gear);
        }
    }

    public void clearOverspeedPreview() {
        boolean changed;
        synchronized (lock) {
            changed = this.overspeedPreviewUntilElapsedMs != 0L
                    || this.overspeedPreviewContinuous
                    || this.overspeedPreviewNightSim;
            this.overspeedPreviewUntilElapsedMs = 0L;
            this.overspeedPreviewContinuous = false;
            this.overspeedPreviewNightSim = false;
        }
        if (changed) notifyListeners(false);
    }

    public void updateNativeOverspeed(
            int camType, int interval, int road, int fullScreen,
            int limitCam, int intervalLim, int avgSpeed) {
        long now = SystemClock.elapsedRealtime();
        boolean changed;
        synchronized (lock) {
            int nCam = Math.max(0, Math.min(2, camType));
            int nInt = interval != 0 ? 1 : 0;
            int nRoad = road != 0 ? 1 : 0;
            int nFull = fullScreen != 0 ? 1 : 0;
            int nLim = Math.max(0, Math.min(255, limitCam));
            int nIlim = Math.max(0, Math.min(255, intervalLim));
            int nAvg = Math.max(0, Math.min(400, avgSpeed));
            boolean wasFresh = nativeOverSpeedUpdatedElapsedMs > 0L
                    && (now - nativeOverSpeedUpdatedElapsedMs) <= com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.NATIVE_ACTIVE_TIMEOUT_MS;
            changed = !wasFresh
                    || nativeOverSpeedCamType != nCam
                    || nativeOverSpeedInterval != nInt
                    || nativeOverSpeedRoad != nRoad
                    || nativeOverSpeedFullScreen != nFull
                    || nativeOverSpeedLimitCam != nLim
                    || nativeOverSpeedIntervalLim != nIlim
                    || nativeOverSpeedAvgSpeed != nAvg;
            nativeOverSpeedCamType = nCam;
            nativeOverSpeedInterval = nInt;
            nativeOverSpeedRoad = nRoad;
            nativeOverSpeedFullScreen = nFull;
            nativeOverSpeedLimitCam = nLim;
            nativeOverSpeedIntervalLim = nIlim;
            nativeOverSpeedAvgSpeed = nAvg;
            nativeOverSpeedUpdatedElapsedMs = now;
            fallbackOverspeedLatched = false;
            if (nCam == 0 && nInt == 0 && nFull == 0) {
                nativeOverspeedLatched = false;
                prevOverspeedLevel = 0;
            }
        }
        if (changed) notifyListeners(false);
    }

    public boolean hasActiveCameraForFallback() {
        synchronized (lock) {
            return hasActiveCameraForFallbackLocked();
        }
    }

    public boolean hasActiveCameraOrNativeOverspeed() {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            if (hasActiveCameraForFallbackLocked()) {
                return true;
            }
            boolean nativeFresh = nativeOverSpeedUpdatedElapsedMs > 0L
                    && (now - nativeOverSpeedUpdatedElapsedMs)
                            <= com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.NATIVE_ACTIVE_TIMEOUT_MS;
            return nativeFresh && (nativeOverSpeedCamType > 0 || nativeOverSpeedInterval != 0);
        }
    }

    private boolean hasActiveCameraForFallbackLocked() {
        return (amapPresenting || navigating || cruising)
                && naviCameraSpeed > 0
                && naviCameraDistM > 0
                && naviCameraDistM <= com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.FALLBACK_MAX_CAMERA_DIST_M
                && com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.isSpeedCameraType(naviCameraType);
    }

    public boolean isMediaActivelyPlaying() {
        synchronized (lock) { return playing || protoPlaying; }
    }

    public void updateMediaSession(
            String pkg, String title, String artist, String album,
            long durationMs, boolean playing, long positionMs, float speed,
            Bitmap art, boolean artChanged, String optionalLyric) {
        String cPkg = capStr(pkg, 128);
        String cTitle = capStr(title, 200);
        String cArtist = capStr(artist, 200);
        String cAlbum = capStr(album, 200);
        boolean trackChanged;
        synchronized (lock) {
            trackChanged = !cPkg.equals(this.sourcePkg)
                    || (!cTitle.isEmpty() && !this.title.isEmpty() && !cTitle.equals(this.title))
                    || (!cAlbum.isEmpty() && !this.album.isEmpty() && !cAlbum.equals(this.album));
            if (trackChanged) {
                this.sessionDoc = null;
                this.sessionDocPkg = "";
                this.sessionDocRawHash = 0;
                this.sessionWindowPkg = "";
                this.sessionWindowPrev = "";
                this.sessionWindowCurr = "";
                this.sessionWindowTrans = "";
                this.sessionWindowNext = "";
                this.genericLyric = "";
                this.genericLyricPkg = "";
            }
            this.sourcePkg = cPkg;
            this.title = cTitle;
            this.artist = cArtist;
            this.album = cAlbum;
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
                applySessionLyricLocked(cPkg, cTitle + "|" + cArtist, optionalLyric);
            }
        }
        notifyListeners(false);
    }

    private void applySessionLyricLocked(String pkg, String trackKey, String raw) {
        if (raw == null) {
            return;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return;
        }
        if (com.uestcit.jimu.dimcast.lyric.LrcParser.isLoadingPlaceholder(trimmed)) {
            return;
        }
        if (com.uestcit.jimu.dimcast.lyric.LrcParser.looksLikeLrc(trimmed)) {
            int hash = trimmed.hashCode();
            if (pkg.equals(sessionDocPkg) && hash == sessionDocRawHash
                    && sessionDoc != null && !sessionDoc.isEmpty()) {
                return;
            }
            LyricDocModel parsed = com.uestcit.jimu.dimcast.lyric.LrcParser.parse(trackKey, trimmed);
            if (!parsed.isEmpty()) {
                this.sessionDoc = parsed;
                this.sessionDocPkg = pkg;
                this.sessionDocRawHash = hash;
                this.genericLyric = "";
                this.genericLyricPkg = pkg;
                return;
            }
        }
        if (pkg.equals(sessionDocPkg) && sessionDoc != null && !sessionDoc.isEmpty()) {
            return;
        }
        this.genericLyric = capStr(trimmed, 256);
        this.genericLyricPkg = pkg;
    }

    public void updateSessionLyricRaw(String pkg, String trackKey, String raw) {
        if (raw == null) return;
        String cPkg = capStr(safe(pkg), 128);
        synchronized (lock) {
            applySessionLyricLocked(cPkg, safe(trackKey), raw);
        }
        notifyListeners(false);
    }

    public void updateSessionLyricWindow(String pkg, String prev1, String curr, String trans, String next1) {
        String cPkg = capStr(safe(pkg), 128);
        synchronized (lock) {
            if (cPkg.equals(sessionDocPkg) && sessionDoc != null && !sessionDoc.isEmpty()) {
                return;
            }
            sessionWindowPkg = cPkg;
            sessionWindowPrev = capStr(safe(prev1).trim(), 200);
            sessionWindowCurr = capStr(safe(curr).trim(), 200);
            sessionWindowTrans = capStr(safe(trans).trim(), 200);
            sessionWindowNext = capStr(safe(next1).trim(), 200);
        }
        notifyListeners(false);
    }

    public boolean hasActiveTimedDocFor(String pkg) {
        String cPkg = safe(pkg);
        if (cPkg.isEmpty()) return false;
        synchronized (lock) {
            if (cPkg.equals(protoPkg) && doc != null && !doc.isEmpty()) {
                return true;
            }
            return cPkg.equals(sessionDocPkg) && sessionDoc != null && !sessionDoc.isEmpty();
        }
    }

    public void updateCoverArt(String pkg, Bitmap art) {
        if (art == null) return;
        boolean changed = false;
        synchronized (lock) {
            boolean sameOwner = pkg != null && !sourcePkg.isEmpty() && pkg.equals(sourcePkg);
            boolean emptyOwner = sourcePkg.isEmpty() && (protoPkg.isEmpty() || protoPkg.equals(pkg));
            if (sameOwner || emptyOwner || (pkg != null && pkg.equals(protoPkg) && !playing)) {
                this.coverArt = art;
                this.coverVersion++;
                changed = true;
            }
        }
        if (changed) notifyListeners(false);
    }

    public void updateGenericLyric(String pkg, String lyricLine) {
        String clean = capStr(safe(lyricLine).trim(), 256);
        boolean changed;
        synchronized (lock) {
            changed = !clean.equals(genericLyric) || !safe(pkg).equals(genericLyricPkg);
            genericLyric = clean;
            genericLyricPkg = capStr(safe(pkg), 128);
        }
        if (changed) notifyListeners(false);
    }

    public void clearGenericLyricIfPkg(String pkg) {
        String cleanPkg = safe(pkg);
        if (cleanPkg.isEmpty()) return;
        boolean changed = false;
        synchronized (lock) {
            if (cleanPkg.equals(genericLyricPkg) && !genericLyric.isEmpty()) {
                genericLyric = "";
                changed = true;
            }
        }
        if (changed) notifyListeners(false);
    }

    public void clearMediaFrom(String pkg) {
        boolean cleared = false;
        synchronized (lock) {
            if (pkg == null || pkg.equals(sourcePkg) || sourcePkg.isEmpty()) {
                title = ""; artist = ""; album = ""; playing = false;
                durationMs = 0L; basePositionMs = 0L; coverArt = null; coverVersion++;
                sessionDoc = null; sessionDocPkg = ""; sessionDocRawHash = 0;
                sessionWindowPkg = ""; sessionWindowPrev = ""; sessionWindowCurr = "";
                sessionWindowTrans = ""; sessionWindowNext = "";
                genericLyric = ""; genericLyricPkg = ""; cleared = true;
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
            if (status == 3) {
                protoTrackKey = ""; protoPrev = ""; protoCurr = ""; protoTrans = ""; protoNext = ""; doc = null;
            } else if (status == 1 || status == 2) {
                protoTrackKey = safe(trackKey); protoPrev = ""; protoCurr = ""; protoTrans = ""; protoNext = "";
                if (status == 2) doc = null;
            } else {
                protoTrackKey = safe(trackKey);
                protoPrev = safe(prev1); protoCurr = safe(curr); protoTrans = safe(trans); protoNext = safe(next1);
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
                protoCurr = ""; protoPrev = ""; protoNext = ""; protoTrans = "";
            }
        }
        notifyListeners(false);
    }

    public void onLyricSync(String pkg, String trackKey, boolean playing, long posMs, float speed, long updatedElapsed, int status) {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            protoPkg = safe(pkg);
            protoLastUpdateElapsedMs = now;
            if (status == 3) {
                protoPlaying = false; protoTrackKey = ""; protoPrev = ""; protoCurr = ""; protoTrans = ""; protoNext = ""; doc = null;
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
        synchronized (lock) { return amapPresenting; }
    }

    public boolean isNaviForceOff() {
        synchronized (lock) { return naviForceOff; }
    }

    public int getShowPresentationOption() {
        synchronized (lock) { return showPresentationOption; }
    }

    /**
     * Atomically updates cast flags and navigation telemetry under one lock acquisition so listeners
     * receive at most one {@code onDataChanged(true)} notification with consistent {@code amapPresenting}
     * and {@code presentationReady} values.
     */
    public void updateNaviStateWithCastFlags(
            boolean amapPresenting, boolean forceOff, int showPresentationOption,
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady,
            String roadName, String curRoadName, int nextTurnDistM, int remainDistM, int remainTimeSec,
            int turnId, String arrowSvg, int cameraType, int cameraDistM, int cameraSpeed,
            String sapaName, int sapaDistM, boolean laneEnabled, int laneCount, String laneIcons) {
        updateNaviStateWithCastFlags(
                amapPresenting, forceOff, showPresentationOption,
                navigating, cruising, crossViewShowing, presentationReady,
                roadName, curRoadName, nextTurnDistM, remainDistM, remainTimeSec,
                turnId, arrowSvg, cameraType, cameraDistM, cameraSpeed, 0, 0,
                sapaName, sapaDistM, laneEnabled, laneCount, laneIcons);
    }

    public void updateNaviStateWithCastFlags(
            boolean amapPresenting, boolean forceOff, int showPresentationOption,
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady,
            String roadName, String curRoadName, int nextTurnDistM, int remainDistM, int remainTimeSec,
            int turnId, String arrowSvg, int cameraType, int cameraDistM, int cameraSpeed,
            int curSpeed, int limitedSpeed,
            String sapaName, int sapaDistM, boolean laneEnabled, int laneCount, String laneIcons) {
        boolean changed;
        synchronized (lock) {
            int safeCurSpeed = Math.max(0, curSpeed);
            int safeLimitedSpeed = Math.max(0, limitedSpeed);
            changed = this.amapPresenting != amapPresenting || this.naviForceOff != forceOff
                    || this.showPresentationOption != showPresentationOption
                    || this.navigating != navigating || this.cruising != cruising
                    || this.crossViewShowing != crossViewShowing || this.presentationReady != presentationReady
                    || !safe(roadName).equals(this.naviRoadName) || !safe(curRoadName).equals(this.naviCurRoadName)
                    || this.naviNextTurnDistM != Math.max(0, nextTurnDistM)
                    || this.naviRemainDistM != Math.max(0, remainDistM)
                    || this.naviRemainTimeSec != Math.max(0, remainTimeSec)
                    || this.naviTurnId != Math.max(0, turnId)
                    || !safe(arrowSvg).equals(this.naviArrowSvg)
                    || this.naviCameraType != Math.max(0, cameraType)
                    || this.naviCameraDistM != Math.max(0, cameraDistM)
                    || this.naviCameraSpeed != Math.max(0, cameraSpeed)
                    || this.naviCurSpeed != safeCurSpeed
                    || this.naviLimitedSpeed != safeLimitedSpeed
                    || !safe(sapaName).equals(this.naviSapaName)
                    || this.naviSapaDistM != Math.max(0, sapaDistM)
                    || this.naviLaneEnabled != laneEnabled
                    || this.naviLaneCount != Math.max(0, laneCount)
                    || !safe(laneIcons).equals(this.naviLaneIcons);
            this.amapPresenting = amapPresenting;
            this.naviForceOff = forceOff;
            this.showPresentationOption = showPresentationOption;
            this.navigating = navigating; this.cruising = cruising;
            this.crossViewShowing = crossViewShowing; this.presentationReady = presentationReady;
            this.naviRoadName = safe(roadName); this.naviCurRoadName = safe(curRoadName);
            this.naviNextTurnDistM = Math.max(0, nextTurnDistM);
            this.naviRemainDistM = Math.max(0, remainDistM);
            this.naviRemainTimeSec = Math.max(0, remainTimeSec);
            this.naviTurnId = Math.max(0, turnId);
            this.naviArrowSvg = safe(arrowSvg);
            this.naviCameraType = Math.max(0, cameraType);
            this.naviCameraDistM = Math.max(0, cameraDistM);
            this.naviCameraSpeed = Math.max(0, cameraSpeed);
            this.naviCurSpeed = safeCurSpeed;
            this.naviCurSpeedUpdatedElapsedMs = (safeCurSpeed > 0 && (navigating || cruising || amapPresenting))
                    ? SystemClock.elapsedRealtime() : 0L;
            this.naviLimitedSpeed = safeLimitedSpeed;
            this.naviSapaName = safe(sapaName);
            this.naviSapaDistM = Math.max(0, sapaDistM);
            this.naviLaneEnabled = laneEnabled;
            this.naviLaneCount = Math.max(0, laneCount);
            this.naviLaneIcons = safe(laneIcons);
        }
        if (changed) notifyListeners(true);
    }

    public void updateNaviState(boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady, String roadName) {
        updateNaviState(navigating, cruising, crossViewShowing, presentationReady, roadName,
                "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "");
    }

    public void updateNaviState(
            boolean navigating, boolean cruising, boolean crossViewShowing, boolean presentationReady,
            String roadName, String curRoadName, int nextTurnDistM, int remainDistM, int remainTimeSec,
            int turnId, String arrowSvg, int cameraType, int cameraDistM, int cameraSpeed,
            String sapaName, int sapaDistM, boolean laneEnabled, int laneCount, String laneIcons) {
        boolean changed;
        synchronized (lock) {
            changed = this.navigating != navigating || this.cruising != cruising
                    || this.crossViewShowing != crossViewShowing || this.presentationReady != presentationReady
                    || !safe(roadName).equals(this.naviRoadName) || !safe(curRoadName).equals(this.naviCurRoadName)
                    || this.naviNextTurnDistM != nextTurnDistM || this.naviRemainDistM != remainDistM
                    || this.naviRemainTimeSec != remainTimeSec || this.naviTurnId != turnId
                    || !safe(arrowSvg).equals(this.naviArrowSvg) || this.naviCameraType != cameraType
                    || this.naviCameraDistM != cameraDistM || this.naviCameraSpeed != cameraSpeed
                    || !safe(sapaName).equals(this.naviSapaName) || this.naviSapaDistM != sapaDistM
                    || this.naviLaneEnabled != laneEnabled || this.naviLaneCount != laneCount
                    || !safe(laneIcons).equals(this.naviLaneIcons);
            this.navigating = navigating; this.cruising = cruising;
            this.crossViewShowing = crossViewShowing; this.presentationReady = presentationReady;
            this.naviRoadName = safe(roadName); this.naviCurRoadName = safe(curRoadName);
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

    public int getNaviCameraSpeed() {
        synchronized (lock) { return naviCameraSpeed; }
    }

    public void updateTrafficLights(int count, int status, int dir, int seconds, int waitRound, String json) {
        int safeCount = Math.max(0, Math.min(4, count));
        int safeDir = (dir >= 0 && dir <= 4) ? dir : 0;
        int safeWait = Math.max(0, waitRound);
        String safeJson = safe(json);
        long now = SystemClock.elapsedRealtime();
        boolean changed;
        synchronized (lock) {
            changed = this.trafficLightCount != safeCount
                    || this.trafficLightStatus != status
                    || this.trafficLightDir != safeDir
                    || this.trafficLightSeconds != seconds
                    || this.trafficLightWaitRound != safeWait
                    || !safeJson.equals(this.trafficLightsJson);
            this.trafficLightCount = safeCount;
            this.trafficLightStatus = safeCount > 0 ? status : -1;
            this.trafficLightDir = safeCount > 0 ? safeDir : 0;
            this.trafficLightSeconds = safeCount > 0 ? seconds : -1;
            this.trafficLightWaitRound = safeCount > 0 ? safeWait : 0;
            this.trafficLightsJson = safeCount > 0 ? safeJson : "";
            this.trafficLightUpdatedElapsedMs = safeCount > 0 ? now : 0L;
        }
        if (changed) notifyListeners(false);
    }

    public void updateNightMode(boolean night) {
        applyBatch(w -> w.setNightMode(night));
    }

    public void updateVehicleSignals(float speedKmhVal, String gearVal, String dm, String dmLabel) {
        long now = SystemClock.elapsedRealtime();
        applyBatch(w -> w.setVehicleSignals(speedKmhVal, gearVal, dm, dmLabel, now));
    }

    public void updateSpeed(float speedVal) {
        if (!Float.isFinite(speedVal)) return;
        long now = SystemClock.elapsedRealtime();
        boolean changed;
        synchronized (lock) {
            float norm = Math.max(0f, speedVal);
            boolean nextSpeeding = speedLimit > 0 && (norm > (speedLimit + 2.0f) || (speeding && norm > speedLimit));
            changed = numChanged(this.speedKmh, norm, 0.5f) || speeding != nextSpeeding;
            this.speedKmh = norm;
            this.speeding = nextSpeeding;
            this.speedTimestampElapsedMs = now;
        }
        if (changed) notifyListeners(false);
    }

    public void updateRpm(float rpmVal) {
        boolean changed;
        synchronized (lock) {
            changed = numChanged(this.rpm, rpmVal, 10f);
            this.rpm = rpmVal;
        }
        if (changed) notifyListeners(false);
    }

    public void updateGear(String gearVal) {
        String clean = safe(gearVal);
        if (clean.isEmpty()) return;
        long now = SystemClock.elapsedRealtime();
        boolean changed;
        synchronized (lock) {
            changed = !clean.equals(this.gear);
            this.gear = clean;
            this.gearTimestampElapsedMs = now;
        }
        if (changed) notifyListeners(false);
    }

    public void updateLock(boolean locked, String label) {
        boolean changed;
        synchronized (lock) {
            changed = this.allLocked != locked || !safe(label).equals(this.lockLabel);
            this.allLocked = locked;
            this.lockLabel = safe(label);
        }
        if (changed) notifyListeners(false);
    }

    public void updateDoors(boolean open, String label) {
        boolean changed;
        synchronized (lock) {
            changed = this.doorOpen != open || !safe(label).equals(this.doorLabel);
            this.doorOpen = open;
            this.doorLabel = safe(label);
        }
        if (changed) notifyListeners(false);
    }

    public void updateTurnSignals(boolean left, boolean right) {
        boolean changed;
        synchronized (lock) {
            changed = this.lightLeftTurn != left || this.lightRightTurn != right || !this.lightsAvailable;
            this.lightLeftTurn = left; this.lightRightTurn = right; this.lightsAvailable = true;
        }
        if (changed) notifyListeners(false);
    }

    public void updateHazard(boolean haz) {
        boolean changed;
        synchronized (lock) {
            changed = this.hazard != haz || !this.lightsAvailable;
            this.hazard = haz; this.lightsAvailable = true;
        }
        if (changed) notifyListeners(false);
    }

    public void updateHighBeam(boolean hb) {
        boolean changed;
        synchronized (lock) {
            changed = this.lightHighBeam != hb || !this.lightsAvailable;
            this.lightHighBeam = hb; this.lightsAvailable = true;
        }
        if (changed) notifyListeners(false);
    }

    public void updateLowBeam(boolean lb) {
        boolean changed;
        synchronized (lock) {
            changed = this.lightLowBeam != lb || !this.lightsAvailable;
            this.lightLowBeam = lb; this.lightsAvailable = true;
        }
        if (changed) notifyListeners(false);
    }

    public void updatePhoneBattery(boolean connected, int pct) {
        boolean changed;
        synchronized (lock) {
            changed = this.phoneConnected != connected || this.phoneBatteryPct != pct;
            this.phoneConnected = connected;
            this.phoneBatteryPct = pct;
        }
        if (changed) notifyListeners(false);
    }

    public void updateWeather(String phen, float humidityPct, String code, String city) {
        applyBatch(w -> w.setWeather(phen, humidityPct, code, city));
    }

    public Map<SignalKey, SignalSample> getProvenanceSnapshot() {
        return provenanceSnapshot;
    }

    public SignalSample getSignalSample(SignalKey key) {
        if (key == null) return null;
        return provenanceSnapshot.get(key);
    }

    public SignalSource.TrustLevel getSignalTrust(SignalKey key) {
        SignalSample s = getSignalSample(key);
        return (s != null && s.isValid()) ? s.trust : null;
    }

    public String getSignalBadge(SignalKey key) {
        SignalSample s = getSignalSample(key);
        return (s != null && s.isValid() && s.source != null) ? s.source.shortBadge : "";
    }

    public VehicleProfile getVehicleProfile() {
        return vehicleProfile;
    }

    private static boolean numChanged(float a, float b, float eps) {
        if (Float.isNaN(a) && Float.isNaN(b)) return false;
        if (Float.isNaN(a) || Float.isNaN(b)) return true;
        return Math.abs(a - b) > eps;
    }

    public Bitmap getCoverArt() {
        synchronized (lock) { return coverArt; }
    }

    public long getCoverVersion() {
        synchronized (lock) { return coverVersion; }
    }

    public boolean needsFastTick() {
        synchronized (lock) {
            long now = SystemClock.elapsedRealtime();
            boolean protoActive = protoPlaying && (now - protoLastUpdateElapsedMs) < 300_000L;
            return protoActive || playing;
        }
    }

    public boolean isPresentationReady() {
        synchronized (lock) { return presentationReady; }
    }

    public boolean isNavigating() {
        synchronized (lock) { return navigating; }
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

            boolean sourceMismatchProto = playing
                    && !sourcePkg.isEmpty()
                    && !protoPkg.isEmpty()
                    && !sourcePkg.equals(protoPkg);
            boolean useProto = !sourceMismatchProto
                    && protoLastUpdateElapsedMs > 0L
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
                lp = cur.prev; lc = cur.curr; lt = cur.trans; ln = cur.next; lProg = cur.lineProgress;
            } else if (useProto && !protoCurr.isEmpty()) {
                lp = protoPrev; lc = protoCurr; lt = protoTrans; ln = protoNext;
            } else if (sessionDoc != null && !sessionDoc.isEmpty()
                    && (sourcePkg.isEmpty() || sessionDocPkg.isEmpty() || sourcePkg.equals(sessionDocPkg))) {
                LyricDocModel.Cursor cur = sessionDoc.locate(estPos);
                lp = cur.prev; lc = cur.curr; lt = cur.trans; ln = cur.next; lProg = cur.lineProgress;
            } else if (!sessionWindowCurr.isEmpty()
                    && (sourcePkg.isEmpty() || sessionWindowPkg.isEmpty() || sourcePkg.equals(sessionWindowPkg))) {
                lp = sessionWindowPrev; lc = sessionWindowCurr; lt = sessionWindowTrans; ln = sessionWindowNext;
            } else if (!genericLyric.isEmpty()) {
                lc = genericLyric;
            }

            boolean tlFresh = trafficLightCount > 0 && trafficLightUpdatedElapsedMs > 0L
                    && (nowElapsed - trafficLightUpdatedElapsedMs) <= TRAFFIC_LIGHT_EXPIRE_MS;
            if (overspeedPreviewContinuous && com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator
                    .isContinuousPreviewBlockedByDriving(speedKmh, gear)) {
                overspeedPreviewUntilElapsedMs = 0L;
                overspeedPreviewContinuous = false;
                overspeedPreviewNightSim = false;
            }
            if (overspeedPreviewUntilElapsedMs > 0L && nowElapsed >= overspeedPreviewUntilElapsedMs) {
                overspeedPreviewUntilElapsedMs = 0L;
                overspeedPreviewContinuous = false;
                overspeedPreviewNightSim = false;
            }
            boolean naviSpeedFresh = naviCurSpeed > 0 && naviCurSpeedUpdatedElapsedMs > 0L
                    && nowElapsed >= naviCurSpeedUpdatedElapsedMs
                    && (nowElapsed - naviCurSpeedUpdatedElapsedMs) <= NAVI_SPEED_FRESH_MS;
            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.Result osRes =
                    com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.evaluate(
                            new com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.Input(
                                    overspeedAlertPolicy,
                                    nowElapsed,
                                    overspeedPreviewUntilElapsedMs,
                                    overspeedPreviewLevel,
                                    nativeOverSpeedCamType,
                                    nativeOverSpeedInterval,
                                    nativeOverSpeedRoad,
                                    nativeOverSpeedFullScreen,
                                    nativeOverSpeedLimitCam,
                                    nativeOverSpeedIntervalLim,
                                    nativeOverSpeedAvgSpeed,
                                    nativeOverSpeedUpdatedElapsedMs,
                                    amapPresenting || navigating || cruising,
                                    naviCameraType,
                                    naviCameraDistM,
                                    naviCameraSpeed,
                                    naviSpeedFresh ? naviCurSpeed : 0,
                                    speedKmh,
                                    fallbackOverspeedLatched || nativeOverspeedLatched,
                                    prevOverspeedLevel,
                                    (float) overspeedCanOffsetKmh));
            fallbackOverspeedLatched = osRes.fallbackActive;
            nativeOverspeedLatched = osRes.isActive()
                    && com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.SOURCE_AMAP_NATIVE.equals(osRes.source);
            prevOverspeedLevel = osRes.previewActive ? 0 : osRes.level;
            boolean active = playing || !title.isEmpty() || !lc.isEmpty() || protoPlaying;
            return DimDataSnapshot.builder()
                    .media(title, artist, album, sourcePkg, active, playing || protoPlaying, estPos, durationMs, speed, nowElapsed)
                    .lyric(lp, lc, lt, ln, lProg)
                    .navi(navigating, cruising, crossViewShowing, presentationReady, amapPresenting,
                            naviRoadName, naviCurRoadName, naviNextTurnDistM, naviRemainDistM, naviRemainTimeSec,
                            naviTurnId, naviArrowSvg, naviCameraType, naviCameraDistM, naviCameraSpeed,
                            naviSapaName, naviSapaDistM, naviLaneEnabled, naviLaneCount, naviLaneIcons)
                    .naviSpeeds(naviCurSpeed, naviLimitedSpeed)
                    .overspeedAlert(
                            osRes.level, osRes.limitKmh, osRes.source, overspeedAlertPolicy.name(),
                            osRes.nativeFresh, osRes.previewActive, osRes.expiresAtElapsedMs)
                    .overspeedConfig(
                            overspeedAllowInTheme, overspeedColorStyle.name(), overspeedEdgeScope.name(),
                            overspeedIntensityPct, overspeedWidthPct, overspeedPulseSpeedPct,
                            overspeedNightIntensityPct, overspeedCanOffsetKmh,
                            osRes.previewActive && overspeedPreviewNightSim)
                    .trafficLights(
                            tlFresh ? trafficLightCount : 0,
                            tlFresh ? trafficLightStatus : -1,
                            tlFresh ? trafficLightDir : 0,
                            tlFresh ? trafficLightSeconds : -1,
                            tlFresh ? trafficLightWaitRound : 0,
                            tlFresh ? trafficLightsJson : "")
                    .vehicle(nightMode, speedKmh, gear, driveMode, driveModeLabel)
                    .timestamps(nowElapsed, speedTimestampElapsedMs, gearTimestampElapsedMs)
                    .extended(rpm, fuelPct, evPct, rangeKm, odometerKm,
                            tempAmbientC, tempIndoorC, coolantTempC, handbrake,
                            tireFLKpa, tireFRKpa, tireRLKpa, tireRRKpa, tireWarnLevel, doorOpen, doorLabel)
                    .cabin(aqiAmbient, aqiIndoor, aqiAmbientLevel, aqiIndoorLevel,
                            hvacPower, hvacAuto, hvacFan, hvacCirc, hvacTempDriver, hvacTempPass,
                            allLocked, lockLabel, winFL, winFR, winRL, winRR, windowOpen, windowLabel)
                    .powerTrip(rangeFuelKm, rangeEvKm, avgFuel, avgEle, avgFeedback,
                            tripFuel, tripEle, tripDistKm, tripDistDayKm, tripElePct,
                            oilTempC, chargeRate, chargeConnected,
                            pm25Ambient, pm25Indoor, co2Indoor, rain,
                            acceleratorPct, brakePct, steeringAngle, accelMps2,
                            engineState, ignitionState, oilLevel, beltDriver, beltPassenger, beltUnbuckled,
                            warnFuelLow, warnEvLow, warnOilPressure, warnCoolantHigh, warnTransTempHigh)
                    .extraSafetyAndTrip(tripDistEleKm, tripDistFuelKm, tripDurationSec,
                            passengerOccupied, beltRow2Left, beltRow2Center, beltRow2Right,
                            warnSteeringFault, warnTransmissionFault)
                    .lights(lightLeftTurn, lightRightTurn, hazard, lightHighBeam, lightLowBeam,
                            lightPosition, lightFogFront, lightFogRear, lightsAvailable)
                    .chassisComfort(autoHold, escMode, hdc,
                            seatHeatDriver, seatHeatPass, seatVentDriver, seatVentPass, steeringHeatLevel,
                            sunroofPos, sunroofOpen, wpcState)
                    .adasConnectivity(speedLimit, speeding, cellularSignal, phoneConnected, phoneBatteryPct)
                    .weather(weatherPhenomena, weatherHumidityPct, weatherCode, weatherCity)
                    .prefs(offsetX, offsetY, fontScale, nightDimFactor, pillAlpha, showCalibrator, showDebugHud, nowWall)
                    .build();
        }
    }

    public String dumpDiagnosticsJson() {
        DimDataSnapshot s = snapshot();
        try {
            JSONObject o = new JSONObject();
            o.put("vhalConnected", DimVehicleObserver.isVhalConnected());
            o.put("adaptApiConnected", DimVehicleObserver.isAdaptApiConnected());
            o.put("bleConnected", DimVehicleObserver.isBleConnected());
            VehicleProfile vp = vehicleProfile;
            JSONObject vpJson = new JSONObject();
            vpJson.put("fingerprint", vp.firmwareFingerprint);
            vpJson.put("vehicleType", vp.vehicleType);
            vpJson.put("firmwareGen", vp.firmwareGen.name());
            vpJson.put("powertrain", vp.powertrain.name());
            vpJson.put("bleAttached", vp.bleHardwareAttached);
            vpJson.put("label", vp.shortLabel());
            o.put("vehicleProfile", vpJson);
            o.put("speedKmh", Float.isFinite(s.speedKmh) ? s.speedKmh : JSONObject.NULL);
            o.put("gear", s.gear);
            o.put("driveMode", s.driveModeLabel);
            o.put("rpm", Float.isFinite(s.rpm) ? s.rpm : JSONObject.NULL);
            o.put("fuelPct", Float.isFinite(s.fuelPct) ? s.fuelPct : JSONObject.NULL);
            o.put("evPct", Float.isFinite(s.evPct) ? s.evPct : JSONObject.NULL);
            o.put("rangeKm", Float.isFinite(s.rangeKm) ? s.rangeKm : JSONObject.NULL);
            o.put("coolantTempC", Float.isFinite(s.coolantTempC) ? s.coolantTempC : JSONObject.NULL);
            o.put("oilTempC", Float.isFinite(s.oilTempC) ? s.oilTempC : JSONObject.NULL);
            o.put("handbrake", s.handbrake);
            o.put("lightsAvailable", s.lightsAvailable);
            o.put("autoHold", s.autoHold);
            o.put("wpcState", s.wpcState);
            o.put("escMode", s.escMode);
            o.put("steeringHeatLevel", s.steeringHeatLevel);
            o.put("seatHeatDriver", s.seatHeatDriver);
            o.put("seatHeatPass", s.seatHeatPass);
            o.put("seatVentDriver", s.seatVentDriver);
            o.put("seatVentPass", s.seatVentPass);
            o.put("speedLimit", s.speedLimit);
            o.put("speeding", s.speeding);
            o.put("cellularSignal", s.cellularSignal);
            o.put("phoneConnected", s.phoneConnected);
            o.put("phoneBatteryPct", s.phoneBatteryPct);
            o.put("tireFL", Float.isFinite(s.tireFLKpa) ? s.tireFLKpa : JSONObject.NULL);
            o.put("tireFR", Float.isFinite(s.tireFRKpa) ? s.tireFRKpa : JSONObject.NULL);
            o.put("tireRL", Float.isFinite(s.tireRLKpa) ? s.tireRLKpa : JSONObject.NULL);
            o.put("tireRR", Float.isFinite(s.tireRRKpa) ? s.tireRRKpa : JSONObject.NULL);
            o.put("tireWarnLevel", s.tireWarnLevel);
            o.put("doorOpen", s.doorOpen);
            o.put("doorLabel", s.doorLabel);
            o.put("windowOpen", s.windowOpen);
            o.put("windowLabel", s.windowLabel);
            o.put("allLocked", s.allLocked);
            o.put("lockLabel", s.lockLabel);
            o.put("hvacPower", s.hvacPower);
            o.put("hvacAuto", s.hvacAuto);
            o.put("hvacFan", s.hvacFan);
            o.put("hvacCirc", s.hvacCirc);
            o.put("hvacTempDriver", Float.isFinite(s.hvacTempDriver) ? s.hvacTempDriver : JSONObject.NULL);
            o.put("hvacTempPass", Float.isFinite(s.hvacTempPass) ? s.hvacTempPass : JSONObject.NULL);
            o.put("beltDriver", s.beltDriver);
            o.put("beltPassenger", s.beltPassenger);
            o.put("passengerOccupied", s.passengerOccupied);
            o.put("beltUnbuckled", s.beltUnbuckled);
            o.put("warnActive", s.warnActive);
            o.put("tripDistKm", Float.isFinite(s.tripDistKm) ? s.tripDistKm : JSONObject.NULL);
            o.put("tripDistEleKm", Float.isFinite(s.tripDistEleKm) ? s.tripDistEleKm : JSONObject.NULL);
            o.put("tripDistFuelKm", Float.isFinite(s.tripDistFuelKm) ? s.tripDistFuelKm : JSONObject.NULL);
            o.put("tripDurationSec", s.tripDurationSec);
            o.put("tripFuel", Float.isFinite(s.tripFuel) ? s.tripFuel : JSONObject.NULL);
            o.put("tripEle", Float.isFinite(s.tripEle) ? s.tripEle : JSONObject.NULL);
            o.put("avgFuel", Float.isFinite(s.avgFuel) ? s.avgFuel : JSONObject.NULL);
            o.put("avgEle", Float.isFinite(s.avgEle) ? s.avgEle : JSONObject.NULL);
            o.put("amapPresenting", s.amapPresenting);
            o.put("presentationReady", s.presentationReady);
            o.put("naviForceOff", isNaviForceOff());
            o.put("showPresentationOption", getShowPresentationOption());
            o.put("naviRoadName", s.naviRoadName);
            o.put("naviCameraSpeed", s.naviCameraSpeed);
            o.put("naviCurSpeed", s.naviCurSpeed);
            o.put("naviLimitedSpeed", s.naviLimitedSpeed);
            o.put("overspeedAlertPolicy", s.overspeedAlertPolicy);
            o.put("overspeedAlertLevel", s.overspeedAlertLevel);
            o.put("overspeedAlertLimitKmh", s.overspeedAlertLimitKmh);
            o.put("overspeedAlertSource", s.overspeedAlertSource);
            o.put("overspeedNativeFresh", s.overspeedNativeFresh);
            o.put("overspeedPreviewActive", s.overspeedPreviewActive);
            o.put("overspeedPreviewNightSim", s.overspeedPreviewNightSim);
            o.put("overspeedAllowInTheme", s.overspeedAllowInTheme);
            o.put("overspeedColorStyle", s.overspeedColorStyle);
            o.put("overspeedEdgeScope", s.overspeedEdgeScope);
            o.put("overspeedIntensityPct", s.overspeedIntensityPct);
            o.put("overspeedWidthPct", s.overspeedWidthPct);
            o.put("overspeedPulseSpeedPct", s.overspeedPulseSpeedPct);
            o.put("overspeedNightIntensityPct", s.overspeedNightIntensityPct);
            o.put("overspeedCanOffsetKmh", s.overspeedCanOffsetKmh);
            o.put("naviRemainDistM", s.naviRemainDistM);
            o.put("trafficLightCount", s.naviTrafficLightCount);
            o.put("trafficLightStatus", s.naviTrafficLightStatus);
            o.put("trafficLightDir", s.naviTrafficLightDir);
            o.put("trafficLightSeconds", s.naviTrafficLightSeconds);
            o.put("trafficLightWaitRound", s.naviTrafficLightWaitRound);
            o.put("trafficLightsJson", s.naviTrafficLightsJson);
            o.put("weatherPhenomena", s.weatherPhenomena);
            o.put("weatherHumidityPct", Float.isFinite(s.weatherHumidityPct) ? s.weatherHumidityPct : JSONObject.NULL);
            o.put("weatherCity", s.weatherCity);
            o.put("digest", DimVehicleObserver.getLastLoggedDigest());
            long nowElapsed = SystemClock.elapsedRealtime();
            JSONObject sourcesObj = new JSONObject();
            Map<SignalKey, SignalSample> prov = provenanceSnapshot;
            for (Map.Entry<SignalKey, SignalSample> e : prov.entrySet()) {
                SignalSample ss = e.getValue();
                if (ss == null) continue;
                JSONObject item = new JSONObject();
                item.put("source", ss.source != null ? ss.source.name() : "");
                item.put("badge", ss.source != null ? ss.source.shortBadge : "");
                item.put("quality", ss.quality.name());
                item.put("trust", ss.trust.name());
                item.put("ageMs", ss.timestampElapsedMs > 0L ? Math.max(0L, nowElapsed - ss.timestampElapsedMs) : -1L);
                item.put("value", ss.formatValue());
                sourcesObj.put(e.getKey().name(), item);
            }
            o.put("signalSources", sourcesObj);
            return o.toString();
        } catch (Throwable ignored) {
            return "{}";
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

    private static String capStr(String s, int maxLen) {
        String v = safe(s);
        return v.length() > maxLen ? v.substring(0, maxLen) : v;
    }
}
