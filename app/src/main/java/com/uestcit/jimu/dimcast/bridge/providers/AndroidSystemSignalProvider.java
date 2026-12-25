package com.uestcit.jimu.dimcast.bridge.providers;

import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Build;
import android.os.SystemClock;
import android.telephony.PhoneStateListener;
import android.telephony.SignalStrength;
import android.telephony.TelephonyManager;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import com.uestcit.jimu.dimcast.signal.VehicleProfile;
import com.uestcit.jimu.dimcast.signal.VehicleSignalProvider;
import java.util.Arrays;

/**
 * Android framework signal provider: telephony signal strength, HFP/A2DP phone link & battery,
 * and {@link Configuration#uiMode} night state.
 */
public final class AndroidSystemSignalProvider implements VehicleSignalProvider {
    private static final String TAG = "DimSysProv";

    private final Context appContext;
    private volatile SignalSink sink;
    private volatile boolean started;
    private volatile boolean btConnected;
    private volatile int cachedPhoneBattery = -1;
    private volatile int cachedCellularSignal = -1;
    private PhoneStateListener phoneStateListener;
    private TelephonyManager telephonyManager;

    private final BroadcastReceiver btReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            if (intent == null) return;
            String action = intent.getAction();
            long now = SystemClock.elapsedRealtime();
            if ("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED".equals(action)) {
                int level = intent.getIntExtra("android.bluetooth.device.extra.BATTERY_LEVEL", -1);
                if (level >= 0 && level <= 100) {
                    cachedPhoneBattery = level;
                    btConnected = true;
                    emitPhone(true, level, now);
                }
            } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
                btConnected = true;
                emitPhone(true, cachedPhoneBattery, now);
            } else if (BluetoothDevice.ACTION_ACL_DISCONNECTED.equals(action)) {
                if (!checkBluetoothConnected()) {
                    btConnected = false;
                    cachedPhoneBattery = -1;
                    emitPhone(false, -1, now);
                }
            }
        }
    };

    public AndroidSystemSignalProvider(Context context) {
        this.appContext = context.getApplicationContext();
    }

    @Override
    public SignalSource source() {
        return SignalSource.SYSTEM;
    }

    @Override
    public void start(SignalSink sink, VehicleProfile profile) {
        this.sink = sink;
        this.started = true;
        registerBtReceiver();
        registerTelephonyListener();
    }

    @Override
    public void setFastMode(boolean fast) {
        // Event-driven listeners + medium poll snapshot.
    }

    @Override
    public void stop() {
        started = false;
        unregisterBtReceiver();
        unregisterTelephonyListener();
        btConnected = false;
        cachedPhoneBattery = -1;
        cachedCellularSignal = -1;
        sink = null;
    }

    @Override
    public boolean isConnected() {
        return started;
    }

    public boolean isConfigNight() {
        Configuration cfg = appContext.getResources().getConfiguration();
        return cfg != null && (cfg.uiMode & Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES;
    }

    public boolean pollPhoneConnected() {
        boolean conn = checkBluetoothConnected();
        btConnected = conn;
        if (!conn) {
            cachedPhoneBattery = -1;
        }
        return conn;
    }

    public int getPhoneBatteryPct() {
        return btConnected ? cachedPhoneBattery : -1;
    }

    public int getCellularSignal() {
        return cachedCellularSignal;
    }

    private void emitPhone(boolean connected, int pct, long now) {
        SignalSink s = sink;
        if (s != null) {
            s.onSamples(Arrays.asList(
                    SignalSample.ofBool(SignalKey.PHONE_CONNECTED, connected, SignalSource.SYSTEM, now),
                    SignalSample.ofInt(SignalKey.PHONE_BATTERY_PCT, pct, SignalSource.SYSTEM, now)
            ));
        }
    }

    private boolean checkBluetoothConnected() {
        try {
            BluetoothAdapter ba = BluetoothAdapter.getDefaultAdapter();
            if (ba != null && ba.isEnabled()) {
                return ba.getProfileConnectionState(BluetoothProfile.HEADSET) == BluetoothProfile.STATE_CONNECTED
                        || ba.getProfileConnectionState(BluetoothProfile.A2DP) == BluetoothProfile.STATE_CONNECTED;
            }
        } catch (Throwable t) {
            LogUtils.d(TAG, "BluetoothAdapter query failed: " + t.getMessage());
        }
        return false;
    }

    private void registerBtReceiver() {
        try {
            IntentFilter filter = new IntentFilter();
            filter.addAction("android.bluetooth.device.action.BATTERY_LEVEL_CHANGED");
            filter.addAction(BluetoothDevice.ACTION_ACL_CONNECTED);
            filter.addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED);
            appContext.registerReceiver(btReceiver, filter);
        } catch (Throwable ignored) {}
    }

    private void unregisterBtReceiver() {
        try { appContext.unregisterReceiver(btReceiver); } catch (Throwable ignored) {}
    }

    private void registerTelephonyListener() {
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

    private void unregisterTelephonyListener() {
        if (telephonyManager != null && phoneStateListener != null) {
            try { telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE); } catch (Throwable ignored) {}
        }
        phoneStateListener = null;
        telephonyManager = null;
    }

    private static int clamp04(int lvl) {
        return (lvl < 0) ? -1 : Math.min(4, lvl);
    }
}
