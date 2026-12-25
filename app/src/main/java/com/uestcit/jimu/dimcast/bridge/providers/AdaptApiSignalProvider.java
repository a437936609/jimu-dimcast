package com.uestcit.jimu.dimcast.bridge.providers;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.bridge.DimSignalMapper;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import com.uestcit.jimu.dimcast.signal.VehicleProfile;
import com.uestcit.jimu.dimcast.signal.VehicleSignalProvider;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Reflection-backed {@code com.ecarx.xui.adaptapi} provider ({@code ISensor}, {@code ICarFunction},
 * {@code ICarInfo}, {@code ITripData}, {@code TPMS}, {@code Device.getDayNightMode / getVehicleType}).
 * Preserves the 2026-12-25 cleanup removing the 17 constants absent on 743/744-ALL and unimplemented on 751/753.
 */
public final class AdaptApiSignalProvider implements VehicleSignalProvider {
    private static final String TAG = "DimAdaptProv";
    private static final long SENSOR_RETRY_UNSUPPORTED_MS = 60_000L;
    private static final long TIRE_TTL_MS = 30_000L;

    public static final int HVAC_CIRC_AUTO = 268632323;
    public static final int HVAC_FAN_SPEED_AUTO = 268566794;

    // ISensor verified constants (17 absent/0-impl IDs removed 2026-12-25)
    private static final int SENSOR_RATE_UI = 2;
    private static final int SENSOR_RATE_NORMAL = 3;
    public static final int SENSOR_CAR_SPEED = 0x100100;
    public static final int SENSOR_PM25_AMBIENT = 1049088;
    public static final int SENSOR_PM25_INDOOR = 1049344;
    public static final int SENSOR_AQI_AMBIENT = 1049600;
    public static final int SENSOR_AQI_INDOOR = 1049856;
    public static final int SENSOR_FUEL_LEVEL = 0x100600;
    public static final int SENSOR_ODOMETER = 0x100700;
    public static final int SENSOR_ENDURANCE_MILEAGE = 0x100800;
    public static final int SENSOR_RPM = 0x100900;
    public static final int SENSOR_EV_BATTERY_LEVEL = 0x100A00;
    public static final int SENSOR_TEMP_AMBIENT = 0x100B00;
    public static final int SENSOR_TEMP_INDOOR = 0x100C00;
    public static final int SENSOR_CO2_INDOOR = 1051904;
    public static final int SENSOR_RAIN = 1052160;
    public static final int SENSOR_COOLANT_TEMP = 0x100F00;
    public static final int SENSOR_IGNITION_STATE = 2097408;
    public static final int SENSOR_GEAR = 0x200200;
    public static final int SENSOR_HANDBRAKE = 0x200300;
    public static final int SENSOR_ENGINE_OIL_LEVEL = 2098176;
    public static final int SENSOR_DAY_NIGHT = 0x201000;
    public static final int DAY_NIGHT_NIGHT = 0x201002;
    public static final int SENSOR_SAFE_BELT_DRIVER = 2101760;
    public static final int SENSOR_SAFE_BELT_PASSENGER = 2102016;
    public static final int SENSOR_WARN_FUEL_RED = 3145984;
    public static final int SENSOR_WARN_EV_BATTERY_LOW = 3146240;
    public static final int SENSOR_WARN_ENGINE_OIL_PRESSURE = 3146496;
    public static final int SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH = 3146752;
    public static final int SENSOR_WARN_TRANSMISSION_TEMP_HIGH = 3147008;

