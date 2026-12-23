package com.uestcit.jimu.dimcast.bridge;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.os.Binder;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.telephony.PhoneStateListener;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import android.util.Log;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.mode.DimSafetyGate;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/**
 * Background-threaded, event-driven + tiered-fallback observer for 820A (DCY11-753) telemetry.
 * Runs all reflection/IPC polling on a dedicated {@link HandlerThread} ("DimTelemetry") and commits
 * each tick atomically via {@link DimDataHub#applyBatch}.
 */
public final class DimVehicleObserver {
    private static final String TAG = "DimVehicleObs";
    private static final long FAST_POLL_MS = 250L;
    private static final long IDLE_POLL_MS = 1000L;
    private static final long MEDIUM_POLL_MS = 2000L;
    private static final long SLOW_POLL_MS = 5000L;
    private static final long WEATHER_REFRESH_MS = 600_000L;
    private static final long WEATHER_RETRY_MS = 60_000L;
    private static final long WEATHER_UNBIND_TIMEOUT_MS = 5_000L;
    private static final long RPM_STALE_MS = 2_000L;
    private static final long TIRE_TTL_MS = 30_000L;
    private static final long LIGHT_TTL_MS = 5_000L;
    private static final long SENSOR_RETRY_UNSUPPORTED_MS = 60_000L;
    private static final int HVAC_CIRC_AUTO = 268632323;
    private static final int HVAC_FAN_SPEED_AUTO = 268566794;

    // ecarx.smartcloud WeatherApiService
    private static final String WEATHER_SERVICE_ACTION = "com.ecarx.intent.action.WEATHER_API_SERVICE";
    private static final String WEATHER_SERVICE_PKG = "com.ecarx.smartcloud";
    private static final String IWEATHER_DESCRIPTOR = "ecarx.weatherservice.IWeather";
    private static final String ICALLBACK_DESCRIPTOR = "ecarx.weatherservice.IWeatherAPICallback";
    private static final int TRANSACTION_GET_WEATHER = IBinder.FIRST_CALL_TRANSACTION;

    // VHAL VehiclePropertyIds (DCY11 820A verified constants; keep AOSP/PHEV defaults for multi-model compat)
    // NOTE: 0x21701332 is PA_PSET_ActiveProfile (NOT whole-vehicle lock). Door lock prop awaits on-car U3 check (0x16200B02 / 0x21400308).
    private static final int VHAL_DOOR_FL = 0x21701414; // PA_CP_DoorDrvrSts
    private static final int VHAL_DOOR_RL = 0x21701415; // PA_CP_DoorDrvrReSts
    private static final int VHAL_DOOR_FR = 0x21701416; // PA_CP_DoorPassSts
    private static final int VHAL_DOOR_RR = 0x21701417; // PA_CP_DoorPassReSts
    private static final int VHAL_DOOR_TAILGATE = 0x21701418; // PA_CP_TrSts (0x2170106A is TS_EDT_time2!)
    private static final int VHAL_TURN_SIGNAL_STATE_DEFAULT = 0x11400408;
    private static final int VHAL_HAZARD_LIGHTS_STATE_DEFAULT = 0x11400403;
    private static final int VHAL_HEADLIGHTS_STATE_DEFAULT = 0x1140040A;
    private static final int VHAL_HIGH_BEAM_LIGHTS_STATE_DEFAULT = 0x1140040B;

    // ISensor verified constants (com.ecarx.xui.adaptapi.car.sensor.ISensor)
    private static final int SENSOR_RATE_UI = 2;
    private static final int SENSOR_RATE_NORMAL = 3;
    private static final int SENSOR_CAR_SPEED = 0x100100;
    private static final int SENSOR_FUEL_LEVEL = 0x100600;
    private static final int SENSOR_ODOMETER = 0x100700;
    private static final int SENSOR_ENDURANCE_MILEAGE = 0x100800;
    private static final int SENSOR_RPM = 0x100900;
    private static final int SENSOR_EV_BATTERY_LEVEL = 0x100A00;
    private static final int SENSOR_TEMP_AMBIENT = 0x100B00;
    private static final int SENSOR_TEMP_INDOOR = 0x100C00;
    private static final int SENSOR_COOLANT_TEMP = 0x100F00;
    private static final int SENSOR_ENDURANCE_FUEL = 0x101800;
    private static final int SENSOR_ENDURANCE_EV = 0x101900;
    private static final int SENSOR_GEAR = 0x200200;
    private static final int SENSOR_HANDBRAKE = 0x200300;
    private static final int SENSOR_DAY_NIGHT = 0x201000;
    private static final int DAY_NIGHT_NIGHT = 0x201002;

    // IDriveMode verified constant
    private static final int DM_FUNC_DRIVE_MODE_SELECT = 0x22010100;

    // IBcm + VehicleDoor / VehicleWindow verified constants
    private static final int BCM_FUNC_DOOR = 0x21020100;
    private static final int BCM_FUNC_DOOR_POS = 553779968; // 0x21020300
    private static final int BCM_FUNC_DOOR_LOCK = 0x21020200;
    private static final int BCM_FUNC_WINDOW_POS = 0x21030300;
    private static final int DOOR_OPEN = 1;
    private static final int DOOR_ZONE_HOOD = 0x10000000;
    private static final int[] DOOR_ZONES = {1, 4, 16, 64, DOOR_ZONE_HOOD, 0x20000000};
    private static final String[] DOOR_NAMES = {"主驾门", "副驾门", "左后门", "右后门", "机盖", "尾门"};
    private static final int[] LOCK_ZONES = {1, 4, 16, 64};
    private static final int[] WINDOW_ZONES = {16, 32, 256, 512};
    private static final String[] WINDOW_NAMES = {"左前窗", "右前窗", "左后窗", "右后窗"};

    // ISensor AQI / PM2.5 / CO2 / Rain / Dynamics / Safety / Warnings
    private static final int SENSOR_AQI_AMBIENT = 1049600;
    private static final int SENSOR_AQI_INDOOR = 1049856;
    private static final int SENSOR_AQI_LEVEL_AMBIENT = 2106112;
    private static final int SENSOR_AQI_LEVEL_INDOOR = 2106368;
    private static final int SENSOR_PM25_AMBIENT = 1049088;
    private static final int SENSOR_PM25_INDOOR = 1049344;
    private static final int SENSOR_CO2_INDOOR = 1051904;
    private static final int SENSOR_RAIN = 1052160;
    private static final int SENSOR_STEERING_ANGLE = 1052672;
    private static final int SENSOR_BRAKE_DEPTH = 1053440;
    private static final int SENSOR_ACCELERATOR_DEPTH = 1053696;
    private static final int SENSOR_CAR_ACCEL = 1054464;
    private static final int SENSOR_IGNITION_STATE = 2097408;
    private static final int SENSOR_ENGINE_OIL_LEVEL = 2098176;
    private static final int SENSOR_SAFE_BELT_DRIVER = 2101760;
    private static final int SENSOR_SAFE_BELT_PASSENGER = 2102016;
    private static final int SENSOR_SAFE_BELT_ROW2_LEFT = 2103296;
    private static final int SENSOR_SAFE_BELT_ROW2_RIGHT = 2103552;
    private static final int SENSOR_SAFE_BELT_ROW2_CENTER = 2103808;
    private static final int SENSOR_SEAT_OCC_PASSENGER = 2110464;
    private static final int SENSOR_ENGINE_STATE = 2102784;
    private static final int SENSOR_WARN_FUEL_RED = 3145984;
    private static final int SENSOR_WARN_EV_BATTERY_LOW = 3146240;
    private static final int SENSOR_WARN_ENGINE_OIL_PRESSURE = 3146496;
    private static final int SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH = 3146752;
    private static final int SENSOR_WARN_TRANSMISSION_TEMP_HIGH = 3147008;
    private static final int SENSOR_WARN_TRANSMISSION_FAULT = 3147264;
    private static final int SENSOR_WARN_STEERING_FAULT = 3147520;

    // BCM Lighting & Comfort FuncIds (note TRUN spelling matches ecarx.adapterapi.jar)
    private static final int BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL = 553980160;
    private static final int BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL = 553980416;
    private static final int BCM_FUNC_LIGHT_MAIN_BEAM = 553976320;
    private static final int BCM_FUNC_LIGHT_DIPPED_BEAM = 553976064;
    private static final int BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS = 553977856;
    private static final int BCM_FUNC_LIGHT_HAZARD_FLASHERS = 553979648;
    private static final int BCM_FUNC_LIGHT_FRONT_FOG_LAMPS = 553976832;
    private static final int BCM_FUNC_LIGHT_REAR_FOG_LAMPS = 553977088;
    private static final int BCM_FUNC_SUNROOF_TILT = 553845760;

    // HVAC FuncIds
    private static final int HVAC_FUNC_POWER = 0x10010100;
    private static final int HVAC_FUNC_AUTO = 0x10010200;
    private static final int HVAC_FUNC_FAN = 0x10020100;
    private static final int HVAC_FUNC_CIRC = 0x10030100;
    private static final int HVAC_CIRC_INNER = 0x10030101;
    private static final int HVAC_CIRC_OUTER = 0x10030102;
    private static final int HVAC_FUNC_TEMP = 0x10060100;
    private static final int HVAC_ZONE_DRIVER = 1;
    private static final int HVAC_ZONE_PASS = 4;
    private static final int HVAC_FUNC_SEAT_HEATING = 268763648;
    private static final int HVAC_FUNC_SEAT_VENTILATION = 268763392;
    private static final int HVAC_FUNC_STEERING_WHEEL_HEAT = 269025536;

    // Chassis & Setting & WPC FuncIds
    private static final int SETTING_FUNC_AUTO_HOLD = 537265152;
    private static final int SETTING_FUNC_ESC_SPORT_MODE = 537002752;
    private static final int SETTING_FUNC_HDC_SWITCH = 537265408;
    private static final int SETTING_FUNC_SPEED_LIMITATION = 537067776;
    private static final int WPC_FUNC_CHARGE_STATES = 637665536;

    // Watched ICarFunction ids
    private static final int[] WATCHED_FUNC_IDS = {
            DM_FUNC_DRIVE_MODE_SELECT,
            BCM_FUNC_DOOR, BCM_FUNC_DOOR_LOCK, BCM_FUNC_WINDOW_POS, BCM_FUNC_SUNROOF_TILT,
            BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL, BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL,
            BCM_FUNC_LIGHT_MAIN_BEAM, BCM_FUNC_LIGHT_DIPPED_BEAM,
            BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS, BCM_FUNC_LIGHT_HAZARD_FLASHERS,
            BCM_FUNC_LIGHT_FRONT_FOG_LAMPS, BCM_FUNC_LIGHT_REAR_FOG_LAMPS,
            HVAC_FUNC_POWER, HVAC_FUNC_AUTO, HVAC_FUNC_FAN, HVAC_FUNC_CIRC, HVAC_FUNC_TEMP,
            HVAC_FUNC_SEAT_HEATING, HVAC_FUNC_SEAT_VENTILATION, HVAC_FUNC_STEERING_WHEEL_HEAT,
            SETTING_FUNC_AUTO_HOLD, SETTING_FUNC_ESC_SPORT_MODE, SETTING_FUNC_HDC_SWITCH,
            WPC_FUNC_CHARGE_STATES
    };

    // ICarInfo float info
    private static final int FLT_INFO_FUEL_CAPACITY = 2097408;
    private static final int FLT_INFO_EV_BATTERY_CAPACITY = 2097664;

    // VHAL defaults
    private static final int VHAL_ENGINE_OIL_TEMP_DEFAULT = 0x11600304;
    private static final int VHAL_ENV_OUTSIDE_TEMP_DEFAULT = 291505923;
    private static final int VHAL_GEAR_SELECTION_DEFAULT = 289408000;
    private static final int VHAL_CURRENT_GEAR_DEFAULT = 289408001;
    private static final int VHAL_FUEL_LEVEL_DEFAULT = 0x11600307;
    private static final int VHAL_INFO_FUEL_CAPACITY_DEFAULT = 0x11600104;
    private static final int VHAL_PERF_ODOMETER_DEFAULT = 0x11600204;
    private static final int VHAL_PERF_VEHICLE_SPEED_DEFAULT = 0x11600207;
    private static final int VHAL_ENGINE_RPM_DEFAULT = 0x11600305;
    private static final int VHAL_EV_BATTERY_LEVEL_DEFAULT = 0x11600309;
    private static final int VHAL_RANGE_REMAINING_DEFAULT = 291504904;
    private static final int VHAL_INFO_EV_BATTERY_CAPACITY_DEFAULT = 291504390;
    private static final int VHAL_PARKING_BRAKE_ON_DEFAULT = 287310850;

    // TPMS tire IDs
    private static final int TIRE_LF = 1;
    private static final int TIRE_LR = 2;
    private static final int TIRE_RF = 3;
    private static final int TIRE_RR = 4;

    private final Context appContext;
    private HandlerThread telemetryThread;
    private volatile Handler bgHandler;
    private volatile boolean started;
    private volatile boolean fastPolling = true;
    private volatile long lastMediumPollMs;
    private volatile long lastSlowPollMs;
    private final AtomicBoolean mediumDirty = new AtomicBoolean(false);
    private int lifecycleGen;
    private volatile ServiceConnection activeWeatherConn;
    private volatile Runnable activeWeatherTimeout;
    private static volatile String sLastLoggedDigest = "";
    private static volatile boolean sVhalConnected;
    private static volatile boolean sAdaptApiConnected;

