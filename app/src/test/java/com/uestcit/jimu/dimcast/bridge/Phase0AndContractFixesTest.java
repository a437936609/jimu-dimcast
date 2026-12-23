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
        assertEquals(0, DimSignalMapper.mapWpcStateCode(0x26010101)); // NO_DEVICE
        assertEquals(0, DimSignalMapper.mapWpcStateCode(0x26010102)); // STANDBY
        assertEquals(1, DimSignalMapper.mapWpcStateCode(0x26010103)); // CHARGING
        assertEquals(2, DimSignalMapper.mapWpcStateCode(0x26010104)); // FULLY_CHARGED
        assertEquals(3, DimSignalMapper.mapWpcStateCode(0x26010105)); // ERROR
        assertEquals(3, DimSignalMapper.mapWpcStateCode(0x26010108)); // FOD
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
}
