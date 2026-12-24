package com.uestcit.jimu.dimcast.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.mode.DimMode;

public class DimBootReceiver extends BroadcastReceiver {
    private static final String TAG = "DimBootReceiver";
    public static final String ACTION_EAS_LAUNCH_BAT_3RD = "com.ecarx.intent.action.EAS_LAUNCH_BAT_3RD";
    public static final String ACTION_POWER_ON = "android.intent.action.POWER_ON";
    public static final String ACTION_AVNOFF_OFF = "ecarx.intent.action.carsignal.AVNOFF_OFF";

    static boolean isSupportedAction(String action) {
        return ACTION_EAS_LAUNCH_BAT_3RD.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || ACTION_POWER_ON.equals(action)
                || ACTION_AVNOFF_OFF.equals(action)
                || Intent.ACTION_SCREEN_ON.equals(action)
                || Intent.ACTION_USER_PRESENT.equals(action);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null) {
            return;
        }
        String action = intent.getAction();
        if (!isSupportedAction(action)) {
            return;
        }
        DimPreferences prefs = new DimPreferences(context);
        DimMode mode = prefs.getUserMode();
        LogUtils.i(TAG, "onReceive action=" + action + " userMode=" + mode);
        if (mode != DimMode.OFF) {
            if (!com.uestcit.jimu.dimcast.bridge.DimMediaListenerService.isEnabled(context)) {
                com.uestcit.jimu.dimcast.bridge.DimMediaListenerService.ensureEnabled(context);
            }
            DimCastService.ensureStarted(context);
        }
    }
}
