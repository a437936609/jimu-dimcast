package com.uestcit.jimu.dimcast;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.theme.DimTemplateBinder;
import com.uestcit.jimu.dimcast.theme.DimThemeModel;
import java.util.Arrays;
import org.junit.Test;

public class DimTelemetryTest {

    @Test
    public void testMapGearCode() {
        // VHAL standard gear values
        assertEquals("N", DimVehicleObserver.mapGearCode(1));
        assertEquals("R", DimVehicleObserver.mapGearCode(2));
        assertEquals("P", DimVehicleObserver.mapGearCode(4));
        assertEquals("D", DimVehicleObserver.mapGearCode(8));
        assertEquals("1", DimVehicleObserver.mapGearCode(16));
        assertEquals("2", DimVehicleObserver.mapGearCode(32));
        assertEquals("3", DimVehicleObserver.mapGearCode(64));
        assertEquals("4", DimVehicleObserver.mapGearCode(128));
        assertEquals("5", DimVehicleObserver.mapGearCode(256));
        assertEquals("6", DimVehicleObserver.mapGearCode(512));
        assertEquals("7", DimVehicleObserver.mapGearCode(1024));
        assertEquals("8", DimVehicleObserver.mapGearCode(2048));

        // AdaptAPI ISensor high constants
        assertEquals("N", DimVehicleObserver.mapGearCode(0x200210));
        assertEquals("D", DimVehicleObserver.mapGearCode(0x200220));
        assertEquals("P", DimVehicleObserver.mapGearCode(0x200230));
        assertEquals("R", DimVehicleObserver.mapGearCode(0x200240));
        assertEquals("1", DimVehicleObserver.mapGearCode(0x200201));
        assertEquals("2", DimVehicleObserver.mapGearCode(0x200202));
        assertEquals("3", DimVehicleObserver.mapGearCode(0x200203));

        // Unknown / unsupported
        assertEquals("", DimVehicleObserver.mapGearCode(-1));
        assertEquals("", DimVehicleObserver.mapGearCode(0));
    }

    @Test
    public void testReadPbTag20() {
        // Tag 20 (wire type 0 varint): byte 0x20 followed by varint value
        // Locked: tag20 = 0 -> [0x20, 0x00]
        byte[] lockLocked = new byte[]{(byte) 0x20, (byte) 0x00};
        assertEquals(Integer.valueOf(0), DimVehicleObserver.readPbTag20(lockLocked));

        // Unlocked: tag20 = 2 -> [0x20, 0x02]
        byte[] lockUnlocked = new byte[]{(byte) 0x20, (byte) 0x02};
        assertEquals(Integer.valueOf(2), DimVehicleObserver.readPbTag20(lockUnlocked));

        // Door Closed: tag20 = 4 -> [0x20, 0x04]
        byte[] doorClosed = new byte[]{(byte) 0x20, (byte) 0x04};
        assertEquals(Integer.valueOf(4), DimVehicleObserver.readPbTag20(doorClosed));

        // Door Open: tag20 = 2 -> [0x20, 0x02]
        byte[] doorOpen = new byte[]{(byte) 0x20, (byte) 0x02};
        assertEquals(Integer.valueOf(2), DimVehicleObserver.readPbTag20(doorOpen));

        // Multi-byte message with header and trailing fields: e.g. [0x08, 0x01, 0x20, 0x02, 0x28, 0x00]
        byte[] msg = new byte[]{(byte) 0x08, (byte) 0x01, (byte) 0x20, (byte) 0x02, (byte) 0x28, (byte) 0x00};
        assertEquals(Integer.valueOf(2), DimVehicleObserver.readPbTag20(msg));

        // Works with Byte[] or List<Byte>
        Byte[] boxed = new Byte[]{(byte) 0x20, (byte) 0x04};
        assertEquals(Integer.valueOf(4), DimVehicleObserver.readPbTag20(boxed));
        assertEquals(Integer.valueOf(4), DimVehicleObserver.readPbTag20(Arrays.asList((byte) 0x20, (byte) 0x04)));

        // Invalid cases
        assertNull(DimVehicleObserver.readPbTag20(null));
        assertNull(DimVehicleObserver.readPbTag20(new byte[]{}));
        assertNull(DimVehicleObserver.readPbTag20(new byte[]{(byte) 0x10, (byte) 0x01}));
    }

    @Test
    public void testNormalizeFuelAndEvLevel() {
        // Fuel in mL normalized by 55L capacity
        assertEquals(50.0f, DimVehicleObserver.normalizeFuelPercent(27500f, 55000f), 0.01f);
        // Already percentage
        assertEquals(75.0f, DimVehicleObserver.normalizeFuelPercent(75f, 55000f), 0.01f);
        // Fallback capacity when capacity is invalid
        assertEquals(50.0f, DimVehicleObserver.normalizeFuelPercent(27500f, Float.NaN), 0.01f);

        // EV percent
        assertEquals(80.0f, DimVehicleObserver.normalizeLevelPercent(80f, 50000f), 0.01f);
        assertEquals(50.0f, DimVehicleObserver.normalizeLevelPercent(25000f, 50000f), 0.01f);
    }

