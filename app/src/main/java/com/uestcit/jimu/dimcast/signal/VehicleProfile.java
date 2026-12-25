package com.uestcit.jimu.dimcast.signal;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Runtime head-unit and vehicle capability profile.
 * Per {@code lynkco-vehicle-type-verify}, runtime capability probing (VHAL props / sensor support)
 * always wins over marketing model assumptions (e.g. {@code CX20A} can appear on 05 hardware).
 */
public final class VehicleProfile {
    public enum FirmwareGen {
        GEN_743_744,
        GEN_751,
        GEN_753_PLUS,
        UNKNOWN
    }

    public enum Powertrain {
        ICE,
        PHEV,
        EV,
        UNKNOWN
    }

    public static final int VHAL_DOOR_FL = 0x21701414;
    public static final int VHAL_DOOR_RL = 0x21701415;
    public static final int VHAL_DOOR_FR = 0x21701416;
    public static final int VHAL_DOOR_RR = 0x21701417;
    public static final int VHAL_DOOR_TAILGATE = 0x21701418;
    public static final int VHAL_EV_BATTERY_LEVEL = 0x11600309;

    public final String firmwareFingerprint;
    public final String vehicleType;
    public final FirmwareGen firmwareGen;
    public final Powertrain powertrain;
    public final Set<Integer> supportedVhalProps;
    public final boolean bleHardwareAttached;

    public VehicleProfile(String firmwareFingerprint, String vehicleType, FirmwareGen firmwareGen,
                          Powertrain powertrain, Set<Integer> supportedVhalProps, boolean bleHardwareAttached) {
        this.firmwareFingerprint = firmwareFingerprint == null ? "" : firmwareFingerprint.trim();
        this.vehicleType = vehicleType == null ? "" : vehicleType.trim();
        this.firmwareGen = firmwareGen == null ? FirmwareGen.UNKNOWN : firmwareGen;
        this.powertrain = powertrain == null ? Powertrain.UNKNOWN : powertrain;
        this.supportedVhalProps = supportedVhalProps == null
                ? null
                : Collections.unmodifiableSet(new HashSet<>(supportedVhalProps));
        this.bleHardwareAttached = bleHardwareAttached;
    }

    public static VehicleProfile unknown() {
        return new VehicleProfile("", "", FirmwareGen.UNKNOWN, Powertrain.UNKNOWN, null, false);
    }

    public static FirmwareGen detectFirmwareGen(String fingerprint, Set<Integer> supportedVhalProps) {
        String fp = fingerprint == null ? "" : fingerprint;
        if (fp.contains("PQ3B") || fp.contains("753")) {
            return FirmwareGen.GEN_753_PLUS;
        }
        if (fp.contains("751")) {
            return FirmwareGen.GEN_751;
        }
        if (fp.contains("PQ1A.190105") || fp.contains("743") || fp.contains("744")) {
            return FirmwareGen.GEN_743_744;
        }
        if (supportedVhalProps != null && !supportedVhalProps.isEmpty()) {
            boolean hasCpDoors = supportedVhalProps.contains(VHAL_DOOR_FL)
                    || supportedVhalProps.contains(VHAL_DOOR_FR)
                    || supportedVhalProps.contains(VHAL_DOOR_TAILGATE);
            return hasCpDoors ? FirmwareGen.GEN_753_PLUS : FirmwareGen.GEN_743_744;
        }
        return FirmwareGen.UNKNOWN;
    }

    public boolean hasVhalCpDoors() {
        return supportedVhalProps == null || supportedVhalProps.contains(VHAL_DOOR_FL);
    }

    public String shortLabel() {
        String vt = vehicleType.isEmpty() ? "UNK" : vehicleType;
        String gen;
        switch (firmwareGen) {
            case GEN_743_744: gen = "743/744"; break;
            case GEN_751: gen = "751"; break;
            case GEN_753_PLUS: gen = "753+"; break;
            default: gen = "GEN?"; break;
        }
        return vt + " · " + gen + " · " + powertrain.name();
    }

    public VehicleProfile withUpdatedRuntime(String nextVehicleType, Set<Integer> nextVhalProps,
                                             Powertrain nextPowertrain, boolean bleAttached) {
        String resolvedType = (nextVehicleType != null && !nextVehicleType.trim().isEmpty())
                ? nextVehicleType.trim() : this.vehicleType;
        Set<Integer> resolvedProps = nextVhalProps != null ? nextVhalProps : this.supportedVhalProps;
        FirmwareGen resolvedGen = detectFirmwareGen(this.firmwareFingerprint, resolvedProps);
        Powertrain resolvedPt = (nextPowertrain != null && nextPowertrain != Powertrain.UNKNOWN)
                ? nextPowertrain : this.powertrain;
        return new VehicleProfile(this.firmwareFingerprint, resolvedType, resolvedGen, resolvedPt, resolvedProps, bleAttached);
    }
}
