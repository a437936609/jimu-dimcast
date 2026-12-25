package com.uestcit.jimu.dimcast.signal;

/**
 * Strongly-typed catalog of vehicle, cabin, lighting, chassis, connectivity, and weather signals.
 * Carries value type, valid sanity bounds, freshness TTL, jitter epsilon, and safety criticality.
 */
public enum SignalKey {
    // Powertrain & dynamics
    SPEED_KMH(ValueType.FLOAT, "km/h", 0f, 400f, 3_500L, 0.5f, true),
    GEAR(ValueType.STRING, "", Float.NaN, Float.NaN, 3_500L, 0f, true),
    DRIVE_MODE_CODE(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    DRIVE_MODE_LABEL(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    RPM(ValueType.FLOAT, "rpm", 0f, 15_000f, 2_000L, 25f, false),
    ACCELERATOR_PCT(ValueType.FLOAT, "%", 0f, 100f, 1_500L, 1f, false),
    BRAKE_PCT(ValueType.FLOAT, "%", 0f, 100f, 1_500L, 1f, false),
    STEERING_ANGLE(ValueType.FLOAT, "deg", -720f, 720f, 1_500L, 1f, false),
    ACCEL_MPS2(ValueType.FLOAT, "m/s2", -30f, 30f, 1_500L, 0.1f, false),
    ENGINE_STATE(ValueType.STRING, "", Float.NaN, Float.NaN, 10_000L, 0f, false),
    IGNITION_STATE(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    HANDBRAKE(ValueType.STRING, "", Float.NaN, Float.NaN, 10_000L, 0f, false),
    COOLANT_TEMP_C(ValueType.FLOAT, "C", -40f, 200f, 15_000L, 0.5f, false),
    OIL_TEMP_C(ValueType.FLOAT, "C", -40f, 220f, 15_000L, 0.5f, false),
    OIL_LEVEL(ValueType.STRING, "", Float.NaN, Float.NaN, 30_000L, 0f, false),

    // Energy & range
    FUEL_PCT(ValueType.FLOAT, "%", 0f, 100f, 30_000L, 0.5f, false),
    EV_PCT(ValueType.FLOAT, "%", 0f, 100f, 30_000L, 0.5f, false),
    RANGE_KM(ValueType.FLOAT, "km", 0f, 3_000f, 30_000L, 0.5f, false),
    RANGE_FUEL_KM(ValueType.FLOAT, "km", 0f, 2_000f, 30_000L, 0.5f, false),
    RANGE_EV_KM(ValueType.FLOAT, "km", 0f, 2_000f, 30_000L, 0.5f, false),
    ODOMETER_KM(ValueType.FLOAT, "km", 0f, 2_000_000f, 30_000L, 0.5f, false),
    CHARGE_RATE_KW(ValueType.FLOAT, "kW", -500f, 500f, 15_000L, 0.1f, false),
    CHARGE_CONNECTED(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),

    // Environment & cabin air quality
    TEMP_AMBIENT_C(ValueType.FLOAT, "C", -60f, 80f, 900_000L, 0.4f, false),
    TEMP_INDOOR_C(ValueType.FLOAT, "C", -60f, 80f, 30_000L, 0.4f, false),
    AQI_AMBIENT(ValueType.FLOAT, "", 0f, 1_000f, 900_000L, 1f, false),
    AQI_INDOOR(ValueType.FLOAT, "", 0f, 1_000f, 30_000L, 1f, false),
    AQI_AMBIENT_LEVEL(ValueType.INT, "", 0f, 6f, 900_000L, 0f, false),
    AQI_INDOOR_LEVEL(ValueType.INT, "", 0f, 6f, 30_000L, 0f, false),
    PM25_AMBIENT(ValueType.FLOAT, "ug/m3", 0f, 2_000f, 30_000L, 1f, false),
    PM25_INDOOR(ValueType.FLOAT, "ug/m3", 0f, 2_000f, 30_000L, 1f, false),
    CO2_INDOOR(ValueType.FLOAT, "ppm", 0f, 10_000f, 30_000L, 5f, false),
    RAIN(ValueType.FLOAT, "", 0f, 100f, 30_000L, 0.5f, false),
    NIGHT_MODE(ValueType.BOOL, "", Float.NaN, Float.NaN, 30_000L, 0f, false),

    // Tires
    TIRE_FL_KPA(ValueType.FLOAT, "kPa", 50f, 1_000f, 30_000L, 1f, false),
    TIRE_FR_KPA(ValueType.FLOAT, "kPa", 50f, 1_000f, 30_000L, 1f, false),
    TIRE_RL_KPA(ValueType.FLOAT, "kPa", 50f, 1_000f, 30_000L, 1f, false),
    TIRE_RR_KPA(ValueType.FLOAT, "kPa", 50f, 1_000f, 30_000L, 1f, false),
    TIRE_WARN_LEVEL(ValueType.INT, "", -1f, 3f, 30_000L, 0f, false),

    // Body, doors, locks, windows
    DOOR_LABEL(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    ALL_LOCKED(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WIN_FL(ValueType.FLOAT, "%", 0f, 127f, 15_000L, 2f, false),
    WIN_FR(ValueType.FLOAT, "%", 0f, 127f, 15_000L, 2f, false),
    WIN_RL(ValueType.FLOAT, "%", 0f, 127f, 15_000L, 2f, false),
    WIN_RR(ValueType.FLOAT, "%", 0f, 127f, 15_000L, 2f, false),
    SUNROOF_POS(ValueType.FLOAT, "%", 0f, 100f, 15_000L, 0.5f, false),

    // Lights
    LIGHT_LEFT_TURN(ValueType.BOOL, "", Float.NaN, Float.NaN, 5_000L, 0f, false),
    LIGHT_RIGHT_TURN(ValueType.BOOL, "", Float.NaN, Float.NaN, 5_000L, 0f, false),
    HAZARD(ValueType.BOOL, "", Float.NaN, Float.NaN, 5_000L, 0f, false),
    LIGHT_HIGH_BEAM(ValueType.BOOL, "", Float.NaN, Float.NaN, 5_000L, 0f, false),
    LIGHT_LOW_BEAM(ValueType.BOOL, "", Float.NaN, Float.NaN, 5_000L, 0f, false),
    LIGHT_POSITION(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    LIGHT_FOG_FRONT(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    LIGHT_FOG_REAR(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),

    // Safety belts & warnings
    BELT_DRIVER(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    BELT_PASSENGER(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    PASSENGER_OCCUPIED(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    BELT_ROW2_LEFT(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    BELT_ROW2_CENTER(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    BELT_ROW2_RIGHT(ValueType.STRING, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_FUEL_LOW(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_EV_LOW(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_OIL_PRESSURE(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_COOLANT_HIGH(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_TRANS_TEMP_HIGH(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_STEERING_FAULT(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),
    WARN_TRANSMISSION_FAULT(ValueType.BOOL, "", Float.NaN, Float.NaN, 15_000L, 0f, false),

    // Connectivity & Weather
    CELLULAR_SIGNAL(ValueType.INT, "bars", -1f, 4f, 60_000L, 0f, false),
    PHONE_CONNECTED(ValueType.BOOL, "", Float.NaN, Float.NaN, 30_000L, 0f, false),
    PHONE_BATTERY_PCT(ValueType.INT, "%", -1f, 100f, 60_000L, 0f, false),
    BATTERY_12V_VOLT(ValueType.FLOAT, "V", 5f, 20f, 30_000L, 0.05f, false),
    WEATHER_PHENOMENA(ValueType.STRING, "", Float.NaN, Float.NaN, 900_000L, 0f, false),
    WEATHER_HUMIDITY_PCT(ValueType.FLOAT, "%", 0f, 100f, 900_000L, 1f, false),
    WEATHER_CODE(ValueType.STRING, "", Float.NaN, Float.NaN, 900_000L, 0f, false),
    WEATHER_CITY(ValueType.STRING, "", Float.NaN, Float.NaN, 900_000L, 0f, false);

    public enum ValueType {
        FLOAT, INT, BOOL, STRING
    }

    public final ValueType valueType;
    public final String unit;
    public final float min;
    public final float max;
    public final long ttlMs;
    public final float epsilon;
    public final boolean safetyCritical;

    SignalKey(ValueType valueType, String unit, float min, float max,
              long ttlMs, float epsilon, boolean safetyCritical) {
        this.valueType = valueType;
        this.unit = unit;
        this.min = min;
        this.max = max;
        this.ttlMs = ttlMs;
        this.epsilon = epsilon;
        this.safetyCritical = safetyCritical;
    }

    public boolean isInRange(float value) {
        if (!Float.isFinite(value)) return false;
        if (Float.isFinite(min) && value < min) return false;
        if (Float.isFinite(max) && value > max) return false;
        return true;
    }

    public boolean isInRange(int value) {
        if (Float.isFinite(min) && value < min) return false;
        if (Float.isFinite(max) && value > max) return false;
        return true;
    }
}
