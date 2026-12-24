package com.uestcit.jimu.dimcast.theme;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Evaluates {@code when} conditions and resolves {@code {{token.path}}} bindings safely.
 */
public final class DimTemplateBinder {
    private static final Pattern TOKEN_PATTERN = Pattern.compile("\\{\\{\\s*([a-zA-Z0-9_.]+)\\s*\\}\\}");

    private DimTemplateBinder() {}

    public static boolean matches(DimThemeModel.ConditionSpec when, DimDataSnapshot snap) {
        if (when == null || when.isEmpty() || snap == null) {
            return true;
        }
        if (when.musicActive != null && when.musicActive.booleanValue() != snap.musicActive) {
            return false;
        }
        if (when.playing != null && when.playing.booleanValue() != snap.playing) {
            return false;
        }
        if (when.navigating != null && when.navigating.booleanValue() != snap.navigating) {
            return false;
        }
        if (when.cruising != null && when.cruising.booleanValue() != snap.cruising) {
            return false;
        }
        if (when.crossView != null && when.crossView.booleanValue() != snap.crossViewShowing) {
            return false;
        }
        if (when.nightMode != null && when.nightMode.booleanValue() != snap.nightMode) {
            return false;
        }
        if (!when.gearEquals.isEmpty() && !matchesTokenList(when.gearEquals, snap.gear)) {
            return false;
        }
        if (when.doorOpen != null && when.doorOpen.booleanValue() != snap.doorOpen) {
            return false;
        }
        if (when.windowOpen != null && when.windowOpen.booleanValue() != snap.windowOpen) {
            return false;
        }
        if (when.tireAlert != null && when.tireAlert.booleanValue() != (snap.tireWarnLevel >= 1)) {
            return false;
        }
        if (when.hasCamera != null && when.hasCamera.booleanValue() != (snap.naviCameraDistM > 0)) {
            return false;
        }
        if (!when.driveModeEquals.isEmpty()
                && !matchesTokenList(when.driveModeEquals, snap.driveModeLabel)
                && !matchesTokenList(when.driveModeEquals, snap.driveMode)
                && !matchesTokenList(when.driveModeEquals, DimThemeModel.toEnglishDriveMode(snap.driveModeLabel))) {
            return false;
        }
        if (when.beltUnbuckled != null && when.beltUnbuckled.booleanValue() != snap.beltUnbuckled) {
            return false;
        }
        if (when.charging != null && when.charging.booleanValue() != snap.chargeConnected) {
            return false;
        }
        if (when.warnActive != null && when.warnActive.booleanValue() != snap.warnActive) {
            return false;
        }
        if (when.turnLeft != null && when.turnLeft.booleanValue() != snap.lightLeftTurn) {
            return false;
        }
        if (when.turnRight != null && when.turnRight.booleanValue() != snap.lightRightTurn) {
            return false;
        }
        if (when.hazard != null && when.hazard.booleanValue() != snap.hazard) {
            return false;
        }
        if (when.lightHighBeam != null && when.lightHighBeam.booleanValue() != snap.lightHighBeam) {
            return false;
        }
        if (when.lightLowBeam != null && when.lightLowBeam.booleanValue() != snap.lightLowBeam) {
            return false;
        }
        if (when.lightPosition != null && when.lightPosition.booleanValue() != snap.lightPosition) {
            return false;
        }
        if (when.lightFogFront != null && when.lightFogFront.booleanValue() != snap.lightFogFront) {
            return false;
        }
        if (when.lightFogRear != null && when.lightFogRear.booleanValue() != snap.lightFogRear) {
            return false;
        }
        if (when.autoHold != null && when.autoHold.booleanValue() != (snap.autoHold == 2)) {
            return false;
        }
        if (when.escSport != null) {
            String esc = snap.escMode == null ? "" : snap.escMode.toLowerCase(Locale.ROOT);
            boolean isSportOrOff = esc.contains("运动") || esc.contains("关") || esc.contains("sport") || esc.contains("off");
            if (when.escSport.booleanValue() != isSportOrOff) return false;
        }
        if (when.hdc != null && when.hdc.booleanValue() != snap.hdc) {
            return false;
        }
        if (when.seatHeatActive != null && when.seatHeatActive.booleanValue() != (snap.seatHeatDriver > 0 || snap.seatHeatPass > 0)) {
            return false;
        }
        if (when.seatVentActive != null && when.seatVentActive.booleanValue() != (snap.seatVentDriver > 0 || snap.seatVentPass > 0)) {
            return false;
        }
        if (when.steeringHeat != null && when.steeringHeat.booleanValue() != snap.steeringHeat) {
            return false;
        }
        if (when.sunroofOpen != null && when.sunroofOpen.booleanValue() != snap.sunroofOpen) {
            return false;
        }
        if (when.speeding != null && when.speeding.booleanValue() != snap.speeding) {
            return false;
        }
        if (when.wpcCharging != null && when.wpcCharging.booleanValue() != (snap.wpcState == 1)) {
            return false;
        }
        if (when.handbrake != null) {
            String hb = snap.handbrake == null ? "" : snap.handbrake.trim().toLowerCase(Locale.ROOT);
            boolean engaged = "拉起".equals(hb) || "开启".equals(hb) || "on".equals(hb) || "true".equals(hb) || "engaged".equals(hb);
            if (when.handbrake.booleanValue() != engaged) return false;
        }
        if (when.allLocked != null && when.allLocked.booleanValue() != snap.allLocked) {
            return false;
        }
        if (when.engineRunning != null) {
            String eng = snap.engineState == null ? "" : snap.engineState.trim().toLowerCase(Locale.ROOT);
            boolean running = eng.contains("运行") || eng.contains("启动") || "running".equals(eng) || "on".equals(eng);
            if (when.engineRunning.booleanValue() != running) return false;
        }
        if (when.phoneConnected != null && when.phoneConnected.booleanValue() != snap.phoneConnected) {
            return false;
        }
        return true;
    }

