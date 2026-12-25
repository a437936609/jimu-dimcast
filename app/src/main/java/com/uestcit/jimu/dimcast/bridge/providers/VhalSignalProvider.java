package com.uestcit.jimu.dimcast.bridge.providers;

import android.content.ComponentName;
import android.content.Context;
import android.content.ServiceConnection;
import android.os.Handler;
import android.os.IBinder;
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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * Reflection-backed AOSP {@code android.car} / VHAL {@code CarPropertyManager} provider.
 * Strictly guards property reads with {@link #isFreshPropertyValue(Object)} and {@link #isPropSupported(int)},
 * and calls {@link SignalSink#onSourceDisconnected(SignalSource)} on disconnect so consumers fail closed.
 */
public final class VhalSignalProvider implements VehicleSignalProvider {
    private static final String TAG = "DimVhalProv";

    // DCY11 820A verified GeelyVehicleProperty door IDs (0x2170106A is TS_EDT_time2, NOT tailgate).
    public static final int VHAL_DOOR_FL = 0x21701414;
    public static final int VHAL_DOOR_RL = 0x21701415;
    public static final int VHAL_DOOR_FR = 0x21701416;
    public static final int VHAL_DOOR_RR = 0x21701417;
    public static final int VHAL_DOOR_TAILGATE = 0x21701418;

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
    private static final int VHAL_TURN_SIGNAL_STATE_DEFAULT = 0x11400408;
    private static final int VHAL_HAZARD_LIGHTS_STATE_DEFAULT = 0x11400403;
    private static final int VHAL_HEADLIGHTS_STATE_DEFAULT = 0x1140040A;
    private static final int VHAL_HIGH_BEAM_LIGHTS_STATE_DEFAULT = 0x1140040B;

    private final Context appContext;
    private final Handler bgHandler;
    private final BooleanSupplier isActive;
    private final Consumer<Set<Integer>> onPropsLoaded;
    private final Runnable onDoorChanged;

    private volatile SignalSink sink;
    private volatile Object carObj;
    private volatile Object propMgr;
    private volatile Set<Integer> supportedProps;
    private volatile Method getPropMethod;
    private volatile boolean initTried;
    private volatile boolean connected;
    private volatile Object eventListenerProxy;
    private volatile boolean diagLogged;

    public int propOilTemp = VHAL_ENGINE_OIL_TEMP_DEFAULT;
    public int propOutsideTemp = VHAL_ENV_OUTSIDE_TEMP_DEFAULT;
    public int propGearSelection = VHAL_GEAR_SELECTION_DEFAULT;
    public int propCurrentGear = VHAL_CURRENT_GEAR_DEFAULT;
    public int propFuelLevel = VHAL_FUEL_LEVEL_DEFAULT;
    public int propFuelCapacity = VHAL_INFO_FUEL_CAPACITY_DEFAULT;
    public int propOdometer = VHAL_PERF_ODOMETER_DEFAULT;
    public int propVehicleSpeed = VHAL_PERF_VEHICLE_SPEED_DEFAULT;
    public int propEngineRpm = VHAL_ENGINE_RPM_DEFAULT;
    public int propEvBatteryLevel = VHAL_EV_BATTERY_LEVEL_DEFAULT;
    public int propEvCapacity = VHAL_INFO_EV_BATTERY_CAPACITY_DEFAULT;
    public int propRangeRemaining = VHAL_RANGE_REMAINING_DEFAULT;
    public int propChargeRate = -1;
    public int propChargeConnected = -1;
    public int propParkingBrake = VHAL_PARKING_BRAKE_ON_DEFAULT;
    public int propTurnSignal = VHAL_TURN_SIGNAL_STATE_DEFAULT;
    public int propHazard = VHAL_HAZARD_LIGHTS_STATE_DEFAULT;
    public int propHeadlights = VHAL_HEADLIGHTS_STATE_DEFAULT;
    public int propHighBeam = VHAL_HIGH_BEAM_LIGHTS_STATE_DEFAULT;

    public VhalSignalProvider(Context context, Handler bgHandler, BooleanSupplier isActive,
                              Consumer<Set<Integer>> onPropsLoaded, Runnable onDoorChanged) {
        this.appContext = context.getApplicationContext();
        this.bgHandler = bgHandler;
        this.isActive = isActive;
        this.onPropsLoaded = onPropsLoaded;
        this.onDoorChanged = onDoorChanged;
    }

    @Override
    public SignalSource source() {
        return SignalSource.VHAL;
    }

    @Override
    public void start(SignalSink sink, VehicleProfile profile) {
        this.sink = sink;
        if (initTried) return;
        initTried = true;
        try {
            Class<?> propIdsCls = Class.forName("android.car.VehiclePropertyIds");
            propOilTemp = readStaticInt(propIdsCls, "ENGINE_OIL_TEMP", VHAL_ENGINE_OIL_TEMP_DEFAULT);
            propOutsideTemp = readStaticInt(propIdsCls, "ENV_OUTSIDE_TEMPERATURE", VHAL_ENV_OUTSIDE_TEMP_DEFAULT);
            propGearSelection = readStaticInt(propIdsCls, "GEAR_SELECTION", VHAL_GEAR_SELECTION_DEFAULT);
            propCurrentGear = readStaticInt(propIdsCls, "CURRENT_GEAR", VHAL_CURRENT_GEAR_DEFAULT);
            propFuelLevel = readStaticInt(propIdsCls, "FUEL_LEVEL", VHAL_FUEL_LEVEL_DEFAULT);
            propFuelCapacity = readStaticInt(propIdsCls, "INFO_FUEL_CAPACITY", VHAL_INFO_FUEL_CAPACITY_DEFAULT);
            propOdometer = readStaticInt(propIdsCls, "PERF_ODOMETER", VHAL_PERF_ODOMETER_DEFAULT);
            propVehicleSpeed = readStaticInt(propIdsCls, "PERF_VEHICLE_SPEED", VHAL_PERF_VEHICLE_SPEED_DEFAULT);
            propEngineRpm = readStaticInt(propIdsCls, "ENGINE_RPM", VHAL_ENGINE_RPM_DEFAULT);
            propEvBatteryLevel = readStaticInt(propIdsCls, "EV_BATTERY_LEVEL", VHAL_EV_BATTERY_LEVEL_DEFAULT);
            propEvCapacity = readStaticInt(propIdsCls, "INFO_EV_BATTERY_CAPACITY", VHAL_INFO_EV_BATTERY_CAPACITY_DEFAULT);
            propRangeRemaining = readStaticInt(propIdsCls, "RANGE_REMAINING", VHAL_RANGE_REMAINING_DEFAULT);
            propChargeRate = readStaticInt(propIdsCls, "EV_BATTERY_INSTANTANEOUS_CHARGE_RATE", -1);
            propChargeConnected = readStaticInt(propIdsCls, "EV_CHARGE_PORT_CONNECTED", -1);
            propParkingBrake = readStaticInt(propIdsCls, "PARKING_BRAKE_ON", VHAL_PARKING_BRAKE_ON_DEFAULT);
            propTurnSignal = readStaticInt(propIdsCls, "TURN_SIGNAL_STATE", VHAL_TURN_SIGNAL_STATE_DEFAULT);
            propHazard = readStaticInt(propIdsCls, "HAZARD_LIGHTS_STATE", VHAL_HAZARD_LIGHTS_STATE_DEFAULT);
            propHeadlights = readStaticInt(propIdsCls, "HEADLIGHTS_STATE", VHAL_HEADLIGHTS_STATE_DEFAULT);
            propHighBeam = readStaticInt(propIdsCls, "HIGH_BEAM_LIGHTS_STATE", VHAL_HIGH_BEAM_LIGHTS_STATE_DEFAULT);

            final Class<?> carCls = Class.forName("android.car.Car");
            Method createCar = carCls.getMethod("createCar", Context.class, ServiceConnection.class);
            final Object[] holder = new Object[1];
            ServiceConnection conn = new ServiceConnection() {
                @Override
                public void onServiceConnected(ComponentName name, IBinder service) {
                    if (!isActive.getAsBoolean()) return;
                    bgHandler.post(() -> {
                        try {
                            Object car = holder[0];
                            if (car == null || !isActive.getAsBoolean() || carObj != car) return;
                            Object mgr = carCls.getMethod("getCarManager", String.class).invoke(car, "property");
                            if (mgr != null && isActive.getAsBoolean() && carObj == car) {
                                getPropMethod = mgr.getClass().getMethod("getProperty", int.class, int.class);
                                propMgr = mgr;
                                Set<Integer> props = loadSupportedProps(mgr);
                                supportedProps = props;
                                connected = true;
                                if (onPropsLoaded != null && props != null) {
                                    onPropsLoaded.accept(props);
                                }
                                registerPropertyListener();
                                logProbeOnce();
                            }
                        } catch (Throwable t) {
                            LogUtils.i(TAG, "VHAL manager unavailable: " + t.getMessage());
                        }
                    });
                }

                @Override
                public void onServiceDisconnected(ComponentName name) {
                    if (!isActive.getAsBoolean() || carObj != holder[0]) return;
                    propMgr = null;
                    supportedProps = null;
                    eventListenerProxy = null;
                    connected = false;
                    SignalSink s = sink;
                    if (s != null) {
                        s.onSourceDisconnected(SignalSource.VHAL);
                    }
                }
            };
            Object car = createCar.invoke(null, appContext, conn);
            holder[0] = car;
            if (!isActive.getAsBoolean()) {
                if (car != null) {
                    try { carCls.getMethod("disconnect").invoke(car); } catch (Throwable ignored) {}
                }
                return;
            }
            carObj = car;
            if (car != null) carCls.getMethod("connect").invoke(car);
        } catch (Throwable t) {
            LogUtils.i(TAG, "VHAL Car unavailable: " + t.getMessage());
        }
    }

    @Override
    public void setFastMode(boolean fast) {
        // VHAL uses event-driven change notifications + polled reads.
    }

    @Override
    public void stop() {
        Object mgr = propMgr;
        Object listener = eventListenerProxy;
        eventListenerProxy = null;
        if (mgr != null && listener != null) {
            try {
                Class<?> cls = Class.forName("android.car.hardware.property.CarPropertyManager$CarPropertyEventListener");
                mgr.getClass().getMethod("unregisterListener", cls).invoke(mgr, listener);
            } catch (Throwable ignored) {}
        }
        Object car = carObj;
        carObj = null;
        propMgr = null;
        supportedProps = null;
        getPropMethod = null;
        initTried = false;
        connected = false;
        diagLogged = false;
        if (car != null) {
            try { car.getClass().getMethod("disconnect").invoke(car); } catch (Throwable ignored) {}
        }
        sink = null;
    }

    @Override
    public boolean isConnected() {
        return connected;
    }

    public Set<Integer> getSupportedProps() {
        return supportedProps;
    }

    public boolean isPropSupported(int propertyId) {
        if (propertyId <= 0) return false;
        Set<Integer> supported = supportedProps;
        return supported == null || supported.contains(propertyId);
    }

    public float readFloat(int propertyId) {
        Object mgr = propMgr;
        Method gm = getPropMethod;
        if (!isPropSupported(propertyId) || mgr == null || gm == null) return Float.NaN;
        try {
            Object pv = gm.invoke(mgr, propertyId, 0);
            if (!isFreshPropertyValue(pv)) return Float.NaN;
            Object val = pv.getClass().getMethod("getValue").invoke(pv);
            if (val instanceof Number) {
                float f = ((Number) val).floatValue();
                return Float.isFinite(f) ? f : Float.NaN;
            }
            if (val instanceof Boolean) return ((Boolean) val) ? 1f : 0f;
        } catch (Throwable ignored) {}
        return Float.NaN;
    }

    /** Returns {@code null} if fewer than 4 VHAL door props yielded valid Protobuf Tag 20 values. */
    public String readOpenDoorsTag20() {
        Object mgr = propMgr;
        Method gm = getPropMethod;
        if (mgr == null || gm == null) return null;
        int[] props = {VHAL_DOOR_FL, VHAL_DOOR_FR, VHAL_DOOR_RL, VHAL_DOOR_RR, VHAL_DOOR_TAILGATE};
        String[] names = {"主驾门", "副驾门", "左后门", "右后门", "尾门"};
        int valid = 0;
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < props.length; i++) {
            if (!isPropSupported(props[i])) continue;
            try {
                Object pv = gm.invoke(mgr, props[i], 0);
                if (pv != null && isFreshPropertyValue(pv)) {
                    Integer tag20 = DimSignalMapper.readPbTag20(pv.getClass().getMethod("getValue").invoke(pv));
                    if (tag20 != null) {
                        valid++;
                        if (tag20 == 2) {
                            if (sb.length() > 0) sb.append("/");
                            sb.append(names[i]);
                        }
                    }
                }
            } catch (Throwable ignored) {}
        }
        return valid >= 4 ? sb.toString() : null;
    }

    public static boolean isFreshPropertyValue(Object cpVal) {
        if (cpVal == null) return false;
        try {
            Object status = cpVal.getClass().getMethod("getStatus").invoke(cpVal);
            int st = status instanceof Integer ? (Integer) status : -1;
            if (st != 0) return false;
            try {
                Object ts = cpVal.getClass().getMethod("getTimestamp").invoke(cpVal);
                if (ts instanceof Number && ((Number) ts).longValue() <= 0L) return false;
            } catch (NoSuchMethodException ignored) {
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void registerPropertyListener() {
        Object mgr = propMgr;
        if (mgr == null || eventListenerProxy != null) return;
        try {
            Class<?> cls = Class.forName("android.car.hardware.property.CarPropertyManager$CarPropertyEventListener");
            InvocationHandler h = (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) {
                    return handleObjectMethod(proxy, method, args, "DimVhalListener");
                }
                if ("onChangeEvent".equals(method.getName()) && args != null && args.length > 0 && args[0] != null) {
                    handlePropertyChange(args[0]);
                }
                return null;
            };
            Object proxy = Proxy.newProxyInstance(cls.getClassLoader(), new Class<?>[]{cls}, h);
            eventListenerProxy = proxy;
            Method reg = mgr.getClass().getMethod("registerListener", cls, int.class, float.class);
            safeRegisterListener(reg, mgr, proxy, propVehicleSpeed, 10.0f, "PERF_VEHICLE_SPEED");
            safeRegisterListener(reg, mgr, proxy, propGearSelection, 0.0f, "GEAR_SELECTION");
            if (propCurrentGear > 0 && propCurrentGear != propGearSelection) {
                safeRegisterListener(reg, mgr, proxy, propCurrentGear, 0.0f, "CURRENT_GEAR");
            }
            if (propEngineRpm > 0) safeRegisterListener(reg, mgr, proxy, propEngineRpm, 10.0f, "ENGINE_RPM");
            safeRegisterListener(reg, mgr, proxy, propParkingBrake, 0.0f, "PARKING_BRAKE_ON");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_FL, 0.0f, "DOOR_FL");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_RL, 0.0f, "DOOR_RL");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_FR, 0.0f, "DOOR_FR");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_RR, 0.0f, "DOOR_RR");
            safeRegisterListener(reg, mgr, proxy, VHAL_DOOR_TAILGATE, 0.0f, "DOOR_TAILGATE");
            safeRegisterListener(reg, mgr, proxy, propTurnSignal, 0.0f, "TURN_SIGNAL");
            safeRegisterListener(reg, mgr, proxy, propHazard, 0.0f, "HAZARD_LIGHTS");
            safeRegisterListener(reg, mgr, proxy, propHeadlights, 0.0f, "HEADLIGHTS");
            safeRegisterListener(reg, mgr, proxy, propHighBeam, 0.0f, "HIGH_BEAM");
        } catch (Throwable t) {
            LogUtils.d(TAG, "VHAL property listener skipped: " + t.getMessage());
        }
    }

    private void handlePropertyChange(Object cpVal) {
        try {
            if (!isFreshPropertyValue(cpVal)) return;
            int propId = (Integer) cpVal.getClass().getMethod("getPropertyId").invoke(cpVal);
            Object val = cpVal.getClass().getMethod("getValue").invoke(cpVal);
            long now = SystemClock.elapsedRealtime();
            SignalSink s = sink;
            if (s == null) return;
            if (propId == propVehicleSpeed && val instanceof Number) {
                float kmh = ((Number) val).floatValue() * 3.6f;
                s.onSample(SignalSample.ofFloat(SignalKey.SPEED_KMH, kmh, SignalSource.VHAL, now));
            } else if ((propId == propGearSelection || propId == propCurrentGear) && val instanceof Number) {
                String g = DimSignalMapper.mapGearCode(Math.round(((Number) val).floatValue()));
                if (!g.isEmpty()) {
                    s.onSample(SignalSample.ofString(SignalKey.GEAR, g, SignalSource.VHAL, now));
                }
            } else if (propId == propEngineRpm && val instanceof Number) {
                s.onSample(SignalSample.ofFloat(SignalKey.RPM, ((Number) val).floatValue(), SignalSource.VHAL, now));
            } else if (propId == VHAL_DOOR_FL || propId == VHAL_DOOR_RL
                    || propId == VHAL_DOOR_FR || propId == VHAL_DOOR_RR || propId == VHAL_DOOR_TAILGATE) {
                if (onDoorChanged != null) onDoorChanged.run();
            } else if (propId == propTurnSignal && val instanceof Number) {
                int code = Math.round(((Number) val).floatValue());
                s.onSamples(java.util.Arrays.asList(
                        SignalSample.ofBool(SignalKey.LIGHT_LEFT_TURN, code == 2, SignalSource.VHAL, now),
                        SignalSample.ofBool(SignalKey.LIGHT_RIGHT_TURN, code == 1, SignalSource.VHAL, now)
                ));
            } else if (propId == propHazard && val instanceof Number) {
                s.onSample(SignalSample.ofBool(SignalKey.HAZARD, Math.round(((Number) val).floatValue()) == 1, SignalSource.VHAL, now));
            } else if (propId == propHighBeam && val instanceof Number) {
                s.onSample(SignalSample.ofBool(SignalKey.LIGHT_HIGH_BEAM, Math.round(((Number) val).floatValue()) == 1, SignalSource.VHAL, now));
            } else if (propId == propHeadlights && val instanceof Number) {
                s.onSample(SignalSample.ofBool(SignalKey.LIGHT_LOW_BEAM, Math.round(((Number) val).floatValue()) == 1, SignalSource.VHAL, now));
            } else if (propId == propParkingBrake && val instanceof Number) {
                String hb = Math.round(((Number) val).floatValue()) == 1 ? "拉起" : "松开";
                s.onSample(SignalSample.ofString(SignalKey.HANDBRAKE, hb, SignalSource.VHAL, now));
            }
        } catch (Throwable ignored) {}
    }

    private Set<Integer> loadSupportedProps(Object mgr) {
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
                    return Collections.unmodifiableSet(ids);
                }
            }
        } catch (Throwable t) {
            LogUtils.d(TAG, "VHAL getPropertyList unavailable: " + t.getMessage());
        }
        return null;
    }

    private void safeRegisterListener(Method reg, Object mgr, Object proxy, int propId, float rate, String name) {
        if (reg == null || mgr == null || proxy == null || !isPropSupported(propId)) return;
        try {
            reg.invoke(mgr, proxy, propId, rate);
        } catch (Throwable t) {
            Log.println(Log.WARN, TAG, "VHAL listener failed for " + name + ": " + t.getMessage());
        }
    }

    private void logProbeOnce() {
        if (diagLogged) return;
        diagLogged = true;
        Log.println(Log.INFO, TAG, "VHAL probe speed=" + readFloat(propVehicleSpeed)
                + " rpm=" + readFloat(propEngineRpm)
                + " gear=" + readFloat(propGearSelection));
    }

    private static int readStaticInt(Class<?> cls, String fieldName, int fallback) {
        try { return cls.getField(fieldName).getInt(null); } catch (Throwable ignored) { return fallback; }
    }

    static Object handleObjectMethod(Object proxy, Method method, Object[] args, String label) {
        if (method.getDeclaringClass() == Object.class) {
            String name = method.getName();
            if ("equals".equals(name)) return args != null && args.length > 0 && proxy == args[0];
            if ("hashCode".equals(name)) return System.identityHashCode(proxy);
            if ("toString".equals(name)) return label + "@" + Integer.toHexString(System.identityHashCode(proxy));
        }
        return null;
    }
}
