package com.uestcit.jimu.dimcast.mode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.theme.DimTemplateBinder;
import com.uestcit.jimu.dimcast.theme.DimThemeModel;
import org.junit.Test;

public class DimSafetyAndTelemetryTest {
    private static DimDataSnapshot snap(float speed, String gear, String dmLabel,
                                        float rpm, float fuel, float ev, float range,
                                        float tempAmb, float fl, float fr, float rl, float rr,
                                        int tireWarn, boolean doorOpen, String doorLabel) {
        return DimDataSnapshot.builder()
                .media("Track", "Artist", "Album", "com.uestcit.jimu.music", true, true, 30_000L, 120_000L, 1f, 0L)
                .lyric("", "Lyric", "", "", 0.5f)
                .naviBasic(false, false, false, true, false, "")
                .vehicle(false, speed, gear, "", dmLabel)
                .timestamps(10_000L, 9_500L, 9_500L)
                .extended(rpm, fuel, ev, range, 12345f, tempAmb, 22.5f, 88f, "拉起",
                        fl, fr, rl, rr, tireWarn, doorOpen, doorLabel)
                .prefs(0, 0, 1f, 0.58f, 0.9f, false, false, 1_700_000_000_000L)
                .build();
    }

    @Test
    public void parkVideoGate_failsClosedUnlessThemeAndGearPAndStopped() {
        assertTrue(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, snap(0f, "P", "SPORT",
                800f, 60f, 80f, 420f, 18.5f, 240f, 240f, 245f, 245f, 0, false, "")));
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.MAP_OVERLAY, snap(0f, "P", "SPORT",
                800f, 60f, 80f, 420f, 18.5f, 240f, 240f, 245f, 245f, 0, false, "")));
        // Unknown gear fails closed
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, snap(0f, "", "SPORT",
                800f, 60f, 80f, 420f, 18.5f, 240f, 240f, 245f, 245f, 0, false, "")));
        // D gear blocks video even at 0 km/h
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, snap(0f, "D", "SPORT",
                800f, 60f, 80f, 420f, 18.5f, 240f, 240f, 245f, 245f, 0, false, "")));
        // Speed > 0.5 km/h blocks video even if gear still reports P
        assertFalse(DimSafetyGate.isParkVideoAllowed(DimMode.THEME, snap(0.6f, "P", "SPORT",
                800f, 60f, 80f, 420f, 18.5f, 240f, 240f, 245f, 245f, 0, false, "")));
    }

    @Test
    public void ambientAnimationGate_blocksWhenMovingOrNotParked() {
        assertTrue(DimSafetyGate.isAmbientAnimationAllowed(snap(0f, "P", "COMFORT",
                0f, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, false, "")));
        assertFalse(DimSafetyGate.isAmbientAnimationAllowed(snap(12f, "D", "COMFORT",
                1500f, 50f, Float.NaN, 300f, 20f, 240f, 240f, 240f, 240f, 0, false, "")));
        assertFalse(DimSafetyGate.isAmbientAnimationAllowed(snap(0f, "R", "COMFORT",
                900f, 50f, Float.NaN, 300f, 20f, 240f, 240f, 240f, 240f, 0, false, "")));
    }

    @Test
    public void vehicleObserverMappings_matchVerified820AConstants() {
        // AdaptAPI ISensorEvent high constants
        assertEquals("P", DimVehicleObserver.mapGearCode(0x200230));
        assertEquals("R", DimVehicleObserver.mapGearCode(0x200240));
        assertEquals("N", DimVehicleObserver.mapGearCode(0x200210));
        assertEquals("D", DimVehicleObserver.mapGearCode(0x200220));
        assertEquals("3", DimVehicleObserver.mapGearCode(0x200203));
        assertEquals("", DimVehicleObserver.mapGearCode(-1));

        // VHAL / CarSensorEvent low constants (verified for DCY11 820A Neutral sensing)
        assertEquals("N", DimVehicleObserver.mapGearCode(1));
        assertEquals("R", DimVehicleObserver.mapGearCode(2));
        assertEquals("P", DimVehicleObserver.mapGearCode(4));
        assertEquals("D", DimVehicleObserver.mapGearCode(8));
        assertEquals("1", DimVehicleObserver.mapGearCode(16));
        assertEquals("2", DimVehicleObserver.mapGearCode(32));
        assertEquals("3", DimVehicleObserver.mapGearCode(64));

        assertEquals("经济", DimVehicleObserver.mapDriveModeLabel(0x22010101));
        assertEquals("舒适", DimVehicleObserver.mapDriveModeLabel(0x22010102));
        assertEquals("运动", DimVehicleObserver.mapDriveModeLabel(0x22010103));
        assertEquals("纯电", DimVehicleObserver.mapDriveModeLabel(0x22010106));
        assertEquals("混动", DimVehicleObserver.mapDriveModeLabel(0x22010107));
        assertEquals("自定义", DimVehicleObserver.mapDriveModeLabel(0x22010140));

        assertEquals("ECO", DimVehicleObserver.mapDriveModeCode(0x22010101));
        assertEquals("COMFORT", DimVehicleObserver.mapDriveModeCode(0x22010102));
        assertEquals("SPORT", DimVehicleObserver.mapDriveModeCode(0x22010103));

        assertEquals("P", DimVehicleObserver.mapVhalGearCode(4));
        assertEquals("R", DimVehicleObserver.mapVhalGearCode(2));
        assertEquals("N", DimVehicleObserver.mapVhalGearCode(1));
        assertEquals("D", DimVehicleObserver.mapVhalGearCode(8));
        assertEquals("1", DimVehicleObserver.mapVhalGearCode(16));
        assertEquals("", DimVehicleObserver.mapVhalGearCode(-1));
    }

    @Test
    public void fuelPercent_convertsMillilitresViaTankCapacity_on820A() {
        // DCY11 实车：FUEL_LEVEL=32000 mL, FLT_INFO_FUEL_CAPACITY=55000 mL → ~58%
        assertEquals(58.1818f, DimVehicleObserver.normalizeFuelPercent(32000f, 55000f), 0.01f);
        // Already a percent stays a percent
        assertEquals(68f, DimVehicleObserver.normalizeFuelPercent(68f, 55000f), 0.01f);
        assertEquals(0f, DimVehicleObserver.normalizeFuelPercent(0f, 55000f), 0.01f);
        // Missing / implausible capacity → 820A 55 L fallback
        assertEquals(58.1818f, DimVehicleObserver.normalizeFuelPercent(32000f, Float.NaN), 0.01f);
        assertEquals(58.1818f, DimVehicleObserver.normalizeFuelPercent(32000f, 15000f), 0.01f);
        assertTrue(Float.isNaN(DimVehicleObserver.normalizeFuelPercent(-1f, 55000f)));
        // EV absolute / capacity
        assertEquals(50f, DimVehicleObserver.normalizeLevelPercent(25000f, 50000f), 0.01f);
        assertEquals(81f, DimVehicleObserver.normalizeLevelPercent(81f, 50000f), 0.01f);
    }

    @Test
    public void templateBinder_resolvesPhase3VehicleTokensAndFloats() {
        DimDataSnapshot s = snap(42f, "D", "SPORT",
                2150f, 68f, 81f, 365f, 18.5f, 241f, 239f, 245f, 244f, 0, true, "主驾门");
        assertEquals("2150", DimTemplateBinder.bind("{{vehicle.rpm}}", s));
        assertEquals("68", DimTemplateBinder.bind("{{vehicle.fuelPct}}", s));
        assertEquals("81", DimTemplateBinder.bind("{{vehicle.evPct}}", s));
        assertEquals("365", DimTemplateBinder.bind("{{vehicle.rangeKm}}", s));
        assertEquals("18.5", DimTemplateBinder.bind("{{vehicle.tempAmbient}}", s));
        assertEquals("241/239", DimTemplateBinder.bind("{{vehicle.tireFL}}/{{vehicle.tireFR}}", s));
        assertEquals("正常", DimTemplateBinder.bind("{{vehicle.tireWarn}}", s));
        assertEquals("true:主驾门", DimTemplateBinder.bind("{{vehicle.doorOpen}}:{{vehicle.doorLabel}}", s));
        assertEquals(2150f, DimTemplateBinder.bindFloat("{{vehicle.rpm}}", s, 0f), 0.1f);
        assertEquals(245f, DimTemplateBinder.bindFloat("vehicle.tireRL", s, 0f), 0.1f);

        DimDataSnapshot missing = snap(0f, "", "",
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, false, "");
        assertEquals("--", DimTemplateBinder.bind("{{vehicle.tireFL}}", missing));
        assertEquals(99f, DimTemplateBinder.bindFloat("vehicle.tireFL", missing, 99f), 0.01f);
        assertEquals("UNIT-02", DimTemplateBinder.bind("UNIT-02 // {{vehicle.driveModeLabel}}", missing));
        // Empty compound status strings must not leave dangling leading dots or orphaned units
        assertEquals("", DimTemplateBinder.bind("{{vehicle.driveModeLabel}} · {{vehicle.gear}}档 · 车外 {{vehicle.tempAmbient}}℃", missing));
        assertEquals("", DimTemplateBinder.bind("续航 {{vehicle.rangeKm}} km · 车外 {{vehicle.tempAmbient}}℃", missing));

        DimDataSnapshot partialGear = snap(0f, "P", "",
                Float.NaN, Float.NaN, Float.NaN, 412f, Float.NaN,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, false, "");
        assertEquals("P档", DimTemplateBinder.bind("{{vehicle.driveModeLabel}} · {{vehicle.gear}}档 · 车外 {{vehicle.tempAmbient}}℃", partialGear));
        assertEquals("续航 412 km", DimTemplateBinder.bind("续航 {{vehicle.rangeKm}} km · 车外 {{vehicle.tempAmbient}}℃", partialGear));

        DimDataSnapshot partialModeTemp = snap(0f, "", "SPORT",
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, 18.5f,
                Float.NaN, Float.NaN, Float.NaN, Float.NaN, -1, false, "");
        assertEquals("SPORT · 车外 18.5℃", DimTemplateBinder.bind("{{vehicle.driveModeLabel}} · {{vehicle.gear}}档 · 车外 {{vehicle.tempAmbient}}℃", partialModeTemp));
    }

    @Test
    public void templateBinder_resolvesPhase5TripOilTempAndWarnings() {
        DimDataSnapshot s = new DimDataSnapshot(
                "Track", "Artist", "Album", "com.uestcit.jimu.music",
                true, true, 0L, 1000L, 1f, 0L,
                "", "", "", "", 0f,
                false, false, false, true, "",
                "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "",
                false, 60f, "D", "", "HYBRID",
                1800f, 65f, 70f, 487f, 20000f,
                20f, 22f, 90f, "松开",
                240f, 240f, 240f, 240f, 0,
                false, "",
                40f, 12f, 1, 1, "开", "AUTO", 2, "内循环", 22f, 22f,
                true, "已落锁", 0f, 0f, 0f, 0f, false, "",
                420f, 67f,
                11.7f, 7.4f, 2.3f,
                10.5f, 6.8f, 34f, 52f, 62f,
                101f, 0f, false,
                28f, 6f, 620f, 0f,
                18f, 0f, -5f, 0.4f,
                "运行", "行驶", "正常", "未系", "已系", true,
                false, false, false, true, false,
                0, 0, 1f, 0.58f, 0.9f, false, 1_700_000_000_000L);

        assertEquals("420", DimTemplateBinder.bind("{{vehicle.rangeFuelKm}}", s));
        assertEquals("67", DimTemplateBinder.bind("{{vehicle.rangeEvKm}}", s));
        assertEquals("11.7", DimTemplateBinder.bind("{{vehicle.avgFuel}}", s));
        assertEquals("7.4", DimTemplateBinder.bind("{{vehicle.avgEle}}", s));
        assertEquals("101", DimTemplateBinder.bind("{{vehicle.oilTemp}}", s));
        assertEquals("运行", DimTemplateBinder.bind("{{vehicle.engineState}}", s));
        assertEquals("未系", DimTemplateBinder.bind("{{vehicle.beltDriver}}", s));
        assertEquals("报警", DimTemplateBinder.bind("{{vehicle.warnCoolantHigh}}", s));
        assertEquals(11.7f, DimTemplateBinder.bindFloat("vehicle.avgFuel", s, 0f), 0.05f);
        assertEquals(101f, DimTemplateBinder.bindFloat("vehicle.oilTemp", s, 0f), 0.1f);

        DimThemeModel.ConditionSpec beltCond = new DimThemeModel.ConditionSpec(
                null, null, null, null, null, null, "", null, null, null, null, "", true, null, null);
        assertTrue(DimTemplateBinder.matches(beltCond, s));

        DimThemeModel.ConditionSpec chargeCond = new DimThemeModel.ConditionSpec(
                null, null, null, null, null, null, "", null, null, null, null, "", null, true, null);
        assertFalse(DimTemplateBinder.matches(chargeCond, s));

        DimThemeModel.ConditionSpec warnCond = new DimThemeModel.ConditionSpec(
                null, null, null, null, null, null, "", null, null, null, null, "", null, null, true);
        assertTrue(DimTemplateBinder.matches(warnCond, s));
    }
}