    // ICarFunction IDs
    public static final int DM_FUNC_DRIVE_MODE_SELECT = 0x22010100;
    public static final int BCM_FUNC_DOOR = 0x21020100;
    public static final int BCM_FUNC_DOOR_POS = 553779968;
    public static final int BCM_FUNC_DOOR_LOCK = 0x21020200;
    public static final int BCM_FUNC_WINDOW_POS = 0x21030300;
    public static final int BCM_FUNC_SUNROOF_TILT = 553845760;
    public static final int BCM_FUNC_LIGHT_MAIN_BEAM = 553976320;
    public static final int BCM_FUNC_LIGHT_DIPPED_BEAM = 553976064;
    public static final int BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS = 553977856;
    public static final int BCM_FUNC_LIGHT_HAZARD_FLASHERS = 553979648;
    public static final int BCM_FUNC_LIGHT_FRONT_FOG_LAMPS = 553976832;
    public static final int BCM_FUNC_LIGHT_REAR_FOG_LAMPS = 553977088;
    public static final int HVAC_FUNC_POWER = 0x10010100;
    public static final int HVAC_FUNC_AUTO = 0x10010200;
    public static final int HVAC_FUNC_FAN = 0x10020100;
    public static final int HVAC_FUNC_CIRC = 0x10030100;
    public static final int HVAC_CIRC_INNER = 0x10030101;
    public static final int HVAC_CIRC_OUTER = 0x10030102;
    public static final int HVAC_FUNC_TEMP = 0x10060100;
    public static final int HVAC_ZONE_DRIVER = 1;
    public static final int HVAC_ZONE_PASS = 4;
    public static final int HVAC_FUNC_SEAT_HEATING = 268763648;
    public static final int HVAC_FUNC_SEAT_VENTILATION = 268763392;
    public static final int HVAC_FUNC_STEERING_WHEEL_HEAT = 269025536;
    public static final int SETTING_FUNC_AUTO_HOLD = 537265152;
    public static final int SETTING_FUNC_ESC_SPORT_MODE = 537002752;
    public static final int SETTING_FUNC_HDC_SWITCH = 537265408;
    public static final int SETTING_FUNC_SPEED_LIMITATION = 537067776;
    public static final int WPC_FUNC_CHARGE_STATES = 637665536;

    public static final int DOOR_OPEN = 1;
    public static final int DOOR_ZONE_HOOD = 0x10000000;
    public static final int[] DOOR_ZONES = {1, 4, 16, 64, DOOR_ZONE_HOOD, 0x20000000};
    public static final String[] DOOR_NAMES = {"主驾门", "副驾门", "左后门", "右后门", "机盖", "尾门"};
    public static final int[] LOCK_ZONES = {1, 4, 16, 64};
    public static final int[] WINDOW_ZONES = {16, 32, 256, 512};
    public static final int TIRE_LF = 1;
    public static final int TIRE_LR = 2;
    public static final int TIRE_RF = 3;
    public static final int TIRE_RR = 4;

    public static final int FLT_INFO_FUEL_CAPACITY = 2097408;
    public static final int FLT_INFO_EV_BATTERY_CAPACITY = 2097664;

    private static final int[] WATCHED_FUNC_IDS = {
            DM_FUNC_DRIVE_MODE_SELECT,
            BCM_FUNC_DOOR, BCM_FUNC_DOOR_LOCK, BCM_FUNC_WINDOW_POS, BCM_FUNC_SUNROOF_TILT,
            BCM_FUNC_LIGHT_MAIN_BEAM, BCM_FUNC_LIGHT_DIPPED_BEAM,
            BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS, BCM_FUNC_LIGHT_HAZARD_FLASHERS,
            BCM_FUNC_LIGHT_FRONT_FOG_LAMPS, BCM_FUNC_LIGHT_REAR_FOG_LAMPS,
            HVAC_FUNC_POWER, HVAC_FUNC_AUTO, HVAC_FUNC_FAN, HVAC_FUNC_CIRC, HVAC_FUNC_TEMP,
            HVAC_FUNC_SEAT_HEATING, HVAC_FUNC_SEAT_VENTILATION, HVAC_FUNC_STEERING_WHEEL_HEAT,
            SETTING_FUNC_AUTO_HOLD, SETTING_FUNC_ESC_SPORT_MODE, SETTING_FUNC_HDC_SWITCH,
            WPC_FUNC_CHARGE_STATES
    };

    public static final class TripCache {
        public final float avgFuel, avgEle, avgFeedback, tripFuel, tripEle;
        public final float tripDistKm, tripDistDayKm, tripElePct, tripDistEleKm, tripDistFuelKm;
        public final long tripDurationSec;

