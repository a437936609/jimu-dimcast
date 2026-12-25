package com.uestcit.jimu.dimcast.signal;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Built-in per-signal source priority policy selected from {@link VehicleProfile},
 * with optional debug override rules (e.g. from {@code SharedPreferences}).
 */
public final class VehicleSignalProfile {
    private static final List<SignalSource> DEFAULT_ORDER = Collections.unmodifiableList(Arrays.asList(
            SignalSource.ADAPT_API,
            SignalSource.VHAL,
            SignalSource.BLE_IPC,
            SignalSource.BLE_GATT,
            SignalSource.SYSTEM,
            SignalSource.WEATHER_CLOUD,
            SignalSource.DERIVED
    ));

    private final VehicleProfile profile;
    private final EnumMap<SignalKey, List<SignalSource>> orders = new EnumMap<>(SignalKey.class);

    public VehicleSignalProfile(VehicleProfile profile, Map<SignalKey, List<SignalSource>> debugOverrides) {
        this.profile = profile != null ? profile : VehicleProfile.unknown();
        buildDefaultOrders();
        if (debugOverrides != null) {
            for (Map.Entry<SignalKey, List<SignalSource>> e : debugOverrides.entrySet()) {
                if (e.getKey() != null && e.getValue() != null && !e.getValue().isEmpty()) {
                    orders.put(e.getKey(), Collections.unmodifiableList(new ArrayList<>(e.getValue())));
                }
            }
        }
    }

    public static VehicleSignalProfile forProfile(VehicleProfile profile) {
        return new VehicleSignalProfile(profile, null);
    }

