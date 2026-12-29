package com.uestcit.jimu.dimcast.service;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Signature-protected external control hook for {@code thememanager}, {@code jimu.autotask}, or diagnostics.
 * Matches {@link DimCastService}'s {@code OPENAPI_NAVI_PERMISSION}, enforces an explicit action allowlist,
 * and forwards URI read grants only for theme-import actions.
 */
public class DimControlReceiver extends BroadcastReceiver {
    private static final Set<String> ALLOWED_ACTIONS = Collections.unmodifiableSet(new HashSet<>(Arrays.asList(
            DimCastService.ACTION_SET_MODE,
            DimCastService.ACTION_SET_THEME,
            DimCastService.ACTION_DELETE_THEME,
            DimCastService.ACTION_SET_IDLE_FALLBACK,
            DimCastService.ACTION_SET_OVERLAY_THEME,
            DimCastService.ACTION_SET_IDLE_THEME,
            DimCastService.ACTION_TOGGLE_YIELD,
            DimCastService.ACTION_RELOAD_THEMES,
            DimCastService.ACTION_SYNC_XTZ_DIM,
            DimCastService.ACTION_QUERY_STATE,
            DimCastService.ACTION_OBD_CMD,
            DimCastService.ACTION_OBD_BLE_OTA
    )));

    private static boolean isImportAction(String action) {
        return DimCastService.ACTION_SET_THEME.equals(action)
                || DimCastService.ACTION_SYNC_XTZ_DIM.equals(action)
                || DimCastService.ACTION_OBD_BLE_OTA.equals(action);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        if (!ALLOWED_ACTIONS.contains(action)) return;
        Intent svc = new Intent(context, DimCastService.class);
        svc.setAction(action);
        if (isImportAction(action)) {
            if (intent.getData() != null) {
                svc.setDataAndType(intent.getData(), intent.getType());
            }
            if (intent.getClipData() != null) {
                svc.setClipData(intent.getClipData());
            }
            if ((intent.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0) {
                svc.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            }
        }
        if (intent.getExtras() != null) {
            svc.putExtras(intent.getExtras());
            if (!isImportAction(action)) {
                svc.removeExtra(DimCastService.EXTRA_THEME_URI);
            }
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
