package com.uestcit.jimu.dimcast.signal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.Test;

public class VehicleSignalProfileTest {

    @Test
    public void doorPriority_switchesBetween753And743_744() {
        Set<Integer> props753 = new HashSet<>(Collections.singletonList(VehicleProfile.VHAL_DOOR_FL));
        VehicleProfile p753 = new VehicleProfile(
                "geely/dcy11/dcy11:9/PQ3B.200101.753/1:user/release-keys",
                "DCY11",
                VehicleProfile.detectFirmwareGen("PQ3B.753", props753),
                VehicleProfile.Powertrain.ICE,
                props753,
                false);
        assertEquals(SignalSource.VHAL, VehicleSignalProfile.forProfile(p753).priorityOrder(SignalKey.DOOR_LABEL).get(0));

        Set<Integer> props744 = Collections.emptySet();
        VehicleProfile p744 = new VehicleProfile(
                "geely/dcy11/dcy11:9/PQ1A.190105.744/1:user/release-keys",
                "DCY11",
                VehicleProfile.detectFirmwareGen("PQ1A.190105.744", props744),
                VehicleProfile.Powertrain.ICE,
                props744,
                false);
        assertEquals(SignalSource.ADAPT_API, VehicleSignalProfile.forProfile(p744).priorityOrder(SignalKey.DOOR_LABEL).get(0));
        assertEquals(VehicleProfile.FirmwareGen.GEN_743_744, p744.firmwareGen);
    }

    @Test
    public void unknownFingerprint_fallsBackToVhalCapabilityProbe() {
        Set<Integer> withoutDoors = new HashSet<>(Collections.singletonList(0x11600207));
        assertEquals(VehicleProfile.FirmwareGen.GEN_743_744,
                VehicleProfile.detectFirmwareGen("custom/build", withoutDoors));

        Set<Integer> withDoors = new HashSet<>(Collections.singletonList(VehicleProfile.VHAL_DOOR_TAILGATE));
        assertEquals(VehicleProfile.FirmwareGen.GEN_753_PLUS,
                VehicleProfile.detectFirmwareGen("custom/build", withDoors));
    }

    @Test
    public void parseOverrides_appliesValidEntriesAndIgnoresNoise() {
        Map<SignalKey, List<SignalSource>> parsed = VehicleSignalProfile.parseOverrides(
                "RPM=BLE_IPC,ADAPT_API,BLE_IPC; SPEED_KMH = VHAL , bad_src ; INVALID_KEY=VHAL; EMPTY=");
        assertEquals(2, parsed.size());
        assertEquals(Arrays.asList(SignalSource.BLE_IPC, SignalSource.ADAPT_API), parsed.get(SignalKey.RPM));
        assertEquals(Collections.singletonList(SignalSource.VHAL), parsed.get(SignalKey.SPEED_KMH));

        VehicleSignalProfile policy = new VehicleSignalProfile(VehicleProfile.unknown(), parsed);
        assertEquals(SignalSource.VHAL, policy.priorityOrder(SignalKey.SPEED_KMH).get(0));
        assertEquals(SignalSource.BLE_IPC, policy.priorityOrder(SignalKey.RPM).get(0));
        assertTrue(VehicleSignalProfile.parseOverrides("   ").isEmpty());
        assertTrue(VehicleSignalProfile.parseOverrides(null).isEmpty());
    }

    @Test
    public void shortLabel_formatsCompactIdentity() {
        VehicleProfile p = new VehicleProfile("PQ3B", "CX20A",
                VehicleProfile.FirmwareGen.GEN_753_PLUS, VehicleProfile.Powertrain.PHEV, null, true);
        assertEquals("CX20A · 753+ · PHEV", p.shortLabel());
    }
}
