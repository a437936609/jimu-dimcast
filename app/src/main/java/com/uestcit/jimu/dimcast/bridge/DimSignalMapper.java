package com.uestcit.jimu.dimcast.bridge;

import java.lang.reflect.Array;
import java.util.List;

/**
 * Pure-Java signal mapping helpers verified against {@code ecarx.adapterapi.jar} (820A DCY11).
 * Extracted from {@link DimVehicleObserver} for reuse and deterministic JVM unit testing.
 */
public final class DimSignalMapper {
    // ISensorEvent verified constants
    public static final int GEAR_NEUTRAL = 0x200210;
    public static final int GEAR_DRIVE = 0x200220;
    public static final int GEAR_PARK = 0x200230;
    public static final int GEAR_REVERSE = 0x200240;
    public static final int GEAR_FIRST = 0x200201;
    public static final int GEAR_TENTH = 0x20020A;
    public static final int HANDBRAKE_LOCK = 0x200301;
    public static final int HANDBRAKE_UNLOCK = 0x200302;

    // android.car.hardware.CarSensorEvent gear bitmasks
    public static final int VHAL_GEAR_NEUTRAL = 1;
    public static final int VHAL_GEAR_REVERSE = 2;
    public static final int VHAL_GEAR_PARK = 4;
    public static final int VHAL_GEAR_DRIVE = 8;
    public static final int VHAL_GEAR_FIRST = 16;

    // ISensorEvent engine / ignition / oil / belt / warn / seat occupation constants
    public static final int IGN_LOCK = 2097410;
    public static final int IGN_OFF = 2097411;
    public static final int IGN_ACC = 2097412;
    public static final int IGN_ON = 2097413;
    public static final int IGN_START = 2097414;
    public static final int IGN_DRIVING = 2097415;
    public static final int ENGINE_STOP = 2102785;
    public static final int ENGINE_CRANKING = 2102786;
    public static final int ENGINE_STOPPING = 2102787;
    public static final int ENGINE_RUNNING = 2102788;
    public static final int ENGINE_FAULT = 2102789;
    public static final int OIL_OK = 2098177;
    public static final int OIL_LOW_1 = 2098178;
    public static final int OIL_LOW_2 = 2098179;
    public static final int OIL_HIGH = 2098180;
    public static final int BELT_UNBUCKLED = 2101761;
    public static final int BELT_BUCKLED = 2101762;
    public static final int SEAT_OCC_NONE = 2110209;
    public static final int SEAT_OCC_OCCUPIED = 2110210;
    public static final int SEAT_OCC_FAULT = 2110211;
    public static final int WARN_ON = 3145729;
    public static final int WARN_LEVEL_1 = 3145730;
    public static final int WARN_LEVEL_2 = 3145731;

    // Verified IWpc constants (com.ecarx.xui.adaptapi.car.vehicle.IWpc)
    public static final int WPC_OFF = 0;
    public static final int WPC_NO_DEVICE = 0x26010101;
    public static final int WPC_STANDBY = 0x26010102;
    public static final int WPC_CHARGING = 0x26010103;
    public static final int WPC_FULLY_CHARGED = 0x26010104;
    public static final int WPC_ERROR = 0x26010105;
    public static final int WPC_OVERHEAT = 0x26010106;
    public static final int WPC_OVERPOWER = 0x26010107;
    public static final int WPC_FOD = 0x26010108;
    public static final int WPC_PEPS_INTERRUPT = 0x26010109;
    public static final int WPC_UNKNOWN = 255;

