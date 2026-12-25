package com.uestcit.jimu.dimcast.bridge.providers;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.Handler;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import com.uestcit.jimu.dimcast.signal.VehicleProfile;
import com.uestcit.jimu.dimcast.signal.VehicleSignalProvider;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import org.json.JSONObject;

/**
 * Queries {@code com.ecarx.smartcloud} WeatherApiService over one-shot AIDL bind/unbind.
 */
public final class SmartCloudWeatherProvider implements VehicleSignalProvider {
    private static final String TAG = "DimWeatherProv";
    private static final String WEATHER_SERVICE_ACTION = "com.ecarx.intent.action.WEATHER_API_SERVICE";
    private static final String WEATHER_SERVICE_PKG = "com.ecarx.smartcloud";
    private static final String IWEATHER_DESCRIPTOR = "ecarx.weatherservice.IWeather";
    private static final String ICALLBACK_DESCRIPTOR = "ecarx.weatherservice.IWeatherAPICallback";
    private static final int TRANSACTION_GET_WEATHER = IBinder.FIRST_CALL_TRANSACTION;
    private static final long WEATHER_REFRESH_MS = 600_000L;
    private static final long WEATHER_RETRY_MS = 60_000L;
    private static final long WEATHER_UNBIND_TIMEOUT_MS = 5_000L;

    public static final class WeatherSnapshot {
        public final float temp, aqi, humidity;
        public final String phenomena, code, city;

        public WeatherSnapshot(float temp, float aqi, float humidity, String phenomena, String code, String city) {
            this.temp = temp;
            this.aqi = aqi;
            this.humidity = humidity;
            this.phenomena = phenomena == null ? "" : phenomena;
            this.code = code == null ? "" : code;
            this.city = city == null ? "" : city;
        }

        public static final WeatherSnapshot EMPTY = new WeatherSnapshot(Float.NaN, Float.NaN, Float.NaN, "", "", "");
    }

    private final Context appContext;
    private final Handler bgHandler;
    private volatile SignalSink sink;
    private volatile boolean started;
    private volatile ServiceConnection activeConn;
    private volatile Runnable activeTimeout;
    private volatile WeatherSnapshot cache = WeatherSnapshot.EMPTY;
    private volatile long lastFetchMs;
    private volatile boolean lastFailed;

    public SmartCloudWeatherProvider(Context context, Handler bgHandler) {
        this.appContext = context.getApplicationContext();
        this.bgHandler = bgHandler;
    }

    @Override
    public SignalSource source() {
        return SignalSource.WEATHER_CLOUD;
    }

    @Override
    public void start(SignalSink sink, VehicleProfile profile) {
        this.sink = sink;
        this.started = true;
    }

    @Override
    public void setFastMode(boolean fast) {
        // Weather refreshes on 10-minute / 60s-retry schedule regardless of fast mode.
    }

    @Override
    public void stop() {
        started = false;
        unbindActive();
        cache = WeatherSnapshot.EMPTY;
        lastFetchMs = 0L;
        lastFailed = false;
        sink = null;
    }

    @Override
    public boolean isConnected() {
        return started && !lastFailed && lastFetchMs > 0L;
    }

    public WeatherSnapshot getCache() {
        return cache;
    }

    public void fetchIfDue(long nowElapsedMs) {
        if (!started || activeConn != null) return;
        long interval = lastFailed ? WEATHER_RETRY_MS : WEATHER_REFRESH_MS;
        if (lastFetchMs != 0L && (nowElapsedMs - lastFetchMs) < interval) return;
        lastFetchMs = nowElapsedMs;

        final Intent intent = new Intent(WEATHER_SERVICE_ACTION).setPackage(WEATHER_SERVICE_PKG);
        final AtomicBoolean unbound = new AtomicBoolean(false);
        final ServiceConnection[] ref = new ServiceConnection[1];
        final Runnable[] timeoutRef = new Runnable[1];
        final Runnable unbindOnce = () -> {
            if (timeoutRef[0] != null) bgHandler.removeCallbacks(timeoutRef[0]);
            if (unbound.compareAndSet(false, true) && ref[0] != null) {
                if (activeConn == ref[0]) {
                    activeConn = null;
                    activeTimeout = null;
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
                                        parseResult(phenomena, tempStr, wCode, rawJson);
                                        lastFailed = false;
                                    } catch (Throwable t) {
                                        lastFailed = true;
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
                    lastFailed = true;
                    unbindOnce.run();
                }
            }

            @Override
            public void onServiceDisconnected(ComponentName name) {
                unbindOnce.run();
            }
        };
        ref[0] = conn;
        activeConn = conn;
        activeTimeout = unbindOnce;
        try {
            boolean ok = appContext.bindService(intent, conn, Context.BIND_AUTO_CREATE);
            if (!ok) {
                lastFailed = true;
                activeConn = null;
                activeTimeout = null;
            } else if (!started || activeConn != conn) {
                unbindOnce.run();
            } else {
                bgHandler.postDelayed(unbindOnce, WEATHER_UNBIND_TIMEOUT_MS);
            }
        } catch (Throwable ignored) {
            lastFailed = true;
            activeConn = null;
            activeTimeout = null;
        }
    }

    private void unbindActive() {
        Runnable unbind = activeTimeout;
        ServiceConnection conn = activeConn;
        activeConn = null;
        activeTimeout = null;
        if (unbind != null) {
            unbind.run();
        } else if (conn != null) {
            try { appContext.unbindService(conn); } catch (Throwable ignored) {}
        }
    }

    private void parseResult(String phenomena, String tempStr, String wCode, String rawJson) {
        if (!started) return;
        WeatherSnapshot prev = cache;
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
        WeatherSnapshot next = new WeatherSnapshot(temp, aqi, hum, phen, code, city);
        cache = next;
        SignalSink s = sink;
        if (s != null) {
            long now = SystemClock.elapsedRealtime();
            List<SignalSample> samples = new ArrayList<>(6);
            if (Float.isFinite(next.temp)) {
                samples.add(SignalSample.ofFloat(SignalKey.TEMP_AMBIENT_C, next.temp, SignalSource.WEATHER_CLOUD, now));
            }
            if (Float.isFinite(next.aqi)) {
                samples.add(SignalSample.ofFloat(SignalKey.AQI_AMBIENT, next.aqi, SignalSource.WEATHER_CLOUD, now));
            }
            if (Float.isFinite(next.humidity)) {
                samples.add(SignalSample.ofFloat(SignalKey.WEATHER_HUMIDITY_PCT, next.humidity, SignalSource.WEATHER_CLOUD, now));
            }
            samples.add(SignalSample.ofString(SignalKey.WEATHER_PHENOMENA, next.phenomena, SignalSource.WEATHER_CLOUD, now));
            samples.add(SignalSample.ofString(SignalKey.WEATHER_CODE, next.code, SignalSource.WEATHER_CLOUD, now));
            samples.add(SignalSample.ofString(SignalKey.WEATHER_CITY, next.city, SignalSource.WEATHER_CLOUD, now));
            s.onSamples(samples);
        }
    }
}