    @Test
    public void testTelemetryTemplateBinding() {
        DimDataSnapshot snap = DimDataSnapshot.builder()
                .media("Song", "Artist", "Album", "com.pkg", true, true, 0L, 1000L, 1f, 0L)
                .naviBasic(false, false, false, true, false, "")
                .vehicle(false, 55.4f, "D", "3", "舒适")
                .extended(1650f, 65f, Float.NaN, 380f, 25000f, 21.5f, 22.0f, 90.0f, "松开",
                        242.5f, 245.0f, 240.0f, 237.5f, 0, false, "")
                .cabin(35f, 15f, 1, 1, "开", "AUTO", 2, "内循环", 22f, 22f,
                        true, "已落锁", 0f, 0f, 0f, 0f, false, "")
                .powerTrip(380f, Float.NaN, 7.5f, Float.NaN, Float.NaN, 6.8f, Float.NaN, 45f, 60f, 0f,
                        98f, 0f, false, 25f, 5f, 550f, 0f, 15f, 0f, 0f, 0.2f,
                        "运行", "行驶", "正常", "已系", "已系", false,
                        false, false, false, false, false)
                .prefs(0, 0, 1f, 0.58f, 0.9f, false, false, 1_700_000_000_000L)
                .build();

        assertEquals("55", DimTemplateBinder.bind("{{vehicle.speed}}", snap));
        assertEquals("D", DimTemplateBinder.bind("{{vehicle.gear}}", snap));
        assertEquals("1650", DimTemplateBinder.bind("{{vehicle.rpm}}", snap));
        assertEquals("已落锁", DimTemplateBinder.bind("{{vehicle.lockLabel}}", snap));
        assertEquals("243", DimTemplateBinder.bind("{{vehicle.tireFL}}", snap));
        assertEquals("245", DimTemplateBinder.bind("{{vehicle.tireFR}}", snap));
        assertEquals("240", DimTemplateBinder.bind("{{vehicle.tireRL}}", snap));
        assertEquals("238", DimTemplateBinder.bind("{{vehicle.tireRR}}", snap));

        // Test door open formatting
        DimDataSnapshot openSnap = new DimDataSnapshot(
                "Song", "Artist", "Album", "com.pkg",
                true, true, 0L, 1000L, 1f, 0L,
                "", "", "", "", 0f,
                false, false, false, true, "",
                "", 0, 0, 0, 0, "", 0, 0, 0, "", 0, false, 0, "",
                false, 0f, "P", "1", "经济",
                0f, 65f, Float.NaN, 380f, 25000f,
                21.5f, 22.0f, 90.0f, "拉起",
                242.5f, 245.0f, 240.0f, 237.5f, 0,
                true, "主驾门",
                35f, 15f, 1, 1, "关", "手动", 0, "外循环", 22f, 22f,
                false, "未锁", 0f, 0f, 0f, 0f, false, "",
                380f, Float.NaN,
                7.5f, Float.NaN, Float.NaN,
                6.8f, Float.NaN, 45f, 60f, 0f,
                98f, 0f, false,
                25f, 5f, 550f, 0f,
                15f, 0f, 0f, 0.0f,
                "熄火", "OFF", "正常", "未系", "未系", true,
                false, false, false, false, false,
                0, 0, 1f, 0.58f, 0.9f, false, 1_700_000_000_000L);

        assertEquals("P", DimTemplateBinder.bind("{{vehicle.gear}}", openSnap));
        assertEquals("0", DimTemplateBinder.bind("{{vehicle.rpm}}", openSnap));
        assertEquals("未锁", DimTemplateBinder.bind("{{vehicle.lockLabel}}", openSnap));
        assertEquals("true", DimTemplateBinder.bind("{{vehicle.doorOpen}}", openSnap));
        assertEquals("主驾门", DimTemplateBinder.bind("{{vehicle.doorLabel}}", openSnap));
    }

