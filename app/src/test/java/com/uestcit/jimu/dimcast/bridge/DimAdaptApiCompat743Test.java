package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.theme.DimTemplateBinder;
import org.junit.Test;

public class DimAdaptApiCompat743Test {
    private static final int BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL = 0x21051100;
    private static final int BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL = 0x21051200;
    private static final int DM_FUNC_DRIVE_MODE_SELECT = 0x22010100;

    @Test
    public void watchedFuncIds_excludeMissing743TurnSignals() {
        int[] ids = DimVehicleObserver.watchedFuncIdsForTest();
        boolean hasDriveMode = false;
        for (int id : ids) {
            assertFalse("left turn signal must be removed", id == BCM_FUNC_LIGHT_LEFT_TRUN_SIGNAL);
            assertFalse("right turn signal must be removed", id == BCM_FUNC_LIGHT_RIGHT_TRUN_SIGNAL);
            if (id == DM_FUNC_DRIVE_MODE_SELECT) hasDriveMode = true;
        }
        assertEquals(true, hasDriveMode);
    }

    @Test
    public void deriveAqiLevelFromValue_matchesHj633_2012Boundaries() {
        assertEquals(0, DimSignalMapper.deriveAqiLevelFromValue(Float.NaN));
        assertEquals(0, DimSignalMapper.deriveAqiLevelFromValue(Float.POSITIVE_INFINITY));
        assertEquals(0, DimSignalMapper.deriveAqiLevelFromValue(Float.NEGATIVE_INFINITY));
        assertEquals(0, DimSignalMapper.deriveAqiLevelFromValue(-1f));
        assertEquals(1, DimSignalMapper.deriveAqiLevelFromValue(0f));
        assertEquals(1, DimSignalMapper.deriveAqiLevelFromValue(50f));
        assertEquals(2, DimSignalMapper.deriveAqiLevelFromValue(50.1f));
        assertEquals(2, DimSignalMapper.deriveAqiLevelFromValue(100f));
        assertEquals(3, DimSignalMapper.deriveAqiLevelFromValue(100.1f));
        assertEquals(3, DimSignalMapper.deriveAqiLevelFromValue(150f));
        assertEquals(4, DimSignalMapper.deriveAqiLevelFromValue(150.1f));
        assertEquals(4, DimSignalMapper.deriveAqiLevelFromValue(200f));
        assertEquals(5, DimSignalMapper.deriveAqiLevelFromValue(200.1f));
        assertEquals(5, DimSignalMapper.deriveAqiLevelFromValue(300f));
        assertEquals(6, DimSignalMapper.deriveAqiLevelFromValue(300.1f));
        assertEquals(6, DimSignalMapper.deriveAqiLevelFromValue(500f));
    }

    @Test
    public void templateBinder_bindsDerivedAqiLevelsAndLeavesRemovedFieldsClean() {
        DimDataSnapshot good = DimDataSnapshot.builder()
                .cabin(Float.NaN, 25f, DimSignalMapper.deriveAqiLevelFromValue(Float.NaN),
                        DimSignalMapper.deriveAqiLevelFromValue(25f),
                        "", "", -1, "", Float.NaN, Float.NaN, false, "",
                        Float.NaN, Float.NaN, Float.NaN, Float.NaN, false, "")
                .build();
        assertEquals("", DimTemplateBinder.bind("{{vehicle.aqiAmbientLevel}}", good));
        assertEquals("优", DimTemplateBinder.bind("{{vehicle.aqiIndoorLevel}}", good));

        DimDataSnapshot severe = DimDataSnapshot.builder()
                .cabin(350f, 180f, DimSignalMapper.deriveAqiLevelFromValue(350f),
                        DimSignalMapper.deriveAqiLevelFromValue(180f),
                        "", "", -1, "", Float.NaN, Float.NaN, false, "",
                        Float.NaN, Float.NaN, Float.NaN, Float.NaN, false, "")
                .build();
        assertEquals("严重", DimTemplateBinder.bind("{{vehicle.aqiAmbientLevel}}", severe));
        assertEquals("中度", DimTemplateBinder.bind("{{vehicle.aqiIndoorLevel}}", severe));

        DimDataSnapshot empty = DimDataSnapshot.builder().build();
        assertEquals("", DimTemplateBinder.bind("{{vehicle.rangeEvKm}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.engineState}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.beltRow2Left}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.beltRow2Center}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.beltRow2Right}}", empty));
        assertEquals("false", DimTemplateBinder.bind("{{vehicle.passengerOccupied}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.warnSteeringFault}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.warnTransmissionFault}}", empty));
        assertEquals("", DimTemplateBinder.bind("{{vehicle.engineState}} · {{vehicle.warnSteeringFault}} · {{vehicle.warnTransmissionFault}}", empty));
        assertFalse(empty.warnSteeringFault);
        assertFalse(empty.warnTransmissionFault);
    }
}
