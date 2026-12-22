package com.uestcit.jimu.dimcast.bridge;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.content.res.Configuration;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import com.ecarx.log.LogUtils;
import java.lang.reflect.Method;

/**
 * Reflection-safe observer for night mode + verified 820A (DCY11-753) AdaptAPI telemetry.
 * Constants verified against {@code ecarx.adapterapi} and {@code com.uestcit.jimu.autotask}:
 * <ul>
 *   <li>{@code ISensor}: speed ({@code 0x100100}), gear EventSensor ({@code 0x200200}),
 *       rpm ({@code 0x100900}), fuel ({@code 0x100600} = mL on 820A；百分比 =
 *       raw / {@code ICarInfo.FLT_INFO_FUEL_CAPACITY}), EV battery ({@code 0x100A00}),
 *       endurance ({@code 0x100800}/{@code 0x101800}/{@code 0x101900}), odometer ({@code 0x100700}),
 *       ambient/indoor/coolant temp (0.5C raw, scale=2), handbrake ({@code 0x200300})。
 *       Continuous {@code -1} = unsupported / no signal。</li>
 *   <li>{@code IDriveMode.DM_FUNC_DRIVE_MODE_SELECT = 0x22010100}</li>
 *   <li>{@code TPMS.create(ctx)}: TIRE_ID LF=1, LR=2, RF=3, RR=4 (kPa, warning level 0..3)</li>
 *   <li>{@code IBcm.BCM_FUNC_DOOR = 0x21020100} queried per {@code VehicleDoor} zone</li>
 *   <li>{@code Device.getDayNightMode().getDayNight()}: DISPLAY_DAY=1, DISPLAY_NIGHT=2</li>
 * </ul>
 */
public final class DimVehicleObserver {
    private static final String TAG = "DimVehicleObs";
    private static final long FAST_POLL_MS = 1000L;
    private static final long IDLE_POLL_MS = 4000L;
    private static final int EXTENDED_EVERY_N = 4;

    // ISensor verified constants (com.ecarx.xui.adaptapi.car.sensor.ISensor)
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

    // ISensorEvent verified constants
    private static final int GEAR_NEUTRAL = 0x200210;
    private static final int GEAR_DRIVE = 0x200220;
    private static final int GEAR_PARK = 0x200230;
    private static final int GEAR_REVERSE = 0x200240;
    private static final int GEAR_FIRST = 0x200201;
    private static final int GEAR_TENTH = 0x20020A;
    private static final int HANDBRAKE_LOCK = 0x200301;
    private static final int HANDBRAKE_UNLOCK = 0x200302;
    private static final int DAY_NIGHT_NIGHT = 0x201002;

    // IDriveMode verified constant
    private static final int DM_FUNC_DRIVE_MODE_SELECT = 0x22010100;

    // IBcm + VehicleDoor / VehicleWindow verified constants
    private static final int BCM_FUNC_DOOR = 0x21020100;
    private static final int BCM_FUNC_DOOR_LOCK = 0x21020200;
    private static final int BCM_FUNC_WINDOW_POS = 0x21030300;
    private static final int DOOR_OPEN = 1;
    private static final int[] DOOR_ZONES = {1, 4, 16, 64, 0x10000000, 0x20000000};
    private static final String[] DOOR_NAMES = {"主驾门", "副驾门", "左后门", "右后门", "机盖", "尾门"};
    private static final int[] LOCK_ZONES = {1, 4, 16, 64};
    private static final int[] WINDOW_ZONES = {16, 32, 256, 512};
    private static final String[] WINDOW_NAMES = {"左前窗", "右前窗", "左后窗", "右后窗"};

    // ISensor AQI verified constants (adaptapi-car.md)
    private static final int SENSOR_AQI_AMBIENT = 1049600;
    private static final int SENSOR_AQI_INDOOR = 1049856;
    private static final int SENSOR_AQI_LEVEL_AMBIENT = 2106112;
    private static final int SENSOR_AQI_LEVEL_INDOOR = 2106368;

    // Phase 5 verified ISensor expanded constants (ecarx.adapterapi ISensor.java)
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
    private static final int SENSOR_ENGINE_STATE = 2102784;
    private static final int SENSOR_WARN_FUEL_RED = 3145984;
    private static final int SENSOR_WARN_EV_BATTERY_LOW = 3146240;
    private static final int SENSOR_WARN_ENGINE_OIL_PRESSURE = 3146496;
    private static final int SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH = 3146752;
    private static final int SENSOR_WARN_TRANSMISSION_TEMP_HIGH = 3147008;

    // ISensorEvent constants (ecarx.adapterapi ISensorEvent.java)
    private static final int IGN_LOCK = 2097410;
    private static final int IGN_OFF = 2097411;
    private static final int IGN_ACC = 2097412;
    private static final int IGN_ON = 2097413;
    private static final int IGN_START = 2097414;
    private static final int IGN_DRIVING = 2097415;
    private static final int ENGINE_STOP = 2102785;
    private static final int ENGINE_CRANKING = 2102786;
    private static final int ENGINE_STOPPING = 2102787;
    private static final int ENGINE_RUNNING = 2102788;
    private static final int ENGINE_FAULT = 2102789;
    private static final int OIL_OK = 2098177;
    private static final int OIL_LOW_1 = 2098178;
    private static final int OIL_LOW_2 = 2098179;
    private static final int OIL_HIGH = 2098180;
    private static final int BELT_UNBUCKLED = 2101761;
    private static final int BELT_BUCKLED = 2101762;
    private static final int WARN_ON = 3145729;
    private static final int WARN_LEVEL_1 = 3145730;
    private static final int WARN_LEVEL_2 = 3145731;

    // ICarInfo float info (tank / pack capacity; 820A returns mL / Wh-class floats)
    private static final int FLT_INFO_FUEL_CAPACITY = 2097408; // 0x200100
    private static final int FLT_INFO_EV_BATTERY_CAPACITY = 2097664; // 0x200200
    /** DCY11/820A OEM tank when AdaptAPI capacity is unavailable (verified 55000 mL). */
    private static final float FALLBACK_FUEL_CAPACITY_ML = 55000f;