    @Test
    public void testPhase6ExpandedSignalsAndConditions() {
        DimDataSnapshot snap = DimDataSnapshot.builder()
                .media("Song", "Artist", "Album", "com.pkg", true, true, 0L, 1000L, 1f, 0L)
                .naviBasic(false, false, false, true, false, "")
                .vehicle(false, 85f, "D", "3", "舒适")
                .extended(2200f, 65f, Float.NaN, 380f, 25000f, 21.5f, 22.0f, 90.0f, "松开",
                        242.5f, 245.0f, 240.0f, 237.5f, 0, false, "")
                .cabin(35f, 15f, 1, 1, "开", "AUTO", 2, "内循环", 22f, 22f,
                        true, "已落锁", 0f, 0f, 0f, 0f, false, "")
                .powerTrip(380f, Float.NaN, 7.5f, Float.NaN, Float.NaN, 6.8f, Float.NaN, 45f, 60f, 0f,
                        98f, 0f, false, 25f, 5f, 550f, 0f, 15f, 0f, 0f, 0.2f,
                        "运行", "行驶", "正常", "已系", "已系", false,
                        false, false, false, false, false)
                .lights(true, false, false, true, true, false, false, false)
                .chassisComfort(2, "运动模式", false, 2, 1, 0, 0, 1, 45f, true, 1)
                .adasConnectivity(80, true, 4, true, 92)
                .prefs(0, 0, 1f, 0.58f, 0.9f, false, true, 1_700_000_000_000L)
                .build();

        // Tokens
        assertEquals("true", DimTemplateBinder.bind("{{vehicle.lightLeftTurn}}", snap));
        assertEquals("false", DimTemplateBinder.bind("{{vehicle.lightRightTurn}}", snap));
        assertEquals("true", DimTemplateBinder.bind("{{vehicle.lightHighBeam}}", snap));
        assertEquals("保持", DimTemplateBinder.bind("{{vehicle.autoHold}}", snap));
        assertEquals("运动模式", DimTemplateBinder.bind("{{vehicle.escMode}}", snap));
        assertEquals("2", DimTemplateBinder.bind("{{vehicle.seatHeatDriver}}", snap));
        assertEquals("45", DimTemplateBinder.bind("{{vehicle.sunroofPos}}", snap));
        assertEquals("true", DimTemplateBinder.bind("{{vehicle.sunroofOpen}}", snap));
        assertEquals("充电中", DimTemplateBinder.bind("{{vehicle.wpcState}}", snap));
        assertEquals("80", DimTemplateBinder.bind("{{vehicle.speedLimit}}", snap));
        assertEquals("true", DimTemplateBinder.bind("{{vehicle.speeding}}", snap));
        assertEquals("4", DimTemplateBinder.bind("{{vehicle.cellularSignal}}", snap));
        assertEquals("已连接", DimTemplateBinder.bind("{{vehicle.phoneConnected}}", snap));
        assertEquals("92", DimTemplateBinder.bind("{{vehicle.phoneBatteryPct}}", snap));

        // Numeric binds
        assertEquals(80f, DimTemplateBinder.bindFloat("vehicle.speedLimit", snap, 0f), 0.01f);
        assertEquals(45f, DimTemplateBinder.bindFloat("vehicle.sunroofPos", snap, 0f), 0.01f);
        assertEquals(4f, DimTemplateBinder.bindFloat("vehicle.cellularSignal", snap, -1f), 0.01f);
        assertEquals(92f, DimTemplateBinder.bindFloat("vehicle.phoneBatteryPct", snap, -1f), 0.01f);

        // Conditions
        DimThemeModel.ConditionSpec cTurn = conditionWith(
                true, null, null,
                null, null, null,
                null, null, null,
                null, null, null,
                null, null, null);
        assertTrue(DimTemplateBinder.matches(cTurn, snap));

        DimThemeModel.ConditionSpec cTurnWrong = conditionWith(
                null, true, null,
                null, null, null,
                null, null, null,
                null, null, null,
                null, null, null);
        assertFalse(DimTemplateBinder.matches(cTurnWrong, snap));

        DimThemeModel.ConditionSpec cChassis = conditionWith(
                null, null, null,
                null, null, null,
                true, true, null,
                null, null, null,
                true, null, null);
        assertTrue(DimTemplateBinder.matches(cChassis, snap));

        DimThemeModel.ConditionSpec cChassisWrong = conditionWith(
                null, null, null,
                null, null, null,
                true, true, true, // HDC is false in snap
                null, null, null,
                true, null, null);
        assertFalse(DimTemplateBinder.matches(cChassisWrong, snap));
    }

    private static DimThemeModel.ConditionSpec conditionWith(
            Boolean turnLeft, Boolean turnRight, Boolean hazard,
            Boolean lightHighBeam, Boolean lightLowBeam, Boolean lightPosition,
            Boolean autoHold, Boolean escSport, Boolean hdc,
            Boolean seatHeatActive, Boolean steeringHeat, Boolean sunroofOpen,
            Boolean speeding, Boolean wpcCharging, Boolean phoneConnected) {
        return new DimThemeModel.ConditionSpec(
                null, null, null, null, null, null, "",
                null, null, null, null, "",
                null, null, null,
                turnLeft, turnRight, hazard,
                lightHighBeam, lightLowBeam, lightPosition,
                autoHold, escSport, hdc,
                seatHeatActive, steeringHeat, sunroofOpen,
                speeding, wpcCharging, phoneConnected);
    }
}