    private void buildDefaultOrders() {
        // Speed prefers AdaptAPI (live m/s), then VHAL, then BLE hardware
        put(SignalKey.SPEED_KMH, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.ODOMETER_KM, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.FUEL_PCT, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.EV_PCT, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.BLE_IPC, SignalSource.BLE_GATT);

        // On 820A OEM firmware RPM/Gear/Coolant/OilTemp/Handbrake are often stubs or unpopulated,
        // so fresh BLE hardware CAN/OBD readings take priority when connected (safety gate still enforces trust).
        put(SignalKey.GEAR, SignalSource.VHAL, SignalSource.ADAPT_API, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.RPM, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.ADAPT_API, SignalSource.VHAL);
        put(SignalKey.COOLANT_TEMP_C, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.ADAPT_API, SignalSource.VHAL);
        put(SignalKey.OIL_TEMP_C, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL, SignalSource.ADAPT_API);
        put(SignalKey.HANDBRAKE, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.ADAPT_API, SignalSource.VHAL);
        put(SignalKey.BATTERY_12V_VOLT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);

        // Dynamics / row2 belts / passenger occ / engine state / steering & trans faults (no AdaptAPI source)
        put(SignalKey.ACCELERATOR_PCT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.BRAKE_PCT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.STEERING_ANGLE, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.ACCEL_MPS2, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL, SignalSource.DERIVED);
        put(SignalKey.ENGINE_STATE, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.DERIVED, SignalSource.VHAL);
        put(SignalKey.PASSENGER_OCCUPIED, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.BELT_ROW2_LEFT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.BELT_ROW2_CENTER, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.BELT_ROW2_RIGHT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.WARN_STEERING_FAULT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);
        put(SignalKey.WARN_TRANSMISSION_FAULT, SignalSource.BLE_IPC, SignalSource.BLE_GATT, SignalSource.VHAL);

        // Body doors: 753+ has PA_CP_Door* on VHAL; 743/744-ALL lacks them and skips straight to ADAPT_API
        if (profile.firmwareGen == VehicleProfile.FirmwareGen.GEN_743_744 || !profile.hasVhalCpDoors()) {
            put(SignalKey.DOOR_LABEL, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        } else {
            put(SignalKey.DOOR_LABEL, SignalSource.VHAL, SignalSource.ADAPT_API, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        }

        // Lights: VHAL first when available, then AdaptAPI, then BLE hardware
        for (SignalKey lk : new SignalKey[]{
                SignalKey.LIGHT_LEFT_TURN, SignalKey.LIGHT_RIGHT_TURN, SignalKey.HAZARD,
                SignalKey.LIGHT_HIGH_BEAM, SignalKey.LIGHT_LOW_BEAM
        }) {
            put(lk, SignalSource.VHAL, SignalSource.ADAPT_API, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        }

        // Range & environment
        put(SignalKey.RANGE_KM, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.DERIVED, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.RANGE_FUEL_KM, SignalSource.VHAL, SignalSource.ADAPT_API, SignalSource.DERIVED, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.RANGE_EV_KM, SignalSource.VHAL, SignalSource.ADAPT_API, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.TEMP_AMBIENT_C, SignalSource.ADAPT_API, SignalSource.VHAL, SignalSource.WEATHER_CLOUD, SignalSource.BLE_IPC, SignalSource.BLE_GATT);
        put(SignalKey.AQI_AMBIENT, SignalSource.ADAPT_API, SignalSource.WEATHER_CLOUD);
        put(SignalKey.AQI_INDOOR, SignalSource.ADAPT_API, SignalSource.VHAL);
        put(SignalKey.AQI_AMBIENT_LEVEL, SignalSource.DERIVED, SignalSource.ADAPT_API);
        put(SignalKey.AQI_INDOOR_LEVEL, SignalSource.DERIVED, SignalSource.ADAPT_API);

        // System & weather
        put(SignalKey.NIGHT_MODE, SignalSource.SYSTEM, SignalSource.ADAPT_API);
        put(SignalKey.CELLULAR_SIGNAL, SignalSource.SYSTEM);
        put(SignalKey.PHONE_CONNECTED, SignalSource.SYSTEM);
        put(SignalKey.PHONE_BATTERY_PCT, SignalSource.SYSTEM);
        put(SignalKey.WEATHER_PHENOMENA, SignalSource.WEATHER_CLOUD);
        put(SignalKey.WEATHER_HUMIDITY_PCT, SignalSource.WEATHER_CLOUD);
        put(SignalKey.WEATHER_CODE, SignalSource.WEATHER_CLOUD);
        put(SignalKey.WEATHER_CITY, SignalSource.WEATHER_CLOUD);
    }

    private void put(SignalKey key, SignalSource... sources) {
        orders.put(key, Collections.unmodifiableList(Arrays.asList(sources)));
    }

    public VehicleProfile getProfile() {
        return profile;
    }

    public List<SignalSource> priorityOrder(SignalKey key) {
        List<SignalSource> custom = orders.get(key);
        return custom != null ? custom : DEFAULT_ORDER;
    }

    /**
     * Parses a compact override string like {@code "RPM=BLE_IPC,ADAPT_API;SPEED_KMH=VHAL,ADAPT_API"}.
     */
    public static Map<SignalKey, List<SignalSource>> parseOverrides(String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return Collections.emptyMap();
        }
        Map<SignalKey, List<SignalSource>> out = new EnumMap<>(SignalKey.class);
        for (String entry : raw.split(";")) {
            String trimmed = entry.trim();
            int eq = trimmed.indexOf('=');
            if (eq <= 0 || eq >= trimmed.length() - 1) continue;
            String keyName = trimmed.substring(0, eq).trim().toUpperCase(java.util.Locale.ROOT);
            SignalKey key;
            try {
                key = SignalKey.valueOf(keyName);
            } catch (IllegalArgumentException ignored) {
                continue;
            }
            List<SignalSource> srcs = new ArrayList<>();
            for (String s : trimmed.substring(eq + 1).split(",")) {
                SignalSource src = SignalSource.fromName(s);
                if (src != null && !srcs.contains(src)) {
                    srcs.add(src);
                }
            }
            if (!srcs.isEmpty()) {
                out.put(key, srcs);
            }
        }
        return out;
    }
}