    // Verified IHvac constants (com.ecarx.xui.adaptapi.car.hvac.IHvac)
    public static final int SEAT_HEATING_LEVEL_1 = 268763649;
    public static final int SEAT_HEATING_LEVEL_2 = 268763650;
    public static final int SEAT_HEATING_LEVEL_3 = 268763651;
    public static final int SEAT_HEATING_LEVEL_AUTO = 268763663;
    public static final int SEAT_VENT_LEVEL_1 = 268763393;
    public static final int SEAT_VENT_LEVEL_2 = 268763394;
    public static final int SEAT_VENT_LEVEL_3 = 268763395;
    public static final int SEAT_VENT_LEVEL_AUTO = 268763407;
    public static final int STEERING_HEAT_OFF = 0;
    public static final int STEERING_HEAT_LOW = 269025537;
    public static final int STEERING_HEAT_MID = 269025538;
    public static final int STEERING_HEAT_HIGH = 269025539;
    public static final int STEERING_HEAT_AUTO = 269025551;

    /** DCY11/820A OEM tank when AdaptAPI capacity is unavailable (verified 55000 mL). */
    public static final float FALLBACK_FUEL_CAPACITY_ML = 55000f;

    private DimSignalMapper() {}

    public static float sanitizeRange(float v, float lo, float hi) {
        if (!Float.isFinite(v) || v < lo || v > hi) return Float.NaN;
        return v;
    }

    public static float normalizeFuelPercent(float rawMlOrPct, float capacityMl) {
        if (!Float.isFinite(rawMlOrPct) || rawMlOrPct < 0f) return Float.NaN;
        if (rawMlOrPct <= 100f) {
            return sanitizeRange(rawMlOrPct, 0f, 100f);
        }
        float cap = capacityMl;
        if (!Float.isFinite(cap) || cap <= 100f || cap < 20000f || cap > 100000f) {
            cap = FALLBACK_FUEL_CAPACITY_ML;
        }
        float pct = rawMlOrPct * 100f / cap;
        if (pct > 100.5f && Math.abs(cap - FALLBACK_FUEL_CAPACITY_ML) > 1f) {
            pct = rawMlOrPct * 100f / FALLBACK_FUEL_CAPACITY_ML;
        }
        return sanitizeRange(pct, 0f, 100f);
    }

    public static float normalizeLevelPercent(float raw, float capacity) {
        if (!Float.isFinite(raw) || raw < 0f) return Float.NaN;
        if (raw <= 100f) {
            return sanitizeRange(raw, 0f, 100f);
        }
        if (Float.isFinite(capacity) && capacity > 100f) {
            return sanitizeRange(raw * 100f / capacity, 0f, 100f);
        }
        return Float.NaN;
    }

    public static String mapGearCode(int code) {
        if (code == GEAR_PARK || code == VHAL_GEAR_PARK) return "P";
        if (code == GEAR_REVERSE || code == VHAL_GEAR_REVERSE) return "R";
        if (code == GEAR_NEUTRAL || code == VHAL_GEAR_NEUTRAL) return "N";
        if (code == GEAR_DRIVE || code == VHAL_GEAR_DRIVE) return "D";
        if (code >= GEAR_FIRST && code <= GEAR_TENTH) {
            return String.valueOf(code - GEAR_FIRST + 1);
        }
        if (code >= VHAL_GEAR_FIRST) {
            int gear = 1;
            for (int bit = VHAL_GEAR_FIRST; bit <= (VHAL_GEAR_FIRST << 9); bit <<= 1) {
                if (code == bit) return String.valueOf(gear);
                gear++;
            }
        }
        return "";
    }

    public static String mapHandbrakeCode(int code) {
        if (code == HANDBRAKE_LOCK) return "拉起";
        if (code == HANDBRAKE_UNLOCK) return "松开";
        return "";
    }

    public static String mapDriveModeLabel(int raw) {
        switch (raw) {
            case 0x22010101: return "经济";
            case 0x22010102: return "舒适";
            case 0x22010103: return "运动";
            case 0x22010104: return "越野";
            case 0x22010105: return "陡坡缓降";
            case 0x22010106: return "纯电";
            case 0x22010107: return "混动";
            case 0x22010108: return "性能";
            case 0x22010109: return "雪地";
            case 0x2201010A: return "泥地";
            case 0x2201010B: return "岩石";
            case 0x2201010C: return "插混";
            case 0x2201010D: return "沙地";
            case 0x2201010E: return "四驱";
            case 0x2201010F: return "电量保持";
            case 0x22010110: return "节能混动";
            case 0x22010111: return "标准";
            case 0x22010112: return "智能四驱";
            case 0x22010113: return "越野";
            case 0x22010114: return "极致节能";
            case 0x22010115: return "赛道";
            case 0x22010140: return "自定义";
            default: return "";
        }
    }

