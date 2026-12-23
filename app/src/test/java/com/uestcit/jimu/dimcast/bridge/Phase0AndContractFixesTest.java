package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimSafetyGate;
import com.uestcit.jimu.dimcast.theme.DimTemplateBinder;
import com.uestcit.jimu.dimcast.theme.DimThemeModel;
import com.uestcit.jimu.dimcast.theme.DimThemeParser;
import org.junit.Test;

public class Phase0AndContractFixesTest {
    @Test
    public void wpcMapping_matchesVerifiedIWpcConstants() {
        assertEquals(-1, DimSignalMapper.mapWpcStateCode(0));
        assertEquals(-1, DimSignalMapper.mapWpcStateCode(255));
        // Wrong legacy 0x2601xxxx values (WORK_MODE_*) must NOT match charge states
        assertEquals(-1, DimSignalMapper.mapWpcStateCode(0x26010101));
        assertEquals(-1, DimSignalMapper.mapWpcStateCode(0x26010103));
        // Jar-verified IWpc CHARGE_STATE_* constants: 0x26020101..0x26020109
        assertEquals(0, DimSignalMapper.mapWpcStateCode(0x26020101)); // NO_DEVICE
        assertEquals(0, DimSignalMapper.mapWpcStateCode(0x26020102)); // STANDBY
        assertEquals(1, DimSignalMapper.mapWpcStateCode(0x26020103)); // CHARGING
        assertEquals(2, DimSignalMapper.mapWpcStateCode(0x26020104)); // FULLY_CHARGED
        assertEquals(3, DimSignalMapper.mapWpcStateCode(0x26020105)); // ERROR
        assertEquals(3, DimSignalMapper.mapWpcStateCode(0x26020108)); // FOD
        assertEquals(3, DimSignalMapper.mapWpcStateCode(0x26020109)); // PEPS_INTERRUPT
    }

    @Test
    public void seatAndSteeringHeat_preserveAllLevelsAndAuto() {
        assertEquals(0, DimSignalMapper.mapSeatLevel(0));
        assertEquals(1, DimSignalMapper.mapSeatLevel(DimSignalMapper.SEAT_HEATING_LEVEL_1));
        assertEquals(2, DimSignalMapper.mapSeatLevel(DimSignalMapper.SEAT_HEATING_LEVEL_2));
        assertEquals(3, DimSignalMapper.mapSeatLevel(DimSignalMapper.SEAT_HEATING_LEVEL_3));
        assertEquals(4, DimSignalMapper.mapSeatLevel(DimSignalMapper.SEAT_HEATING_LEVEL_AUTO));
        assertEquals(4, DimSignalMapper.mapSeatLevel(DimSignalMapper.SEAT_VENT_LEVEL_AUTO));

        assertEquals(0, DimSignalMapper.mapSteeringHeatLevel(0));
        assertEquals(1, DimSignalMapper.mapSteeringHeatLevel(DimSignalMapper.STEERING_HEAT_LOW));
        assertEquals(2, DimSignalMapper.mapSteeringHeatLevel(DimSignalMapper.STEERING_HEAT_MID));
        assertEquals(3, DimSignalMapper.mapSteeringHeatLevel(DimSignalMapper.STEERING_HEAT_HIGH));
        assertEquals(4, DimSignalMapper.mapSteeringHeatLevel(DimSignalMapper.STEERING_HEAT_AUTO));
        assertTrue(DimSignalMapper.isSettingEnabled(DimSignalMapper.STEERING_HEAT_MID));
        assertTrue(DimSignalMapper.isSettingEnabled(DimSignalMapper.STEERING_HEAT_AUTO));

        assertEquals("正常", DimSignalMapper.mapEscMode(0));
        assertEquals("运动", DimSignalMapper.mapEscMode(1));
        assertEquals("关闭", DimSignalMapper.mapEscMode(2));

        // ICarFunction sentinels (DEFAULT=2, ERROR=253, NONE=254, UNKNOWN=255)
        for (int s : new int[]{253, 254, 255}) {
            assertEquals(0, DimSignalMapper.mapSeatLevel(s));
            assertEquals(0, DimSignalMapper.mapSteeringHeatLevel(s));
            assertEquals("", DimSignalMapper.mapEscMode(s));
            assertFalse(DimSignalMapper.isLightActive(s));
            assertFalse(DimSignalMapper.isSettingEnabled(s));
        }
        assertEquals(0, DimSignalMapper.mapSeatLevel(2));
        assertEquals(0, DimSignalMapper.mapSteeringHeatLevel(2));
        assertFalse(DimSignalMapper.isLightActive(2));
        assertFalse(DimSignalMapper.isSettingEnabled(2));
        assertEquals(1, DimSignalMapper.mapAqiLevel(2106113));
        assertEquals(2, DimSignalMapper.mapAqiLevel(2106114));
        assertEquals(6, DimSignalMapper.mapAqiLevel(2106118));
        // Speculative indoor range removed (not present in ecarx.adapterapi.jar)
        assertEquals(0, DimSignalMapper.mapAqiLevel(2106369));
        assertEquals(0, DimSignalMapper.mapAqiLevel(2106374));
        assertEquals(0, DimSignalMapper.mapAqiLevel(999999));
        // XC merged into OFFROAD
        assertEquals("OFFROAD", DimSignalMapper.mapDriveModeCode(0x22010104));
        assertEquals("OFFROAD", DimSignalMapper.mapDriveModeCode(0x22010113));
    }