    // VHAL VehiclePropertyIds (fallback hex verified against VhalSensorCatalog / 820A dumpsys)
    private static final int VHAL_ENGINE_OIL_TEMP_DEFAULT = 0x11600304;
    private static final int VHAL_ENV_OUTSIDE_TEMP_DEFAULT = 291505923; // ENV_OUTSIDE_TEMPERATURE
    private static final int VHAL_GEAR_SELECTION_DEFAULT = 289408000; // GEAR_SELECTION
    private static final int VHAL_FUEL_LEVEL_DEFAULT = 0x11600307; // FUEL_LEVEL (mL-class)
    private static final int VHAL_INFO_FUEL_CAPACITY_DEFAULT = 0x11600104; // INFO_FUEL_CAPACITY
    private static final int VHAL_PERF_ODOMETER_DEFAULT = 0x11600204; // PERF_ODOMETER km
    private static final int VHAL_PERF_VEHICLE_SPEED_DEFAULT = 0x11600207; // PERF_VEHICLE_SPEED m/s
    private static final int VHAL_ENGINE_RPM_DEFAULT = 0x11600305; // ENGINE_RPM
    private static final int VHAL_EV_BATTERY_LEVEL_DEFAULT = 0x11600309; // EV_BATTERY_LEVEL
    private static final int VHAL_RANGE_REMAINING_DEFAULT = 291504904; // RANGE_REMAINING (may be absent)
    private static final int VHAL_INFO_EV_BATTERY_CAPACITY_DEFAULT = 291504390;
    private static final int VHAL_PARKING_BRAKE_ON_DEFAULT = 287310850; // PARKING_BRAKE_ON
    // android.car.hardware.CarSensorEvent gear bitmasks
    private static final int VHAL_GEAR_NEUTRAL = 1;
    private static final int VHAL_GEAR_REVERSE = 2;
    private static final int VHAL_GEAR_PARK = 4;
    private static final int VHAL_GEAR_DRIVE = 8;
    private static final int VHAL_GEAR_FIRST = 16;

    // HVAC verified constants (api-hvac.md)
    private static final int HVAC_FUNC_POWER = 0x10010100;
    private static final int HVAC_FUNC_AUTO = 0x10010200;
    private static final int HVAC_FUNC_FAN = 0x10020100;
    private static final int HVAC_FUNC_CIRC = 0x10030100;
    private static final int HVAC_CIRC_INNER = 0x10030101;
    private static final int HVAC_CIRC_OUTER = 0x10030102;
    private static final int HVAC_FUNC_TEMP = 0x10060100;
    private static final int HVAC_ZONE_DRIVER = 1;
    private static final int HVAC_ZONE_PASS = 4;

    // TPMS verified tire IDs
    private static final int TIRE_LF = 1;
    private static final int TIRE_LR = 2;
    private static final int TIRE_RF = 3;
    private static final int TIRE_RR = 4;

    private final Context appContext;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean started;
    private volatile boolean fastPolling = true;
    private int pollCount;
    private String lastLoggedDigest = "";

    private Object sensorObj;
    private Method getSensorLatestMethod;
    private Method getSensorEventMethod;

    private Object funcObj;
    private Method getFuncValueMethod;
    private Method getFuncValueZoneMethod;
    private Method getCustomizeFuncZoneMethod;

    private Object tpmsObj;
    private Method getTireStateMethod;

    private Object dayNightObj;
    private Method getDayNightMethod;

    private Object carInfoObj;
    private Method getCarInfoFloatMethod;
    private float cachedFuelCapacityMl = Float.NaN;
    private float cachedEvCapacity = Float.NaN;

    // AdaptAPI ITripData (ICar.getHevManager().getTripData())
    private Object tripDataObj;
    private Method getAvgEnergyMethod;
    private Method getDrivingInfoMethod;