    public static String mapDriveModeCode(int raw) {
        switch (raw) {
            case 0x22010101: return "ECO";
            case 0x22010102: return "COMFORT";
            case 0x22010103: return "SPORT";
            case 0x22010104: return "XC";
            case 0x22010105: return "HDC";
            case 0x22010106: return "PURE";
            case 0x22010107: return "HYBRID";
            case 0x22010108: return "POWER";
            case 0x22010109: return "SNOW";
            case 0x2201010A: return "MUD";
            case 0x2201010B: return "ROCK";
            case 0x2201010C: return "PHEV";
            case 0x2201010D: return "SAND";
            case 0x2201010E: return "AWD";
            case 0x2201010F: return "SAVE";
            case 0x22010110: return "ECO-HEV";
            case 0x22010111: return "NORMAL";
            case 0x22010112: return "eAWD";
            case 0x22010113: return "OFFROAD";
            case 0x22010114: return "ECO+";
            case 0x22010115: return "SPORT+";
            case 0x22010140: return "CUSTOM";
            default: return "";
        }
    }

    /**
     * Maps {@code IWpc.WPC_FUNC_CHARGE_STATES} to normalized DimDataSnapshot codes:
     * {@code -1=未探测/关闭, 0=待机, 1=充电中, 2=已充满, 3=异物/异常}.
     */
    public static int mapWpcStateCode(int raw) {
        if (raw < 0 || raw == WPC_OFF || raw == WPC_UNKNOWN) {
            return -1;
        }
        switch (raw) {
            case WPC_NO_DEVICE:
            case WPC_STANDBY:
                return 0;
            case WPC_CHARGING:
                return 1;
            case WPC_FULLY_CHARGED:
                return 2;
            case WPC_ERROR:
            case WPC_OVERHEAT:
            case WPC_OVERPOWER:
            case WPC_FOD:
            case WPC_PEPS_INTERRUPT:
                return 3;
            default:
                return -1;
        }
    }

    /**
     * Maps {@code IHvac.HVAC_FUNC_SEAT_HEATING} / {@code HVAC_FUNC_SEAT_VENTILATION}:
     * {@code 0=off, 1..3=level, 4=AUTO}.
     */
    public static int mapSeatLevel(int raw) {
        if (raw <= 0) return 0;
        if (raw == SEAT_HEATING_LEVEL_AUTO || raw == SEAT_VENT_LEVEL_AUTO) return 4;
        if (raw == SEAT_HEATING_LEVEL_1 || raw == SEAT_VENT_LEVEL_1) return 1;
        if (raw == SEAT_HEATING_LEVEL_2 || raw == SEAT_VENT_LEVEL_2) return 2;
        if (raw == SEAT_HEATING_LEVEL_3 || raw == SEAT_VENT_LEVEL_3) return 3;
        if (raw <= 3) return raw;
        int lowNibble = raw & 0x0F;
        if (lowNibble == 0x0F) return 4;
        return (lowNibble >= 1 && lowNibble <= 3) ? lowNibble : 0;
    }

    /**
     * Maps {@code IHvac.HVAC_FUNC_STEERING_WHEEL_HEAT}:
     * {@code 0=off, 1=low, 2=mid, 3=high, 4=AUTO}.
     */
    public static int mapSteeringHeatLevel(int raw) {
        if (raw <= STEERING_HEAT_OFF) return 0;
        if (raw == STEERING_HEAT_AUTO) return 4;
        if (raw == STEERING_HEAT_LOW) return 1;
        if (raw == STEERING_HEAT_MID) return 2;
        if (raw == STEERING_HEAT_HIGH) return 3;
        if (raw <= 3) return raw;
        int lowNibble = raw & 0x0F;
        if (lowNibble == 0x0F) return 4;
        return (lowNibble >= 1 && lowNibble <= 3) ? lowNibble : 1;
    }