    private volatile Object sensorObj;
    private volatile Method getSensorLatestMethod;
    private volatile Method getSensorEventMethod;
    private volatile Method isSensorSupportedMethod;
    private final ConcurrentHashMap<Integer, Long> unsupportedSensorUntilMs = new ConcurrentHashMap<>();
    private volatile Object adaptApiSensorListenerProxy;

    private volatile Object funcObj;
    private volatile Method getFuncValueMethod;
    private volatile Method getFuncValueZoneMethod;
    private volatile Method getCustomizeFuncZoneMethod;
    private volatile Object funcWatcherProxy;

    private volatile Object tpmsObj;
    private volatile Method getTireStateMethod;
    private volatile Object tpmsMonitorProxy;

    private volatile Object dayNightObj;
    private volatile Method getDayNightMethod;

    private volatile Object carInfoObj;
    private volatile Method getCarInfoFloatMethod;
    private volatile float cachedFuelCapacityMl = Float.NaN;
    private volatile float cachedEvCapacity = Float.NaN;

    private volatile Object tripDataObj;
    private volatile Method getAvgEnergyMethod;
    private volatile Method getDrivingInfoMethod;
    private volatile Object tripListenerProxy;

    // VHAL
    private volatile Object vhalCarObj;
    private volatile Object vhalPropMgr;
    private volatile Set<Integer> supportedVhalProps;
    private volatile Method vhalGetPropMethod;
    private volatile boolean vhalInitTried;
    private volatile Object vhalEventListenerProxy;
    private int vhalPropOilTemp = VHAL_ENGINE_OIL_TEMP_DEFAULT;
    private int vhalPropOutsideTemp = VHAL_ENV_OUTSIDE_TEMP_DEFAULT;
    private int vhalPropGearSelection = VHAL_GEAR_SELECTION_DEFAULT;
    private int vhalPropCurrentGear = VHAL_CURRENT_GEAR_DEFAULT;
    private int vhalPropFuelLevel = VHAL_FUEL_LEVEL_DEFAULT;
    private int vhalPropFuelCapacity = VHAL_INFO_FUEL_CAPACITY_DEFAULT;
    private int vhalPropOdometer = VHAL_PERF_ODOMETER_DEFAULT;
    private int vhalPropVehicleSpeed = VHAL_PERF_VEHICLE_SPEED_DEFAULT;
    private int vhalPropEngineRpm = VHAL_ENGINE_RPM_DEFAULT;
    private int vhalPropEvBatteryLevel = VHAL_EV_BATTERY_LEVEL_DEFAULT;
    private int vhalPropEvCapacity = VHAL_INFO_EV_BATTERY_CAPACITY_DEFAULT;
    private int vhalPropRangeRemaining = VHAL_RANGE_REMAINING_DEFAULT;
    private int vhalPropChargeRate = -1;
    private int vhalPropChargeConnected = -1;
    private int vhalPropParkingBrake = VHAL_PARKING_BRAKE_ON_DEFAULT;
    private int vhalPropTurnSignal = VHAL_TURN_SIGNAL_STATE_DEFAULT;
    private int vhalPropHazard = VHAL_HAZARD_LIGHTS_STATE_DEFAULT;
    private int vhalPropHeadlights = VHAL_HEADLIGHTS_STATE_DEFAULT;
    private int vhalPropHighBeam = VHAL_HIGH_BEAM_LIGHTS_STATE_DEFAULT;
    private boolean vhalDiagLogged;

    // Event-pushed caches with freshness timestamps
    private volatile boolean lastKnownLeftTurn;
    private volatile boolean lastKnownRightTurn;
    private volatile boolean lastKnownHazard;
    private volatile boolean lastKnownHighBeam;
    private volatile boolean lastKnownLowBeam;
    private volatile long lastKnownTurnElapsedMs;
    private volatile long lastKnownHazardElapsedMs;
    private volatile long lastKnownHighBeamElapsedMs;
    private volatile long lastKnownLowBeamElapsedMs;
    private volatile String lastKnownGear = "";
    private volatile long lastKnownGearElapsedMs;
    private volatile float lastKnownSpeedKmh = Float.NaN;
    private volatile long lastKnownSpeedElapsedMs;
    private volatile float lastKnownRpm = Float.NaN;
    private volatile long lastKnownRpmElapsedMs;
    private volatile boolean btConnected;
    private volatile int cachedPhoneBattery = -1;
    private volatile int cachedCellularSignal = -1;
    private PhoneStateListener phoneStateListener;
    private TelephonyManager telephonyManager;

    // Per-tire TTL cache guarded by tireLock (NO cross-axle copying!)
    private final Object tireLock = new Object();
    private final float[] cachedTireKpa = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private final int[] cachedTireWarn = {-1, -1, -1, -1};
    private final long[] cachedTireElapsedMs = {0L, 0L, 0L, 0L};
    private final long[] cachedTireWarnElapsedMs = {0L, 0L, 0L, 0L};

    private static final class TripCache {
        final float avgFuel, avgEle, avgFeedback, tripFuel, tripEle;
        final float tripDistKm, tripDistDayKm, tripElePct, tripDistEleKm, tripDistFuelKm;
        final long tripDurationSec;

        TripCache(float avgFuel, float avgEle, float avgFeedback, float tripFuel, float tripEle,
                  float tripDistKm, float tripDistDayKm, float tripElePct,
                  float tripDistEleKm, float tripDistFuelKm, long tripDurationSec) {
            this.avgFuel = avgFuel; this.avgEle = avgEle; this.avgFeedback = avgFeedback;
            this.tripFuel = tripFuel; this.tripEle = tripEle;
            this.tripDistKm = tripDistKm; this.tripDistDayKm = tripDistDayKm;
            this.tripElePct = tripElePct; this.tripDistEleKm = tripDistEleKm;
            this.tripDistFuelKm = tripDistFuelKm; this.tripDurationSec = tripDurationSec;
        }
        static final TripCache EMPTY = new TripCache(
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, 0L);
    }

    private static final class WeatherCache {
        final float temp, aqi, humidity;
        final String phenomena, code, city;

        WeatherCache(float temp, float aqi, float humidity, String phenomena, String code, String city) {
            this.temp = temp; this.aqi = aqi; this.humidity = humidity;
            this.phenomena = phenomena == null ? "" : phenomena;
            this.code = code == null ? "" : code;
            this.city = city == null ? "" : city;
        }
        static final WeatherCache EMPTY = new WeatherCache(Float.NaN, Float.NaN, Float.NaN, "", "", "");
    }