        TripCache(float avgFuel, float avgEle, float avgFeedback, float tripFuel, float tripEle,
                  float tripDistKm, float tripDistDayKm, float tripElePct,
                  float tripDistEleKm, float tripDistFuelKm, long tripDurationSec) {
            this.avgFuel = avgFuel;
            this.avgEle = avgEle;
            this.avgFeedback = avgFeedback;
            this.tripFuel = tripFuel;
            this.tripEle = tripEle;
            this.tripDistKm = tripDistKm;
            this.tripDistDayKm = tripDistDayKm;
            this.tripElePct = tripElePct;
            this.tripDistEleKm = tripDistEleKm;
            this.tripDistFuelKm = tripDistFuelKm;
            this.tripDurationSec = tripDurationSec;
        }

        public static final TripCache EMPTY = new TripCache(
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN, 0L);
    }

    private final Context appContext;
    private final Runnable onMediumDirty;

    private volatile SignalSink sink;
    private volatile boolean connected;
    private volatile String detectedVehicleType = "";
    private volatile Object sensorObj;
    private volatile Method getSensorLatestMethod;
    private volatile Method getSensorEventMethod;
    private volatile Method isSensorSupportedMethod;
    private final ConcurrentHashMap<Integer, Long> unsupportedSensorUntilMs = new ConcurrentHashMap<>();
    private volatile Object sensorListenerProxy;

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
    private volatile TripCache tripCache = TripCache.EMPTY;

    private final Object tireLock = new Object();
    private final float[] cachedTireKpa = {Float.NaN, Float.NaN, Float.NaN, Float.NaN};
    private final int[] cachedTireWarn = {-1, -1, -1, -1};
    private final long[] cachedTireElapsedMs = {0L, 0L, 0L, 0L};
    private final long[] cachedTireWarnElapsedMs = {0L, 0L, 0L, 0L};

    public AdaptApiSignalProvider(Context context, Runnable onMediumDirty) {
        this.appContext = context.getApplicationContext();
        this.onMediumDirty = onMediumDirty;
    }

    public static int[] watchedFuncIdsForTest() {
        return WATCHED_FUNC_IDS.clone();
    }

    @Override
    public SignalSource source() {
        return SignalSource.ADAPT_API;
    }