    /** Maps {@code IVehicle.SETTING_FUNC_ESC_SPORT_MODE} to "正常" / "运动" / "关闭" / "". */
    public static String mapEscMode(int raw) {
        if (raw < 0) return "";
        if (raw == 0) return "正常";
        int low = raw & 0x0F;
        if (raw == 1 || low == 1) return "运动";
        if (raw == 2 || low == 2) return "关闭";
        return "正常";
    }

    public static boolean isLightActive(int raw) {
        if (raw <= 0) return false;
        if (raw == 1 || raw == 2) return true;
        int low = raw & 0x0F;
        return low == 1 || low == 2;
    }

    public static boolean isSettingEnabled(int raw) {
        if (raw <= 0) return false;
        if (raw == 1) return true;
        return (raw & 0x0F) != 0;
    }

    public static String mapEngineState(int code) {
        if (code == ENGINE_STOP) return "熄火";
        if (code == ENGINE_CRANKING) return "起动中";
        if (code == ENGINE_STOPPING) return "停机中";
        if (code == ENGINE_RUNNING) return "运行";
        if (code == ENGINE_FAULT) return "故障";
        return "";
    }

    public static String mapIgnitionState(int code) {
        if (code == IGN_LOCK) return "锁车";
        if (code == IGN_OFF) return "OFF";
        if (code == IGN_ACC) return "ACC";
        if (code == IGN_ON) return "ON";
        if (code == IGN_START) return "START";
        if (code == IGN_DRIVING) return "行驶";
        return "";
    }

    public static String mapOilLevel(int code) {
        if (code == OIL_OK) return "正常";
        if (code == OIL_LOW_1) return "偏低";
        if (code == OIL_LOW_2) return "过低";
        if (code == OIL_HIGH) return "过高";
        return "";
    }

    public static String mapBeltState(int code) {
        if (code == BELT_BUCKLED) return "已系";
        if (code == BELT_UNBUCKLED) return "未系";
        return "";
    }

    public static boolean isSeatOccupied(int code) {
        return code == SEAT_OCC_OCCUPIED;
    }

    public static boolean isWarningActive(int code) {
        return code == 1 || code == WARN_ON || code == WARN_LEVEL_1 || code == WARN_LEVEL_2;
    }

    public static Integer readPbTag20(Object raw) {
        byte[] bytes = toBytes(raw);
        if (bytes == null || bytes.length < 2) return null;
        for (int i = 0; i < bytes.length - 1; i++) {
            if ((bytes[i] & 0xFF) != 0x20) continue;
            long v = 0;
            int shift = 0;
            for (int j = i + 1; j < bytes.length; j++) {
                int b = bytes[j] & 0xFF;
                v |= (long) (b & 0x7F) << shift;
                if ((b & 0x80) == 0) {
                    if (v > Integer.MAX_VALUE) return null;
                    return (int) v;
                }
                shift += 7;
                if (shift > 28) return null;
            }
            return null;
        }
        return null;
    }

    private static byte[] toBytes(Object raw) {
        if (raw instanceof byte[]) return (byte[]) raw;
        if (raw != null && raw.getClass().isArray()) {
            int n = Array.getLength(raw);
            byte[] out = new byte[n];
            for (int i = 0; i < n; i++) {
                Object e = Array.get(raw, i);
                if (e instanceof Number) out[i] = ((Number) e).byteValue();
                else return null;
            }
            return out;
        }
        if (raw instanceof List) {
            List<?> list = (List<?>) raw;
            byte[] out = new byte[list.size()];
            for (int i = 0; i < list.size(); i++) {
                Object e = list.get(i);
                if (e instanceof Number) out[i] = ((Number) e).byteValue();
                else return null;
            }
            return out;
        }
        return null;
    }
}
