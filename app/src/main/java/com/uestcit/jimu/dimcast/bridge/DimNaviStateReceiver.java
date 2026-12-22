package com.uestcit.jimu.dimcast.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Receives read-only navigation state from {@code ecarx.naviservice}.
 */
public class DimNaviStateReceiver extends BroadcastReceiver {
    public static final String ACTION_NAVI_DIM_STATE = "ecarx.naviservice.dim.STATE";
    public static final String ACTION_NAVI_DIM_OWNERSHIP = "ecarx.naviservice.dim.OWNERSHIP";
    public static final String PERMISSION_NAVI = "ecarx.oem.permission.OPENAPI_NAVI_PERMISSION";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_NAVI_DIM_STATE.equals(intent.getAction())) {
            return;
        }
        boolean navigating = intent.getBooleanExtra("navigating", false);
        boolean cruising = intent.getBooleanExtra("cruising", false);
        boolean crossView = intent.getBooleanExtra("crossViewShowing", false);
        boolean presentationReady = intent.getBooleanExtra("presentationReady", false);
        boolean amapPresenting = intent.hasExtra("amapPresenting")
                ? intent.getBooleanExtra("amapPresenting", false)
                : presentationReady;
        boolean forceOff = intent.getBooleanExtra("forceOff", false);
        String roadName = intent.getStringExtra("roadName");
        String curRoadName = intent.getStringExtra("curRoadName");
        int nextTurnDist = intent.getIntExtra("nextTurnDistance", 0);
        int remainDist = intent.getIntExtra("remainDistance", 0);
        int remainTimeSec = intent.getIntExtra("remainTimeSec", 0);
        int turnId = intent.getIntExtra("turnId", 0);
        String arrowSvg = intent.getStringExtra("arrowSvg");
        int camType = intent.getIntExtra("cameraType", 0);
        int camDist = intent.getIntExtra("cameraDistance", 0);
        int camSpeed = intent.getIntExtra("cameraSpeed", 0);
        String sapaName = intent.getStringExtra("sapaName");
        int sapaDist = intent.getIntExtra("sapaDistance", 0);
        boolean laneEnabled = intent.getBooleanExtra("laneEnabled", false);
        int laneCount = intent.getIntExtra("laneCount", 0);
        String laneIcons = intent.getStringExtra("laneIcons");
        DimDataHub.get().updateNaviCastFlags(amapPresenting, forceOff);
        DimDataHub.get().updateNaviState(
                navigating, cruising, crossView, presentationReady,
                roadName, curRoadName, nextTurnDist, remainDist, remainTimeSec,
                turnId, arrowSvg, camType, camDist, camSpeed,
                sapaName, sapaDist, laneEnabled, laneCount, laneIcons);
    }
}