    @Test
    public void safetyGate_failsClosedOnUnknownSpeedOrStaleSignals() {
        DimDataSnapshot unknownSpeed = DimDataSnapshot.builder()
                .vehicle(false, Float.NaN, "P", "", "")
                .timestamps(10_000L, 10_000L, 10_000L)
                .build();
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, unknownSpeed));

        DimDataSnapshot staleGear = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .timestamps(10_000L, 9_500L, 5_000L)
                .build();
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, staleGear));

        DimDataSnapshot staleSpeed = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .timestamps(10_000L, 5_000L, 9_500L)
                .build();
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, staleSpeed));

        DimDataSnapshot futureTs = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .timestamps(10_000L, 10_500L, 9_500L)
                .build();
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, futureTs));

        DimDataSnapshot zeroNow = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .timestamps(0L, 0L, 0L)
                .build();
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, zeroNow));

        DimDataSnapshot validFresh = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .timestamps(10_000L, 9_500L, 9_000L)
                .build();
        assertTrue(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, validFresh));
    }

    @Test
    public void speeding_respectsHysteresisDeadzone() {
        DimDataSnapshot withinDeadzone = DimDataSnapshot.builder()
                .vehicle(false, 81.5f, "D", "", "")
                .adasConnectivity(80, false, 3, false, -1)
                .build();
        assertFalse(withinDeadzone.speeding);

        DimDataSnapshot overDeadzone = DimDataSnapshot.builder()
                .vehicle(false, 82.5f, "D", "", "")
                .adasConnectivity(80, false, 3, false, -1)
                .build();
        assertTrue(overDeadzone.speeding);

        DimDataSnapshot latchedDrop = DimDataSnapshot.builder()
                .vehicle(false, 81.0f, "D", "", "")
                .adasConnectivity(80, true, 3, false, -1)
                .build();
        assertTrue(latchedDrop.speeding);

        DimDataSnapshot noLimit = DimDataSnapshot.builder()
                .vehicle(false, 81.0f, "D", "", "")
                .adasConnectivity(0, true, 3, false, -1)
                .build();
        assertFalse(noLimit.speeding);

        // End-to-end DimDataHub speeding hysteresis latch (independent of caller passing false)
        DimDataHub hub = DimDataHub.get();
        hub.applyBatch(w -> {
            w.setVehicleSignals(80f, "D", "COMFORT", "舒适", 10_000L);
            w.setAdasAndConnectivity(80, false, 3, false, -1);
        });
        assertFalse(hub.snapshot().speeding);
        hub.applyBatch(w -> {
            w.setVehicleSignals(83f, "D", "COMFORT", "舒适", 10_100L);
            w.setAdasAndConnectivity(80, false, 3, false, -1);
        });
        assertTrue(hub.snapshot().speeding);
        hub.applyBatch(w -> {
            w.setVehicleSignals(81f, "D", "COMFORT", "舒适", 10_200L);
            w.setAdasAndConnectivity(80, false, 3, false, -1);
        });
        assertTrue(hub.snapshot().speeding); // latched inside (limit, limit+2]
        hub.applyBatch(w -> w.setVehicleSignals(79f, "D", "COMFORT", "舒适", 10_300L));
        assertFalse(hub.snapshot().speeding); // clears once <= limit
        // Also verify speedLimit==0 clears immediately
        hub.applyBatch(w -> {
            w.setVehicleSignals(95f, "D", "COMFORT", "舒适", 10_400L);
            w.setAdasAndConnectivity(80, false, 3, false, -1);
        });
        assertTrue(hub.snapshot().speeding);
        hub.applyBatch(w -> w.setAdasAndConnectivity(0, false, 3, false, -1));
        assertFalse(hub.snapshot().speeding);
    }

    @Test
    public void reReviewContractFixes_negativeNumbersSpeedLimitLyricNullsAndPbTag() {
        DimDataSnapshot neg = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .extended(0f, 50f, Float.NaN, 300f, 1000f, -5f, 20f, 90f, "拉起",
                        Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, false, "")
                .lyric("", "hello", "", "", 0.58f)
                .chassisComfort(0, "正常", false, 4, 0, 0, 0, 4, 25.5f, true, 0)
                .adasConnectivity(0, false, -1, false, -1)
                .build();
        assertEquals("-5℃", DimTemplateBinder.bind("{{vehicle.tempAmbient}}℃", neg));
        assertEquals("foo - -5℃", DimTemplateBinder.bind("foo - {{vehicle.tempAmbient}}℃", neg));
        assertEquals("室外 - -5℃", DimTemplateBinder.bind("室外 - {{vehicle.tempAmbient}}℃", neg));
        assertEquals("D", DimTemplateBinder.bind("D / {{navi.roadName}}", neg));
        assertEquals("--", DimTemplateBinder.bind("{{vehicle.tireFL}}", neg));
        assertEquals("58", DimTemplateBinder.bind("{{lyric.progressPct}}", neg));
        assertEquals(4f, DimTemplateBinder.bindFloat("vehicle.steeringHeatLevel", neg, -1f), 0.01f);
        assertEquals(25.5f, DimTemplateBinder.bindFloat("vehicle.sunroofPos", neg, -1f), 0.01f);
        assertEquals("", DimTemplateBinder.bind("{{vehicle.speedLimit}}", neg));
        assertTrue(Float.isNaN(DimTemplateBinder.bindFloat("vehicle.speedLimit", neg, Float.NaN)));

        // Non-clock layer default format must be "" (not "HH:mm")
        DimThemeModel gm = DimThemeParser.parse("{\"schema\":\"dim-theme/v1\",\"id\":\"g\",\"name\":\"G\","
                + "\"themeMode\":{\"layers\":[{\"id\":\"sp\",\"type\":\"vehicle_gauge\",\"x\":0,\"y\":0,\"w\":100,\"h\":100,\"valueBind\":\"vehicle.speed\","
                + "\"when\":{\"doorOpen\":null},\"adjustWhen\":{\"crossView\":{\"alpha\":null,\"x\":null}}}]}}");
        assertEquals("", gm.themeLayers.get(0).format);
        assertEquals("$text", gm.themeLayers.get(0).color);
        assertEquals("$accent", gm.themeLayers.get(0).highlightColor);
        assertTrue(gm.themeLayers.get(0).when == null || gm.themeLayers.get(0).when.doorOpen == null);
        assertTrue(gm.themeLayers.get(0).crossViewAdjust.alpha == null);

        // Wire-aware readPbTag20: field 1 (length-delimited bytes containing 0x20, 0x02) must NOT match!
        byte[] fakePayload = new byte[]{0x0A, 0x02, 0x20, 0x02};
        assertEquals(null, DimSignalMapper.readPbTag20(fakePayload));
        byte[] realField4 = new byte[]{0x0A, 0x02, 0x20, 0x09, 0x20, 0x02};
        assertEquals(Integer.valueOf(2), DimSignalMapper.readPbTag20(realField4));
        // 10-byte varint with overflow bits (shift==63 && (b&0x7F) > 1) must be rejected cleanly
        byte[] overflowVarint = new byte[]{
                0x20, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80,
                (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, (byte) 0x80, 0x02
        };
        assertEquals(null, DimSignalMapper.readPbTag20(overflowVarint));

        // hvacFan == 10 outputs "AUTO" (matches IHvac.FAN_SPEED_LEVEL_AUTO)
        DimDataSnapshot fanAuto = DimDataSnapshot.builder()
                .cabin(30f, 10f, 1, 1, "开", "AUTO", 10, "内循环", 22f, 22f,
                        true, "已落锁", 0f, 0f, 0f, 0f, false, "")
                .build();
        assertEquals("AUTO", DimTemplateBinder.bind("{{vehicle.hvacFan}}", fanAuto));

        // Explicit JSON null on string fields must NOT stringify to literal "null" (Android 9 org.json guard)
        DimThemeModel nullStr = DimThemeParser.parse("{\"schema\":\"dim-theme/v1\",\"id\":\"ns\",\"name\":null,"
                + "\"author\":null,\"themeMode\":{\"background\":{\"type\":null,\"scrimColor\":null},"
                + "\"layers\":[{\"id\":\"t1\",\"type\":\"text\",\"x\":0,\"y\":0,\"w\":100,\"h\":40,"
                + "\"bind\":null,\"color\":null,\"highlightColor\":null,\"alpha\":null,\"min\":null}]}}");
        assertEquals("ns", nullStr.name);
        assertEquals("", nullStr.author);
        assertEquals("", nullStr.background.scrimColor);
        assertEquals("", nullStr.themeLayers.get(0).bind);
        assertEquals("$text", nullStr.themeLayers.get(0).color);
        assertEquals("$accent", nullStr.themeLayers.get(0).highlightColor);
        assertEquals(1f, nullStr.themeLayers.get(0).alpha, 0.001f);
    }

    @Test
    public void parserAndBinder_supportViewportHiddenFogAndNewConditions() {
        String json = "{"
                + "\"schema\":\"dim-theme/v1\",\"id\":\"test_vp\",\"name\":\"Test\","
                + "\"themeMode\":{\"layers\":["
                + "  {\"id\":\"l1\",\"type\":\"text\",\"x\":10,\"y\":10,\"w\":100,\"h\":40,\"hidden\":true,\"bind\":\"hi\","
                + "   \"when\":{\"lightFogFront\":true,\"lightFogRear\":false,\"seatVentActive\":true,\"handbrake\":true,\"allLocked\":true,\"engineRunning\":true,\"escSport\":true}}"
                + "]},"
                + "\"mapOverlayMode\":{\"viewport\":{\"x\":360,\"y\":0,\"w\":1200,\"h\":720,\"borderRadius\":24,\"dimScrim\":0.15},\"layers\":[]}"
                + "}";
        DimThemeModel m = DimThemeParser.parse(json);
        assertNotNull(m.mapOverlayViewport);
        assertTrue(m.hasActiveOverlayViewport());
        assertEquals(360, m.mapOverlayViewport.x);
        assertEquals(1200, m.mapOverlayViewport.w);
        assertEquals(24f, m.mapOverlayViewport.borderRadius, 0.01f);
        assertTrue(m.themeLayers.get(0).hidden);

        DimDataSnapshot matchSnap = DimDataSnapshot.builder()
                .vehicle(false, 0f, "P", "", "")
                .extended(800f, 50f, Float.NaN, 300f, 1000f, 20f, 22f, 90f, "拉起",
                        240f, 240f, 240f, 240f, 0, false, "")
                .cabin(30f, 10f, 1, 1, "开", "AUTO", 2, "内循环", 22f, 22f,
                        true, "已落锁", 0f, 0f, 0f, 0f, false, "")
                .powerTrip(300f, Float.NaN, 7f, Float.NaN, Float.NaN, 7f, Float.NaN, 10f, 10f, 0f,
                        95f, 0f, false, 10f, 5f, 500f, 0f, 0f, 0f, 0f, 0f,
                        "运行", "ON", "正常", "已系", "已系", false,
                        false, false, false, false, false)
                .extraSafetyAndTrip(12f, 20f, 600L, true, "已系", "", "", false, false)
                .lights(false, false, false, false, false, false, true, false)
                .chassisComfort(0, "关闭", false, 4, 0, 2, 0, 4, 0f, false, 1)
                .weather("小雨", 78f, "07", "成都")
                .build();

        assertTrue(DimTemplateBinder.matches(m.themeLayers.get(0).when, matchSnap));
        assertEquals("AUTO", DimTemplateBinder.bind("{{vehicle.seatHeatDriver}}", matchSnap));
        assertEquals("AUTO", DimTemplateBinder.bind("{{vehicle.steeringHeatLevel}}", matchSnap));
        assertEquals("小雨", DimTemplateBinder.bind("{{weather.phenomena}}", matchSnap));
        assertEquals("78", DimTemplateBinder.bind("{{weather.humidity}}", matchSnap));
        assertEquals("成都", DimTemplateBinder.bind("{{weather.city}}", matchSnap));
        assertEquals("12", DimTemplateBinder.bind("{{vehicle.tripDistEleKm}}", matchSnap));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.speed}}", DimDataSnapshot.builder().build()));
    }

    public static final class FakeCpVal {
        private final int status;
        private final long ts;
        FakeCpVal(int status, long ts) { this.status = status; this.ts = ts; }
        public int getStatus() { return status; }
        public long getTimestamp() { return ts; }
    }

    @Test
    public void testVhalTimestampGuardTripUnitsAndUnknownDefaults() {
        assertFalse(DimVehicleObserver.isFreshVhalPropertyValue(null));
        assertFalse(DimVehicleObserver.isFreshVhalPropertyValue(new FakeCpVal(1, 1000L)));
        assertFalse(DimVehicleObserver.isFreshVhalPropertyValue(new FakeCpVal(0, 0L)));
        assertFalse(DimVehicleObserver.isFreshVhalPropertyValue(new FakeCpVal(0, -5L)));
        assertTrue(DimVehicleObserver.isFreshVhalPropertyValue(new FakeCpVal(0, 26402950717L)));

        assertEquals(2.3f, DimVehicleObserver.convertTripDistanceMetersToKm(2300f), 0.001f);
        assertTrue(Float.isNaN(DimVehicleObserver.convertTripDistanceMetersToKm(-1f)));
        assertTrue(Float.isNaN(DimVehicleObserver.convertTripDistanceMetersToKm(Float.NaN)));
        assertEquals(2040L, DimVehicleObserver.convertTripDurationMsToSec(2040000L));
        assertEquals(-1L, DimVehicleObserver.convertTripDurationMsToSec(-1L));

        DimDataSnapshot dcy11 = DimDataSnapshot.builder()
                .vehicle(false, 0f, "", "COMFORT", "舒适")
                .powerTrip(430f, Float.NaN, 11.0f, Float.NaN, Float.NaN, 0.3f, Float.NaN, 2.3f, 0f, 0f,
                        Float.NaN, Float.NaN, false, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                        Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                        "", "行驶", "正常", "", "", false,
                        false, false, false, false, false)
                .lights(false, false, false, false, false, false, false, false, false)
                .chassisComfort(-1, "正常", false, 0, 0, 0, 0, 0, Float.NaN, false, -1)
                .build();

        assertFalse(dcy11.lightsAvailable);
        assertEquals(-1, dcy11.autoHold);
        assertEquals("", DimTemplateBinder.bind("{{vehicle.autoHold}}", dcy11));
        assertEquals("2.3", DimTemplateBinder.bind("{{vehicle.tripDistKm}}", dcy11));
        assertEquals("正常", DimTemplateBinder.bind("HOLD:{{vehicle.autoHold}} · {{vehicle.escMode}}", dcy11));
        assertEquals("舒适", DimTemplateBinder.bind("HB:{{vehicle.handbrake}} · {{vehicle.driveModeLabel}}", dcy11));
        assertEquals("", DimTemplateBinder.bind("机油 {{vehicle.oilTemp}}℃ · 水温 {{vehicle.coolantTemp}}℃", dcy11));
    }
}