    // Immutable atomic caches prevent torn reads & cross-thread rollback
    private volatile TripCache tripCache = TripCache.EMPTY;
    private volatile WeatherCache weatherCache = WeatherCache.EMPTY;
    private volatile long lastWeatherFetchMs;
    private volatile boolean weatherLastFailed;

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            Handler h = bgHandler;
            if (!started || h == null) return;
            long now = SystemClock.elapsedRealtime();
            boolean dirty = mediumDirty.getAndSet(false);
            boolean doMedium = dirty || lastMediumPollMs == 0L || (now - lastMediumPollMs) >= MEDIUM_POLL_MS;
            boolean doSlow = lastSlowPollMs == 0L || (now - lastSlowPollMs) >= SLOW_POLL_MS;
            if (doMedium) lastMediumPollMs = now;
            if (doSlow) lastSlowPollMs = now;
            try {
                pollTick(doMedium, doSlow, now);
            } catch (Throwable t) {
                LogUtils.w(TAG, "pollTick error: " + t.getMessage());
            }
            if (started && bgHandler == h) {
                h.postDelayed(this, fastPolling ? FAST_POLL_MS : IDLE_POLL_MS);
            }
        }
    };

    public DimVehicleObserver(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void setFastPolling(boolean fast) {
        this.fastPolling = fast;
    }

    public synchronized void start() {
        if (started) return;
        started = true;
        final int gen = ++lifecycleGen;
        lastMediumPollMs = 0L;
        lastSlowPollMs = 0L;
        mediumDirty.set(false);
        telemetryThread = new HandlerThread("DimTelemetry");
        telemetryThread.start();
        final Handler h = new Handler(telemetryThread.getLooper());
        bgHandler = h;
        updateNightFromConfig(appContext.getResources().getConfiguration());
        h.post(() -> {
            if (!isGenActive(gen)) return;
            tryRegisterBtReceiver();
            tryRegisterTelephonyListener();
            tryInitAdaptApi();
            if (!isGenActive(gen)) {
                return; // Current owner's stop() already handles teardown for its generation
            }
            tryInitVhal(gen);
            if (!isGenActive(gen)) {
                return;
            }
            pollTask.run();
        });
    }

    private synchronized boolean isGenActive(int gen) {
        return started && lifecycleGen == gen;
    }

    public synchronized void stop() {
        if (!started) return;
        started = false;
        lifecycleGen++;
        Handler h = bgHandler;
        bgHandler = null;
        if (h != null) {
            h.removeCallbacksAndMessages(null);
        }
        unbindActiveWeather();
        clearAllCaches();
        tryUnregisterBtReceiver();
        tryUnregisterTelephonyListener();
        unregisterAdaptApiListeners();
        disconnectVhal();
        sVhalConnected = false;
        sAdaptApiConnected = false;
        sensorObj = null;
        getSensorLatestMethod = null;
        getSensorEventMethod = null;
        isSensorSupportedMethod = null;
        funcObj = null;
        getFuncValueMethod = null;
        getFuncValueZoneMethod = null;
        getCustomizeFuncZoneMethod = null;
        tpmsObj = null;
        getTireStateMethod = null;
        dayNightObj = null;
        getDayNightMethod = null;
        carInfoObj = null;
        getCarInfoFloatMethod = null;
        tripDataObj = null;
        getAvgEnergyMethod = null;
        getDrivingInfoMethod = null;
        vhalGetPropMethod = null;
        HandlerThread ht = telemetryThread;
        telemetryThread = null;
        if (ht != null) {
            ht.quitSafely();
        }
    }

    private void unbindActiveWeather() {
        Runnable unbind = activeWeatherTimeout;
        ServiceConnection conn = activeWeatherConn;
        activeWeatherConn = null;
        activeWeatherTimeout = null;
        if (unbind != null) {
            unbind.run();
        } else if (conn != null) {
            try { appContext.unbindService(conn); } catch (Throwable ignored) {}
        }
    }

    private void clearVolatileCaches() {
        lastKnownGear = "";
        lastKnownGearElapsedMs = 0L;
        lastKnownSpeedKmh = Float.NaN;
        lastKnownSpeedElapsedMs = 0L;
        lastKnownRpm = Float.NaN;
        lastKnownRpmElapsedMs = 0L;
        lastKnownLeftTurn = false;
        lastKnownRightTurn = false;
        lastKnownHazard = false;
        lastKnownHighBeam = false;
        lastKnownLowBeam = false;
        lastKnownTurnElapsedMs = 0L;
        lastKnownHazardElapsedMs = 0L;
        lastKnownHighBeamElapsedMs = 0L;
        lastKnownLowBeamElapsedMs = 0L;
    }

    private void clearAllCaches() {
        clearVolatileCaches();
        lastMediumPollMs = 0L;
        lastSlowPollMs = 0L;
        mediumDirty.set(false);
        btConnected = false;
        cachedPhoneBattery = -1;
        cachedCellularSignal = -1;
        vhalDiagLogged = false;
        unsupportedSensorUntilMs.clear();
        synchronized (tireLock) {
            for (int i = 0; i < 4; i++) {
                cachedTireKpa[i] = Float.NaN;
                cachedTireWarn[i] = -1;
                cachedTireElapsedMs[i] = 0L;
                cachedTireWarnElapsedMs[i] = 0L;
            }
        }
        cachedFuelCapacityMl = Float.NaN;
        cachedEvCapacity = Float.NaN;
        tripCache = TripCache.EMPTY;
        weatherCache = WeatherCache.EMPTY;
        lastWeatherFetchMs = 0L;
        weatherLastFailed = false;
    }

    public void updateNightFromConfig(Configuration cfg) {
        if (cfg == null) return;
        boolean cfgNight = (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Handler h = bgHandler;
        if (h != null && started) {
            h.post(() -> DimDataHub.get().updateNightMode(cfgNight || readDeviceNight()));
        } else {
            DimDataHub.get().updateNightMode(cfgNight);
        }
    }

    private void tryInitAdaptApi() {
        try {
            Class<?> carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car");
            Object carObj = carCls.getMethod("create", Context.class).invoke(null, appContext);
            if (carObj != null) {
                Class<?> carRuntime = carObj.getClass();
                try {
                    sensorObj = carRuntime.getMethod("getSensorManager").invoke(carObj);
                    if (sensorObj != null) {
                        getSensorLatestMethod = sensorObj.getClass().getMethod("getSensorLatestValue", int.class);
                        getSensorEventMethod = sensorObj.getClass().getMethod("getSensorEvent", int.class);
                        try { isSensorSupportedMethod = sensorObj.getClass().getMethod("isSensorSupported", int.class); } catch (Throwable ignored) {}
                        tryRegisterAdaptApiSensorListener();
                    }
                } catch (Throwable t) {
                    Log.println(Log.INFO, TAG, "AdaptAPI getSensorManager failed: " + t.getMessage());
                }
                try {
                    funcObj = carRuntime.getMethod("getICarFunction").invoke(carObj);
                    if (funcObj != null) {
                        getFuncValueMethod = funcObj.getClass().getMethod("getFunctionValue", int.class);
                        try { getFuncValueZoneMethod = funcObj.getClass().getMethod("getFunctionValue", int.class, int.class); } catch (Throwable ignored) {}
                        try { getCustomizeFuncZoneMethod = funcObj.getClass().getMethod("getCustomizeFunctionValue", int.class, int.class); } catch (Throwable ignored) {}
                        tryRegisterFunctionWatcher();
                    }
                } catch (Throwable t) {
                    Log.println(Log.INFO, TAG, "AdaptAPI getICarFunction failed: " + t.getMessage());
                }
                try {
                    carInfoObj = carRuntime.getMethod("getCarInfoManager").invoke(carObj);
                    if (carInfoObj != null) {
                        getCarInfoFloatMethod = carInfoObj.getClass().getMethod("getCarInfoFloat", int.class);
                        cachedFuelCapacityMl = readCarInfoFloat(FLT_INFO_FUEL_CAPACITY);
                        cachedEvCapacity = readCarInfoFloat(FLT_INFO_EV_BATTERY_CAPACITY);
                    }
                } catch (Throwable t) {
                    Log.println(Log.INFO, TAG, "AdaptAPI getCarInfoManager failed: " + t.getMessage());
                }
                try {
                    Object hevObj = carRuntime.getMethod("getHevManager").invoke(carObj);
                    if (hevObj != null) {
                        tripDataObj = hevObj.getClass().getMethod("getTripData").invoke(hevObj);
                        if (tripDataObj != null) {
                            try { getAvgEnergyMethod = tripDataObj.getClass().getMethod("getLatestAvgEnergyInfo"); } catch (Throwable ignored) {}
                            try { getDrivingInfoMethod = tripDataObj.getClass().getMethod("getLatestDrivingInfo"); } catch (Throwable ignored) {}
                            tryRegisterTripListener();
                        }
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable t) {
            LogUtils.i(TAG, "AdaptAPI Car unavailable: " + t.getMessage());
        }
        try {
            Class<?> tpmsCls = Class.forName("com.ecarx.xui.adaptapi.tpms.TPMS");
            tpmsObj = tpmsCls.getMethod("create", Context.class).invoke(null, appContext);
            if (tpmsObj != null) {
                getTireStateMethod = tpmsObj.getClass().getMethod("getTireState", int.class);
                tryRegisterTpmsMonitor();
            }
        } catch (Throwable t) {
            LogUtils.i(TAG, "AdaptAPI TPMS unavailable: " + t.getMessage());
        }
        try {
            Class<?> deviceCls = Class.forName("com.ecarx.xui.adaptapi.device.Device");
            Object deviceObj = deviceCls.getMethod("create", Context.class).invoke(null, appContext);
            if (deviceObj != null) {
                dayNightObj = deviceCls.getMethod("getDayNightMode").invoke(deviceObj);
                if (dayNightObj != null) {
                    getDayNightMethod = dayNightObj.getClass().getMethod("getDayNight");
                }
            }
        } catch (Throwable ignored) {}
        sAdaptApiConnected = (sensorObj != null || funcObj != null);
        Log.println(Log.INFO, TAG, "AdaptAPI init sensor=" + (sensorObj != null)
                + " func=" + (funcObj != null) + " trip=" + (tripDataObj != null) + " tpms=" + (tpmsObj != null));
    }

    private void unregisterAdaptApiListeners() {
        if (sensorObj != null && adaptApiSensorListenerProxy != null) {
            try {
                Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.sensor.ISensor$ISensorListener");
                sensorObj.getClass().getMethod("unregisterListener", cls).invoke(sensorObj, adaptApiSensorListenerProxy);
            } catch (Throwable ignored) {}
            adaptApiSensorListenerProxy = null;
        }
        if (funcObj != null && funcWatcherProxy != null) {
            try {
                Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher");
                funcObj.getClass().getMethod("unregisterFunctionValueWatcher", cls).invoke(funcObj, funcWatcherProxy);
            } catch (Throwable ignored) {}
            funcWatcherProxy = null;
        }
        if (tpmsObj != null && tpmsMonitorProxy != null) {
            try {
                Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.tpms.TPMS$ITireStateMonitor");
                tpmsObj.getClass().getMethod("unregisterTireStateMonitor", cls).invoke(tpmsObj, tpmsMonitorProxy);
            } catch (Throwable ignored) {}
            tpmsMonitorProxy = null;
        }
        if (tripDataObj != null && tripListenerProxy != null) {
            try {
                Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.hev.ITripData$ITripListener");
                tripDataObj.getClass().getMethod("unregisterTripListener", cls).invoke(tripDataObj, tripListenerProxy);
            } catch (Throwable ignored) {}
            tripListenerProxy = null;
        }
    }

    private void tryInitVhal(int gen) {
        if (vhalInitTried) return;
        vhalInitTried = true;
        try {
            Class<?> propIdsCls = Class.forName("android.car.VehiclePropertyIds");
            vhalPropOilTemp = readStaticInt(propIdsCls, "ENGINE_OIL_TEMP", VHAL_ENGINE_OIL_TEMP_DEFAULT);
            vhalPropOutsideTemp = readStaticInt(propIdsCls, "ENV_OUTSIDE_TEMPERATURE", VHAL_ENV_OUTSIDE_TEMP_DEFAULT);
            vhalPropGearSelection = readStaticInt(propIdsCls, "GEAR_SELECTION", VHAL_GEAR_SELECTION_DEFAULT);
            vhalPropCurrentGear = readStaticInt(propIdsCls, "CURRENT_GEAR", VHAL_CURRENT_GEAR_DEFAULT);
            vhalPropFuelLevel = readStaticInt(propIdsCls, "FUEL_LEVEL", VHAL_FUEL_LEVEL_DEFAULT);
            vhalPropFuelCapacity = readStaticInt(propIdsCls, "INFO_FUEL_CAPACITY", VHAL_INFO_FUEL_CAPACITY_DEFAULT);
            vhalPropOdometer = readStaticInt(propIdsCls, "PERF_ODOMETER", VHAL_PERF_ODOMETER_DEFAULT);
            vhalPropVehicleSpeed = readStaticInt(propIdsCls, "PERF_VEHICLE_SPEED", VHAL_PERF_VEHICLE_SPEED_DEFAULT);
            vhalPropEngineRpm = readStaticInt(propIdsCls, "ENGINE_RPM", VHAL_ENGINE_RPM_DEFAULT);
            vhalPropEvBatteryLevel = readStaticInt(propIdsCls, "EV_BATTERY_LEVEL", VHAL_EV_BATTERY_LEVEL_DEFAULT);
            vhalPropEvCapacity = readStaticInt(propIdsCls, "INFO_EV_BATTERY_CAPACITY", VHAL_INFO_EV_BATTERY_CAPACITY_DEFAULT);
            vhalPropRangeRemaining = readStaticInt(propIdsCls, "RANGE_REMAINING", VHAL_RANGE_REMAINING_DEFAULT);
            vhalPropChargeRate = readStaticInt(propIdsCls, "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE", -1);
            vhalPropChargeConnected = readStaticInt(propIdsCls, "EV_CHARGE_PORT_CONNECTED", -1);
            vhalPropParkingBrake = readStaticInt(propIdsCls, "PARKING_BRAKE_ON", VHAL_PARKING_BRAKE_ON_DEFAULT);
            vhalPropTurnSignal = readStaticInt(propIdsCls, "TURN_SIGNAL_STATE", VHAL_TURN_SIGNAL_STATE_DEFAULT);
            vhalPropHazard = readStaticInt(propIdsCls, "HAZARD_LIGHTS_STATE", VHAL_HAZARD_LIGHTS_STATE_DEFAULT);
            vhalPropHeadlights = readStaticInt(propIdsCls, "HEADLIGHTS_STATE", VHAL_HEADLIGHTS_STATE_DEFAULT);
            vhalPropHighBeam = readStaticInt(propIdsCls, "HIGH_BEAM_LIGHTS_STATE", VHAL_HIGH_BEAM_LIGHTS_STATE_DEFAULT);

            final Class<?> carCls = Class.forName("android.car.Car");
            Method createCar = carCls.getMethod("createCar", Context.class, ServiceConnection.class);
            final Object[] holder = new Object[1];
            ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    Handler h = bgHandler;
                    if (h == null || !isGenActive(gen)) return;
                    h.post(() -> {
                        try {
                            Object car = holder[0];
                            if (car == null || !isGenActive(gen) || vhalCarObj != car) return;
                            Object mgr = carCls.getMethod("getCarManager", String.class).invoke(car, "property");
                            if (mgr != null && isGenActive(gen) && vhalCarObj == car) {
                                vhalGetPropMethod = mgr.getClass().getMethod("getProperty", int.class, int.class);
                                vhalPropMgr = mgr;
                                supportedVhalProps = loadSupportedVhalProps(mgr);
                                sVhalConnected = true;
                                tryRegisterVhalPropertyListener();
                                if (!Float.isFinite(cachedFuelCapacityMl)) {
                                    float vhalCap = readVhalFloat(vhalPropFuelCapacity);
                                    if (Float.isFinite(vhalCap) && vhalCap >= 20000f && vhalCap <= 100000f) {
                                        cachedFuelCapacityMl = vhalCap;
                                    }
                                }
                                if (!Float.isFinite(cachedEvCapacity)) {
                                    cachedEvCapacity = readVhalFloat(vhalPropEvCapacity);
                                }
                                logVhalProbeOnce();
                            }
                        } catch (Throwable t) {
                            LogUtils.i(TAG, "VHAL manager unavailable: " + t.getMessage());
                        }
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (!isGenActive(gen) || vhalCarObj != holder[0]) return;
                    vhalPropMgr = null;
                    supportedVhalProps = null;
                    vhalEventListenerProxy = null;
                    sVhalConnected = false;
                    clearVolatileCaches();
                }
            };
            Object car = createCar.invoke(null, appContext, conn);
            holder[0] = car;
            if (!isGenActive(gen)) {
                if (car != null) {
                    try { carCls.getMethod("disconnect").invoke(car); } catch (Throwable ignored) {}
                }
                return;
            }
            vhalCarObj = car;
            if (car != null) carCls.getMethod("connect").invoke(car);
        } catch (Throwable t) {
            LogUtils.i(TAG, "VHAL Car unavailable: " + t.getMessage());
        }
    }

    private void disconnectVhal() {
        Object mgr = vhalPropMgr;
        Object listener = vhalEventListenerProxy;
        vhalEventListenerProxy = null;
        if (mgr != null && listener != null) {
            try {
                Class<?> cls = Class.forName("android.car.hardware.property.CarPropertyManager$CarPropertyEventListener");
                mgr.getClass().getMethod("unregisterListener", cls).invoke(mgr, listener);
            } catch (Throwable ignored) {}
        }
        Object car = vhalCarObj;
        vhalCarObj = null;
        vhalPropMgr = null;
        supportedVhalProps = null;
        vhalInitTried = false;
        sVhalConnected = false;
        if (car != null) {
            try { car.getClass().getMethod("disconnect").invoke(car); } catch (Throwable ignored) {}
        }
    }

    private static final class MediumBundle {
        float[] pressures;
        int warnMax;
        boolean doorOpen;
        String doorLabel;
        String hvacPower, hvacAuto, hvacCirc, lockLabel, windowLabel, escMode;
        int hvacFan, autoHold, shD, shP, svD, svP, steerHeatLvl, wpcNormalized;
        float hvacTempDrv, hvacTempPass, winFL, winFR, winRL, winRR, sunroofPos;
        boolean allLocked, windowOpen, leftTurn, rightTurn, hazard, highBeam, lowBeam;
        boolean posLamp, fogFront, fogRear, lightsAvailable, hdc, sunroofOpen, phoneConn;
        int speedLimit, cellularSignal, phoneBat;
    }

    private static final class SlowBundle {
        float rpm, fuelPct, evPct, rangeKm, odoKm, tempAmbC, tempIndC, coolantC;
        String handbrake, engineState, ignitionState, oilLevel, beltDriver, beltPass, r2l, r2c, r2r;
        float aqiAmb, aqiInd, fuelR, evR, oilTempC, chargeRate, pm25Amb, pm25Ind, co2Ind, rain;
        float accelPct, brakePct, steerAngle, accelMps2;
        int aqiAmbLvl, aqiIndLvl;
        boolean chargeConnected, passOcc, beltUnbuckled;
        boolean warnFuelLow, warnEvLow, warnOilPressure, warnCoolantHigh, warnTransTempHigh;
        boolean warnSteeringFault, warnTransmissionFault;
    }

    private void pollTick(boolean doMedium, boolean doSlow, long now) {
        final long[] speedTsOut = {0L};
        final long[] gearTsOut = {0L};
        final float speedKmh = collectSpeedKmh(now, speedTsOut);
        final String gear = collectGear(now, gearTsOut);
        final String[] dm = collectDriveMode();
        final boolean cfgNight = (appContext.getResources().getConfiguration().uiMode
                & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        final boolean isNight = cfgNight || readDeviceNight();

        // Always sample fast dynamic signals OUTSIDE DimDataHub.lock
        final float rpm = collectRpm(now);
        final float accelPct = sanitizeRange(readContinuous(SENSOR_ACCELERATOR_DEPTH), 0f, 100f);
        final float brakePct = sanitizeRange(readContinuous(SENSOR_BRAKE_DEPTH), 0f, 100f);
        final float steerAngle = sanitizeRange(readContinuous(SENSOR_STEERING_ANGLE), -720f, 720f);
        final float accelMps2 = sanitizeRange(readContinuous(SENSOR_CAR_ACCEL), -30f, 30f);

        final SlowBundle slow = doSlow ? collectSlowBundle(now) : null;
        final MediumBundle med = doMedium ? collectMediumBundle(now) : null;
        if (doSlow) {
            tryFetchWeatherIfDue(now);
        }

        // Snapshot immutable caches (tripCache atomically; weather pushed directly by callback)
        final TripCache tc = tripCache;

        DimDataHub.get().applyBatch(w -> {
            w.setNightMode(isNight);
            w.setVehicleSignals(speedKmh, gear, dm[0], dm[1], speedTsOut[0], gearTsOut[0]);

            if (slow != null) {
                w.setSlowPowertrain(slow.rpm, slow.fuelPct, slow.evPct, slow.rangeKm, slow.odoKm,
                        slow.tempAmbC, slow.tempIndC, slow.coolantC, slow.handbrake);
                w.setSlowAqi(slow.aqiAmb, slow.aqiInd, slow.aqiAmbLvl, slow.aqiIndLvl);
                w.setPowerAndTripTelemetry(slow.fuelR, slow.evR,
                        tc.avgFuel, tc.avgEle, tc.avgFeedback,
                        tc.tripFuel, tc.tripEle, tc.tripDistKm, tc.tripDistDayKm, tc.tripElePct,
                        tc.tripDistEleKm, tc.tripDistFuelKm, tc.tripDurationSec,
                        slow.oilTempC, slow.chargeRate, slow.chargeConnected,
                        slow.pm25Amb, slow.pm25Ind, slow.co2Ind, slow.rain,
                        slow.accelPct, slow.brakePct, slow.steerAngle, slow.accelMps2,
                        slow.engineState, slow.ignitionState, slow.oilLevel, slow.beltDriver, slow.beltPass,
                        slow.passOcc, slow.r2l, slow.r2c, slow.r2r, slow.beltUnbuckled,
                        slow.warnFuelLow, slow.warnEvLow, slow.warnOilPressure,
                        slow.warnCoolantHigh, slow.warnTransTempHigh,
                        slow.warnSteeringFault, slow.warnTransmissionFault);
            }
            if (med != null) {
                w.setMediumExtended(med.pressures[0], med.pressures[1], med.pressures[2], med.pressures[3],
                        med.warnMax, med.doorOpen, med.doorLabel);
                w.setMediumCabin(med.hvacPower, med.hvacAuto, med.hvacFan, med.hvacCirc,
                        med.hvacTempDrv, med.hvacTempPass, med.allLocked, med.lockLabel,
                        med.winFL, med.winFR, med.winRL, med.winRR, med.windowOpen, med.windowLabel);
                w.setLighting(med.leftTurn, med.rightTurn, med.hazard, med.highBeam, med.lowBeam,
                        med.posLamp, med.fogFront, med.fogRear, med.lightsAvailable);
                w.setChassisAndComfort(med.autoHold, med.escMode, med.hdc,
                        med.shD, med.shP, med.svD, med.svP, med.steerHeatLvl,
                        med.sunroofPos, med.sunroofOpen, med.wpcNormalized);
                w.setAdasAndConnectivity(med.speedLimit, false, med.cellularSignal, med.phoneConn, med.phoneBat);
            }
            w.setFastDynamics(rpm, accelPct, brakePct, steerAngle, accelMps2);
        });

        if (doSlow) {
            DimDataSnapshot s = DimDataHub.get().snapshot();
            String digest = "spd=" + fmtDiag(speedKmh)
                    + " gear=" + (gear.isEmpty() ? "-" : gear)
                    + " dm=" + (dm[1].isEmpty() ? "-" : dm[1])
                    + " rpm=" + fmtDiag(s.rpm)
                    + " fuel=" + fmtDiag(s.fuelPct)
                    + " ev=" + fmtDiag(s.evPct)
                    + " rng=" + fmtDiag(s.rangeKm)
                    + " tire=" + fmtDiag(s.tireFLKpa) + "/" + fmtDiag(s.tireFRKpa) + "/" + fmtDiag(s.tireRLKpa) + "/" + fmtDiag(s.tireRRKpa)
                    + " wpc=" + s.wpcState
                    + " lim=" + s.speedLimit
                    + " cell=" + s.cellularSignal
                    + " door=" + (s.doorLabel.isEmpty() ? "closed" : s.doorLabel);
            if (!digest.equals(sLastLoggedDigest)) {
                sLastLoggedDigest = digest;
                Log.println(Log.INFO, TAG, "Telemetry " + digest);
                LogUtils.i(TAG, "Telemetry " + digest);
            }
        }
    }

    private float collectSpeedKmh(long now, long[] tsOut) {
        float sp = readContinuous(SENSOR_CAR_SPEED);
        if (Float.isFinite(sp) && sp >= 0f) {
            sp *= 3.6f;
        } else {
            float mps = readVhalFloat(vhalPropVehicleSpeed);
            if (Float.isFinite(mps) && mps >= 0f) {
                sp = mps * 3.6f;
            } else if (Float.isFinite(lastKnownSpeedKmh)
                    && lastKnownSpeedElapsedMs > 0L
                    && (now - lastKnownSpeedElapsedMs) <= DimSafetyGate.MAX_SIGNAL_STALE_MS) {
                tsOut[0] = lastKnownSpeedElapsedMs;
                return lastKnownSpeedKmh;
            }
        }
        if (Float.isFinite(sp) && sp >= 0f && sp < 400f) {
            lastKnownSpeedKmh = sp;
            lastKnownSpeedElapsedMs = now;
            tsOut[0] = now;
            return sp;
        }
        tsOut[0] = 0L;
        return Float.NaN;
    }

    private String collectGear(long now, long[] tsOut) {
        float vhalSel = readVhalFloat(vhalPropGearSelection);
        float vhalCur = readVhalFloat(vhalPropCurrentGear);
        int adaptGear = readEventOrFallback(SENSOR_GEAR, false);

        String selGear = (Float.isFinite(vhalSel) && vhalSel >= 0f) ? DimSignalMapper.mapGearCode(Math.round(vhalSel)) : "";
        String curGear = (Float.isFinite(vhalCur) && vhalCur >= 0f) ? DimSignalMapper.mapGearCode(Math.round(vhalCur)) : "";
        String adGear = adaptGear > 0 ? DimSignalMapper.mapGearCode(adaptGear) : "";

        String gear = "";
        if (!selGear.isEmpty() && !"P".equals(selGear)) gear = selGear;
        else if (!curGear.isEmpty() && !"P".equals(curGear)) gear = curGear;
        else if (!adGear.isEmpty() && !"P".equals(adGear)) gear = adGear;
        else if (!selGear.isEmpty()) gear = selGear;
        else if (!curGear.isEmpty()) gear = curGear;
        else if (!adGear.isEmpty()) gear = adGear;

        if (!gear.isEmpty()) {
            if (!gear.equals(lastKnownGear)) {
                Log.println(Log.INFO, TAG, "Gear transitioned: " + lastKnownGear + " -> " + gear);
            }
            lastKnownGear = gear;
            lastKnownGearElapsedMs = now;
            tsOut[0] = now;
            return gear;
        }
        if (!lastKnownGear.isEmpty()
                && lastKnownGearElapsedMs > 0L
                && (now - lastKnownGearElapsedMs) <= DimSafetyGate.MAX_SIGNAL_STALE_MS) {
            tsOut[0] = lastKnownGearElapsedMs;
            return lastKnownGear;
        }
        tsOut[0] = 0L;
        return "";
    }

    private String[] collectDriveMode() {
        int raw = readFunc(DM_FUNC_DRIVE_MODE_SELECT);
        if (raw > 0) {
            String label = DimSignalMapper.mapDriveModeLabel(raw);
            if (!label.isEmpty()) {
                String code = DimSignalMapper.mapDriveModeCode(raw);
                return new String[]{code.isEmpty() ? String.valueOf(raw) : code, label};
            }
        }
        return new String[]{"", ""};
    }

    private float collectRpm(long now) {
        if (Float.isFinite(lastKnownRpm) && (now - lastKnownRpmElapsedMs) <= RPM_STALE_MS) {
            return lastKnownRpm;
        }
        float rpm = sanitizeRange(readContinuous(SENSOR_RPM), 0f, 15000f);
        if (!Float.isFinite(rpm)) {
            rpm = sanitizeRange(readVhalFloat(vhalPropEngineRpm), 0f, 15000f);
        }
        if (Float.isFinite(rpm)) {
            lastKnownRpm = rpm;
            lastKnownRpmElapsedMs = now;
        }
        return rpm;
    }

    private MediumBundle collectMediumBundle(long now) {
        MediumBundle b = new MediumBundle();
        // TPMS with per-tire lock + separate warning TTL (NO cross-axle copying, NO readTire(0)!)
        int[] tireIds = {TIRE_LF, TIRE_RF, TIRE_LR, TIRE_RR};
        b.pressures = new float[4];
        int[] warns = new int[4];
        for (int i = 0; i < 4; i++) {
            float[] t = readTire(tireIds[i]);
            synchronized (tireLock) {
                if (Float.isFinite(t[0])) {
                    cachedTireKpa[i] = t[0];
                    cachedTireElapsedMs[i] = now;
                }
                if (t[1] >= 0f) {
                    cachedTireWarn[i] = (int) t[1];
                    cachedTireWarnElapsedMs[i] = now;
                }
                boolean pFresh = cachedTireElapsedMs[i] > 0L && (now - cachedTireElapsedMs[i]) <= TIRE_TTL_MS;
                boolean wFresh = cachedTireWarnElapsedMs[i] > 0L && (now - cachedTireWarnElapsedMs[i]) <= TIRE_TTL_MS;
                b.pressures[i] = pFresh ? cachedTireKpa[i] : Float.NaN;
                warns[i] = wFresh ? cachedTireWarn[i] : -1;
            }
        }
        b.warnMax = maxInt(warns[0], warns[1], warns[2], warns[3]);

        b.doorLabel = readOpenDoors();
        b.doorOpen = !b.doorLabel.isEmpty();

        // Cabin: HVAC + locks + windows
        int hvacPwrRaw = readFunc(HVAC_FUNC_POWER);
        b.hvacPower = hvacPwrRaw == 1 ? "开" : (hvacPwrRaw == 0 ? "关" : "");
        int hvacAutoRaw = readFunc(HVAC_FUNC_AUTO);
        b.hvacAuto = hvacAutoRaw == 1 ? "AUTO" : (hvacAutoRaw == 0 ? "手动" : "");
        int hvacFanRaw = readFunc(HVAC_FUNC_FAN);
        if (hvacFanRaw == 0) {
            b.hvacFan = 0;
        } else if (hvacFanRaw >= HVAC_FUNC_FAN + 1 && hvacFanRaw <= HVAC_FUNC_FAN + 9) {
            b.hvacFan = hvacFanRaw - HVAC_FUNC_FAN;
        } else if (hvacFanRaw == HVAC_FAN_SPEED_AUTO) {
            b.hvacFan = 10;
            if (b.hvacAuto.isEmpty()) b.hvacAuto = "AUTO";
        } else {
            b.hvacFan = -1;
        }
        int hvacCircRaw = readFunc(HVAC_FUNC_CIRC);
        b.hvacCirc = hvacCircRaw == HVAC_CIRC_INNER ? "内循环"
                : (hvacCircRaw == HVAC_CIRC_OUTER ? "外循环"
                : (hvacCircRaw == HVAC_CIRC_AUTO ? "自动循环" : ""));
        b.hvacTempDrv = sanitizeRange(readCustomizeFuncZone(HVAC_FUNC_TEMP, HVAC_ZONE_DRIVER), 10f, 40f);
        b.hvacTempPass = sanitizeRange(readCustomizeFuncZone(HVAC_FUNC_TEMP, HVAC_ZONE_PASS), 10f, 40f);
        boolean[] lockRes = readAllDoorsLocked();
        b.allLocked = lockRes[0];
        b.lockLabel = lockRes[1] ? (lockRes[0] ? "已落锁" : "未锁") : "";
        b.winFL = readWindowPos(WINDOW_ZONES[0]);
        b.winFR = readWindowPos(WINDOW_ZONES[1]);
        b.winRL = readWindowPos(WINDOW_ZONES[2]);
        b.winRR = readWindowPos(WINDOW_ZONES[3]);
        b.windowLabel = formatOpenWindows(b.winFL, b.winFR, b.winRL, b.winRR);
        b.windowOpen = !b.windowLabel.isEmpty();

        // Lighting: prefer live BCM when available; only fall back to TTL-bounded VHAL cache when both unavailable
        boolean turnFresh = lastKnownTurnElapsedMs > 0L && (now - lastKnownTurnElapsedMs) <= LIGHT_TTL_MS;
        boolean hazFresh = lastKnownHazardElapsedMs > 0L && (now - lastKnownHazardElapsedMs) <= LIGHT_TTL_MS;
        boolean hbFresh = lastKnownHighBeamElapsedMs > 0L && (now - lastKnownHighBeamElapsedMs) <= LIGHT_TTL_MS;
        boolean lbFresh = lastKnownLowBeamElapsedMs > 0L && (now - lastKnownLowBeamElapsedMs) <= LIGHT_TTL_MS;
        boolean anyLightSource = false;
        float vhalTurn = readVhalFloat(vhalPropTurnSignal);
        if (Float.isFinite(vhalTurn)) {
            int tc = Math.round(vhalTurn);
            b.leftTurn = (tc == 2);
            b.rightTurn = (tc == 1);
            anyLightSource = true;
        } else {
            int bl = readFunc(BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL);
            int br = readFunc(BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL);
            boolean blOk = !DimSignalMapper.isCarFuncSentinel(bl) && bl >= 0;
            boolean brOk = !DimSignalMapper.isCarFuncSentinel(br) && br >= 0;
            if (blOk || brOk || turnFresh) anyLightSource = true;
            b.leftTurn = blOk ? DimSignalMapper.isLightActive(bl) : (turnFresh && lastKnownLeftTurn);
            b.rightTurn = brOk ? DimSignalMapper.isLightActive(br) : (turnFresh && lastKnownRightTurn);
        }
        float vhalHaz = readVhalFloat(vhalPropHazard);
        if (Float.isFinite(vhalHaz)) {
            b.hazard = Math.round(vhalHaz) == 1;
            anyLightSource = true;
        } else {
            int bh = readFunc(BCM_FUNC_LIGHT_HAZARD_FLASHERS);
            boolean bhOk = !DimSignalMapper.isCarFuncSentinel(bh) && bh >= 0;
            if (bhOk || hazFresh) anyLightSource = true;
            b.hazard = bhOk ? DimSignalMapper.isLightActive(bh) : (hazFresh && lastKnownHazard);
        }
        float vhalHb = readVhalFloat(vhalPropHighBeam);
        if (Float.isFinite(vhalHb)) {
            b.highBeam = Math.round(vhalHb) == 1;
            anyLightSource = true;
        } else {
            int bhb = readFunc(BCM_FUNC_LIGHT_MAIN_BEAM);
            boolean bhbOk = !DimSignalMapper.isCarFuncSentinel(bhb) && bhb >= 0;
            if (bhbOk || hbFresh) anyLightSource = true;
            b.highBeam = bhbOk ? DimSignalMapper.isLightActive(bhb) : (hbFresh && lastKnownHighBeam);
        }
        float vhalLb = readVhalFloat(vhalPropHeadlights);
        if (Float.isFinite(vhalLb)) {
            b.lowBeam = Math.round(vhalLb) == 1;
            anyLightSource = true;
        } else {
            int blb = readFunc(BCM_FUNC_LIGHT_DIPPED_BEAM);
            boolean blbOk = !DimSignalMapper.isCarFuncSentinel(blb) && blb >= 0;
            if (blbOk || lbFresh) anyLightSource = true;
            b.lowBeam = blbOk ? DimSignalMapper.isLightActive(blb) : (lbFresh && lastKnownLowBeam);
        }
        int bPos = readFunc(BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS);
        int bFogF = readFunc(BCM_FUNC_LIGHT_FRONT_FOG_LAMPS);
        int bFogR = readFunc(BCM_FUNC_LIGHT_REAR_FOG_LAMPS);
        if ((!DimSignalMapper.isCarFuncSentinel(bPos) && bPos >= 0)
                || (!DimSignalMapper.isCarFuncSentinel(bFogF) && bFogF >= 0)
                || (!DimSignalMapper.isCarFuncSentinel(bFogR) && bFogR >= 0)) {
            anyLightSource = true;
        }
        b.posLamp = DimSignalMapper.isLightActive(bPos);
        b.fogFront = DimSignalMapper.isLightActive(bFogF);
        b.fogRear = DimSignalMapper.isLightActive(bFogR);
        b.lightsAvailable = anyLightSource;

        // Chassis & comfort (guard ICarFunction sentinels 253/254/255; -1 means unsupported/unknown)
        int autoHoldRaw = readFunc(SETTING_FUNC_AUTO_HOLD);
        b.autoHold = (autoHoldRaw >= 0 && autoHoldRaw <= 2) ? autoHoldRaw : -1;
        b.escMode = DimSignalMapper.mapEscMode(readFunc(SETTING_FUNC_ESC_SPORT_MODE));
        b.hdc = DimSignalMapper.isSettingEnabled(readFunc(SETTING_FUNC_HDC_SWITCH));
        b.shD = DimSignalMapper.mapSeatLevel(readFuncZone(HVAC_FUNC_SEAT_HEATING, HVAC_ZONE_DRIVER));
        b.shP = DimSignalMapper.mapSeatLevel(readFuncZone(HVAC_FUNC_SEAT_HEATING, HVAC_ZONE_PASS));
        b.svD = DimSignalMapper.mapSeatLevel(readFuncZone(HVAC_FUNC_SEAT_VENTILATION, HVAC_ZONE_DRIVER));
        b.svP = DimSignalMapper.mapSeatLevel(readFuncZone(HVAC_FUNC_SEAT_VENTILATION, HVAC_ZONE_PASS));
        b.steerHeatLvl = DimSignalMapper.mapSteeringHeatLevel(readFunc(HVAC_FUNC_STEERING_WHEEL_HEAT));
        int sr = readFunc(BCM_FUNC_SUNROOF_TILT);
        if (!DimSignalMapper.isCarFuncSentinel(sr) && sr != DimSignalMapper.COMMON_VALUE_DEFAULT && sr >= 0) {
            b.sunroofPos = sr > 0 ? 100f : 0f;
        } else {
            // VehicleZone.ZONE_ROOF_TOP (0x10000000), fallback 0 (global)
            b.sunroofPos = readCustomizeFuncZone(BCM_FUNC_SUNROOF_TILT, 0x10000000);
            if (!Float.isFinite(b.sunroofPos)) {
                b.sunroofPos = readCustomizeFuncZone(BCM_FUNC_SUNROOF_TILT, 0);
            }
        }
        b.sunroofOpen = Float.isFinite(b.sunroofPos) && b.sunroofPos > 0f;
        b.wpcNormalized = DimSignalMapper.mapWpcStateCode(readFunc(WPC_FUNC_CHARGE_STATES));

        // TSR speed limit: NEVER read SETTING_FUNC_SPEED_LIMITATION as ISensor; reject switch=1 (<20 km/h)
        int speedLimit = 0;
        float slCust = readCustomizeFuncZone(SETTING_FUNC_SPEED_LIMITATION, 0);
        if (Float.isFinite(slCust) && slCust >= 20f && slCust <= 200f) {
            speedLimit = Math.round(slCust);
        } else {
            int slRaw = readFunc(SETTING_FUNC_SPEED_LIMITATION);
            if (slRaw >= 20 && slRaw <= 200) speedLimit = slRaw;
        }
        if (speedLimit == 0) {
            int naviLim = DimDataHub.get().getNaviCameraSpeed();
            if (naviLim >= 20 && naviLim <= 200) speedLimit = naviLim;
        }
        b.speedLimit = speedLimit;
        b.phoneConn = checkBluetoothConnected();
        btConnected = b.phoneConn;
        b.phoneBat = b.phoneConn ? cachedPhoneBattery : -1;
        b.cellularSignal = cachedCellularSignal;
        return b;
    }

    private SlowBundle collectSlowBundle(long now) {
        SlowBundle b = new SlowBundle();
        float fuelRaw = readContinuous(SENSOR_FUEL_LEVEL);
        if (!Float.isFinite(fuelRaw)) fuelRaw = readVhalFloat(vhalPropFuelLevel);
        if (!Float.isFinite(cachedFuelCapacityMl)) cachedFuelCapacityMl = readCarInfoFloat(FLT_INFO_FUEL_CAPACITY);
        if (!Float.isFinite(cachedFuelCapacityMl)) {
            float vhalCap = readVhalFloat(vhalPropFuelCapacity);
            if (Float.isFinite(vhalCap) && vhalCap >= 20000f && vhalCap <= 100000f) cachedFuelCapacityMl = vhalCap;
        }
        b.fuelPct = DimSignalMapper.normalizeFuelPercent(fuelRaw, cachedFuelCapacityMl);

        float evRaw = readContinuous(SENSOR_EV_BATTERY_LEVEL);
        if (!Float.isFinite(evRaw) && sensorObj == null) evRaw = readVhalFloat(vhalPropEvBatteryLevel);
        if (!Float.isFinite(cachedEvCapacity) && sensorObj == null) cachedEvCapacity = readVhalFloat(vhalPropEvCapacity);
        b.evPct = DimSignalMapper.normalizeLevelPercent(evRaw, cachedEvCapacity);

        b.fuelR = sanitizeRange(readContinuous(SENSOR_ENDURANCE_FUEL), 0f, 2000f);
        b.evR = sanitizeRange(readContinuous(SENSOR_ENDURANCE_EV), 0f, 2000f);
        float rangeKm = sanitizeRange(readContinuous(SENSOR_ENDURANCE_MILEAGE), 0f, 3000f);
        if (!Float.isFinite(rangeKm)) rangeKm = sanitizeRange(readVhalFloat(vhalPropRangeRemaining), 0f, 3000f);
        if (!Float.isFinite(rangeKm) && (Float.isFinite(b.fuelR) || Float.isFinite(b.evR))) {
            rangeKm = (Float.isFinite(b.fuelR) ? b.fuelR : 0f) + (Float.isFinite(b.evR) ? b.evR : 0f);
        }
        if (!Float.isFinite(b.fuelR) && Float.isFinite(rangeKm) && !Float.isFinite(b.evR)) b.fuelR = rangeKm;
        b.rangeKm = rangeKm;
        float odoKm = sanitizeRange(readContinuous(SENSOR_ODOMETER), 0f, 2_000_000f);
        if (!Float.isFinite(odoKm)) odoKm = sanitizeRange(readVhalFloat(vhalPropOdometer), 0f, 2_000_000f);
        b.odoKm = odoKm;

        WeatherCache wc = weatherCache;
        float ambRaw = readContinuous(SENSOR_TEMP_AMBIENT);
        float tempAmbC = Float.isFinite(ambRaw) ? sanitizeRange(ambRaw / 2f, -60f, 80f) : Float.NaN;
        if (!Float.isFinite(tempAmbC)) tempAmbC = sanitizeRange(readVhalFloat(vhalPropOutsideTemp), -60f, 80f);
        if (!Float.isFinite(tempAmbC) && wc != null && Float.isFinite(wc.temp)) tempAmbC = wc.temp;
        b.tempAmbC = tempAmbC;
        float indRaw = readContinuous(SENSOR_TEMP_INDOOR);
        b.tempIndC = Float.isFinite(indRaw) ? sanitizeRange(indRaw / 2f, -60f, 80f) : Float.NaN;
        float coolRaw = readContinuous(SENSOR_COOLANT_TEMP);
        b.coolantC = Float.isFinite(coolRaw) ? sanitizeRange(coolRaw / 2f, -40f, 200f) : Float.NaN;

        String handbrake = DimSignalMapper.mapHandbrakeCode(readEventOrFallback(SENSOR_HANDBRAKE, true));
        if (handbrake.isEmpty()) {
            float pb = readVhalFloat(vhalPropParkingBrake);
            if (Float.isFinite(pb)) handbrake = Math.round(pb) == 1 ? "拉起" : "松开";
        }
        b.handbrake = handbrake;
        b.rpm = collectRpm(now);

        // Air quality (map ISensorEvent.AQI_LEVEL_* 2106113..2106118 to 1..6)
        float aqiAmb = sanitizeRange(readContinuous(SENSOR_AQI_AMBIENT), 0f, 1000f);
        if (!Float.isFinite(aqiAmb) && wc != null && Float.isFinite(wc.aqi)) aqiAmb = wc.aqi;
        b.aqiAmb = aqiAmb;
        b.aqiInd = sanitizeRange(readContinuous(SENSOR_AQI_INDOOR), 0f, 1000f);
        b.aqiAmbLvl = DimSignalMapper.mapAqiLevel(readEventOrFallback(SENSOR_AQI_LEVEL_AMBIENT, false));
        b.aqiIndLvl = DimSignalMapper.mapAqiLevel(readEventOrFallback(SENSOR_AQI_LEVEL_INDOOR, false));

        // ITripData (also populated via ITripListener)
        pollTripData();

        b.oilTempC = sanitizeRange(readVhalFloat(vhalPropOilTemp), -40f, 220f);
        b.chargeRate = sanitizeRange(readVhalFloat(vhalPropChargeRate), -500f, 500f);
        float chargeConnRaw = readVhalFloat(vhalPropChargeConnected);
        b.chargeConnected = Float.isFinite(chargeConnRaw) && Math.round(chargeConnRaw) == 1;

        b.pm25Amb = sanitizeRange(readContinuous(SENSOR_PM25_AMBIENT), 0f, 2000f);
        b.pm25Ind = sanitizeRange(readContinuous(SENSOR_PM25_INDOOR), 0f, 2000f);
        b.co2Ind = sanitizeRange(readContinuous(SENSOR_CO2_INDOOR), 0f, 10000f);
        b.rain = sanitizeRange(readContinuous(SENSOR_RAIN), 0f, 100f);
        b.accelPct = sanitizeRange(readContinuous(SENSOR_ACCELERATOR_DEPTH), 0f, 100f);
        b.brakePct = sanitizeRange(readContinuous(SENSOR_BRAKE_DEPTH), 0f, 100f);
        b.steerAngle = sanitizeRange(readContinuous(SENSOR_STEERING_ANGLE), -720f, 720f);
        b.accelMps2 = sanitizeRange(readContinuous(SENSOR_CAR_ACCEL), -30f, 30f);

        b.engineState = DimSignalMapper.mapEngineState(readEventOrFallback(SENSOR_ENGINE_STATE, false));
        b.ignitionState = DimSignalMapper.mapIgnitionState(readEventOrFallback(SENSOR_IGNITION_STATE, false));
        b.oilLevel = DimSignalMapper.mapOilLevel(readEventOrFallback(SENSOR_ENGINE_OIL_LEVEL, false));
        int drvBeltCode = readEventOrFallback(SENSOR_SAFE_BELT_DRIVER, true);
        int passBeltCode = readEventOrFallback(SENSOR_SAFE_BELT_PASSENGER, true);
        b.passOcc = DimSignalMapper.isSeatOccupied(readEventOrFallback(SENSOR_SEAT_OCC_PASSENGER, false));
        b.beltDriver = DimSignalMapper.mapBeltState(drvBeltCode);
        b.beltPass = DimSignalMapper.mapBeltState(passBeltCode);
        b.r2l = DimSignalMapper.mapBeltState(readEventOrFallback(SENSOR_SAFE_BELT_ROW2_LEFT, true));
        b.r2c = DimSignalMapper.mapBeltState(readEventOrFallback(SENSOR_SAFE_BELT_ROW2_CENTER, true));
        b.r2r = DimSignalMapper.mapBeltState(readEventOrFallback(SENSOR_SAFE_BELT_ROW2_RIGHT, true));
        b.beltUnbuckled = drvBeltCode == DimSignalMapper.BELT_UNBUCKLED
                || (b.passOcc && passBeltCode == DimSignalMapper.BELT_UNBUCKLED);

        b.warnFuelLow = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_FUEL_RED, true));
        b.warnEvLow = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_EV_BATTERY_LOW, true));
        b.warnOilPressure = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_ENGINE_OIL_PRESSURE, true));
        b.warnCoolantHigh = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH, true));
        b.warnTransTempHigh = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_TRANSMISSION_TEMP_HIGH, true));
        b.warnSteeringFault = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_STEERING_FAULT, true));
        b.warnTransmissionFault = DimSignalMapper.isWarningActive(readEventOrFallback(SENSOR_WARN_TRANSMISSION_FAULT, true));
        return b;
    }

    private void pollTripData() {
        if (tripDataObj == null) return;
        if (getAvgEnergyMethod != null) {
            try { updateAvgEnergyCache(getAvgEnergyMethod.invoke(tripDataObj)); } catch (Throwable ignored) {}
        }
        if (getDrivingInfoMethod != null) {
            try { updateDrivingInfoCache(getDrivingInfoMethod.invoke(tripDataObj)); } catch (Throwable ignored) {}
        }
    }

    private void updateAvgEnergyCache(Object info) {
        if (info == null) return;
        TripCache prev = tripCache;
        tripCache = new TripCache(
                sanitizeRange(invokeFloat(info, "getAvgFuelConsumption"), 0f, 50f),
                sanitizeRange(invokeFloat(info, "getAvgEleConsumption"), 0f, 100f),
                sanitizeRange(invokeFloat(info, "getAvgEnergyFeedback"), -100f, 100f),
                prev.tripFuel, prev.tripEle, prev.tripDistKm, prev.tripDistDayKm,
                prev.tripElePct, prev.tripDistEleKm, prev.tripDistFuelKm, prev.tripDurationSec);
    }

    private void updateDrivingInfoCache(Object info) {
        if (info == null) return;
        TripCache prev = tripCache;
        // Verified against ecarx.adapterapi.jar DrivingInfoManager.evaluateDrivingInfo():
        // getTripDistance() = TsOdometerTripMeter2 * 1000.0 (meters),
        // getTripDuration() = ((h*60+m)*60) * 1000L (milliseconds),
        // getTripFuelConsumption() / getTripEleConsumption() = avg * (km / 100f) (total L / total kWh).
        long durSec = convertTripDurationMsToSec(invokeLong(info, "getTripDuration"));
        long resolvedDurSec = durSec >= 0L ? durSec : prev.tripDurationSec;
        tripCache = new TripCache(
                prev.avgFuel, prev.avgEle, prev.avgFeedback,
                sanitizeRange(invokeFloat(info, "getTripFuelConsumption"), 0f, 200f),
                sanitizeRange(invokeFloat(info, "getTripEleConsumption"), 0f, 200f),
                convertTripDistanceMetersToKm(invokeFloat(info, "getTripDistance")),
                sanitizeRange(invokeFloat(info, "getTripDistanceInCurrentDay"), 0f, 50_000f),
                sanitizeRange(invokeFloat(info, "getEleDrivingPercentage"), 0f, 100f),
                sanitizeRange(invokeFloat(info, "getTripDistanceByEle"), 0f, 100_000f),
                sanitizeRange(invokeFloat(info, "getTripDistanceByFuel"), 0f, 100_000f),
                resolvedDurSec);
    }

    public static float convertTripDistanceMetersToKm(float meters) {
        return Float.isFinite(meters) ? sanitizeRange(meters / 1000f, 0f, 100_000f) : Float.NaN;
    }

    public static long convertTripDurationMsToSec(long ms) {
        return ms >= 0L ? (ms / 1000L) : -1L;
    }

    public static boolean isFreshVhalPropertyValue(Object cpVal) {
        if (cpVal == null) return false;
        try {
            Object status = cpVal.getClass().getMethod("getStatus").invoke(cpVal);
            int st = status instanceof Integer ? (Integer) status : -1;
            // Strictly accept STATUS_AVAILABLE (0); ignore STATUS_UNAVAILABLE (1) placeholders.
            if (st != 0) return false;
            try {
                Object ts = cpVal.getClass().getMethod("getTimestamp").invoke(cpVal);
                // Reject AOSP DefaultConfig.h dead stubs whose mTimestamp is never populated (<= 0 ns).
                if (ts instanceof Number && ((Number) ts).longValue() <= 0L) return false;
            } catch (NoSuchMethodException ignored) {
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object handleObjectMethod(Object proxy, Method method, Object[] args, String label) {
        if (method.getDeclaringClass() == Object.class) {
            String name = method.getName();
            if ("equals".equals(name)) return args != null && args.length > 0 && proxy == args[0];
            if ("hashCode".equals(name)) return System.identityHashCode(proxy);
            if ("toString".equals(name)) return label + "@" + Integer.toHexString(System.identityHashCode(proxy));
        }
        return null;
    }

    private void tryRegisterAdaptApiSensorListener() {
        if (sensorObj == null || adaptApiSensorListenerProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.sensor.ISensor$ISensorListener");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, method, args, "DimSensorListener");
                }
                String m = method.getName();
                long now = SystemClock.elapsedRealtime();
                if ("onSensorEventChanged".equals(m) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] instanceof Number) {
                    int type = ((Number) args[0]).intValue();
                    int val = ((Number) args[1]).intValue();
                    if (type == SENSOR_GEAR) handleGearCodeChange(val, now);
                } else if ("onSensorValueChanged".equals(m) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] instanceof Number) {
                    int type = ((Number) args[0]).intValue();
                    float val = ((Number) args[1]).floatValue();
                    if (type == SENSOR_GEAR) {
                        handleGearCodeChange(Math.round(val), now);
                    } else if (type == SENSOR_CAR_SPEED && Float.isFinite(val) && val >= 0f && val < 115f) {
                        lastKnownSpeedKmh = val * 3.6f;
                        lastKnownSpeedElapsedMs = now;
                        DimDataHub.get().updateSpeed(lastKnownSpeedKmh);
                    } else if (type == SENSOR_RPM && Float.isFinite(val) && val >= 0f && val <= 15000f) {
                        lastKnownRpm = val;
                        lastKnownRpmElapsedMs = now;
                        DimDataHub.get().updateRpm(val);
                    }
                } else if ("onSensorSupportChanged".equals(m) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] != null) {
                    int type = ((Number) args[0]).intValue();
                    if (!"notavailable".equals(String.valueOf(args[1]))) {
                        unsupportedSensorUntilMs.remove(type);
                    }
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(cls.getClassLoader(), new Class<?>[]{cls}, h);
            try {
                Method regRate = sensorObj.getClass().getMethod("registerListener", cls, int.class, int.class);
                regRate.invoke(sensorObj, proxy, SENSOR_GEAR, SENSOR_RATE_UI);
                regRate.invoke(sensorObj, proxy, SENSOR_CAR_SPEED, SENSOR_RATE_UI);
                regRate.invoke(sensorObj, proxy, SENSOR_RPM, SENSOR_RATE_NORMAL);
            } catch (NoSuchMethodException e) {
                Method reg = sensorObj.getClass().getMethod("registerListener", cls, int.class);
                reg.invoke(sensorObj, proxy, SENSOR_GEAR);
            }
            adaptApiSensorListenerProxy = proxy;
        } catch (Throwable t) {
            LogUtils.d(TAG, "AdaptAPI sensor listener skipped: " + t.getMessage());
        }
    }

    private void tryRegisterFunctionWatcher() {
        if (funcObj == null || funcWatcherProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, method, args, "DimFuncWatcher");
                }
                String m = method.getName();
                if (("onFunctionValueChanged".equals(m) || "onCustomizeFunctionValueChanged".equals(m)
                        || "onFunctionChanged".equals(m)) && started) {
                    mediumDirty.set(true);
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(cls.getClassLoader(), new Class<?>[]{cls}, h);
            funcObj.getClass().getMethod("registerFunctionValueWatcher", int[].class, cls).invoke(funcObj, WATCHED_FUNC_IDS, proxy);
            funcWatcherProxy = proxy;
        } catch (Throwable t) {
            LogUtils.d(TAG, "ICarFunction watcher skipped: " + t.getMessage());
        }
    }

    private void tryRegisterTpmsMonitor() {
        if (tpmsObj == null || tpmsMonitorProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.tpms.TPMS$ITireStateMonitor");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, method, args, "DimTpmsMonitor");
                }
                if ("onTireStateChanged".equals(method.getName()) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] != null) {
                    int tireId = ((Number) args[0]).intValue();
                    Object state = args[1];
                    int idx = tireId == TIRE_LF ? 0 : (tireId == TIRE_RF ? 1 : (tireId == TIRE_LR ? 2 : (tireId == TIRE_RR ? 3 : -1)));
                    if (idx >= 0) {
                        float[] parsed = parseTireState(state);
                        long now = SystemClock.elapsedRealtime();
                        synchronized (tireLock) {
                            if (Float.isFinite(parsed[0])) {
                                cachedTireKpa[idx] = parsed[0];
                                cachedTireElapsedMs[idx] = now;
                            }
                            if (parsed[1] >= 0f) {
                                cachedTireWarn[idx] = (int) parsed[1];
                                cachedTireWarnElapsedMs[idx] = now;
                            }
                        }
                        mediumDirty.set(true);
                    }
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(cls.getClassLoader(), new Class<?>[]{cls}, h);
            tpmsObj.getClass().getMethod("registerTireStateMonitor", cls).invoke(tpmsObj, proxy);
            tpmsMonitorProxy = proxy;
        } catch (Throwable t) {
            LogUtils.d(TAG, "TPMS monitor skipped: " + t.getMessage());
        }
    }

    private void tryRegisterTripListener() {
        if (tripDataObj == null || tripListenerProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.hev.ITripData$ITripListener");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, method, args, "DimTripListener");
                }
                String m = method.getName();
                if ("onAvgEnergyInfoUpdate".equals(m) && args != null && args.length >= 1) {
                    updateAvgEnergyCache(args[0]);
                } else if ("onDrivingInfoUpdate".equals(m) && args != null && args.length >= 1) {
                    updateDrivingInfoCache(args[0]);
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(cls.getClassLoader(), new Class<?>[]{cls}, h);
            tripDataObj.getClass().getMethod("registerTripListener", cls).invoke(tripDataObj, proxy);
            tripListenerProxy = proxy;
        } catch (Throwable t) {
            LogUtils.d(TAG, "ITripData listener skipped: " + t.getMessage());
        }
    }

    private void tryRegisterVhalPropertyListener() {
        Object mgr = vhalPropMgr;
        if (mgr == null || vhalEventListenerProxy != null) return;
        try {
            Class<?> cls = Class.forName("android.car.hardware.property.CarPropertyManager$CarPropertyEventListener");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, method, args, "DimVhalListener");
                }
                if ("onChangeEvent".equals(method.getName()) && args != null && args.length > 0 && args[0] != null) {
                    handleVhalPropertyChange(args[0]);
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(cls.getClassLoader(), new Class<?>[]{cls}, h);
            vhalEventListenerProxy = proxy;
            Method reg = mgr.getClass().getMethod("registerListener", cls, int.class, float.class);
            safeRegisterListener(reg, mgr, proxy, vhalPropVehicleSpeed, 10.0f, "PERF_VEHICLE_SPEED");
            safeRegisterListener(reg, mgr, proxy, vhalPropGearSelection, 0.0f, "GEAR_SELECTION");
            if (vhalPropCurrentGear > 0 && vhalPropCurrentGear != vhalPropGearSelection) {
                safeRegisterListener(reg, mgr, proxy, vhalPropCurrentGear, 0.0f, "CURRENT_GEAR");
            }
            if (vhalPropEngineRpm > 0) safeRegisterListener(reg, mgr, proxy, vhalPropEngineRpm, 10.0f, "ENGINE_RPM");
            safeRegisterListener(reg, mgr, proxy, vhalPropParkingBrake, 0.0f, "PARKING_BRAKE_ON");
            // 0x21701332 is PA_PSET_ActiveProfile (not door lock); skip lock listener until U3 confirms DOOR_LOCK (0x16200B02) / 0x21400308.
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_FL, 0.0f, "DOOR_FL");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_RL, 0.0f, "DOOR_RL");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_FR, 0.0f, "DOOR_FR");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_RR, 0.0f, "DOOR_RR");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_TAILGATE, 0.0f, "DOOR_TAILGATE");
            safeRegisterListener(reg, mgr, proxy, vhalPropTurnSignal, 0.0f, "TURN_SIGNAL");
            safeRegisterListener(reg, mgr, proxy, vhalPropHazard, 0.0f, "HAZARD_LIGHTS");
            safeRegisterListener(reg, mgr, proxy, vhalPropHeadlights, 0.0f, "HEADLIGHTS");
            safeRegisterListener(reg, mgr, proxy, vhalPropHighBeam, 0.0f, "HIGH_BEAM");
        } catch (Throwable t) {
            LogUtils.d(TAG, "VHAL property listener skipped: " + t.getMessage());
        }
    }

    private void handleVhalPropertyChange(Object cpVal) {
        try {
            if (!isFreshVhalPropertyValue(cpVal)) return;
            int propId = (Integer) cpVal.getClass().getMethod("getPropertyId").invoke(cpVal);
            Object val = cpVal.getClass().getMethod("getValue").invoke(cpVal);
            long now = SystemClock.elapsedRealtime();
            if (propId == vhalPropVehicleSpeed && val instanceof Number) {
                float kmh = ((Number) val).floatValue() * 3.6f;
                if (Float.isFinite(kmh) && kmh >= 0f && kmh < 400f) {
                    lastKnownSpeedKmh = kmh;
                    lastKnownSpeedElapsedMs = now;
                    DimDataHub.get().updateSpeed(kmh);
                }
            } else if ((propId == vhalPropGearSelection || propId == vhalPropCurrentGear) && val instanceof Number) {
                handleGearCodeChange(Math.round(((Number) val).floatValue()), now);
            } else if (propId == vhalPropEngineRpm && val instanceof Number) {
                float r = ((Number) val).floatValue();
                if (Float.isFinite(r) && r >= 0f && r <= 15000f) {
                    lastKnownRpm = r;
                    lastKnownRpmElapsedMs = now;
                    DimDataHub.get().updateRpm(r);
                }
            } else if (propId == VHAL_DOOR_FL || propId == VHAL_DOOR_RL
                    || propId == VHAL_DOOR_FR || propId == VHAL_DOOR_RR || propId == VHAL_DOOR_TAILGATE) {
                postBg(() -> {
                    String doorLabel = readOpenDoors();
                    DimDataHub.get().updateDoors(!doorLabel.isEmpty(), doorLabel);
                });
            } else if (propId == vhalPropTurnSignal && val instanceof Number) {
                int code = Math.round(((Number) val).floatValue());
                lastKnownLeftTurn = (code == 2);
                lastKnownRightTurn = (code == 1);
                lastKnownTurnElapsedMs = now;
                DimDataHub.get().updateTurnSignals(lastKnownLeftTurn, lastKnownRightTurn);
            } else if (propId == vhalPropHazard && val instanceof Number) {
                lastKnownHazard = Math.round(((Number) val).floatValue()) == 1;
                lastKnownHazardElapsedMs = now;
                DimDataHub.get().updateHazard(lastKnownHazard);
            } else if (propId == vhalPropHighBeam && val instanceof Number) {
                lastKnownHighBeam = Math.round(((Number) val).floatValue()) == 1;
                lastKnownHighBeamElapsedMs = now;
                DimDataHub.get().updateHighBeam(lastKnownHighBeam);
            } else if (propId == vhalPropHeadlights && val instanceof Number) {
                lastKnownLowBeam = Math.round(((Number) val).floatValue()) == 1;
                lastKnownLowBeamElapsedMs = now;
                DimDataHub.get().updateLowBeam(lastKnownLowBeam);
            }
        } catch (Throwable ignored) {}
    }

    private void handleGearCodeChange(int code, long now) {
        String g = DimSignalMapper.mapGearCode(code);
        if (!g.isEmpty()) {
            lastKnownGear = g;
            lastKnownGearElapsedMs = now;
            DimDataHub.get().updateGear(g);
        }
    }

    private void postBg(Runnable r) {
        Handler h = bgHandler;
        if (h != null && started) h.post(r);
    }

    private void tryRegisterTelephonyListener() {
        try {
            telephonyManager = (TelephonyManager) appContext.getSystemService(Context.TELEPHONY_SERVICE);
            if (telephonyManager == null) return;
            if (Build.VERSION.SDK_INT >= 28) {
                SignalStrength ss = telephonyManager.getSignalStrength();
                if (ss != null) cachedCellularSignal = clamp04(ss.getLevel());
            }
            phoneStateListener = new PhoneStateListener() {
                @Override
                public void onSignalStrengthsChanged(SignalStrength signalStrength) {
                    if (signalStrength == null) return;
                    if (Build.VERSION.SDK_INT >= 23) {
                        cachedCellularSignal = clamp04(signalStrength.getLevel());
                    }
                }
            };
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_SIGNAL_STRENGTHS);
        } catch (Throwable t) {
            LogUtils.d(TAG, "Telephony listener skipped: " + t.getMessage());
        }
    }

    private void tryUnregisterTelephonyListener() {
        if (telephonyManager != null && phoneStateListener != null) {
            try { telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE); } catch (Throwable ignored) {}
        }
        phoneStateListener = null;
        telephonyManager = null;
    }

    private static int clamp04(int lvl) {
        return (lvl < 0) ? -1 : Math.min(4, lvl);
    }

    private boolean checkBluetoothConnected() {
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba != null && ba.isEnabled()) {
                return ba.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
                        || ba.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED;
            }
        } catch (Throwable ignored) {}
        return false;
    }

    private final BroadcastReceiver btReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            if ("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED".equals(action)) {
                int level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1);
                if (level >= 0 && level <= 100) {
                    cachedPhoneBattery = level;
                    btConnected = true;
                    DimDataHub.get().updatePhoneBattery(true, level);
                }
            } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
                btConnected = true;
                DimDataHub.get().updatePhoneBattery(true, cachedPhoneBattery);
            } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
                if (!checkBluetoothConnected()) {
                    btConnected = false;
                    cachedPhoneBattery = -1;
                    DimDataHub.get().updatePhoneBattery(false, -1);
                }
            }
        }
    };

    private void tryRegisterBtReceiver() {
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED");
            filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
            appContext.registerReceiver(btReceiver, filter);
        } catch (Throwable ignored) {}
    }

    private void tryUnregisterBtReceiver() {
        try { appContext.unregisterReceiver(btReceiver); } catch (Throwable ignored) {}
    }

    private void tryFetchWeatherIfDue(long now) {
        if (!started || activeWeatherConn != null) return;
        long interval = weatherLastFailed ? WEATHER_RETRY_MS : WEATHER_REFRESH_MS;
        if (lastWeatherFetchMs != 0L && (now - lastWeatherFetchMs) < interval) return;
        lastWeatherFetchMs = now;
        final Intent intent = new Intent(WEATHER_SERVICE_ACTION).setPackage(WEATHER_SERVICE_PKG);
        final AtomicBoolean unbound = new AtomicBoolean(false);
        final ServiceConnection[] ref = new ServiceConnection[1];
        final Runnable[] timeoutRef = new Runnable[1];
        final Runnable unbindOnce = () -> {
            Handler h = bgHandler;
            if (h != null && timeoutRef[0] != null) h.removeCallbacks(timeoutRef[0]);
            if (unbound.compareAndSet(false, true) && ref[0] != null) {
                if (activeWeatherConn == ref[0]) {
                    activeWeatherConn = null;
                    activeWeatherTimeout = null;
                }
                try { appContext.unbindService(ref[0]); } catch (Throwable ignored) {}
            }
        };
        timeoutRef[0] = unbindOnce;
        final ServiceConnection conn = new ServiceConnection() {
            @Override
            public void onServiceConnected(ComponentName name, IBinder service) {
                if (unbound.get()) return;
                try {
                    Parcel data = Parcel.obtain();
                    Parcel reply = Parcel.obtain();
                    try {
                        data.writeInterfaceToken(IWEATHER_DESCRIPTOR);
                        data.writeDouble(0.0);
                        data.writeDouble(0.0);
                        data.writeStrongBinder(new Binder() {
                            @Override
                            protected boolean onTransact(int code, Parcel d, Parcel r, int flags) throws RemoteException {
                                if (code == IBinder.FIRST_CALL_TRANSACTION) {
                                    try {
                                        d.enforceInterface(ICALLBACK_DESCRIPTOR);
                                        d.readInt(); // retCode
                                        d.readString(); // msg
                                        d.readInt(); // hasW
                                        String phenomena = d.readString();
                                        String tempStr = d.readString();
                                        String wCode = d.readString();
                                        String rawJson = d.readString();
                                        parseWeatherResult(phenomena, tempStr, wCode, rawJson);
                                        weatherLastFailed = false;
                                    } catch (Throwable t) {
                                        weatherLastFailed = true;
                                        LogUtils.d(TAG, "Weather callback error: " + t.getMessage());
                                    } finally {
                                        unbindOnce.run();
                                    }
                                    if (r != null) r.writeNoException();
                                    return true;
                                }
                                return super.onTransact(code, d, r, flags);
                            }
                        });
                        service.transact(TRANSACTION_GET_WEATHER, data, reply, 0);
                        reply.readException();
                    } finally {
                        data.recycle();
                        reply.recycle();
                    }
                } catch (Throwable t) {
                    weatherLastFailed = true;
                    unbindOnce.run();
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                unbindOnce.run();
            }
        };
        ref[0] = conn;
        activeWeatherConn = conn;
        activeWeatherTimeout = unbindOnce;
        try {
            boolean ok = appContext.bindService(intent, conn, Context.BIND_AUTO_CREATE);
            if (!ok) {
                weatherLastFailed = true;
                activeWeatherConn = null;
                activeWeatherTimeout = null;
            } else if (!started || activeWeatherConn != conn) {
                unbindOnce.run();
            } else {
                Handler h = bgHandler;
                if (h != null) h.postDelayed(unbindOnce, WEATHER_UNBIND_TIMEOUT_MS);
                else unbindOnce.run();
            }
        } catch (Throwable ignored) {
            weatherLastFailed = true;
            activeWeatherConn = null;
            activeWeatherTimeout = null;
        }
    }

    private void parseWeatherResult(String phenomena, String tempStr, String wCode, String rawJson) {
        if (!started) return;
        WeatherCache prev = weatherCache;
        float temp = prev.temp;
        float aqi = prev.aqi;
        float hum = prev.humidity;
        String phen = (phenomena != null && !phenomena.trim().isEmpty()) ? phenomena.trim() : prev.phenomena;
        String code = (wCode != null && !wCode.trim().isEmpty()) ? wCode.trim() : prev.code;
        String city = prev.city;
        boolean gotTemp = false;
        boolean gotAqi = false;
        if (tempStr != null && !tempStr.isEmpty()) {
            try {
                float t = Float.parseFloat(tempStr.trim().replace("℃", "").replace("°C", "").replace("°", ""));
                if (Float.isFinite(t) && t >= -50f && t <= 60f) {
                    temp = t;
                    gotTemp = true;
                }
            } catch (Throwable ignored) {}
        }
        if (rawJson != null && !rawJson.isEmpty()) {
            try {
                JSONObject obj = new JSONObject(rawJson);
                if (obj.has("air")) {
                    JSONObject air = obj.optJSONObject("air");
                    if (air != null) {
                        String aqiStr = air.optString("aqi", "");
                        if (!aqiStr.isEmpty()) {
                            aqi = Float.parseFloat(aqiStr);
                            gotAqi = true;
                        }
                    }
                }
                if (!gotAqi) {
                    int aqiVal = obj.optInt("airQuality", -1);
                    if (aqiVal >= 0) aqi = aqiVal;
                }
                if (!gotTemp) {
                    String ct = obj.optString("cTemperature", "");
                    if (!ct.isEmpty()) temp = Float.parseFloat(ct.replace("℃", ""));
                }
                String humStr = obj.optString("humidity", "").replace("%", "").trim();
                if (!humStr.isEmpty()) {
                    float hVal = Float.parseFloat(humStr);
                    if (Float.isFinite(hVal) && hVal >= 0f && hVal <= 100f) hum = hVal;
                }
                String c = obj.optString("cityName", obj.optString("city", "")).trim();
                if (!c.isEmpty()) city = c;
            } catch (Throwable ignored) {}
        }
        weatherCache = new WeatherCache(temp, aqi, hum, phen, code, city);
        DimDataHub.get().updateWeather(phen, hum, code, city);
    }

    private boolean isSensorCurrentlySupported(int type) {
        if (sensorObj == null || isSensorSupportedMethod == null) return true;
        long now = SystemClock.elapsedRealtime();
        Long until = unsupportedSensorUntilMs.get(type);
        if (until != null && now < until) {
            return false;
        }
        try {
            Object st = isSensorSupportedMethod.invoke(sensorObj, type);
            if (st != null && "notavailable".equals(String.valueOf(st))) {
                unsupportedSensorUntilMs.put(type, now + SENSOR_RETRY_UNSUPPORTED_MS);
                return false;
            }
            unsupportedSensorUntilMs.remove(type);
        } catch (Throwable ignored) {}
        return true;
    }

    private float readContinuous(int type) {
        if (sensorObj == null || getSensorLatestMethod == null) return Float.NaN;
        if (!isSensorCurrentlySupported(type)) return Float.NaN;
        try {
            Object v = getSensorLatestMethod.invoke(sensorObj, type);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                if (!Float.isFinite(f) || f == -1f) return Float.NaN;
                return f;
            }
        } catch (Throwable ignored) {}
        return Float.NaN;
    }

    private float readCarInfoFloat(int infoId) {
        if (carInfoObj == null || getCarInfoFloatMethod == null) return Float.NaN;
        try {
            Object v = getCarInfoFloatMethod.invoke(carInfoObj, infoId);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                return (Float.isFinite(f) && f > 0f) ? f : Float.NaN;
            }
        } catch (Throwable ignored) {}
        return Float.NaN;
    }

    private int readEventOrFallback(int type, boolean allowBinary) {
        if (sensorObj == null) return -1;
        if (!isSensorCurrentlySupported(type)) return -1;
        if (getSensorEventMethod != null) {
            try {
                Object v = getSensorEventMethod.invoke(sensorObj, type);
                if (v instanceof Integer && (Integer) v >= 0) return (Integer) v;
            } catch (Throwable ignored) {}
        }
        float latest = readContinuous(type);
        if (!Float.isFinite(latest)) return -1;
        int rounded = Math.round(latest);
        if (allowBinary && (rounded == 0 || rounded == 1)) return rounded;
        return rounded >= 0 ? rounded : -1;
    }

    private boolean readDeviceNight() {
        if (dayNightObj != null && getDayNightMethod != null) {
            try {
                Object v = getDayNightMethod.invoke(dayNightObj);
                if (v instanceof Integer) {
                    int code = (Integer) v;
                    if (code == 2) return true;
                    if (code == 1) return false;
                }
            } catch (Throwable ignored) {}
        }
        return readEventOrFallback(SENSOR_DAY_NIGHT, false) == DAY_NIGHT_NIGHT;
    }

    private float[] readTire(int tireId) {
        if (tpmsObj == null || getTireStateMethod == null) return new float[]{Float.NaN, -1f};
        try {
            return parseTireState(getTireStateMethod.invoke(tpmsObj, tireId));
        } catch (Throwable ignored) {
            return new float[]{Float.NaN, -1f};
        }
    }

    private static float[] parseTireState(Object state) {
        if (state == null) return new float[]{Float.NaN, -1f};
        float pressure = Float.NaN;
        int warn = -1;
        try {
            Object p = state.getClass().getMethod("getPressure").invoke(state);
            if (p instanceof Number) {
                float pv = ((Number) p).floatValue();
                if (Float.isFinite(pv) && pv >= 50f && pv < 1000f) pressure = pv;
            }
        } catch (Throwable ignored) {}
        try {
            Object w = state.getClass().getMethod("getTireWarning").invoke(state);
            if (w instanceof Number) {
                int wv = ((Number) w).intValue();
                if (wv >= 0 && wv <= 3) warn = wv;
            }
        } catch (Throwable ignored) {}
        return new float[]{pressure, warn};
    }

    private int readFunc(int funcId) {
        if (funcObj == null || getFuncValueMethod == null) return -1;
        try {
            Object v = getFuncValueMethod.invoke(funcObj, funcId);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {}
        return -1;
    }

    private int readFuncZone(int funcId, int zone) {
        if (funcObj == null || getFuncValueZoneMethod == null) return -1;
        try {
            Object v = getFuncValueZoneMethod.invoke(funcObj, funcId, zone);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {}
        return -1;
    }

    private float readCustomizeFuncZone(int funcId, int zone) {
        if (funcObj == null || getCustomizeFuncZoneMethod == null) return Float.NaN;
        try {
            Object v = getCustomizeFuncZoneMethod.invoke(funcObj, funcId, zone);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                return Float.isFinite(f) ? f : Float.NaN;
            }
        } catch (Throwable ignored) {}
        return Float.NaN;
    }

    private boolean[] readAllDoorsLocked() {
        // NOTE: 0x21701332 is PA_PSET_ActiveProfile (NOT door lock) and was removed.
        // Pending on-car U3 check for AOSP DOOR_LOCK (0x16200B02) / PA_LockgPrsnlSts (0x21400308).
        int valid = 0, locked = 0;
        if (funcObj != null && getFuncValueZoneMethod != null) {
            for (int z : LOCK_ZONES) {
                int iv = readFuncZone(BCM_FUNC_DOOR_LOCK, z);
                if (iv == 0 || iv == 1) { valid++; if (iv == 1) locked++; }
            }
        }
        if (valid > 0) return new boolean[]{locked == valid, true};
        int iv = readFunc(BCM_FUNC_DOOR_LOCK);
        if (iv == 0 || iv == 1) return new boolean[]{iv == 1, true};
        return new boolean[]{false, false};
    }

    private float readWindowPos(int zone) {
        // On DCY11/820A only getCustomizeFunctionValue(float) maps to PaSpeechWinCtrl*;
        // int getFunctionValue(0x21030300) erroneously reads sunroof (PaSpeechRoofCtrl).
        float cust = readCustomizeFuncZone(BCM_FUNC_WINDOW_POS, zone);
        return (Float.isFinite(cust) && cust >= 0f && cust <= 127f) ? cust : Float.NaN;
    }

    private String formatOpenWindows(float fl, float fr, float rl, float rr) {
        float[] vals = {fl, fr, rl, rr};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < vals.length; i++) {
            if (Float.isFinite(vals[i]) && vals[i] > 5f) {
                if (sb.length() > 0) sb.append("/");
                sb.append(WINDOW_NAMES[i]);
            }
        }
        return sb.toString();
    }

    private String readOpenDoors() {
        StringBuilder sb = new StringBuilder();
        if (vhalPropMgr != null && vhalGetPropMethod != null) {
            int[] vhalDoorProps = {VHAL_DOOR_FL, VHAL_DOOR_FR, VHAL_DOOR_RL, VHAL_DOOR_RR, VHAL_DOOR_TAILGATE};
            String[] vhalDoorNames = {"主驾门", "副驾门", "左后门", "右后门", "尾门"};
            int vhalValid = 0;
            for (int i = 0; i < vhalDoorProps.length; i++) {
                if (!isVhalPropSupported(vhalDoorProps[i])) continue;
                try {
                    Object pv = vhalGetPropMethod.invoke(vhalPropMgr, vhalDoorProps[i], 0);
                    if (pv != null) {
                        if (!isFreshVhalPropertyValue(pv)) continue;
                        Integer tag20 = DimSignalMapper.readPbTag20(pv.getClass().getMethod("getValue").invoke(pv));
                        if (tag20 != null) {
                            vhalValid++;
                            if (tag20 == 2) {
                                if (sb.length() > 0) sb.append("/");
                                sb.append(vhalDoorNames[i]);
                            }
                        }
                    }
                } catch (Throwable ignored) {}
            }
            // No PA_CP_Hood* exists on DCY11-753 and BCM_FUNC_DOOR (0x21020100) is trunk control (PaSpeechTrCtrl).
            if (vhalValid >= 4) return sb.toString();
        }
        if (funcObj == null) return sb.toString();
        sb.setLength(0);
        for (int i = 0; i < DOOR_ZONES.length; i++) {
            if (isAdaptDoorOpen(DOOR_ZONES[i])) {
                if (sb.length() > 0) sb.append("/");
                sb.append(DOOR_NAMES[i]);
            }
        }
        return sb.toString();
    }

    private boolean isAdaptDoorOpen(int zone) {
        float pos = readCustomizeFuncZone(BCM_FUNC_DOOR_POS, zone);
        if (Float.isFinite(pos)) return pos > 0f;
        int iv = readFuncZone(BCM_FUNC_DOOR, zone);
        return iv == DOOR_OPEN || iv == 0x21020102 || iv == 0x21030102;
    }

    private Set<Integer> loadSupportedVhalProps(Object mgr) {
        try {
            Object listObj = mgr.getClass().getMethod("getPropertyList").invoke(mgr);
            if (listObj instanceof List) {
                Set<Integer> ids = new HashSet<>();
                for (Object cfg : (List<?>) listObj) {
                    if (cfg == null) continue;
                    Object id = cfg.getClass().getMethod("getPropertyId").invoke(cfg);
                    if (id instanceof Integer) ids.add((Integer) id);
                }
                if (!ids.isEmpty()) {
                    Log.println(Log.INFO, TAG, "VHAL supported property configs: " + ids.size());
                    return ids;
                }
            }
        } catch (Throwable t) {
            LogUtils.d(TAG, "VHAL getPropertyList unavailable: " + t.getMessage());
        }
        return null;
    }

    private boolean isVhalPropSupported(int propertyId) {
        if (propertyId <= 0) return false;
        Set<Integer> supported = supportedVhalProps;
        return supported == null || supported.contains(propertyId);
    }

    private float readVhalFloat(int propertyId) {
        Object mgr = vhalPropMgr;
        if (!isVhalPropSupported(propertyId) || mgr == null || vhalGetPropMethod == null) return Float.NaN;
        try {
            Object pv = vhalGetPropMethod.invoke(mgr, propertyId, 0);
            if (!isFreshVhalPropertyValue(pv)) return Float.NaN;
            Object val = pv.getClass().getMethod("getValue").invoke(pv);
            if (val instanceof Number) {
                float f = ((Number) val).floatValue();
                return Float.isFinite(f) ? f : Float.NaN;
            }
            if (val instanceof Boolean) return ((Boolean) val) ? 1f : 0f;
        } catch (Throwable ignored) {}
        return Float.NaN;
    }

    private void safeRegisterListener(Method reg, Object mgr, Object proxy, int propId, float rate, String name) {
        if (reg == null || mgr == null || proxy == null || !isVhalPropSupported(propId)) return;
        try {
            reg.invoke(mgr, proxy, propId, rate);
        } catch (Throwable t) {
            Log.println(Log.WARN, TAG, "VHAL listener failed for " + name + ": " + t.getMessage());
        }
    }

    private void logVhalProbeOnce() {
        if (vhalDiagLogged) return;
        vhalDiagLogged = true;
        Log.println(Log.INFO, TAG, "VHAL probe speed=" + readVhalFloat(vhalPropVehicleSpeed)
                + " rpm=" + readVhalFloat(vhalPropEngineRpm)
                + " gear=" + readVhalFloat(vhalPropGearSelection));
    }

    private static float sanitizeRange(float v, float lo, float hi) {
        return DimSignalMapper.sanitizeRange(v, lo, hi);
    }

    private static int maxInt(int... vals) {
        int max = -1;
        for (int v : vals) if (v > max) max = v;
        return max;
    }

    private static String fmtDiag(float v) {
        return Float.isFinite(v) ? String.valueOf(Math.round(v)) : "-";
    }

    private static int readStaticInt(Class<?> cls, String fieldName, int fallback) {
        try { return cls.getField(fieldName).getInt(null); } catch (Throwable ignored) { return fallback; }
    }

    private static float invokeFloat(Object target, String methodName) {
        try {
            Object v = target.getClass().getMethod(methodName).invoke(target);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                return Float.isFinite(f) ? f : Float.NaN;
            }
        } catch (Throwable ignored) {}
        return Float.NaN;
    }

    private static long invokeLong(Object target, String methodName) {
        try {
            Object v = target.getClass().getMethod(methodName).invoke(target);
            if (v instanceof Number) return ((Number) v).longValue();
        } catch (Throwable ignored) {}
        return -1L;
    }

    // Public delegators preserving existing API & unit test signatures
    public static float normalizeFuelPercent(float rawMlOrPct, float capacityMl) {
        return DimSignalMapper.normalizeFuelPercent(rawMlOrPct, capacityMl);
    }

    public static float normalizeLevelPercent(float raw, float capacity) {
        return DimSignalMapper.normalizeLevelPercent(raw, capacity);
    }

    public static String mapVhalGearCode(int code) {
        return DimSignalMapper.mapGearCode(code);
    }

    public static String mapGearCode(int code) {
        return DimSignalMapper.mapGearCode(code);
    }

    public static String mapDriveModeLabel(int raw) {
        return DimSignalMapper.mapDriveModeLabel(raw);
    }

    public static String mapDriveModeCode(int raw) {
        return DimSignalMapper.mapDriveModeCode(raw);
    }

    public static Integer readPbTag20(Object raw) {
        return DimSignalMapper.readPbTag20(raw);
    }

    public static boolean isVhalConnected() {
        return sVhalConnected;
    }

    public static boolean isAdaptApiConnected() {
        return sAdaptApiConnected;
    }

    public static String getLastLoggedDigest() {
        return sLastLoggedDigest;
    }
}
