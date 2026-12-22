package com.uestcit.jimu.dimcast.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

/**
 * Signature-protected external control hook for {@code jimu.autotask}, shortcuts, or diagnostics.
 */
public class DimControlReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        Intent svc = new Intent(context, DimCastService.class);
        svc.setAction(intent.getAction());
        if (intent.getData() != null) {
            svc.setDataAndType(intent.getData(), intent.getType());
        }
        if (intent.getClipData() != null) {
            svc.setClipData(intent.getClipData());
        }
        if ((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
            svc.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
        }
        if (intent.getExtras() != null) {
            svc.putExtras(intent.getExtras());
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(svc);
            } else {
                context.startService(svc);
            }
        } catch (Throwable ignored) {
        }
    }
}