    private static boolean matchesTokenList(String csv, String actual) {
        if (csv == null || csv.isEmpty() || actual == null || actual.isEmpty()) return false;
        for (String part : csv.split(",")) {
            if (part.trim().equalsIgnoreCase(actual.trim())) return true;
        }
        return false;
    }

    public static String bind(String template, DimDataSnapshot snap) {
        if (template == null || template.isEmpty() || snap == null) {
            return "";
        }
        if (template.indexOf("{{") < 0) {
            return template;
        }
        Matcher m = TOKEN_PATTERN.matcher(template);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String key = m.group(1);
            String replacement = lookup(key, snap);
            m.appendReplacement(sb, Matcher.quoteReplacement(replacement));
        }
        m.appendTail(sb);
        // Clean empty segments and dangling separators when telemetry/artist tokens resolve blank
        return cleanRenderedText(sb.toString());
    }

    static String cleanRenderedText(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        // Remove orphaned unit/label fragments left by empty tokens (e.g. "· 档 ·", "车外 ℃", "HOLD:", "HB:", "油温 ℃")
        s = s.replaceAll("(^|[·\\-/|]\\s*)档(\\s*($|[·\\-/|]))", "$1$3");
        s = s.replaceAll("车外\\s*℃", "");
        s = s.replaceAll("车内\\s*℃", "");
        s = s.replaceAll("(?:机油|油温|水温)\\s*℃", "");
        s = s.replaceAll("(?i)(^|[·\\-/|]\\s*)(?:HOLD|HB):\\s*(?=$|[·\\-/|])", "$1");
        s = s.replaceAll("(?i)续航\\s*km", "");
        // Collapse repeated middle separators and whitespace
        s = s.replaceAll("\\s*//\\s*(?=//)", " ");
        s = s.replaceAll("([·|]\\s*){2,}", "$1");
        s = s.replaceAll("(\\s-(?!\\d)\\s*){2,}", " - ");
        s = s.trim();
        boolean changed = true;
        while (changed && !s.isEmpty()) {
            changed = false;
            for (String tok : new String[]{"//", "·", "|", "/", ","}) {
                if (s.startsWith(tok)) {
                    s = s.substring(tok.length()).trim();
                    changed = true;
                }
                if (s.endsWith(tok)) {
                    s = s.substring(0, s.length() - tok.length()).trim();
                    changed = true;
                }
            }
            // Strip leading "-" ONLY when it acts as a separator (not negative number like "-5℃" or missing "--")
            if (s.startsWith("-") && !s.startsWith("--") && (s.length() == 1 || !Character.isDigit(s.charAt(1)))) {
                s = s.substring(1).trim();
                changed = true;
            }
            if (s.endsWith("-") && !s.endsWith("--")) {
                s = s.substring(0, s.length() - 1).trim();
                changed = true;
            }
        }
        return s.replaceAll("\\s{2,}", " ").trim();
    }

    public static float bindFloat(String key, DimDataSnapshot snap, float fallback) {
        if (key == null || key.isEmpty() || snap == null) {
            return fallback;
        }
        String k = key.trim();
        if (k.startsWith("{{") && k.endsWith("}}")) {
            k = k.substring(2, k.length() - 2).trim();
        }
        switch (k) {
            case "music.progressPct":
                return snap.progressPercent();
            case "lyric.progressPct":
                return snap.lyricLineProgress * 100f;
            case "vehicle.speed":
                return validOr(snap.speedKmh, fallback);
            case "vehicle.rpm":
                return validOr(snap.rpm, fallback);
            case "vehicle.fuelPct":
                return validOr(snap.fuelPct, fallback);
            case "vehicle.evPct":
                return validOr(snap.evPct, fallback);
            case "vehicle.rangeKm":
                return validOr(snap.rangeKm, fallback);
            case "vehicle.odometerKm":
                return validOr(snap.odometerKm, fallback);
            case "vehicle.tempAmbient":
                return validOr(snap.tempAmbientC, fallback);
            case "vehicle.tempIndoor":
                return validOr(snap.tempIndoorC, fallback);
            case "vehicle.coolantTemp":
                return validOr(snap.coolantTempC, fallback);
            case "vehicle.tireFL":
                return validOr(snap.tireFLKpa, fallback);
            case "vehicle.tireFR":
                return validOr(snap.tireFRKpa, fallback);
            case "vehicle.tireRL":
                return validOr(snap.tireRLKpa, fallback);
            case "vehicle.tireRR":
                return validOr(snap.tireRRKpa, fallback);
            case "vehicle.aqiAmbient":
                return validOr(snap.aqiAmbient, fallback);
            case "vehicle.aqiIndoor":
                return validOr(snap.aqiIndoor, fallback);
            case "vehicle.hvacFan":
                return snap.hvacFan >= 0 ? snap.hvacFan : fallback;
            case "vehicle.hvacTempDriver":
                return validOr(snap.hvacTempDriver, fallback);
            case "vehicle.hvacTempPass":
                return validOr(snap.hvacTempPass, fallback);
            case "vehicle.winFL":
                return validOr(snap.winFL, fallback);
            case "vehicle.winFR":
                return validOr(snap.winFR, fallback);
            case "vehicle.winRL":
                return validOr(snap.winRL, fallback);
            case "vehicle.winRR":
                return validOr(snap.winRR, fallback);
            case "vehicle.rangeFuelKm":
                return validOr(snap.rangeFuelKm, fallback);
            case "vehicle.rangeEvKm":
                return validOr(snap.rangeEvKm, fallback);
            case "vehicle.avgFuel":
                return validOr(snap.avgFuel, fallback);
            case "vehicle.avgEle":
                return validOr(snap.avgEle, fallback);
            case "vehicle.avgFeedback":
                return validOr(snap.avgFeedback, fallback);
            case "vehicle.tripFuel":
                return validOr(snap.tripFuel, fallback);
            case "vehicle.tripEle":
                return validOr(snap.tripEle, fallback);
            case "vehicle.tripDistKm":
                return validOr(snap.tripDistKm, fallback);
            case "vehicle.tripDistDayKm":
                return validOr(snap.tripDistDayKm, fallback);
            case "vehicle.tripElePct":
                return validOr(snap.tripElePct, fallback);
            case "vehicle.oilTemp":
                return validOr(snap.oilTempC, fallback);
            case "vehicle.chargeRate":
                return validOr(snap.chargeRate, fallback);
            case "vehicle.pm25Ambient":
                return validOr(snap.pm25Ambient, fallback);
            case "vehicle.pm25Indoor":
                return validOr(snap.pm25Indoor, fallback);
            case "vehicle.co2Indoor":
                return validOr(snap.co2Indoor, fallback);
            case "vehicle.rain":
                return validOr(snap.rain, fallback);
            case "vehicle.acceleratorPct":
                return validOr(snap.acceleratorPct, fallback);
            case "vehicle.brakePct":
                return validOr(snap.brakePct, fallback);
            case "vehicle.steeringAngle":
                return validOr(snap.steeringAngle, fallback);
            case "vehicle.accel":
                return validOr(snap.accelMps2, fallback);
            case "vehicle.seatHeatDriver":
                return snap.seatHeatDriver;
            case "vehicle.seatHeatPass":
                return snap.seatHeatPass;
            case "vehicle.seatVentDriver":
                return snap.seatVentDriver;
            case "vehicle.seatVentPass":
                return snap.seatVentPass;
            case "vehicle.steeringHeatLevel":
                return snap.steeringHeatLevel;
            case "vehicle.sunroof":
            case "vehicle.sunroofPos":
                return validOr(snap.sunroofPos, fallback);
            case "vehicle.speedLimit":
                return snap.speedLimit > 0 ? snap.speedLimit : fallback;
            case "vehicle.cellularSignal":
            case "system.cellularSignal":
                return snap.cellularSignal >= 0 ? snap.cellularSignal : fallback;
            case "vehicle.phoneBatteryPct":
            case "system.phoneBatteryPct":
                return snap.phoneBatteryPct >= 0 ? snap.phoneBatteryPct : fallback;
            case "vehicle.tripDistEleKm":
                return validOr(snap.tripDistEleKm, fallback);
            case "vehicle.tripDistFuelKm":
                return validOr(snap.tripDistFuelKm, fallback);
            case "vehicle.tripDurationSec":
                return snap.tripDurationSec > 0 ? snap.tripDurationSec : fallback;
            case "weather.humidity":
                return validOr(snap.weatherHumidityPct, fallback);
            case "navi.nextTurnDistM":
                return snap.naviNextTurnDistM;
            case "navi.remainDistM":
                return snap.naviRemainDistM;
            case "navi.remainTimeSec":
                return snap.naviRemainTimeSec;
            case "navi.cameraDistM":
                return snap.naviCameraDistM;
            case "navi.cameraSpeed":
                return snap.naviCameraSpeed;
            case "navi.sapaDistM":
                return snap.naviSapaDistM;
            case "navi.trafficLightCount":
                return snap.naviTrafficLightCount;
            case "navi.trafficLightStatus":
                return snap.naviTrafficLightStatus;
            case "navi.trafficLightDir":
                return snap.naviTrafficLightDir;
            case "navi.trafficLightSeconds":
                return snap.naviTrafficLightSeconds;
            case "navi.trafficLightWaitRound":
                return snap.naviTrafficLightWaitRound;
            default:
                try {
                    return Float.parseFloat(lookup(k, snap));
                } catch (NumberFormatException ignored) {
                    return fallback;
                }
        }
    }

    private static float validOr(float v, float fallback) {
        return Float.isFinite(v) ? v : fallback;
    }

    private static String lookup(String key, DimDataSnapshot snap) {
        if (key == null) return "";
        switch (key) {
            case "music.title": return snap.title;
            case "music.artist": return snap.artist;
            case "music.album": return snap.album;
            case "music.sourcePkg": return snap.sourcePkg;
            case "music.progressPct": return String.valueOf(snap.progressPercent());
            case "lyric.curr": return snap.lyricCurr;
            case "lyric.prev": return snap.lyricPrev;
            case "lyric.next": return snap.lyricNext;
            case "lyric.trans": return snap.lyricTrans;
            case "lyric.progressPct": return String.valueOf(Math.round(Math.max(0f, Math.min(100f, snap.lyricLineProgress * 100f))));
            case "navi.roadName": return snap.naviRoadName;
            case "navi.curRoadName": return snap.naviCurRoadName;
            case "navi.nextTurnDistM": return snap.naviNextTurnDistM > 0 ? String.valueOf(snap.naviNextTurnDistM) : "";
            case "navi.nextTurnDistLabel": return formatDist(snap.naviNextTurnDistM);
            case "navi.remainDistM": return snap.naviRemainDistM > 0 ? String.valueOf(snap.naviRemainDistM) : "";
            case "navi.remainDistLabel": return formatDist(snap.naviRemainDistM);
            case "navi.remainTimeSec": return snap.naviRemainTimeSec > 0 ? String.valueOf(snap.naviRemainTimeSec) : "";
            case "navi.etaLabel": return formatEta(snap.naviRemainTimeSec);
            case "navi.turnId": return snap.naviTurnId > 0 ? String.valueOf(snap.naviTurnId) : "";
            case "navi.cameraDistM": return snap.naviCameraDistM > 0 ? String.valueOf(snap.naviCameraDistM) : "";
            case "navi.cameraSpeed": return snap.naviCameraSpeed > 0 ? String.valueOf(snap.naviCameraSpeed) : "";
            case "navi.sapaName": return snap.naviSapaName;
            case "navi.sapaDistM": return snap.naviSapaDistM > 0 ? String.valueOf(snap.naviSapaDistM) : "";
            case "navi.laneCount": return snap.naviLaneEnabled && snap.naviLaneCount > 0 ? String.valueOf(snap.naviLaneCount) : "";
            case "navi.trafficLightCount": return snap.naviTrafficLightCount > 0 ? String.valueOf(snap.naviTrafficLightCount) : "";
            case "navi.trafficLightStatus": return snap.naviTrafficLightStatus >= 0 ? String.valueOf(snap.naviTrafficLightStatus) : "";
            case "navi.trafficLightDir": return snap.naviTrafficLightCount > 0 ? String.valueOf(snap.naviTrafficLightDir) : "";
            case "navi.trafficLightSeconds": return snap.naviTrafficLightSeconds > 0 ? String.valueOf(snap.naviTrafficLightSeconds) : "";
            case "navi.trafficLightWaitRound": return snap.naviTrafficLightWaitRound > 0 ? String.valueOf(snap.naviTrafficLightWaitRound) : "";
            case "navi.trafficLightsJson": return snap.naviTrafficLightsJson;
            case "vehicle.speed": return formatInt(snap.speedKmh);
            case "vehicle.gear": return snap.gear;
            case "vehicle.driveMode": return snap.driveMode;
            case "vehicle.driveModeLabel": return snap.driveModeLabel.isEmpty() ? snap.driveMode : snap.driveModeLabel;
            case "vehicle.rpm": return formatInt(snap.rpm);
            case "vehicle.fuelPct": return formatInt(snap.fuelPct);
            case "vehicle.evPct": return formatInt(snap.evPct);
            case "vehicle.rangeKm": return formatInt(snap.rangeKm);
            case "vehicle.odometerKm": return formatInt(snap.odometerKm);
            case "vehicle.tempAmbient": return formatTemp(snap.tempAmbientC);
            case "vehicle.tempIndoor": return formatTemp(snap.tempIndoorC);
            case "vehicle.coolantTemp": return formatInt(snap.coolantTempC);
            case "vehicle.handbrake": return snap.handbrake;
            case "vehicle.tireFL": return formatTire(snap.tireFLKpa);
            case "vehicle.tireFR": return formatTire(snap.tireFRKpa);
            case "vehicle.tireRL": return formatTire(snap.tireRLKpa);
            case "vehicle.tireRR": return formatTire(snap.tireRRKpa);
            case "vehicle.tireWarn": return formatTireWarn(snap.tireWarnLevel);
            case "vehicle.doorOpen": return snap.doorOpen ? "true" : "false";
            case "vehicle.doorLabel": return snap.doorLabel;
            case "vehicle.aqiAmbient": return formatInt(snap.aqiAmbient);
            case "vehicle.aqiIndoor": return formatInt(snap.aqiIndoor);
            case "vehicle.aqiAmbientLevel": return formatAqiLevel(snap.aqiAmbientLevel);
            case "vehicle.aqiIndoorLevel": return formatAqiLevel(snap.aqiIndoorLevel);
            case "vehicle.hvacPower": return snap.hvacPower;
            case "vehicle.hvacAuto": return snap.hvacAuto;
            case "vehicle.hvacFan": return snap.hvacFan == 10 ? "AUTO" : (snap.hvacFan >= 0 ? String.valueOf(snap.hvacFan) : "");
            case "vehicle.hvacCirc": return snap.hvacCirc;
            case "vehicle.hvacTempDriver": return formatTemp(snap.hvacTempDriver);
            case "vehicle.hvacTempPass": return formatTemp(snap.hvacTempPass);
            case "vehicle.allLocked": return snap.lockLabel.isEmpty() ? "" : (snap.allLocked ? "true" : "false");
            case "vehicle.lockLabel": return snap.lockLabel;
            case "vehicle.winFL": return formatInt(snap.winFL);
            case "vehicle.winFR": return formatInt(snap.winFR);
            case "vehicle.winRL": return formatInt(snap.winRL);
            case "vehicle.winRR": return formatInt(snap.winRR);
            case "vehicle.windowOpen": return snap.windowOpen ? "true" : "false";
            case "vehicle.windowLabel": return snap.windowLabel;
            case "vehicle.rangeFuelKm": return formatInt(snap.rangeFuelKm);
            case "vehicle.rangeEvKm": return formatInt(snap.rangeEvKm);
            case "vehicle.avgFuel": return formatDecimal1(snap.avgFuel);
            case "vehicle.avgEle": return formatDecimal1(snap.avgEle);
            case "vehicle.avgFeedback": return formatDecimal1(snap.avgFeedback);
            case "vehicle.tripFuel": return formatDecimal1(snap.tripFuel);
            case "vehicle.tripEle": return formatDecimal1(snap.tripEle);
            case "vehicle.tripDistKm": return formatTemp(snap.tripDistKm);
            case "vehicle.tripDistDayKm": return formatInt(snap.tripDistDayKm);
            case "vehicle.tripElePct": return formatInt(snap.tripElePct);
            case "vehicle.oilTemp": return formatTemp(snap.oilTempC);
            case "vehicle.chargeRate": return formatDecimal1(snap.chargeRate);
            case "vehicle.chargeConnected": return snap.chargeConnected ? "已连接" : "未连接";
            case "vehicle.pm25Ambient": return formatInt(snap.pm25Ambient);
            case "vehicle.pm25Indoor": return formatInt(snap.pm25Indoor);
            case "vehicle.co2Indoor": return formatInt(snap.co2Indoor);
            case "vehicle.rain": return formatInt(snap.rain);
            case "vehicle.acceleratorPct": return formatInt(snap.acceleratorPct);
            case "vehicle.brakePct": return formatInt(snap.brakePct);
            case "vehicle.steeringAngle": return formatInt(snap.steeringAngle);
            case "vehicle.accel": return formatDecimal1(snap.accelMps2);
            case "vehicle.engineState": return snap.engineState;
            case "vehicle.ignitionState": return snap.ignitionState;
            case "vehicle.oilLevel": return snap.oilLevel;
            case "vehicle.beltDriver": return snap.beltDriver;
            case "vehicle.beltPassenger": return snap.beltPassenger;
            case "vehicle.beltUnbuckled": return snap.beltUnbuckled ? "true" : "false";
            case "vehicle.warnFuelLow": return snap.warnFuelLow ? "报警" : "";
            case "vehicle.warnEvLow": return snap.warnEvLow ? "报警" : "";
            case "vehicle.warnOilPressure": return snap.warnOilPressure ? "报警" : "";
            case "vehicle.warnCoolantHigh": return snap.warnCoolantHigh ? "报警" : "";
            case "vehicle.warnTransTempHigh": return snap.warnTransTempHigh ? "报警" : "";
            case "vehicle.warnActive": return snap.warnActive ? "true" : "false";
            case "vehicle.lightLeftTurn": return snap.lightLeftTurn ? "true" : "false";
            case "vehicle.lightRightTurn": return snap.lightRightTurn ? "true" : "false";
            case "vehicle.hazard": return snap.hazard ? "true" : "false";
            case "vehicle.lightHighBeam": return snap.lightHighBeam ? "true" : "false";
            case "vehicle.lightLowBeam": return snap.lightLowBeam ? "true" : "false";
            case "vehicle.lightPosition": return snap.lightPosition ? "true" : "false";
            case "vehicle.lightFogFront": return snap.lightFogFront ? "true" : "false";
            case "vehicle.lightFogRear": return snap.lightFogRear ? "true" : "false";
            case "vehicle.autoHold": return snap.autoHold == 2 ? "保持" : (snap.autoHold == 1 ? "待命" : (snap.autoHold == 0 ? "关" : ""));
            case "vehicle.escMode": return snap.escMode;
            case "vehicle.hdc": return snap.hdc ? "true" : "false";
            case "vehicle.seatHeatDriver": return snap.seatHeatDriver == 4 ? "AUTO" : (snap.seatHeatDriver > 0 ? String.valueOf(snap.seatHeatDriver) : "0");
            case "vehicle.seatHeatPass": return snap.seatHeatPass == 4 ? "AUTO" : (snap.seatHeatPass > 0 ? String.valueOf(snap.seatHeatPass) : "0");
            case "vehicle.seatVentDriver": return snap.seatVentDriver == 4 ? "AUTO" : (snap.seatVentDriver > 0 ? String.valueOf(snap.seatVentDriver) : "0");
            case "vehicle.seatVentPass": return snap.seatVentPass == 4 ? "AUTO" : (snap.seatVentPass > 0 ? String.valueOf(snap.seatVentPass) : "0");
            case "vehicle.steeringHeat": return snap.steeringHeat ? "true" : "false";
            case "vehicle.steeringHeatLevel": return snap.steeringHeatLevel == 4 ? "AUTO" : String.valueOf(snap.steeringHeatLevel);
            case "vehicle.tripDistEleKm": return formatInt(snap.tripDistEleKm);
            case "vehicle.tripDistFuelKm": return formatInt(snap.tripDistFuelKm);
            case "vehicle.tripDurationSec": return snap.tripDurationSec > 0 ? String.valueOf(snap.tripDurationSec) : "";
            case "vehicle.passengerOccupied": return snap.passengerOccupied ? "true" : "false";
            case "vehicle.beltRow2Left": return snap.beltRow2Left;
            case "vehicle.beltRow2Center": return snap.beltRow2Center;
            case "vehicle.beltRow2Right": return snap.beltRow2Right;
            case "vehicle.warnSteeringFault": return snap.warnSteeringFault ? "报警" : "";
            case "vehicle.warnTransmissionFault": return snap.warnTransmissionFault ? "报警" : "";
            case "weather.phenomena": return snap.weatherPhenomena;
            case "weather.humidity": return formatInt(snap.weatherHumidityPct);
            case "weather.code": return snap.weatherCode;
            case "weather.city": return snap.weatherCity;
            case "vehicle.sunroof":
            case "vehicle.sunroofPos": return formatInt(snap.sunroofPos);
            case "vehicle.sunroofOpen": return snap.sunroofOpen ? "true" : "false";
            case "vehicle.wpcState":
                switch (snap.wpcState) {
                    case 1: return "充电中";
                    case 2: return "已充满";
                    case 0: return "待机";
                    case 3: return "异物报警";
                    default: return "";
                }
            case "vehicle.speedLimit": return snap.speedLimit > 0 ? String.valueOf(snap.speedLimit) : "";
            case "vehicle.speeding": return snap.speeding ? "true" : "false";
            case "vehicle.cellularSignal":
            case "system.cellularSignal": return snap.cellularSignal >= 0 ? String.valueOf(snap.cellularSignal) : "";
            case "vehicle.phoneConnected":
            case "system.phoneConnected": return snap.phoneConnected ? "已连接" : "未连接";
            case "vehicle.phoneBatteryPct":
            case "system.phoneBatteryPct": return snap.phoneBatteryPct >= 0 ? String.valueOf(snap.phoneBatteryPct) : "";
            case "time.hhmm": return formatTime("HH:mm", snap.nowWallMs);
            case "time.date": return formatTime("M月d日 EEEE", snap.nowWallMs);
            default: return "";
        }
    }

    private static String formatInt(float v) {
        return Float.isFinite(v) ? String.valueOf(Math.round(v)) : "";
    }

    private static String formatTire(float v) {
        return Float.isFinite(v) ? String.valueOf(Math.round(v)) : "--";
    }

    private static String formatTemp(float v) {
        if (!Float.isFinite(v)) return "";
        if (Math.abs(v - Math.round(v)) < 0.05f) {
            return String.valueOf(Math.round(v));
        }
        return String.format(Locale.CHINA, "%.1f", v);
    }

    private static String formatDecimal1(float v) {
        if (!Float.isFinite(v)) return "";
        return String.format(Locale.CHINA, "%.1f", v);
    }

    private static String formatTireWarn(int level) {
        switch (level) {
            case 0: return "正常";
            case 1: return "轻警示";
            case 2: return "重警示";
            case 3: return "传感器故障";
            default: return "";
        }
    }

    private static String formatAqiLevel(int level) {
        switch (level) {
            case 1: return "优";
            case 2: return "良";
            case 3: return "轻度";
            case 4: return "中度";
            case 5: return "重度";
            case 6: return "严重";
            default: return "";
        }
    }

    private static String formatDist(int meters) {
        if (meters <= 0) return "";
        if (meters < 1000) return meters + " m";
        return String.format(Locale.CHINA, "%.1f km", meters / 1000f);
    }

    private static String formatEta(int seconds) {
        if (seconds <= 0) return "";
        int mins = Math.max(1, Math.round(seconds / 60f));
        if (mins < 60) return mins + " 分钟";
        return (mins / 60) + " 小时 " + (mins % 60) + " 分";
    }

    public static String formatTime(String pattern, long wallMs) {
        String safePat = (pattern == null || pattern.trim().isEmpty()) ? "HH:mm" : pattern.trim();
        try {
            return new SimpleDateFormat(safePat, Locale.CHINA).format(new Date(wallMs));
        } catch (Throwable ignored) {
            return new SimpleDateFormat("HH:mm", Locale.CHINA).format(new Date(wallMs));
        }
    }
}
