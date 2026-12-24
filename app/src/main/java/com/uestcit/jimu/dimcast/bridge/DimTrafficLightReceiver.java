package com.uestcit.jimu.dimcast.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import com.ecarx.log.LogUtils;
import java.util.ArrayList;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Dynamic receiver for Amap traffic light countdown broadcasts ({@code KEY_TYPE=60073}).
 * Coexists with {@code ecarx.naviservice}'s receiver on the same unpermissioned action.
 *
 * <p>Consumes normalized {@code lightsData} JSON arrays (emitted by patched
 * {@code libInstrumentPannelLarge.so}) and {@code lightCount} + {@code sN/dN/gN/rN/wN}
 * simulator extras. Ignores raw top-level single-light extras because stock Amap 9.5
 * ({@code TrafficLightsCountdownInfoDisAction}) sends unnormalized status codes
 * ({@code 1=RED, 4/5=GREEN, -1=none}) that conflict with {@code 0=RED, 1/2=GREEN}.
 */
public class DimTrafficLightReceiver extends BroadcastReceiver {
    private static final String TAG = "DimTrafficLightRx";
    public static final String ACTION_AMAP_BROADCAST_SEND = "AUTONAVI_STANDARD_BROADCAST_SEND";
    public static final int KEY_TYPE_TRAFFIC_LIGHT_COUNTDOWN = 60073;
    public static final int MAX_LIGHTS = 4;

    public static final class LightItem {
        public final int status; // 0=red, 1=green, 2=greenAlt
        public final int dir;    // 0=none, 1=left, 2=straight, 3=right, 4=uturn
        public final int redSec;
        public final int greenSec;
        public final int waitRound;

        public LightItem(int status, int dir, int redSec, int greenSec, int waitRound) {
            this.status = status;
            this.dir = (dir >= 0 && dir <= 4) ? dir : 0;
            this.redSec = redSec;
            this.greenSec = greenSec;
            this.waitRound = Math.max(0, waitRound);
        }

        public int displaySeconds() {
            if (status == 0) {
                return redSec > 0 ? redSec : -1;
            }
            if (status == 1 || status == 2) {
                return greenSec > 0 ? greenSec : -1;
            }
            return -1;
        }
    }

    public static final class ParsedPayload {
        public final boolean clear;
        public final List<LightItem> lights;
        public final String normalizedJson;

        public ParsedPayload(boolean clear, List<LightItem> lights, String normalizedJson) {
            this.clear = clear;
            this.lights = lights;
            this.normalizedJson = normalizedJson == null ? "" : normalizedJson;
        }
    }

    private String lastLogSig = "";

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION_AMAP_BROADCAST_SEND.equals(intent.getAction())) {
            return;
        }
        Bundle extras = intent.getExtras();
        if (extras == null || extras.getInt("KEY_TYPE", -1) != KEY_TYPE_TRAFFIC_LIGHT_COUNTDOWN) {
            return;
        }
        boolean clear = extras.getBoolean("clearLights", false)
                || extras.getInt("clearLights", 0) == 1;
        if (clear) {
            DimDataHub.get().updateTrafficLights(0, -1, 0, -1, 0, "");
            if (!"clear".equals(lastLogSig)) {
                lastLogSig = "clear";
                LogUtils.i(TAG, "traffic light 60073: clearLights");
            }
            return;
        }

        String lightsData = extras.getString("lightsData");
        int lightCount = extras.getInt("lightCount", -1);
        ParsedPayload parsed;
        if (lightsData != null && !lightsData.isEmpty()) {
            parsed = parseLightsDataJson(lightsData);
        } else if (lightCount > 0) {
            parsed = parseLightsDataExtras(extras, lightCount);
        } else {
            // Skip raw stock single-light extras (status 1=RED, 4/5=GREEN collides with normalized 0/1/2).
            return;
        }

        if (parsed.lights.isEmpty()) {
            DimDataHub.get().updateTrafficLights(0, -1, 0, -1, 0, "");
            if (!"empty".equals(lastLogSig)) {
                lastLogSig = "empty";
                LogUtils.i(TAG, "traffic light 60073: empty parsed payload -> cleared");
            }
            return;
        }
        LightItem first = parsed.lights.get(0);
        int count = parsed.lights.size();
        int sec = first.displaySeconds();
        DimDataHub.get().updateTrafficLights(
                count, first.status, first.dir, sec, first.waitRound, parsed.normalizedJson);
        String sig = count + "|" + first.status + "|" + first.dir + "|" + sec + "|" + first.waitRound + "|" + parsed.normalizedJson;
        if (!sig.equals(lastLogSig)) {
            lastLogSig = sig;
            LogUtils.i(TAG, "traffic light 60073: count=" + count
                    + " status=" + first.status + " dir=" + first.dir
                    + " sec=" + sec + " wait=" + first.waitRound);
        }
    }

    public static ParsedPayload parseLightsDataJson(String lightsData) {
        List<LightItem> items = new ArrayList<>();
        JSONArray norm = new JSONArray();
        try {
            JSONArray arr = new JSONArray(lightsData);
            int n = Math.min(arr.length(), MAX_LIGHTS);
            for (int i = 0; i < n; i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                int status = o.optInt("trafficLightStatus", -1);
                if (!isValidStatus(status)) continue;
                int dir = o.optInt("dir", 0);
                int red = o.optInt("redLightCountDownSeconds", -1);
                int green = o.optInt("greenLightLastSecond", -1);
                int wait = o.optInt("waitRound", 0);
                LightItem item = new LightItem(status, dir, red, green, wait);
                items.add(item);
                norm.put(toJson(item));
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "parse lightsData failed: " + t.getMessage());
            return new ParsedPayload(true, new ArrayList<>(), "");
        }
        return new ParsedPayload(items.isEmpty(), items, items.isEmpty() ? "" : norm.toString());
    }

    public static ParsedPayload parseLightsDataExtras(Bundle extras, int lightCount) {
        List<LightItem> items = new ArrayList<>();
        JSONArray norm = new JSONArray();
        if (extras != null && lightCount > 0) {
            int n = Math.min(lightCount, MAX_LIGHTS);
            for (int i = 0; i < n; i++) {
                int status = extras.getInt("s" + i, -1);
                if (!isValidStatus(status)) continue;
                int dir = extras.getInt("d" + i, 0);
                int red = extras.getInt("r" + i, -1);
                int green = extras.getInt("g" + i, -1);
                int wait = extras.getInt("w" + i, 0);
                LightItem item = new LightItem(status, dir, red, green, wait);
                items.add(item);
                norm.put(toJson(item));
            }
        }
        return new ParsedPayload(items.isEmpty(), items, items.isEmpty() ? "" : norm.toString());
    }

    private static boolean isValidStatus(int status) {
        return status == 0 || status == 1 || status == 2;
    }

    private static JSONObject toJson(LightItem item) {
        JSONObject o = new JSONObject();
        try {
            o.put("trafficLightStatus", item.status);
            o.put("dir", item.dir);
            o.put("redLightCountDownSeconds", item.redSec);
            o.put("greenLightLastSecond", item.greenSec);
            o.put("waitRound", item.waitRound);
        } catch (Throwable ignored) {
        }
        return o;
    }
}