    // VHAL android.car reflection (ENGINE_OIL_TEMP / charge rate / charge port connected)
    private Object vhalCarObj;
    private volatile Object vhalPropMgr;
    private Method vhalGetPropMethod;
    private boolean vhalInitTried;
    private int vhalPropOilTemp = VHAL_ENGINE_OIL_TEMP_DEFAULT;
    private int vhalPropOutsideTemp = VHAL_ENV_OUTSIDE_TEMP_DEFAULT;
    private int vhalPropGearSelection = VHAL_GEAR_SELECTION_DEFAULT;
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
    private boolean vhalDiagLogged;

    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            if (!started) return;
            pollOnce(pollCount == 0 || (pollCount % EXTENDED_EVERY_N) == 0);
            pollCount++;
            handler.postDelayed(this, fastPolling ? FAST_POLL_MS : IDLE_POLL_MS);
        }
    };

    public DimVehicleObserver(Context context) {
        this.appContext = context.getApplicationContext();
    }

    public void setFastPolling(boolean fast) {
        this.fastPolling = fast;
    }

    public void start() {
        if (started) return;
        started = true;
        pollCount = 0;
        updateNightFromConfig(appContext.getResources().getConfiguration());
        tryInitAdaptApi();
        tryInitVhal();
        handler.post(pollTask);
    }

    public void stop() {
        started = false;
        handler.removeCallbacks(pollTask);
        disconnectVhal();
    }

    public void updateNightFromConfig(Configuration cfg) {
        if (cfg == null) return;
        boolean cfgNight = (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        boolean deviceNight = readDeviceNight();
        DimDataHub.get().updateNightMode(cfgNight || deviceNight);
    }

    private void tryInitAdaptApi() {
        try {
            // Car.create returns ICar (runtime impl). Methods live on the instance / ICar, NOT on Car.class.
            Class<?> carCls = Class.forName("com.ecarx.xui.adaptapi.car.Car");
            Object carObj = carCls.getMethod("create", Context.class).invoke(null, appContext);
            if (carObj == null) {
                Log.println(Log.INFO, TAG, "AdaptAPI Car.create returned null");
            } else {
                Class<?> carRuntime = carObj.getClass();
                try {
                    sensorObj = carRuntime.getMethod("getSensorManager").invoke(carObj);
                    if (sensorObj != null) {
                        getSensorLatestMethod = sensorObj.getClass().getMethod("getSensorLatestValue", int.class);
                        getSensorEventMethod = sensorObj.getClass().getMethod("getSensorEvent", int.class);
                    }
                } catch (Throwable t) {
                    Log.println(Log.INFO, TAG, "AdaptAPI getSensorManager failed: " + t.getClass().getSimpleName()
                            + ": " + t.getMessage());
                }
                try {
                    funcObj = carRuntime.getMethod("getICarFunction").invoke(carObj);
                    if (funcObj != null) {
                        getFuncValueMethod = funcObj.getClass().getMethod("getFunctionValue", int.class);
                        try {
                            getFuncValueZoneMethod = funcObj.getClass().getMethod("getFunctionValue", int.class, int.class);
                        } catch (Throwable ignored) {
                        }
                        try {
                            getCustomizeFuncZoneMethod = funcObj.getClass().getMethod("getCustomizeFunctionValue", int.class, int.class);
                        } catch (Throwable ignored) {
                        }
                    }
                } catch (Throwable t) {
                    Log.println(Log.INFO, TAG, "AdaptAPI getICarFunction failed: " + t.getClass().getSimpleName()
                            + ": " + t.getMessage());
                }
                try {
                    carInfoObj = carRuntime.getMethod("getCarInfoManager").invoke(carObj);
                    if (carInfoObj != null) {
                        getCarInfoFloatMethod = carInfoObj.getClass().getMethod("getCarInfoFloat", int.class);
                        cachedFuelCapacityMl = readCarInfoFloat(FLT_INFO_FUEL_CAPACITY);
                        cachedEvCapacity = readCarInfoFloat(FLT_INFO_EV_BATTERY_CAPACITY);
                        Log.println(Log.INFO, TAG, "CarInfo fuelCapRaw=" + fmtDiag(cachedFuelCapacityMl)
                                + " evCapRaw=" + fmtDiag(cachedEvCapacity)
                                + " cls=" + carInfoObj.getClass().getName());
                    }
                } catch (Throwable t) {
                    Log.println(Log.INFO, TAG, "AdaptAPI getCarInfoManager failed: " + t.getClass().getSimpleName()
                            + ": " + t.getMessage());
                }
                try {
                    Object hevObj = carRuntime.getMethod("getHevManager").invoke(carObj);
                    if (hevObj != null) {
                        tripDataObj = hevObj.getClass().getMethod("getTripData").invoke(hevObj);
                        if (tripDataObj != null) {
                            try {
                                getAvgEnergyMethod = tripDataObj.getClass().getMethod("getLatestAvgEnergyInfo");
                            } catch (Throwable ignored) {
                            }
                            try {
                                getDrivingInfoMethod = tripDataObj.getClass().getMethod("getLatestDrivingInfo");
                            } catch (Throwable ignored) {
                            }
                        }
                    }
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable t) {
            Log.println(Log.INFO, TAG, "AdaptAPI Car unavailable: " + t.getClass().getSimpleName()
                    + ": " + t.getMessage());
            LogUtils.i(TAG, "AdaptAPI Car unavailable: " + t.getMessage());
        }

        try {
            Class<?> tpmsCls = Class.forName("com.ecarx.xui.adaptapi.tpms.TPMS");
            tpmsObj = tpmsCls.getMethod("create", Context.class).invoke(null, appContext);
            if (tpmsObj != null) {
                getTireStateMethod = tpmsObj.getClass().getMethod("getTireState", int.class);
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
        } catch (Throwable ignored) {
        }

        // Use Log.println (not Log.i): proguard-android-optimize strips Log.i as side-effect-free.
        String initMsg = "AdaptAPI init sensor=" + (sensorObj != null)
                + " func=" + (funcObj != null)
                + " zoneFunc=" + (getFuncValueZoneMethod != null)
                + " carInfo=" + (carInfoObj != null)
                + " fuelCapMl=" + fmtDiag(cachedFuelCapacityMl)
                + " evCap=" + fmtDiag(cachedEvCapacity)
                + " trip=" + (tripDataObj != null)
                + " tpms=" + (tpmsObj != null)
                + " dayNight=" + (dayNightObj != null);
        Log.println(Log.INFO, TAG, initMsg);
        LogUtils.i(TAG, initMsg);
    }

    private void tryInitVhal() {
        if (vhalInitTried) return;
        vhalInitTried = true;
        try {
            Class<?> propIdsCls = Class.forName("android.car.VehiclePropertyIds");
            vhalPropOilTemp = readStaticInt(propIdsCls, "ENGINE_OIL_TEMP", VHAL_ENGINE_OIL_TEMP_DEFAULT);
            vhalPropOutsideTemp = readStaticInt(propIdsCls, "ENV_OUTSIDE_TEMPERATURE", VHAL_ENV_OUTSIDE_TEMP_DEFAULT);
            vhalPropGearSelection = readStaticInt(propIdsCls, "GEAR_SELECTION", VHAL_GEAR_SELECTION_DEFAULT);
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

            final Class<?> carCls = Class.forName("android.car.Car");
            Method createCar = carCls.getMethod("createCar", Context.class, ServiceConnection.class);
            final Object[] holder = new Object[1];
            ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    try {
                        Object car = holder[0];
                        if (car == null || !started) return;
                        Object mgr = carCls.getMethod("getCarManager", String.class).invoke(car, "property");
                        if (mgr != null) {
                            vhalGetPropMethod = mgr.getClass().getMethod("getProperty", int.class, int.class);
                            vhalPropMgr = mgr;
                            if (!Float.isFinite(cachedFuelCapacityMl)) {
                                float vhalCap = readVhalFloat(vhalPropFuelCapacity);
                                // Accept only plausible passenger-car tank sizes in mL (reject e.g. 15000).
                                if (Float.isFinite(vhalCap) && vhalCap >= 20000f && vhalCap <= 100000f) {
                                    cachedFuelCapacityMl = vhalCap;
                                }
                            }
                            if (!Float.isFinite(cachedEvCapacity)) {
                                cachedEvCapacity = readVhalFloat(vhalPropEvCapacity);
                            }
                            String vhalMsg = "VHAL connected fuelId=0x" + Integer.toHexString(vhalPropFuelLevel)
                                    + " fuelCap=" + fmtDiag(cachedFuelCapacityMl)
                                    + " odoId=0x" + Integer.toHexString(vhalPropOdometer);
                            Log.println(Log.INFO, TAG, vhalMsg);
                            LogUtils.i(TAG, vhalMsg);
                            logVhalProbeOnce();
                        }
                    } catch (Throwable t) {
                        LogUtils.i(TAG, "VHAL manager unavailable: " + t.getMessage());
                    }
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    vhalPropMgr = null;
                }
            };
            Object car = createCar.invoke(null, appContext, conn);
            holder[0] = car;
            vhalCarObj = car;
            if (car != null) {
                carCls.getMethod("connect").invoke(car);
            }
        } catch (Throwable t) {
            LogUtils.i(TAG, "VHAL Car unavailable: " + t.getMessage());
        }
    }

    private void disconnectVhal() {
        Object car = vhalCarObj;
        vhalCarObj = null;
        vhalPropMgr = null;
        if (car != null) {
            try {
                car.getClass().getMethod("disconnect").invoke(car);
            } catch (Throwable ignored) {
            }
        }
    }

    private void pollOnce(boolean includeExtended) {
        float speedKmh = 0f;
        float sp = readContinuous(SENSOR_CAR_SPEED);
        if (!Float.isFinite(sp)) {
            // VHAL PERF_VEHICLE_SPEED is m/s.
            float mps = readVhalFloat(vhalPropVehicleSpeed);
            if (Float.isFinite(mps) && mps >= 0f) {
                sp = mps * 3.6f;
            }
        }
        if (Float.isFinite(sp) && sp >= 0f && sp < 400f) {
            speedKmh = sp;
        }

        String gear = mapGearCode(readEventOrFallback(SENSOR_GEAR, false));
        if (gear.isEmpty()) {
            gear = mapVhalGearCode(Math.round(readVhalFloat(vhalPropGearSelection)));
        }

        String mode = "";
        String modeLabel = "";
        if (funcObj != null && getFuncValueMethod != null) {
            try {
                Object dm = getFuncValueMethod.invoke(funcObj, DM_FUNC_DRIVE_MODE_SELECT);
                if (dm instanceof Integer) {
                    int v = (Integer) dm;
                    String label = mapDriveModeLabel(v);
                    if (!label.isEmpty()) {
                        mode = String.valueOf(v);
                        modeLabel = label;
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        DimDataHub.get().updateVehicleSignals(speedKmh, gear, mode, modeLabel);
        updateNightFromConfig(appContext.getResources().getConfiguration());

        if (!includeExtended) {
            return;
        }

        float rpm = sanitizeRange(readContinuous(SENSOR_RPM), 0f, 15000f);
        if (!Float.isFinite(rpm)) {
            rpm = sanitizeRange(readVhalFloat(vhalPropEngineRpm), 0f, 15000f);
        }
        // Prefer AdaptAPI; dimcast app UID often gets Car.create=null → fall back to VHAL.
        float fuelRaw = readContinuous(SENSOR_FUEL_LEVEL);
        if (!Float.isFinite(fuelRaw)) {
            fuelRaw = readVhalFloat(vhalPropFuelLevel);
        }
        if (!Float.isFinite(cachedFuelCapacityMl)) {
            cachedFuelCapacityMl = readCarInfoFloat(FLT_INFO_FUEL_CAPACITY);
        }
        if (!Float.isFinite(cachedFuelCapacityMl)) {
            float vhalCap = readVhalFloat(vhalPropFuelCapacity);
            if (Float.isFinite(vhalCap) && vhalCap >= 20000f && vhalCap <= 100000f) {
                cachedFuelCapacityMl = vhalCap;
            }
        }
        float fuelPct = normalizeFuelPercent(fuelRaw, cachedFuelCapacityMl);
        // Prefer AdaptAPI. On pure ICE, SENSOR_EV_BATTERY_LEVEL is -1 (unsupported);
        // VHAL EV_BATTERY_LEVEL often returns a stale 100% — only fall back when Car/sensor
        // itself is unavailable (sensorObj == null), not when AdaptAPI explicitly says no EV.
        float evRaw = readContinuous(SENSOR_EV_BATTERY_LEVEL);
        if (!Float.isFinite(evRaw) && sensorObj == null) {
            evRaw = readVhalFloat(vhalPropEvBatteryLevel);
        }
        if (!Float.isFinite(cachedEvCapacity) && sensorObj == null) {
            cachedEvCapacity = readVhalFloat(vhalPropEvCapacity);
        }
        float evPct = normalizeLevelPercent(evRaw, cachedEvCapacity);
        float fuelR = sanitizeRange(readContinuous(SENSOR_ENDURANCE_FUEL), 0f, 2000f);
        float evR = sanitizeRange(readContinuous(SENSOR_ENDURANCE_EV), 0f, 2000f);
        float rangeKm = sanitizeRange(readContinuous(SENSOR_ENDURANCE_MILEAGE), 0f, 3000f);
        if (!Float.isFinite(rangeKm)) {
            rangeKm = sanitizeRange(readVhalFloat(vhalPropRangeRemaining), 0f, 3000f);
        }
        if (!Float.isFinite(rangeKm)) {
            if (Float.isFinite(fuelR) || Float.isFinite(evR)) {
                rangeKm = (Float.isFinite(fuelR) ? fuelR : 0f) + (Float.isFinite(evR) ? evR : 0f);
            }
        }
        // Pure ICE: SENSOR_ENDURANCE_FUEL often returns -1 while total range is valid.
        if (!Float.isFinite(fuelR) && Float.isFinite(rangeKm) && !Float.isFinite(evR)) {
            fuelR = rangeKm;
        }
        float odoKm = sanitizeRange(readContinuous(SENSOR_ODOMETER), 0f, 2_000_000f);
        if (!Float.isFinite(odoKm)) {
            odoKm = sanitizeRange(readVhalFloat(vhalPropOdometer), 0f, 2_000_000f);
        }
        float ambRaw = readContinuous(SENSOR_TEMP_AMBIENT);
        float tempAmbientC = Float.isFinite(ambRaw) ? sanitizeRange(ambRaw / 2f, -60f, 80f) : Float.NaN;
        if (!Float.isFinite(tempAmbientC)) {
            tempAmbientC = sanitizeRange(readVhalFloat(vhalPropOutsideTemp), -60f, 80f);
        }
        float indRaw = readContinuous(SENSOR_TEMP_INDOOR);
        float tempIndoorC = Float.isFinite(indRaw) ? sanitizeRange(indRaw / 2f, -60f, 80f) : Float.NaN;
        float coolRaw = readContinuous(SENSOR_COOLANT_TEMP);
        float coolantTempC = Float.isFinite(coolRaw) ? sanitizeRange(coolRaw / 2f, -40f, 200f) : Float.NaN;

        String handbrake = mapHandbrakeCode(readEventOrFallback(SENSOR_HANDBRAKE, true));
        if (handbrake.isEmpty()) {
            // AdaptAPI HANDBRAKE is notavailable on DCY11; VHAL PARKING_BRAKE_ON is present.
            float pb = readVhalFloat(vhalPropParkingBrake);
            if (Float.isFinite(pb)) {
                handbrake = Math.round(pb) == 1 ? "拉起" : "松开";
            }
        }

        float[] fl = readTire(TIRE_LF);
        float[] fr = readTire(TIRE_RF);
        float[] rl = readTire(TIRE_LR);
        float[] rr = readTire(TIRE_RR);
        int warnMax = maxInt((int) fl[1], (int) fr[1], (int) rl[1], (int) rr[1]);

        String doorLabel = readOpenDoors();
        boolean doorOpen = !doorLabel.isEmpty();

        DimDataHub.get().updateExtendedTelemetry(
                rpm, fuelPct, evPct, rangeKm, odoKm,
                tempAmbientC, tempIndoorC, coolantTempC, handbrake,
                fl[0], fr[0], rl[0], rr[0], warnMax,
                doorOpen, doorLabel);

        // Phase 4 verified AQI / HVAC / lock / window polling (extended cadence only)
        float aqiAmb = sanitizeRange(readContinuous(SENSOR_AQI_AMBIENT), 0f, 1000f);
        float aqiInd = sanitizeRange(readContinuous(SENSOR_AQI_INDOOR), 0f, 1000f);
        int aqiAmbLvl = readEventOrFallback(SENSOR_AQI_LEVEL_AMBIENT, false);
        int aqiIndLvl = readEventOrFallback(SENSOR_AQI_LEVEL_INDOOR, false);

        int hvacPwrRaw = readFunc(HVAC_FUNC_POWER);
        String hvacPower = hvacPwrRaw == 1 ? "开" : (hvacPwrRaw == 0 ? "关" : "");
        int hvacAutoRaw = readFunc(HVAC_FUNC_AUTO);
        String hvacAuto = hvacAutoRaw == 1 ? "AUTO" : (hvacAutoRaw == 0 ? "手动" : "");
        int hvacFanRaw = readFunc(HVAC_FUNC_FAN);
        int hvacFan = hvacFanRaw == 0 ? 0
                : (hvacFanRaw >= HVAC_FUNC_FAN + 1 && hvacFanRaw <= HVAC_FUNC_FAN + 7 ? (hvacFanRaw - HVAC_FUNC_FAN) : -1);
        int hvacCircRaw = readFunc(HVAC_FUNC_CIRC);
        String hvacCirc = hvacCircRaw == HVAC_CIRC_INNER ? "内循环" : (hvacCircRaw == HVAC_CIRC_OUTER ? "外循环" : "");
        float hvacTempDrv = sanitizeRange(readCustomizeFuncZone(HVAC_FUNC_TEMP, HVAC_ZONE_DRIVER), 10f, 40f);
        float hvacTempPass = sanitizeRange(readCustomizeFuncZone(HVAC_FUNC_TEMP, HVAC_ZONE_PASS), 10f, 40f);

        boolean[] lockRes = readAllDoorsLocked();
        boolean allLocked = lockRes[0];
        String lockLabel = lockRes[1] ? (allLocked ? "已落锁" : "未锁") : "";

        float winFL = readWindowPos(WINDOW_ZONES[0]);
        float winFR = readWindowPos(WINDOW_ZONES[1]);
        float winRL = readWindowPos(WINDOW_ZONES[2]);
        float winRR = readWindowPos(WINDOW_ZONES[3]);
        String windowLabel = formatOpenWindows(winFL, winFR, winRL, winRR);
        boolean windowOpen = !windowLabel.isEmpty();

        DimDataHub.get().updateCabinTelemetry(
                aqiAmb, aqiInd, aqiAmbLvl, aqiIndLvl,
                hvacPower, hvacAuto, hvacFan, hvacCirc, hvacTempDrv, hvacTempPass,
                allLocked, lockLabel,
                winFL, winFR, winRL, winRR, windowOpen, windowLabel);

        // Phase 5 HEV ITripData (avg/trip fuel & ele consumption) + VHAL oil temp + autotask ISensor
        float avgFuel = Float.NaN;
        float avgEle = Float.NaN;
        float avgFeedback = Float.NaN;
        float tripFuel = Float.NaN;
        float tripEle = Float.NaN;
        float tripDistKm = Float.NaN;
        float tripDistDayKm = Float.NaN;
        float tripElePct = Float.NaN;
        if (tripDataObj != null) {
            if (getAvgEnergyMethod != null) {
                try {
                    Object info = getAvgEnergyMethod.invoke(tripDataObj);
                    if (info != null) {
                        avgFuel = sanitizeRange(invokeFloat(info, "getAvgFuelConsumption"), 0f, 50f);
                        avgEle = sanitizeRange(invokeFloat(info, "getAvgEleConsumption"), 0f, 100f);
                        avgFeedback = sanitizeRange(invokeFloat(info, "getAvgEnergyFeedback"), -100f, 100f);
                    }
                } catch (Throwable ignored) {
                }
            }
            if (getDrivingInfoMethod != null) {
                try {
                    Object info = getDrivingInfoMethod.invoke(tripDataObj);
                    if (info != null) {
                        tripFuel = sanitizeRange(invokeFloat(info, "getTripFuelConsumption"), 0f, 50f);
                        tripEle = sanitizeRange(invokeFloat(info, "getTripEleConsumption"), 0f, 100f);
                        tripDistKm = sanitizeRange(invokeFloat(info, "getTripDistance"), 0f, 100_000f);
                        tripDistDayKm = sanitizeRange(invokeFloat(info, "getTripDistanceInCurrentDay"), 0f, 50_000f);
                        tripElePct = sanitizeRange(invokeFloat(info, "getEleDrivingPercentage"), 0f, 100f);
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        float oilTempC = sanitizeRange(readVhalFloat(vhalPropOilTemp), -40f, 220f);
        float chargeRate = sanitizeRange(readVhalFloat(vhalPropChargeRate), -500f, 500f);
        float chargeConnRaw = readVhalFloat(vhalPropChargeConnected);
        boolean chargeConnected = Float.isFinite(chargeConnRaw) && Math.round(chargeConnRaw) == 1;

        float pm25Amb = sanitizeRange(readContinuous(SENSOR_PM25_AMBIENT), 0f, 2000f);
        float pm25Ind = sanitizeRange(readContinuous(SENSOR_PM25_INDOOR), 0f, 2000f);
        float co2Ind = sanitizeRange(readContinuous(SENSOR_CO2_INDOOR), 0f, 10000f);
        float rain = sanitizeRange(readContinuous(SENSOR_RAIN), 0f, 100f);
        float accelPct = sanitizeRange(readContinuous(SENSOR_ACCELERATOR_DEPTH), 0f, 100f);
        float brakePct = sanitizeRange(readContinuous(SENSOR_BRAKE_DEPTH), 0f, 100f);
        float steerAngle = sanitizeRange(readContinuous(SENSOR_STEERING_ANGLE), -720f, 720f);
        float accelMps2 = sanitizeRange(readContinuous(SENSOR_CAR_ACCEL), -30f, 30f);

        String engineState = mapEngineState(readEventOrFallback(SENSOR_ENGINE_STATE, false));
        String ignitionState = mapIgnitionState(readEventOrFallback(SENSOR_IGNITION_STATE, false));
        String oilLevel = mapOilLevel(readEventOrFallback(SENSOR_ENGINE_OIL_LEVEL, false));
        int drvBeltCode = readEventOrFallback(SENSOR_SAFE_BELT_DRIVER, true);
        String beltDriver = mapBeltState(drvBeltCode);
        String beltPassenger = mapBeltState(readEventOrFallback(SENSOR_SAFE_BELT_PASSENGER, true));
        boolean beltUnbuckled = drvBeltCode == BELT_UNBUCKLED;

        boolean warnFuelLow = isWarningActive(readEventOrFallback(SENSOR_WARN_FUEL_RED, true));
        boolean warnEvLow = isWarningActive(readEventOrFallback(SENSOR_WARN_EV_BATTERY_LOW, true));
        boolean warnOilPressure = isWarningActive(readEventOrFallback(SENSOR_WARN_ENGINE_OIL_PRESSURE, true));
        boolean warnCoolantHigh = isWarningActive(readEventOrFallback(SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH, true));
        boolean warnTransTempHigh = isWarningActive(readEventOrFallback(SENSOR_WARN_TRANSMISSION_TEMP_HIGH, true));

        DimDataHub.get().updatePowerAndTripTelemetry(
                fuelR, evR,
                avgFuel, avgEle, avgFeedback,
                tripFuel, tripEle, tripDistKm, tripDistDayKm, tripElePct,
                oilTempC, chargeRate, chargeConnected,
                pm25Amb, pm25Ind, co2Ind, rain,
                accelPct, brakePct, steerAngle, accelMps2,
                engineState, ignitionState, oilLevel, beltDriver, beltPassenger, beltUnbuckled,
                warnFuelLow, warnEvLow, warnOilPressure, warnCoolantHigh, warnTransTempHigh);

        String digest = "spd=" + Math.round(speedKmh)
                + " gear=" + (gear.isEmpty() ? "-" : gear)
                + " dm=" + (modeLabel.isEmpty() ? "-" : modeLabel)
                + " rpm=" + fmtDiag(rpm)
                + " fuel=" + fmtDiag(fuelPct)
                + " ev=" + fmtDiag(evPct)
                + " rng=" + fmtDiag(rangeKm)
                + " rngF=" + fmtDiag(fuelR)
                + " rngE=" + fmtDiag(evR)
                + " odo=" + fmtDiag(odoKm)
                + " tamb=" + fmtDiag(tempAmbientC)
                + " oilT=" + fmtDiag(oilTempC)
                + " afuel=" + fmtDiag1(avgFuel)
                + " aele=" + fmtDiag1(avgEle)
                + " hb=" + (handbrake.isEmpty() ? "-" : handbrake)
                + " belt=" + (beltDriver.isEmpty() ? "-" : beltDriver)
                + " eng=" + (engineState.isEmpty() ? "-" : engineState)
                + " tire=" + fmtDiag(fl[0]) + "/" + fmtDiag(fr[0]) + "/" + fmtDiag(rl[0]) + "/" + fmtDiag(rr[0])
                + " w=" + warnMax
                + " door=" + (doorLabel.isEmpty() ? "closed" : doorLabel);
        if (!digest.equals(lastLoggedDigest)) {
            lastLoggedDigest = digest;
            Log.println(Log.INFO, TAG, "Telemetry " + digest);
            LogUtils.i(TAG, "Telemetry " + digest);
        }
    }

    private float readContinuous(int type) {
        if (sensorObj == null || getSensorLatestMethod == null) return Float.NaN;
        try {
            Object v = getSensorLatestMethod.invoke(sensorObj, type);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                // AdaptAPI uses -1 as "unsupported / no signal" for continuous sensors.
                if (!Float.isFinite(f) || f == -1f) return Float.NaN;
                return f;
            }
        } catch (Throwable ignored) {
        }
        return Float.NaN;
    }

    private float readCarInfoFloat(int infoId) {
        if (carInfoObj == null || getCarInfoFloatMethod == null) return Float.NaN;
        try {
            Object v = getCarInfoFloatMethod.invoke(carInfoObj, infoId);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                if (!Float.isFinite(f) || f <= 0f) return Float.NaN;
                return f;
            }
        } catch (Throwable ignored) {
        }
        return Float.NaN;
    }

    /**
     * 820A DCY11: {@code SENSOR_TYPE_FUEL_LEVEL} returns remaining fuel in millilitres.
     * When raw already looks like a percent (0..100), keep it; otherwise divide by tank capacity.
     * If AdaptAPI capacity is missing / VHAL capacity is implausible, fall back to
     * {@link #FALLBACK_FUEL_CAPACITY_ML} (55 L) so mL readings still render.
     */
    public static float normalizeFuelPercent(float rawMlOrPct, float capacityMl) {
        if (!Float.isFinite(rawMlOrPct) || rawMlOrPct < 0f) return Float.NaN;
        if (rawMlOrPct <= 100f) {
            return sanitizeRange(rawMlOrPct, 0f, 100f);
        }
        float cap = capacityMl;
        if (!Float.isFinite(cap) || cap <= 100f || cap < 20000f || cap > 100000f) {
            cap = FALLBACK_FUEL_CAPACITY_ML;
        }
        float pct = rawMlOrPct * 100f / cap;
        // Wrong-unit capacity (e.g. VHAL 15000 with 32000 mL remaining) → retry OEM fallback.
        if (pct > 100.5f && Math.abs(cap - FALLBACK_FUEL_CAPACITY_ML) > 1f) {
            pct = rawMlOrPct * 100f / FALLBACK_FUEL_CAPACITY_ML;
        }
        return sanitizeRange(pct, 0f, 100f);
    }

    /** EV battery: prefer percent when raw ∈ [0,100]; else raw/capacity when capacity looks absolute. */
    public static float normalizeLevelPercent(float raw, float capacity) {
        if (!Float.isFinite(raw) || raw < 0f) return Float.NaN;
        if (raw <= 100f) {
            return sanitizeRange(raw, 0f, 100f);
        }
        if (Float.isFinite(capacity) && capacity > 100f) {
            return sanitizeRange(raw * 100f / capacity, 0f, 100f);
        }
        return Float.NaN;
    }

    public static String mapVhalGearCode(int code) {
        if (code == VHAL_GEAR_PARK) return "P";
        if (code == VHAL_GEAR_REVERSE) return "R";
        if (code == VHAL_GEAR_NEUTRAL) return "N";
        if (code == VHAL_GEAR_DRIVE) return "D";
        if (code >= VHAL_GEAR_FIRST) {
            int gear = 1;
            for (int bit = VHAL_GEAR_FIRST; bit <= (VHAL_GEAR_FIRST << 9); bit <<= 1) {
                if (code == bit) return String.valueOf(gear);
                gear++;
            }
        }
        return "";
    }

    private int readEventOrFallback(int type, boolean allowBinary) {
        if (sensorObj == null) return -1;
        if (getSensorEventMethod != null) {
            try {
                Object v = getSensorEventMethod.invoke(sensorObj, type);
                if (v instanceof Integer && (Integer) v >= 0) {
                    return (Integer) v;
                }
            } catch (Throwable ignored) {
            }
        }
        float latest = readContinuous(type);
        if (!Float.isFinite(latest)) return -1;
        int rounded = Math.round(latest);
        if (allowBinary && (rounded == 0 || rounded == 1)) {
            return rounded;
        }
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
            } catch (Throwable ignored) {
            }
        }
        int sensorDn = readEventOrFallback(SENSOR_DAY_NIGHT, false);
        return sensorDn == DAY_NIGHT_NIGHT;
    }

    /** Returns [pressureKpaOrNaN, warningLevelOrMinus1]. */
    private float[] readTire(int tireId) {
        if (tpmsObj == null || getTireStateMethod == null) {
            return new float[]{Float.NaN, -1f};
        }
        try {
            Object state = getTireStateMethod.invoke(tpmsObj, tireId);
            if (state == null) return new float[]{Float.NaN, -1f};
            float pressure = Float.NaN;
            int warn = -1;
            try {
                Object p = state.getClass().getMethod("getPressure").invoke(state);
                if (p instanceof Number) {
                    float pv = ((Number) p).floatValue();
                    // OEM often returns Float.MIN_VALUE (1.4E-45) as "no reading";
                    // require a plausible kPa band so gauges do not show 0/0/0/0.
                    if (Float.isFinite(pv) && pv >= 50f && pv < 1000f) pressure = pv;
                }
            } catch (Throwable ignored) {
            }
            try {
                Object w = state.getClass().getMethod("getTireWarning").invoke(state);
                if (w instanceof Number) {
                    int wv = ((Number) w).intValue();
                    if (wv >= 0 && wv <= 3) warn = wv;
                }
            } catch (Throwable ignored) {
            }
            return new float[]{pressure, warn};
        } catch (Throwable ignored) {
            return new float[]{Float.NaN, -1f};
        }
    }

    private int readFunc(int funcId) {
        if (funcObj == null || getFuncValueMethod == null) return -1;
        try {
            Object v = getFuncValueMethod.invoke(funcObj, funcId);
            if (v instanceof Integer) return (Integer) v;
        } catch (Throwable ignored) {
        }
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
        } catch (Throwable ignored) {
        }
        return Float.NaN;
    }

    /** Returns [allLocked, hasValidReading]. */
    private boolean[] readAllDoorsLocked() {
        if (funcObj == null || getFuncValueZoneMethod == null) return new boolean[]{false, false};
        int valid = 0;
        int locked = 0;
        for (int z : LOCK_ZONES) {
            try {
                Object v = getFuncValueZoneMethod.invoke(funcObj, BCM_FUNC_DOOR_LOCK, z);
                if (v instanceof Integer) {
                    int iv = (Integer) v;
                    if (iv == 0 || iv == 1) {
                        valid++;
                        if (iv == 1) locked++;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return new boolean[]{valid > 0 && locked == valid, valid > 0};
    }

    private float readWindowPos(int zone) {
        if (funcObj == null || getFuncValueZoneMethod == null) return Float.NaN;
        try {
            Object v = getFuncValueZoneMethod.invoke(funcObj, BCM_FUNC_WINDOW_POS, zone);
            if (v instanceof Integer) {
                int iv = (Integer) v;
                if (iv >= 0 && iv <= 100) return iv;
            }
        } catch (Throwable ignored) {
        }
        return Float.NaN;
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
        if (funcObj == null || getFuncValueZoneMethod == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < DOOR_ZONES.length; i++) {
            try {
                Object v = getFuncValueZoneMethod.invoke(funcObj, BCM_FUNC_DOOR, DOOR_ZONES[i]);
                if (v instanceof Integer && (Integer) v == DOOR_OPEN) {
                    if (sb.length() > 0) sb.append("/");
                    sb.append(DOOR_NAMES[i]);
                }
            } catch (Throwable ignored) {
            }
        }
        return sb.toString();
    }

    public static String mapGearCode(int code) {
        if (code == GEAR_PARK) return "P";
        if (code == GEAR_REVERSE) return "R";
        if (code == GEAR_NEUTRAL) return "N";
        if (code == GEAR_DRIVE) return "D";
        if (code >= GEAR_FIRST && code <= GEAR_TENTH) {
            return String.valueOf(code - GEAR_FIRST + 1);
        }
        return "";
    }

    private static String mapHandbrakeCode(int code) {
        if (code == HANDBRAKE_LOCK) return "拉起";
        if (code == HANDBRAKE_UNLOCK) return "松开";
        return "";
    }

    public static String mapDriveModeLabel(int raw) {
        switch (raw) {
            case 0x22010101: return "ECO";
            case 0x22010102: return "COMFORT";
            case 0x22010103: return "SPORT";
            case 0x22010104: return "XC";
            case 0x22010105: return "HDC";
            case 0x22010106: return "PURE";
            case 0x22010107: return "HYBRID";
            case 0x22010108: return "POWER";
            case 0x22010109: return "SNOW";
            case 0x2201010A: return "MUD";
            case 0x2201010B: return "ROCK";
            case 0x2201010C: return "PHEV";
            case 0x2201010D: return "SAND";
            case 0x2201010E: return "AWD";
            case 0x2201010F: return "SAVE";
            case 0x22010110: return "ECO-HEV";
            case 0x22010111: return "NORMAL";
            case 0x22010112: return "eAWD";
            case 0x22010113: return "OFFROAD";
            case 0x22010114: return "ECO+";
            case 0x22010115: return "SPORT+";
            case 0x22010140: return "CUSTOM";
            default: return "";
        }
    }

    private static float sanitizeRange(float v, float lo, float hi) {
        if (!Float.isFinite(v) || v < lo || v > hi) return Float.NaN;
        return v;
    }

    private static int maxInt(int... vals) {
        int max = -1;
        for (int v : vals) {
            if (v > max) max = v;
        }
        return max;
    }

    private static String fmtDiag(float v) {
        return Float.isFinite(v) ? String.valueOf(Math.round(v)) : "-";
    }

    private static String fmtDiag1(float v) {
        return Float.isFinite(v) ? String.format(java.util.Locale.US, "%.1f", v) : "-";
    }

    /** One-shot dump of VHAL status/value for fields that often show as "-". */
    private void logVhalProbeOnce() {
        if (vhalDiagLogged) return;
        vhalDiagLogged = true;
        String msg = "VHAL probe"
                + " rpm=" + describeVhalProp(vhalPropEngineRpm)
                + " oilT=" + describeVhalProp(vhalPropOilTemp)
                + " tamb=" + describeVhalProp(vhalPropOutsideTemp)
                + " pb=" + describeVhalProp(vhalPropParkingBrake)
                + " gear=" + describeVhalProp(vhalPropGearSelection);
        Log.println(Log.INFO, TAG, msg);
        LogUtils.i(TAG, msg);
    }

    private String describeVhalProp(int propertyId) {
        Object mgr = vhalPropMgr;
        if (propertyId < 0 || mgr == null || vhalGetPropMethod == null) return "nomanager";
        try {
            Object pv = vhalGetPropMethod.invoke(mgr, propertyId, 0);
            if (pv == null) return "null";
            Object status = pv.getClass().getMethod("getStatus").invoke(pv);
            Object val = pv.getClass().getMethod("getValue").invoke(pv);
            String st = status instanceof Integer ? ("st=" + status) : "st=?";
            if (val instanceof Number) {
                return st + ",v=" + ((Number) val).floatValue();
            }
            if (val instanceof Boolean) {
                return st + ",v=" + (((Boolean) val) ? 1 : 0);
            }
            return st + ",v=" + (val == null ? "null" : val.getClass().getSimpleName());
        } catch (Throwable t) {
            Throwable c = t;
            while (c.getCause() != null && c.getCause() != c) {
                c = c.getCause();
            }
            String detail = c.getMessage();
            if (detail == null || detail.isEmpty()) detail = c.getClass().getSimpleName();
            return "err:" + c.getClass().getSimpleName() + ":" + detail;
        }
    }

    private float readVhalFloat(int propertyId) {
        Object mgr = vhalPropMgr;
        if (propertyId < 0 || mgr == null || vhalGetPropMethod == null) return Float.NaN;
        try {
            Object pv = vhalGetPropMethod.invoke(mgr, propertyId, 0);
            if (pv == null) return Float.NaN;
            Object status = pv.getClass().getMethod("getStatus").invoke(pv);
            // STATUS_AVAILABLE=0. STATUS_UNAVAILABLE=1: still accept numeric 0 for rpm/oil when parked.
            int st = status instanceof Integer ? (Integer) status : -1;
            Object val = pv.getClass().getMethod("getValue").invoke(pv);
            if (val instanceof Number) {
                float f = ((Number) val).floatValue();
                if (!Float.isFinite(f)) return Float.NaN;
                if (st == 0) return f;
                // Unavailable but zeroed → treat as valid idle reading (engine off → rpm=0).
                if (st == 1 && f == 0f) return 0f;
                return Float.NaN;
            }
            if (val instanceof Boolean) {
                if (st != 0 && st != 1) return Float.NaN;
                return ((Boolean) val) ? 1f : 0f;
            }
        } catch (Throwable ignored) {
        }
        return Float.NaN;
    }

    private static int readStaticInt(Class<?> cls, String fieldName, int fallback) {
        try {
            return cls.getField(fieldName).getInt(null);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    private static float invokeFloat(Object target, String methodName) {
        try {
            Object v = target.getClass().getMethod(methodName).invoke(target);
            if (v instanceof Number) {
                float f = ((Number) v).floatValue();
                return Float.isFinite(f) ? f : Float.NaN;
            }
        } catch (Throwable ignored) {
        }
        return Float.NaN;
    }

    private static String mapEngineState(int code) {
        if (code == ENGINE_STOP) return "熄火";
        if (code == ENGINE_CRANKING) return "起动中";
        if (code == ENGINE_STOPPING) return "停机中";
        if (code == ENGINE_RUNNING) return "运行";
        if (code == ENGINE_FAULT) return "故障";
        return "";
    }

    private static String mapIgnitionState(int code) {
        if (code == IGN_LOCK) return "锁车";
        if (code == IGN_OFF) return "OFF";
        if (code == IGN_ACC) return "ACC";
        if (code == IGN_ON) return "ON";
        if (code == IGN_START) return "START";
        if (code == IGN_DRIVING) return "行驶";
        return "";
    }

    private static String mapOilLevel(int code) {
        if (code == OIL_OK) return "正常";
        if (code == OIL_LOW_1) return "偏低";
        if (code == OIL_LOW_2) return "过低";
        if (code == OIL_HIGH) return "过高";
        return "";
    }

    private static String mapBeltState(int code) {
        if (code == BELT_BUCKLED) return "已系";
        if (code == BELT_UNBUCKLED) return "未系";
        return "";
    }

    private static boolean isWarningActive(int code) {
        return code == 1 || code == WARN_ON || code == WARN_LEVEL_1 || code == WARN_LEVEL_2;
    }
}