    @Override
    public void start(SignalSink sink, VehicleProfile profile) {
        this.sink = sink;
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
                        registerSensorListener();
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
                        registerFunctionWatcher();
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
                            registerTripListener();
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
                registerTpmsMonitor();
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
                try {
                    Object vt = deviceCls.getMethod("getVehicleType").invoke(deviceObj);
                    if (vt instanceof String) {
                        detectedVehicleType = ((String) vt).trim();
                    }
                } catch (Throwable ignored) {}
            }
        } catch (Throwable ignored) {}
        connected = (sensorObj != null || funcObj != null);
        Log.println(Log.INFO, TAG, "AdaptAPI init sensor=" + (sensorObj != null)
                + " func=" + (funcObj != null) + " trip=" + (tripDataObj != null)
                + " tpms=" + (tpmsObj != null) + " vehicleType=" + detectedVehicleType);
    }

    @Override
    public void setFastMode(boolean fast) {
        // Polling cadence managed by DimVehicleObserver scheduler.
    }

    @Override
    public void stop() {
        unregisterListeners();
        connected = false;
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
        sink = null;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    public boolean hasSensorManager() {
        return sensorObj != null;
    }

    public boolean hasFunctionManager() {
        return funcObj != null;
    }

    public String getDetectedVehicleType() {
        return detectedVehicleType;
    }

    public float getCachedFuelCapacityMl() {
        return cachedFuelCapacityMl;
    }

    public void setCachedFuelCapacityMl(float capMl) {
        this.cachedFuelCapacityMl = capMl;
    }

    public float getCachedEvCapacity() {
        return cachedEvCapacity;
    }

    public void setCachedEvCapacity(float cap) {
        this.cachedEvCapacity = cap;
    }

    public TripCache getTripCache() {
        return tripCache;
    }

    public boolean isSensorCurrentlySupported(int type) {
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

    public float readContinuous(int type) {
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

    public float readCarInfoFloat(int infoId) {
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

    public int readEventOrFallback(int type, boolean allowBinary) {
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

    public boolean readDeviceNight() {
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

    public int readFunc(int funcId) {
        if (funcObj == null || getFuncValueMethod == null) return -1;
        try {
            Object v = getFuncValueMethod.invoke(funcObj, funcId);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {}
        return -1;
    }

    public int readFuncZone(int funcId, int zone) {
        if (funcObj == null || getFuncValueZoneMethod == null) return -1;
        try {
            Object v = getFuncValueZoneMethod.invoke(funcObj, funcId, zone);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {}
        return -1;
    }

    public float readCustomizeFuncZone(int funcId, int zone) {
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

    public boolean[] readAllDoorsLocked() {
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

    public float readWindowPos(int zone) {
        float cust = readCustomizeFuncZone(BCM_FUNC_WINDOW_POS, zone);
        return (Float.isFinite(cust) && cust >= 0f && cust <= 127f) ? cust : Float.NaN;
    }

    public String readOpenDoors() {
        if (funcObj == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < DOOR_ZONES.length; i++) {
            if (isDoorOpen(DOOR_ZONES[i])) {
                if (sb.length() > 0) sb.append("/");
                sb.append(DOOR_NAMES[i]);
            }
        }
        return sb.toString();
    }

    private boolean isDoorOpen(int zone) {
        float pos = readCustomizeFuncZone(BCM_FUNC_DOOR_POS, zone);
        if (Float.isFinite(pos)) return pos > 0f;
        int iv = readFuncZone(BCM_FUNC_DOOR, zone);
        return iv == DOOR_OPEN || iv == 0x21020102 || iv == 0x21030102;
    }

    public void pollTires(long now, float[] pressuresOut, int[] warnMaxOut) {
        int[] tireIds = {TIRE_LF, TIRE_RF, TIRE_LR, TIRE_RR};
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
                pressuresOut[i] = pFresh ? cachedTireKpa[i] : Float.NaN;
                warns[i] = wFresh ? cachedTireWarn[i] : -1;
            }
        }
        int max = -1;
        for (int w : warns) if (w > max) max = w;
        warnMaxOut[0] = max;
    }

    public void pollTripData() {
        if (tripDataObj == null) return;
        if (getAvgEnergyMethod != null) {
            try { updateAvgEnergyCache(getAvgEnergyMethod.invoke(tripDataObj)); } catch (Throwable ignored) {}
        }
        if (getDrivingInfoMethod != null) {
            try { updateDrivingInfoCache(getDrivingInfoMethod.invoke(tripDataObj)); } catch (Throwable ignored) {}
        }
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

    private void updateAvgEnergyCache(Object info) {
        if (info == null) return;
        TripCache prev = tripCache;
        tripCache = new TripCache(
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getAvgFuelConsumption"), 0f, 50f),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getAvgEleConsumption"), 0f, 100f),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getAvgEnergyFeedback"), -100f, 100f),
                prev.tripFuel, prev.tripEle, prev.tripDistKm, prev.tripDistDayKm,
                prev.tripElePct, prev.tripDistEleKm, prev.tripDistFuelKm, prev.tripDurationSec);
    }

    private void updateDrivingInfoCache(Object info) {
        if (info == null) return;
        TripCache prev = tripCache;
        long durSec = convertTripDurationMsToSec(invokeLong(info, "getTripDuration"));
        long resolvedDurSec = durSec >= 0L ? durSec : prev.tripDurationSec;
        tripCache = new TripCache(
                prev.avgFuel, prev.avgEle, prev.avgFeedback,
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getTripFuelConsumption"), 0f, 200f),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getTripEleConsumption"), 0f, 200f),
                convertTripDistanceMetersToKm(invokeFloat(info, "getTripDistance")),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getTripDistanceInCurrentDay"), 0f, 50_000f),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getEleDrivingPercentage"), 0f, 100f),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getTripDistanceByEle"), 0f, 100_000f),
                DimSignalMapper.sanitizeRange(invokeFloat(info, "getTripDistanceByFuel"), 0f, 100_000f),
                resolvedDurSec);
    }

    public static float convertTripDistanceMetersToKm(float meters) {
        return Float.isFinite(meters) ? DimSignalMapper.sanitizeRange(meters / 1000f, 0f, 100_000f) : Float.NaN;
    }

    public static long convertTripDurationMsToSec(long ms) {
        return ms >= 0L ? (ms / 1000L) : -1L;
    }

    private void registerSensorListener() {
        if (sensorObj == null || sensorListenerProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.sensor.ISensor$ISensorListener");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return VhalSignalProvider.handleObjectMethod(proxy, method, args, "DimSensorListener");
                }
                String m = method.getName();
                long now = SystemClock.elapsedRealtime();
                SignalSink s = sink;
                if ("onSensorEventChanged".equals(m) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] instanceof Number) {
                    int type = ((Number) args[0]).intValue();
                    int val = ((Number) args[1]).intValue();
                    if (type == SENSOR_GEAR && s != null) {
                        String g = DimSignalMapper.mapGearCode(val);
                        if (!g.isEmpty()) s.onSample(SignalSample.ofString(SignalKey.GEAR, g, SignalSource.ADAPT_API, now));
                    }
                } else if ("onSensorValueChanged".equals(m) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] instanceof Number) {
                    int type = ((Number) args[0]).intValue();
                    float val = ((Number) args[1]).floatValue();
                    if (s == null) return null;
                    if (type == SENSOR_GEAR) {
                        String g = DimSignalMapper.mapGearCode(Math.round(val));
                        if (!g.isEmpty()) s.onSample(SignalSample.ofString(SignalKey.GEAR, g, SignalSource.ADAPT_API, now));
                    } else if (type == SENSOR_CAR_SPEED && Float.isFinite(val) && val >= 0f && val < 115f) {
                        s.onSample(SignalSample.ofFloat(SignalKey.SPEED_KMH, val * 3.6f, SignalSource.ADAPT_API, now));
                    } else if (type == SENSOR_RPM && Float.isFinite(val) && val >= 0f && val <= 15000f) {
                        s.onSample(SignalSample.ofFloat(SignalKey.RPM, val, SignalSource.ADAPT_API, now));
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
            sensorListenerProxy = proxy;
        } catch (Throwable t) {
            LogUtils.d(TAG, "AdaptAPI sensor listener skipped: " + t.getMessage());
        }
    }

    private void registerFunctionWatcher() {
        if (funcObj == null || funcWatcherProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.base.ICarFunction$IFunctionValueWatcher");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return VhalSignalProvider.handleObjectMethod(proxy, method, args, "DimFuncWatcher");
                }
                String m = method.getName();
                if (("onFunctionValueChanged".equals(m) || "onCustomizeFunctionValueChanged".equals(m)
                        || "onFunctionChanged".equals(m)) && onMediumDirty != null) {
                    onMediumDirty.run();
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

    private void registerTpmsMonitor() {
        if (tpmsObj == null || tpmsMonitorProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.tpms.TPMS$ITireStateMonitor");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return VhalSignalProvider.handleObjectMethod(proxy, method, args, "DimTpmsMonitor");
                }
                if ("onTireStateChanged".equals(method.getName()) && args != null && args.length >= 2
                        && args[0] instanceof Number && args[1] != null) {
                    int tireId = ((Number) args[0]).intValue();
                    int idx = tireId == TIRE_LF ? 0 : (tireId == TIRE_RF ? 1 : (tireId == TIRE_LR ? 2 : (tireId == TIRE_RR ? 3 : -1)));
                    if (idx >= 0) {
                        float[] parsed = parseTireState(args[1]);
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
                        if (onMediumDirty != null) onMediumDirty.run();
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

    private void registerTripListener() {
        if (tripDataObj == null || tripListenerProxy != null) return;
        try {
            Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.hev.ITripData$ITripListener");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return VhalSignalProvider.handleObjectMethod(proxy, method, args, "DimTripListener");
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

    private void unregisterListeners() {
        if (sensorObj != null && sensorListenerProxy != null) {
            try {
                Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.car.sensor.ISensor$ISensorListener");
                sensorObj.getClass().getMethod("unregisterListener", cls).invoke(sensorObj, sensorListenerProxy);
            } catch (Throwable ignored) {}
            sensorListenerProxy = null;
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
}
