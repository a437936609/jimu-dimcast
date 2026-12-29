package com.uestcit.jimu.dimcast.bridge;

import android.content.Context;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.SystemClock;
import android.util.Log;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.bridge.providers.AdaptApiSignalProvider;
import com.uestcit.jimu.dimcast.bridge.providers.AndroidSystemSignalProvider;
import com.uestcit.jimu.dimcast.bridge.providers.DerivedSignalProvider;
import com.uestcit.jimu.dimcast.bridge.providers.SmartCloudWeatherProvider;
import com.uestcit.jimu.dimcast.bridge.providers.VhalSignalProvider;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.signal.SignalArbiter;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import com.uestcit.jimu.dimcast.signal.VehicleProfile;
import com.uestcit.jimu.dimcast.signal.VehicleSignalProfile;
import com.uestcit.jimu.dimcast.signal.VehicleSignalProvider;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Facade and coordinator owning the {@code DimTelemetry} background thread, {@link VehicleProfile},
 * {@link SignalArbiter}, and pluggable {@link VehicleSignalProvider} instances (AdaptAPI, VHAL,
 * Android System, SmartCloud Weather, Derived, and future external BLE ingress).
 */
public final class DimVehicleObserver {
    private static final String TAG = "DimVehicleObs";
    private static final long FAST_POLL_MS = 250L;
    private static final long IDLE_POLL_MS = 1000L;
    private static final long MEDIUM_POLL_MS = 2000L;
    private static final long SLOW_POLL_MS = 5000L;

    private static final String[] WINDOW_NAMES = {"左前窗", "右前窗", "左后窗", "右后窗"};

    private static volatile String sLastLoggedDigest = "";
    private static volatile boolean sVhalConnected;
    private static volatile boolean sAdaptApiConnected;
    private static volatile boolean sBleConnected;
    private static volatile VehicleProfile sVehicleProfile = VehicleProfile.unknown();
    private static volatile SignalArbiter sActiveArbiter;
    private static volatile DimVehicleObserver sActiveObserver;

    private final Context appContext;
    private final DimPreferences prefs;
    private HandlerThread telemetryThread;
    private volatile Handler bgHandler;
    private volatile boolean started;
    private volatile boolean fastPolling = true;
    private volatile long lastMediumPollMs;
    private volatile long lastSlowPollMs;
    private final AtomicBoolean mediumDirty = new AtomicBoolean(false);
    private final AtomicBoolean bleThermalDirty = new AtomicBoolean(false);
    private int lifecycleGen;

    private volatile VehicleProfile vehicleProfile = VehicleProfile.unknown();
    private volatile SignalArbiter arbiter;
    private AdaptApiSignalProvider adaptProvider;
    private VhalSignalProvider vhalProvider;
    private SmartCloudWeatherProvider weatherProvider;
    private AndroidSystemSignalProvider systemProvider;

    private final VehicleSignalProvider.SignalSink signalSink = new VehicleSignalProvider.SignalSink() {
        @Override
        public void onSample(SignalSample sample) {
            SignalArbiter a = arbiter;
            if (a == null || sample == null) return;
            long now = SystemClock.elapsedRealtime();
            a.submit(sample);
            forwardLiveEventIfSelected(a, sample.key, now);
        }

        @Override
        public void onSamples(Collection<SignalSample> samples) {
            SignalArbiter a = arbiter;
            if (a == null || samples == null || samples.isEmpty()) return;
            long now = SystemClock.elapsedRealtime();
            a.submitBatch(samples);
            for (SignalSample s : samples) {
                if (s != null) {
                    forwardLiveEventIfSelected(a, s.key, now);
                }
            }
        }

        @Override
        public void onSourceDisconnected(SignalSource source) {
            SignalArbiter a = arbiter;
            if (a != null) {
                a.invalidateSource(source);
            }
            if (source == SignalSource.VHAL) {
                sVhalConnected = false;
            } else if (source != null && source.isBleSource()) {
                sBleConnected = false;
                updateProfileBleFlag(false);
            }
        }
    };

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
        this.prefs = new DimPreferences(this.appContext);
    }

    public void setFastPolling(boolean fast) {
        this.fastPolling = fast;
        if (adaptProvider != null) adaptProvider.setFastMode(fast);
        if (vhalProvider != null) vhalProvider.setFastMode(fast);
    }

    public synchronized void start() {
        if (started) return;
        started = true;
        final int gen = ++lifecycleGen;
        lastMediumPollMs = 0L;
        lastSlowPollMs = 0L;
        mediumDirty.set(false);

        String fp = Build.FINGERPRINT == null ? "" : Build.FINGERPRINT;
        vehicleProfile = new VehicleProfile(
                fp, "", VehicleProfile.detectFirmwareGen(fp, null),
                VehicleProfile.Powertrain.UNKNOWN, null, false);
        sVehicleProfile = vehicleProfile;
        Map<SignalKey, List<SignalSource>> overrides =
                VehicleSignalProfile.parseOverrides(prefs.getSignalPriorityOverrides());
        SignalArbiter nextArbiter = new SignalArbiter(
                new VehicleSignalProfile(vehicleProfile, overrides),
                SystemClock::elapsedRealtime);
        arbiter = nextArbiter;
        sActiveArbiter = nextArbiter;
        sActiveObserver = this;

        telemetryThread = new HandlerThread("DimTelemetry");
        telemetryThread.start();
        final Handler h = new Handler(telemetryThread.getLooper());
        bgHandler = h;

        systemProvider = new AndroidSystemSignalProvider(appContext);
        adaptProvider = new AdaptApiSignalProvider(appContext, () -> mediumDirty.set(true));
        weatherProvider = new SmartCloudWeatherProvider(appContext, h);
        vhalProvider = new VhalSignalProvider(
                appContext, h,
                () -> isGenActive(gen),
                this::onVhalPropsLoaded,
                () -> postBg(() -> {
                    String doorLabel = readOpenDoors();
                    long ts = SystemClock.elapsedRealtime();
                    SignalArbiter a = arbiter;
                    if (a != null) {
                        a.submit(SignalSample.ofString(SignalKey.DOOR_LABEL, doorLabel,
                                vhalDoorsWereUsed ? SignalSource.VHAL : SignalSource.ADAPT_API, ts));
                    }
                    DimDataHub.get().updateDoors(!doorLabel.isEmpty(), doorLabel);
                }));

        updateNightFromConfig(appContext.getResources().getConfiguration());
        h.post(() -> {
            AndroidSystemSignalProvider sys;
            SmartCloudWeatherProvider wx;
            AdaptApiSignalProvider adapt;
            VhalSignalProvider vhal;
            synchronized (DimVehicleObserver.this) {
                if (!isGenActive(gen)) return;
                sys = systemProvider;
                wx = weatherProvider;
                adapt = adaptProvider;
                vhal = vhalProvider;
            }
            if (sys != null) sys.start(signalSink, vehicleProfile);
            if (!isGenActive(gen)) return;
            if (wx != null) wx.start(signalSink, vehicleProfile);
            if (!isGenActive(gen)) return;
            if (adapt != null) {
                adapt.start(signalSink, vehicleProfile);
                sAdaptApiConnected = adapt.isConnected();
            }
            refreshVehicleProfile(null, null);
            if (!isGenActive(gen)) return;
            if (vhal != null) vhal.start(signalSink, vehicleProfile);
            if (!isGenActive(gen)) return;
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
        if (h != null) h.removeCallbacksAndMessages(null);
        if (weatherProvider != null) weatherProvider.stop();
        if (systemProvider != null) systemProvider.stop();
        if (adaptProvider != null) adaptProvider.stop();
        if (vhalProvider != null) vhalProvider.stop();
        weatherProvider = null;
        systemProvider = null;
        adaptProvider = null;
        vhalProvider = null;
        if (arbiter != null) arbiter.clearAll();
        arbiter = null;
        sActiveArbiter = null;
        if (sActiveObserver == this) sActiveObserver = null;
        sVhalConnected = false;
        sAdaptApiConnected = false;
        sBleConnected = false;
        lastMediumPollMs = 0L;
        lastSlowPollMs = 0L;
        mediumDirty.set(false);
        bleThermalDirty.set(false);
        HandlerThread ht = telemetryThread;
        telemetryThread = null;
        if (ht != null) ht.quitSafely();
    }

    public void updateNightFromConfig(Configuration cfg) {
        if (cfg == null) return;
        boolean cfgNight = (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
        Handler h = bgHandler;
        if (h != null && started) {
            h.post(() -> {
                boolean devNight = adaptProvider != null && adaptProvider.readDeviceNight();
                DimDataHub.get().updateNightMode(cfgNight || devNight);
            });
        } else {
            DimDataHub.get().updateNightMode(cfgNight);
        }
    }

    /** External BLE ingress hook (shared by Phase 4 AIDL IPC service and direct JimuOBD GATT manager). */
    public static int ingestExternalSamples(Collection<SignalSample> samples) {
        SignalArbiter a = sActiveArbiter;
        if (a == null || samples == null || samples.isEmpty()) return 0;
        boolean sawBle = false;
        for (SignalSample s : samples) {
            if (s != null && s.source != null && s.source.isBleSource()) {
                sawBle = true;
                break;
            }
        }
        int n = a.submitBatch(samples);
        if (sawBle && n > 0) {
            boolean becameConnected = !sBleConnected;
            sBleConnected = true;
            DimVehicleObserver obs = sActiveObserver;
            if (obs != null) {
                if (becameConnected) {
                    obs.updateProfileBleFlag(true);
                }
                obs.bleThermalDirty.set(true);
                long now = SystemClock.elapsedRealtime();
                for (SignalSample s : samples) {
                    if (s != null && (s.key == SignalKey.SPEED_KMH || s.key == SignalKey.GEAR || s.key == SignalKey.RPM)) {
                        obs.forwardLiveEventIfSelected(a, s.key, now);
                    }
                }
            }
        }
        return n;
    }

    /** External disconnect hook so BLE link drop immediately clears BLE samples (fail-closed). */
    public static int invalidateExternalSource(SignalSource source) {
        SignalArbiter a = sActiveArbiter;
        int removed = a != null ? a.invalidateSource(source) : 0;
        if (source != null && source.isBleSource()) {
            sBleConnected = false;
            DimVehicleObserver obs = sActiveObserver;
            if (obs != null) {
                obs.updateProfileBleFlag(false);
                obs.bleThermalDirty.set(true);
            }
        }
        return removed;
    }

    private void onVhalPropsLoaded(Set<Integer> props) {
        sVhalConnected = true;
        if (adaptProvider != null && vhalProvider != null) {
            if (!Float.isFinite(adaptProvider.getCachedFuelCapacityMl())) {
                float cap = vhalProvider.readFloat(vhalProvider.propFuelCapacity);
                if (Float.isFinite(cap) && cap >= 20000f && cap <= 100000f) {
                    adaptProvider.setCachedFuelCapacityMl(cap);
                }
            }
            if (!Float.isFinite(adaptProvider.getCachedEvCapacity())) {
                adaptProvider.setCachedEvCapacity(vhalProvider.readFloat(vhalProvider.propEvCapacity));
            }
        }
        VehicleProfile.Powertrain pt = (props != null && props.contains(VehicleProfile.VHAL_EV_BATTERY_LEVEL))
                ? VehicleProfile.Powertrain.PHEV : VehicleProfile.Powertrain.ICE;
        refreshVehicleProfile(props, pt);
    }

    private void refreshVehicleProfile(Set<Integer> vhalProps, VehicleProfile.Powertrain pt) {
        String vt = adaptProvider != null ? adaptProvider.getDetectedVehicleType() : "";
        VehicleProfile next = vehicleProfile.withUpdatedRuntime(vt, vhalProps, pt, sBleConnected);
        vehicleProfile = next;
        sVehicleProfile = next;
        SignalArbiter a = arbiter;
        if (a != null) {
            Map<SignalKey, List<SignalSource>> overrides =
                    VehicleSignalProfile.parseOverrides(prefs.getSignalPriorityOverrides());
            a.setPolicy(new VehicleSignalProfile(next, overrides));
        }
    }

    private void updateProfileBleFlag(boolean bleAttached) {
        VehicleProfile next = vehicleProfile.withUpdatedRuntime(null, null, null, bleAttached);
        vehicleProfile = next;
        sVehicleProfile = next;
    }

    private volatile boolean vhalDoorsWereUsed;

    private String readOpenDoors() {
        if (vhalProvider != null && vhalProvider.isConnected()) {
            String vhalDoors = vhalProvider.readOpenDoorsTag20();
            if (vhalDoors != null) {
                vhalDoorsWereUsed = true;
                return vhalDoors;
            }
        }
        vhalDoorsWereUsed = false;
        return adaptProvider != null ? adaptProvider.readOpenDoors() : "";
    }

    private void forwardLiveEventIfSelected(SignalArbiter a, SignalKey key, long now) {
        if (key == null) return;
        SignalSample resolved = a.resolve(key, now);
        if (!resolved.isValid()) return;
        if (key == SignalKey.SPEED_KMH) {
            DimDataHub.get().updateSpeed(resolved.floatVal);
        } else if (key == SignalKey.GEAR) {
            DimDataHub.get().updateGear(resolved.strVal);
        } else if (key == SignalKey.RPM) {
            DimDataHub.get().updateRpm(resolved.floatVal);
        } else if (key == SignalKey.LIGHT_LEFT_TURN || key == SignalKey.LIGHT_RIGHT_TURN) {
            SignalSample l = a.resolve(SignalKey.LIGHT_LEFT_TURN, now);
            SignalSample r = a.resolve(SignalKey.LIGHT_RIGHT_TURN, now);
            DimDataHub.get().updateTurnSignals(l.isValid() && l.boolVal, r.isValid() && r.boolVal);
        } else if (key == SignalKey.HAZARD) {
            DimDataHub.get().updateHazard(resolved.boolVal);
        } else if (key == SignalKey.LIGHT_HIGH_BEAM) {
            DimDataHub.get().updateHighBeam(resolved.boolVal);
        } else if (key == SignalKey.LIGHT_LOW_BEAM) {
            DimDataHub.get().updateLowBeam(resolved.boolVal);
        } else if (key == SignalKey.PHONE_CONNECTED || key == SignalKey.PHONE_BATTERY_PCT) {
            SignalSample c = a.resolve(SignalKey.PHONE_CONNECTED, now);
            SignalSample b = a.resolve(SignalKey.PHONE_BATTERY_PCT, now);
            DimDataHub.get().updatePhoneBattery(c.isValid() && c.boolVal, b.isValid() ? b.intVal : -1);
        } else if (key == SignalKey.WEATHER_PHENOMENA || key == SignalKey.WEATHER_HUMIDITY_PCT
                || key == SignalKey.WEATHER_CODE || key == SignalKey.WEATHER_CITY) {
            DimDataHub.get().updateWeather(
                    strOrEmpty(a.resolve(SignalKey.WEATHER_PHENOMENA, now)),
                    floatOrNaN(a.resolve(SignalKey.WEATHER_HUMIDITY_PCT, now)),
                    strOrEmpty(a.resolve(SignalKey.WEATHER_CODE, now)),
                    strOrEmpty(a.resolve(SignalKey.WEATHER_CITY, now)));
        }
    }

    private void pollTick(boolean doMedium, boolean doSlow, long now) {
        SignalArbiter a = arbiter;
        AdaptApiSignalProvider adapt = adaptProvider;
        VhalSignalProvider vhal = vhalProvider;
        AndroidSystemSignalProvider sys = systemProvider;
        SmartCloudWeatherProvider weather = weatherProvider;
        if (a == null || adapt == null || vhal == null || sys == null || weather == null) return;

        sVhalConnected = vhal.isConnected();
        sAdaptApiConnected = adapt.isConnected();

        List<SignalSample> batch = new ArrayList<>(32);
        // Fast: speed, gear, drive mode, rpm, night
        float adSp = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_CAR_SPEED);
        if (Float.isFinite(adSp) && adSp >= 0f) {
            batch.add(SignalSample.ofFloat(SignalKey.SPEED_KMH, adSp * 3.6f, SignalSource.ADAPT_API, now));
        }
        float vhSp = vhal.readFloat(vhal.propVehicleSpeed);
        if (Float.isFinite(vhSp) && vhSp >= 0f) {
            batch.add(SignalSample.ofFloat(SignalKey.SPEED_KMH, vhSp * 3.6f, SignalSource.VHAL, now));
        }
        float vhalSel = vhal.readFloat(vhal.propGearSelection);
        float vhalCur = vhal.readFloat(vhal.propCurrentGear);
        String selG = (Float.isFinite(vhalSel) && vhalSel >= 0f) ? DimSignalMapper.mapGearCode(Math.round(vhalSel)) : "";
        String curG = (Float.isFinite(vhalCur) && vhalCur >= 0f) ? DimSignalMapper.mapGearCode(Math.round(vhalCur)) : "";
        String vhalGear = (!selG.isEmpty() && !"P".equals(selG)) ? selG
                : ((!curG.isEmpty() && !"P".equals(curG)) ? curG : (!selG.isEmpty() ? selG : curG));
        if (!vhalGear.isEmpty()) {
            batch.add(SignalSample.ofString(SignalKey.GEAR, vhalGear, SignalSource.VHAL, now));
        }
        int adGearRaw = adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_GEAR, false);
        String adGear = adGearRaw > 0 ? DimSignalMapper.mapGearCode(adGearRaw) : "";
        if (!adGear.isEmpty()) {
            batch.add(SignalSample.ofString(SignalKey.GEAR, adGear, SignalSource.ADAPT_API, now));
        }
        int dmRaw = adapt.readFunc(AdaptApiSignalProvider.DM_FUNC_DRIVE_MODE_SELECT);
        if (dmRaw > 0) {
            String dmLabel = DimSignalMapper.mapDriveModeLabel(dmRaw);
            if (!dmLabel.isEmpty()) {
                String dmCode = DimSignalMapper.mapDriveModeCode(dmRaw);
                batch.add(SignalSample.ofString(SignalKey.DRIVE_MODE_CODE,
                        dmCode.isEmpty() ? String.valueOf(dmRaw) : dmCode, SignalSource.ADAPT_API, now));
                batch.add(SignalSample.ofString(SignalKey.DRIVE_MODE_LABEL, dmLabel, SignalSource.ADAPT_API, now));
            }
        }
        float adRpm = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_RPM);
        if (Float.isFinite(adRpm)) batch.add(SignalSample.ofFloat(SignalKey.RPM, adRpm, SignalSource.ADAPT_API, now));
        float vhRpm = vhal.readFloat(vhal.propEngineRpm);
        if (Float.isFinite(vhRpm)) batch.add(SignalSample.ofFloat(SignalKey.RPM, vhRpm, SignalSource.VHAL, now));
        boolean isNight = sys.isConfigNight() || adapt.readDeviceNight();
        batch.add(SignalSample.ofBool(SignalKey.NIGHT_MODE, isNight, SignalSource.SYSTEM, now));

        // Medium: tires, doors, HVAC, locks, windows, lights, chassis, comfort, TSR, connectivity
        MediumSnapshot med = doMedium ? pollMedium(adapt, vhal, sys, now, batch) : null;
        // Slow: fuel, ev, range, odo, temps, handbrake, AQI, trip, PM2.5, CO2, rain, safety, warnings
        SlowSnapshot slow = doSlow ? pollSlow(adapt, vhal, weather, now, batch) : null;

        a.submitBatch(batch);
        DerivedSignalProvider.recompute(a, now);

        final SignalSample spS = a.resolve(SignalKey.SPEED_KMH, now);
        final SignalSample grS = a.resolve(SignalKey.GEAR, now);
        final SignalSample rpmS = a.resolve(SignalKey.RPM, now);
        final float speedKmh = floatOrNaN(spS);
        final String gear = strOrEmpty(grS);
        final String dmCode = strOrEmpty(a.resolve(SignalKey.DRIVE_MODE_CODE, now));
        final String dmLabel = strOrEmpty(a.resolve(SignalKey.DRIVE_MODE_LABEL, now));
        final float rpmVal = floatOrNaN(rpmS);
        final float accPct = floatOrNaN(a.resolve(SignalKey.ACCELERATOR_PCT, now));
        final float brkPct = floatOrNaN(a.resolve(SignalKey.BRAKE_PCT, now));
        final float stAng = floatOrNaN(a.resolve(SignalKey.STEERING_ANGLE, now));
        final float accM = floatOrNaN(a.resolve(SignalKey.ACCEL_MPS2, now));
        final Map<SignalKey, SignalSample> prov = a.snapshotAll(now);
        final VehicleProfile vp = vehicleProfile;
        final AdaptApiSignalProvider.TripCache tc = adapt.getTripCache();

        DimDataHub.get().applyBatch(w -> {
            w.setNightMode(isNight);
            w.setVehicleSignals(speedKmh, gear, dmCode, dmLabel,
                    spS.isValid() ? spS.timestampElapsedMs : 0L,
                    grS.isValid() ? grS.timestampElapsedMs : 0L);
            if (slow != null) {
                w.setSlowPowertrain(rpmVal,
                        floatOrNaN(a.resolve(SignalKey.FUEL_PCT, now)),
                        floatOrNaN(a.resolve(SignalKey.EV_PCT, now)),
                        floatOrNaN(a.resolve(SignalKey.RANGE_KM, now)),
                        floatOrNaN(a.resolve(SignalKey.ODOMETER_KM, now)),
                        floatOrNaN(a.resolve(SignalKey.TEMP_AMBIENT_C, now)),
                        floatOrNaN(a.resolve(SignalKey.TEMP_INDOOR_C, now)),
                        floatOrNaN(a.resolve(SignalKey.COOLANT_TEMP_C, now)),
                        strOrEmpty(a.resolve(SignalKey.HANDBRAKE, now)));
                w.setSlowAqi(
                        floatOrNaN(a.resolve(SignalKey.AQI_AMBIENT, now)),
                        floatOrNaN(a.resolve(SignalKey.AQI_INDOOR, now)),
                        intOrZero(a.resolve(SignalKey.AQI_AMBIENT_LEVEL, now)),
                        intOrZero(a.resolve(SignalKey.AQI_INDOOR_LEVEL, now)));
                w.setPowerAndTripTelemetry(
                        floatOrNaN(a.resolve(SignalKey.RANGE_FUEL_KM, now)),
                        floatOrNaN(a.resolve(SignalKey.RANGE_EV_KM, now)),
                        tc.avgFuel, tc.avgEle, tc.avgFeedback,
                        tc.tripFuel, tc.tripEle, tc.tripDistKm, tc.tripDistDayKm, tc.tripElePct,
                        tc.tripDistEleKm, tc.tripDistFuelKm, tc.tripDurationSec,
                        floatOrNaN(a.resolve(SignalKey.OIL_TEMP_C, now)),
                        floatOrNaN(a.resolve(SignalKey.CHARGE_RATE_KW, now)),
                        boolOrFalse(a.resolve(SignalKey.CHARGE_CONNECTED, now)),
                        floatOrNaN(a.resolve(SignalKey.PM25_AMBIENT, now)),
                        floatOrNaN(a.resolve(SignalKey.PM25_INDOOR, now)),
                        floatOrNaN(a.resolve(SignalKey.CO2_INDOOR, now)),
                        floatOrNaN(a.resolve(SignalKey.RAIN, now)),
                        accPct, brkPct, stAng, accM,
                        strOrEmpty(a.resolve(SignalKey.ENGINE_STATE, now)),
                        strOrEmpty(a.resolve(SignalKey.IGNITION_STATE, now)),
                        strOrEmpty(a.resolve(SignalKey.OIL_LEVEL, now)),
                        strOrEmpty(a.resolve(SignalKey.BELT_DRIVER, now)),
                        strOrEmpty(a.resolve(SignalKey.BELT_PASSENGER, now)),
                        boolOrFalse(a.resolve(SignalKey.PASSENGER_OCCUPIED, now)),
                        strOrEmpty(a.resolve(SignalKey.BELT_ROW2_LEFT, now)),
                        strOrEmpty(a.resolve(SignalKey.BELT_ROW2_CENTER, now)),
                        strOrEmpty(a.resolve(SignalKey.BELT_ROW2_RIGHT, now)),
                        slow.beltUnbuckled,
                        boolOrFalse(a.resolve(SignalKey.WARN_FUEL_LOW, now)),
                        boolOrFalse(a.resolve(SignalKey.WARN_EV_LOW, now)),
                        boolOrFalse(a.resolve(SignalKey.WARN_OIL_PRESSURE, now)),
                        boolOrFalse(a.resolve(SignalKey.WARN_COOLANT_HIGH, now)),
                        boolOrFalse(a.resolve(SignalKey.WARN_TRANS_TEMP_HIGH, now)),
                        boolOrFalse(a.resolve(SignalKey.WARN_STEERING_FAULT, now)),
                        boolOrFalse(a.resolve(SignalKey.WARN_TRANSMISSION_FAULT, now)));
            }
            if (med != null) {
                SignalSample dlS = a.resolve(SignalKey.DOOR_LABEL, now);
                String doorLabel = strOrEmpty(dlS);
                SignalSample ltS = a.resolve(SignalKey.LIGHT_LEFT_TURN, now);
                SignalSample rtS = a.resolve(SignalKey.LIGHT_RIGHT_TURN, now);
                SignalSample hzS = a.resolve(SignalKey.HAZARD, now);
                SignalSample hbS = a.resolve(SignalKey.LIGHT_HIGH_BEAM, now);
                SignalSample lbS = a.resolve(SignalKey.LIGHT_LOW_BEAM, now);
                SignalSample poS = a.resolve(SignalKey.LIGHT_POSITION, now);
                SignalSample ffS = a.resolve(SignalKey.LIGHT_FOG_FRONT, now);
                SignalSample frS = a.resolve(SignalKey.LIGHT_FOG_REAR, now);
                boolean lightsAvail = ltS.isValid() || rtS.isValid() || hzS.isValid()
                        || hbS.isValid() || lbS.isValid() || poS.isValid() || ffS.isValid() || frS.isValid();
                w.setMediumExtended(med.pressures[0], med.pressures[1], med.pressures[2], med.pressures[3],
                        med.warnMax, !doorLabel.isEmpty(), doorLabel);
                w.setMediumCabin(med.hvacPower, med.hvacAuto, med.hvacFan, med.hvacCirc,
                        med.hvacTempDrv, med.hvacTempPass, med.allLocked, med.lockLabel,
                        med.winFL, med.winFR, med.winRL, med.winRR, med.windowOpen, med.windowLabel);
                w.setLighting(boolOrFalse(ltS), boolOrFalse(rtS), boolOrFalse(hzS), boolOrFalse(hbS),
                        boolOrFalse(lbS), boolOrFalse(poS), boolOrFalse(ffS), boolOrFalse(frS), lightsAvail);
                w.setChassisAndComfort(med.autoHold, med.escMode, med.hdc,
                        med.shD, med.shP, med.svD, med.svP, med.steerHeatLvl,
                        med.sunroofPos, med.sunroofOpen, med.wpcNormalized);
                w.setAdasAndConnectivity(med.speedLimit, false,
                        med.cellularSignal, med.phoneConn, med.phoneBat);
            }
            w.setFastDynamics(rpmVal, accPct, brkPct, stAng, accM);
            if (slow == null && (sBleConnected || bleThermalDirty.getAndSet(false))) {
                w.setThermalTemps(
                        floatOrNaN(a.resolve(SignalKey.COOLANT_TEMP_C, now)),
                        floatOrNaN(a.resolve(SignalKey.OIL_TEMP_C, now)));
            }
            w.setProvenance(prov, vp);
        });

        if (doSlow) {
            DimDataSnapshot s = DimDataHub.get().snapshot();
            String digest = "spd=" + fmtDiag(speedKmh)
                    + " gear=" + (gear.isEmpty() ? "-" : gear)
                    + " dm=" + (dmLabel.isEmpty() ? "-" : dmLabel)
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

    private static final class MediumSnapshot {
        final float[] pressures = new float[4];
        int warnMax;
        String hvacPower, hvacAuto, hvacCirc, lockLabel, windowLabel, escMode;
        int hvacFan, autoHold, shD, shP, svD, svP, steerHeatLvl, wpcNormalized;
        float hvacTempDrv, hvacTempPass, winFL, winFR, winRL, winRR, sunroofPos;
        boolean allLocked, windowOpen, hdc, sunroofOpen, phoneConn;
        int speedLimit, cellularSignal, phoneBat;
    }

    private static final class SlowSnapshot {
        boolean beltUnbuckled;
    }

    private MediumSnapshot pollMedium(AdaptApiSignalProvider adapt, VhalSignalProvider vhal,
                                      AndroidSystemSignalProvider sys, long now, List<SignalSample> batch) {
        MediumSnapshot b = new MediumSnapshot();
        int[] wm = {-1};
        adapt.pollTires(now, b.pressures, wm);
        b.warnMax = wm[0];
        if (Float.isFinite(b.pressures[0])) batch.add(SignalSample.ofFloat(SignalKey.TIRE_FL_KPA, b.pressures[0], SignalSource.ADAPT_API, now));
        if (Float.isFinite(b.pressures[1])) batch.add(SignalSample.ofFloat(SignalKey.TIRE_FR_KPA, b.pressures[1], SignalSource.ADAPT_API, now));
        if (Float.isFinite(b.pressures[2])) batch.add(SignalSample.ofFloat(SignalKey.TIRE_RL_KPA, b.pressures[2], SignalSource.ADAPT_API, now));
        if (Float.isFinite(b.pressures[3])) batch.add(SignalSample.ofFloat(SignalKey.TIRE_RR_KPA, b.pressures[3], SignalSource.ADAPT_API, now));
        if (b.warnMax >= 0) batch.add(SignalSample.ofInt(SignalKey.TIRE_WARN_LEVEL, b.warnMax, SignalSource.ADAPT_API, now));

        String vhalDoors = vhal.isConnected() ? vhal.readOpenDoorsTag20() : null;
        if (vhalDoors != null) {
            vhalDoorsWereUsed = true;
            batch.add(SignalSample.ofString(SignalKey.DOOR_LABEL, vhalDoors, SignalSource.VHAL, now));
        } else {
            vhalDoorsWereUsed = false;
            batch.add(SignalSample.ofString(SignalKey.DOOR_LABEL, adapt.readOpenDoors(), SignalSource.ADAPT_API, now));
        }

        int hvacPwrRaw = adapt.readFunc(AdaptApiSignalProvider.HVAC_FUNC_POWER);
        b.hvacPower = hvacPwrRaw == 1 ? "开" : (hvacPwrRaw == 0 ? "关" : "");
        int hvacAutoRaw = adapt.readFunc(AdaptApiSignalProvider.HVAC_FUNC_AUTO);
        b.hvacAuto = hvacAutoRaw == 1 ? "AUTO" : (hvacAutoRaw == 0 ? "手动" : "");
        int hvacFanRaw = adapt.readFunc(AdaptApiSignalProvider.HVAC_FUNC_FAN);
        if (hvacFanRaw == 0) {
            b.hvacFan = 0;
        } else if (hvacFanRaw >= AdaptApiSignalProvider.HVAC_FUNC_FAN + 1 && hvacFanRaw <= AdaptApiSignalProvider.HVAC_FUNC_FAN + 9) {
            b.hvacFan = hvacFanRaw - AdaptApiSignalProvider.HVAC_FUNC_FAN;
        } else if (hvacFanRaw == AdaptApiSignalProvider.HVAC_FAN_SPEED_AUTO) {
            b.hvacFan = 10;
            if (b.hvacAuto.isEmpty()) b.hvacAuto = "AUTO";
        } else {
            b.hvacFan = -1;
        }
        int hvacCircRaw = adapt.readFunc(AdaptApiSignalProvider.HVAC_FUNC_CIRC);
        b.hvacCirc = hvacCircRaw == AdaptApiSignalProvider.HVAC_CIRC_INNER ? "内循环"
                : (hvacCircRaw == AdaptApiSignalProvider.HVAC_CIRC_OUTER ? "外循环"
                : (hvacCircRaw == AdaptApiSignalProvider.HVAC_CIRC_AUTO ? "自动循环" : ""));
        b.hvacTempDrv = DimSignalMapper.sanitizeRange(adapt.readCustomizeFuncZone(AdaptApiSignalProvider.HVAC_FUNC_TEMP, AdaptApiSignalProvider.HVAC_ZONE_DRIVER), 10f, 40f);
        b.hvacTempPass = DimSignalMapper.sanitizeRange(adapt.readCustomizeFuncZone(AdaptApiSignalProvider.HVAC_FUNC_TEMP, AdaptApiSignalProvider.HVAC_ZONE_PASS), 10f, 40f);
        boolean[] lockRes = adapt.readAllDoorsLocked();
        b.allLocked = lockRes[0];
        b.lockLabel = lockRes[1] ? (lockRes[0] ? "已落锁" : "未锁") : "";
        if (lockRes[1]) batch.add(SignalSample.ofBool(SignalKey.ALL_LOCKED, lockRes[0], SignalSource.ADAPT_API, now));
        b.winFL = adapt.readWindowPos(AdaptApiSignalProvider.WINDOW_ZONES[0]);
        b.winFR = adapt.readWindowPos(AdaptApiSignalProvider.WINDOW_ZONES[1]);
        b.winRL = adapt.readWindowPos(AdaptApiSignalProvider.WINDOW_ZONES[2]);
        b.winRR = adapt.readWindowPos(AdaptApiSignalProvider.WINDOW_ZONES[3]);
        b.windowLabel = formatOpenWindows(b.winFL, b.winFR, b.winRL, b.winRR);
        b.windowOpen = !b.windowLabel.isEmpty();

        // Lights (VHAL only for turn signals after removing 2 absent IBcm IDs)
        float vhalTurn = vhal.readFloat(vhal.propTurnSignal);
        if (Float.isFinite(vhalTurn)) {
            int tc = Math.round(vhalTurn);
            batch.add(SignalSample.ofBool(SignalKey.LIGHT_LEFT_TURN, tc == 2, SignalSource.VHAL, now));
            batch.add(SignalSample.ofBool(SignalKey.LIGHT_RIGHT_TURN, tc == 1, SignalSource.VHAL, now));
        }
        float vhalHaz = vhal.readFloat(vhal.propHazard);
        if (Float.isFinite(vhalHaz)) batch.add(SignalSample.ofBool(SignalKey.HAZARD, Math.round(vhalHaz) == 1, SignalSource.VHAL, now));
        else emitFuncLight(batch, SignalKey.HAZARD, adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_LIGHT_HAZARD_FLASHERS), now);
        float vhalHb = vhal.readFloat(vhal.propHighBeam);
        if (Float.isFinite(vhalHb)) batch.add(SignalSample.ofBool(SignalKey.LIGHT_HIGH_BEAM, Math.round(vhalHb) == 1, SignalSource.VHAL, now));
        else emitFuncLight(batch, SignalKey.LIGHT_HIGH_BEAM, adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_LIGHT_MAIN_BEAM), now);
        float vhalLb = vhal.readFloat(vhal.propHeadlights);
        if (Float.isFinite(vhalLb)) batch.add(SignalSample.ofBool(SignalKey.LIGHT_LOW_BEAM, Math.round(vhalLb) == 1, SignalSource.VHAL, now));
        else emitFuncLight(batch, SignalKey.LIGHT_LOW_BEAM, adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_LIGHT_DIPPED_BEAM), now);
        emitFuncLight(batch, SignalKey.LIGHT_POSITION, adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_LIGHT_FRONT_POSITION_LAMPS), now);
        emitFuncLight(batch, SignalKey.LIGHT_FOG_FRONT, adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_LIGHT_FRONT_FOG_LAMPS), now);
        emitFuncLight(batch, SignalKey.LIGHT_FOG_REAR, adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_LIGHT_REAR_FOG_LAMPS), now);

        int autoHoldRaw = adapt.readFunc(AdaptApiSignalProvider.SETTING_FUNC_AUTO_HOLD);
        b.autoHold = (autoHoldRaw >= 0 && autoHoldRaw <= 2) ? autoHoldRaw : -1;
        b.escMode = DimSignalMapper.mapEscMode(adapt.readFunc(AdaptApiSignalProvider.SETTING_FUNC_ESC_SPORT_MODE));
        b.hdc = DimSignalMapper.isSettingEnabled(adapt.readFunc(AdaptApiSignalProvider.SETTING_FUNC_HDC_SWITCH));
        b.shD = DimSignalMapper.mapSeatLevel(adapt.readFuncZone(AdaptApiSignalProvider.HVAC_FUNC_SEAT_HEATING, AdaptApiSignalProvider.HVAC_ZONE_DRIVER));
        b.shP = DimSignalMapper.mapSeatLevel(adapt.readFuncZone(AdaptApiSignalProvider.HVAC_FUNC_SEAT_HEATING, AdaptApiSignalProvider.HVAC_ZONE_PASS));
        b.svD = DimSignalMapper.mapSeatLevel(adapt.readFuncZone(AdaptApiSignalProvider.HVAC_FUNC_SEAT_VENTILATION, AdaptApiSignalProvider.HVAC_ZONE_DRIVER));
        b.svP = DimSignalMapper.mapSeatLevel(adapt.readFuncZone(AdaptApiSignalProvider.HVAC_FUNC_SEAT_VENTILATION, AdaptApiSignalProvider.HVAC_ZONE_PASS));
        b.steerHeatLvl = DimSignalMapper.mapSteeringHeatLevel(adapt.readFunc(AdaptApiSignalProvider.HVAC_FUNC_STEERING_WHEEL_HEAT));
        int sr = adapt.readFunc(AdaptApiSignalProvider.BCM_FUNC_SUNROOF_TILT);
        if (!DimSignalMapper.isCarFuncSentinel(sr) && sr != DimSignalMapper.COMMON_VALUE_DEFAULT && sr >= 0) {
            b.sunroofPos = sr > 0 ? 100f : 0f;
        } else {
            b.sunroofPos = adapt.readCustomizeFuncZone(AdaptApiSignalProvider.BCM_FUNC_SUNROOF_TILT, 0x10000000);
            if (!Float.isFinite(b.sunroofPos)) {
                b.sunroofPos = adapt.readCustomizeFuncZone(AdaptApiSignalProvider.BCM_FUNC_SUNROOF_TILT, 0);
            }
        }
        b.sunroofOpen = Float.isFinite(b.sunroofPos) && b.sunroofPos > 0f;
        b.wpcNormalized = DimSignalMapper.mapWpcStateCode(adapt.readFunc(AdaptApiSignalProvider.WPC_FUNC_CHARGE_STATES));

        int speedLimit = 0;
        float slCust = adapt.readCustomizeFuncZone(AdaptApiSignalProvider.SETTING_FUNC_SPEED_LIMITATION, 0);
        if (Float.isFinite(slCust) && slCust >= 20f && slCust <= 200f) {
            speedLimit = Math.round(slCust);
        } else {
            int slRaw = adapt.readFunc(AdaptApiSignalProvider.SETTING_FUNC_SPEED_LIMITATION);
            if (slRaw >= 20 && slRaw <= 200) speedLimit = slRaw;
        }
        if (speedLimit == 0) {
            int naviLim = DimDataHub.get().getNaviCameraSpeed();
            if (naviLim >= 20 && naviLim <= 200) speedLimit = naviLim;
        }
        b.speedLimit = speedLimit;
        b.phoneConn = sys.pollPhoneConnected();
        b.phoneBat = sys.getPhoneBatteryPct();
        b.cellularSignal = sys.getCellularSignal();
        batch.add(SignalSample.ofBool(SignalKey.PHONE_CONNECTED, b.phoneConn, SignalSource.SYSTEM, now));
        batch.add(SignalSample.ofInt(SignalKey.PHONE_BATTERY_PCT, b.phoneBat, SignalSource.SYSTEM, now));
        batch.add(SignalSample.ofInt(SignalKey.CELLULAR_SIGNAL, b.cellularSignal, SignalSource.SYSTEM, now));
        return b;
    }

    private SlowSnapshot pollSlow(AdaptApiSignalProvider adapt, VhalSignalProvider vhal,
                                  SmartCloudWeatherProvider weather, long now, List<SignalSample> batch) {
        SlowSnapshot b = new SlowSnapshot();
        weather.fetchIfDue(now);
        adapt.pollTripData();

        float fuelRaw = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_FUEL_LEVEL);
        if (!Float.isFinite(adapt.getCachedFuelCapacityMl())) {
            adapt.setCachedFuelCapacityMl(adapt.readCarInfoFloat(AdaptApiSignalProvider.FLT_INFO_FUEL_CAPACITY));
        }
        if (!Float.isFinite(adapt.getCachedFuelCapacityMl())) {
            float vhalCap = vhal.readFloat(vhal.propFuelCapacity);
            if (Float.isFinite(vhalCap) && vhalCap >= 20000f && vhalCap <= 100000f) {
                adapt.setCachedFuelCapacityMl(vhalCap);
            }
        }
        float adFuelPct = DimSignalMapper.normalizeFuelPercent(fuelRaw, adapt.getCachedFuelCapacityMl());
        if (Float.isFinite(adFuelPct)) batch.add(SignalSample.ofFloat(SignalKey.FUEL_PCT, adFuelPct, SignalSource.ADAPT_API, now));
        float vhFuelPct = DimSignalMapper.normalizeFuelPercent(vhal.readFloat(vhal.propFuelLevel), adapt.getCachedFuelCapacityMl());
        if (Float.isFinite(vhFuelPct)) batch.add(SignalSample.ofFloat(SignalKey.FUEL_PCT, vhFuelPct, SignalSource.VHAL, now));

        float evRaw = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_EV_BATTERY_LEVEL);
        float adEvPct = DimSignalMapper.normalizeLevelPercent(evRaw, adapt.getCachedEvCapacity());
        if (Float.isFinite(adEvPct)) batch.add(SignalSample.ofFloat(SignalKey.EV_PCT, adEvPct, SignalSource.ADAPT_API, now));
        if (!adapt.hasSensorManager()) {
            float vhEvPct = DimSignalMapper.normalizeLevelPercent(vhal.readFloat(vhal.propEvBatteryLevel), adapt.getCachedEvCapacity());
            if (Float.isFinite(vhEvPct)) batch.add(SignalSample.ofFloat(SignalKey.EV_PCT, vhEvPct, SignalSource.VHAL, now));
        }

        float adRange = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_ENDURANCE_MILEAGE);
        if (Float.isFinite(adRange)) batch.add(SignalSample.ofFloat(SignalKey.RANGE_KM, adRange, SignalSource.ADAPT_API, now));
        float vhRange = vhal.readFloat(vhal.propRangeRemaining);
        if (Float.isFinite(vhRange)) batch.add(SignalSample.ofFloat(SignalKey.RANGE_KM, vhRange, SignalSource.VHAL, now));

        float adOdo = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_ODOMETER);
        if (Float.isFinite(adOdo)) batch.add(SignalSample.ofFloat(SignalKey.ODOMETER_KM, adOdo, SignalSource.ADAPT_API, now));
        float vhOdo = vhal.readFloat(vhal.propOdometer);
        if (Float.isFinite(vhOdo)) batch.add(SignalSample.ofFloat(SignalKey.ODOMETER_KM, vhOdo, SignalSource.VHAL, now));

        float ambRaw = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_TEMP_AMBIENT);
        if (Float.isFinite(ambRaw)) batch.add(SignalSample.ofFloat(SignalKey.TEMP_AMBIENT_C, ambRaw / 2f, SignalSource.ADAPT_API, now));
        float vhAmb = vhal.readFloat(vhal.propOutsideTemp);
        if (Float.isFinite(vhAmb)) batch.add(SignalSample.ofFloat(SignalKey.TEMP_AMBIENT_C, vhAmb, SignalSource.VHAL, now));
        float indRaw = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_TEMP_INDOOR);
        if (Float.isFinite(indRaw)) batch.add(SignalSample.ofFloat(SignalKey.TEMP_INDOOR_C, indRaw / 2f, SignalSource.ADAPT_API, now));
        float coolRaw = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_COOLANT_TEMP);
        if (Float.isFinite(coolRaw)) batch.add(SignalSample.ofFloat(SignalKey.COOLANT_TEMP_C, coolRaw / 2f, SignalSource.ADAPT_API, now));

        String adHb = DimSignalMapper.mapHandbrakeCode(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_HANDBRAKE, true));
        if (!adHb.isEmpty()) batch.add(SignalSample.ofString(SignalKey.HANDBRAKE, adHb, SignalSource.ADAPT_API, now));
        float vhPb = vhal.readFloat(vhal.propParkingBrake);
        if (Float.isFinite(vhPb)) {
            batch.add(SignalSample.ofString(SignalKey.HANDBRAKE, Math.round(vhPb) == 1 ? "拉起" : "松开", SignalSource.VHAL, now));
        }

        float aqiAmb = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_AQI_AMBIENT);
        if (Float.isFinite(aqiAmb)) batch.add(SignalSample.ofFloat(SignalKey.AQI_AMBIENT, aqiAmb, SignalSource.ADAPT_API, now));
        float aqiInd = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_AQI_INDOOR);
        if (Float.isFinite(aqiInd)) batch.add(SignalSample.ofFloat(SignalKey.AQI_INDOOR, aqiInd, SignalSource.ADAPT_API, now));
        float oilTemp = vhal.readFloat(vhal.propOilTemp);
        if (Float.isFinite(oilTemp)) batch.add(SignalSample.ofFloat(SignalKey.OIL_TEMP_C, oilTemp, SignalSource.VHAL, now));
        float chargeRate = vhal.readFloat(vhal.propChargeRate);
        if (Float.isFinite(chargeRate)) batch.add(SignalSample.ofFloat(SignalKey.CHARGE_RATE_KW, chargeRate, SignalSource.VHAL, now));
        float chargeConn = vhal.readFloat(vhal.propChargeConnected);
        if (Float.isFinite(chargeConn)) batch.add(SignalSample.ofBool(SignalKey.CHARGE_CONNECTED, Math.round(chargeConn) == 1, SignalSource.VHAL, now));

        float pm25A = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_PM25_AMBIENT);
        if (Float.isFinite(pm25A)) batch.add(SignalSample.ofFloat(SignalKey.PM25_AMBIENT, pm25A, SignalSource.ADAPT_API, now));
        float pm25I = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_PM25_INDOOR);
        if (Float.isFinite(pm25I)) batch.add(SignalSample.ofFloat(SignalKey.PM25_INDOOR, pm25I, SignalSource.ADAPT_API, now));
        float co2I = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_CO2_INDOOR);
        if (Float.isFinite(co2I)) batch.add(SignalSample.ofFloat(SignalKey.CO2_INDOOR, co2I, SignalSource.ADAPT_API, now));
        float rain = adapt.readContinuous(AdaptApiSignalProvider.SENSOR_RAIN);
        if (Float.isFinite(rain)) batch.add(SignalSample.ofFloat(SignalKey.RAIN, rain, SignalSource.ADAPT_API, now));

        String ign = DimSignalMapper.mapIgnitionState(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_IGNITION_STATE, false));
        if (!ign.isEmpty()) batch.add(SignalSample.ofString(SignalKey.IGNITION_STATE, ign, SignalSource.ADAPT_API, now));
        String oil = DimSignalMapper.mapOilLevel(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_ENGINE_OIL_LEVEL, false));
        if (!oil.isEmpty()) batch.add(SignalSample.ofString(SignalKey.OIL_LEVEL, oil, SignalSource.ADAPT_API, now));
        int drvBeltCode = adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_SAFE_BELT_DRIVER, true);
        int passBeltCode = adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_SAFE_BELT_PASSENGER, true);
        String bDrv = DimSignalMapper.mapBeltState(drvBeltCode);
        String bPass = DimSignalMapper.mapBeltState(passBeltCode);
        if (!bDrv.isEmpty()) batch.add(SignalSample.ofString(SignalKey.BELT_DRIVER, bDrv, SignalSource.ADAPT_API, now));
        if (!bPass.isEmpty()) batch.add(SignalSample.ofString(SignalKey.BELT_PASSENGER, bPass, SignalSource.ADAPT_API, now));
        b.beltUnbuckled = drvBeltCode == DimSignalMapper.BELT_UNBUCKLED;

        batch.add(SignalSample.ofBool(SignalKey.WARN_FUEL_LOW,
                DimSignalMapper.isWarningActive(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_WARN_FUEL_RED, true)), SignalSource.ADAPT_API, now));
        batch.add(SignalSample.ofBool(SignalKey.WARN_EV_LOW,
                DimSignalMapper.isWarningActive(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_WARN_EV_BATTERY_LOW, true)), SignalSource.ADAPT_API, now));
        batch.add(SignalSample.ofBool(SignalKey.WARN_OIL_PRESSURE,
                DimSignalMapper.isWarningActive(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_WARN_ENGINE_OIL_PRESSURE, true)), SignalSource.ADAPT_API, now));
        batch.add(SignalSample.ofBool(SignalKey.WARN_COOLANT_HIGH,
                DimSignalMapper.isWarningActive(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_WARN_ENGINE_COOLANT_TEMP_HIGH, true)), SignalSource.ADAPT_API, now));
        batch.add(SignalSample.ofBool(SignalKey.WARN_TRANS_TEMP_HIGH,
                DimSignalMapper.isWarningActive(adapt.readEventOrFallback(AdaptApiSignalProvider.SENSOR_WARN_TRANSMISSION_TEMP_HIGH, true)), SignalSource.ADAPT_API, now));
        return b;
    }

    private static void emitFuncLight(List<SignalSample> batch, SignalKey key, int raw, long now) {
        if (!DimSignalMapper.isCarFuncSentinel(raw) && raw >= 0) {
            batch.add(SignalSample.ofBool(key, DimSignalMapper.isLightActive(raw), SignalSource.ADAPT_API, now));
        }
    }

    private static String formatOpenWindows(float fl, float fr, float rl, float rr) {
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

    private void postBg(Runnable r) {
        Handler h = bgHandler;
        if (h != null && started) h.post(r);
    }

    private static float floatOrNaN(SignalSample s) {
        return (s != null && s.isValid()) ? s.floatVal : Float.NaN;
    }

    private static int intOrZero(SignalSample s) {
        return (s != null && s.isValid()) ? s.intVal : 0;
    }

    private static boolean boolOrFalse(SignalSample s) {
        return s != null && s.isValid() && s.boolVal;
    }

    private static String strOrEmpty(SignalSample s) {
        return (s != null && s.isValid()) ? s.strVal : "";
    }

    private static String fmtDiag(float v) {
        return Float.isFinite(v) ? String.valueOf(Math.round(v)) : "-";
    }

    // Public delegators preserving existing API & unit test signatures
    public static boolean isFreshVhalPropertyValue(Object cpVal) {
        return VhalSignalProvider.isFreshPropertyValue(cpVal);
    }

    public static float convertTripDistanceMetersToKm(float meters) {
        return AdaptApiSignalProvider.convertTripDistanceMetersToKm(meters);
    }

    public static long convertTripDurationMsToSec(long ms) {
        return AdaptApiSignalProvider.convertTripDurationMsToSec(ms);
    }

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

    public static boolean isBleConnected() {
        return sBleConnected;
    }

    public static VehicleProfile getVehicleProfile() {
        return sVehicleProfile;
    }

    static int[] watchedFuncIdsForTest() {
        return AdaptApiSignalProvider.watchedFuncIdsForTest();
    }

    public static String getLastLoggedDigest() {
        return sLastLoggedDigest;
    }
}
