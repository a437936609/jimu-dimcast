package com.uestcit.jimu.dimcast.ble;

import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.zip.CRC32;
import org.json.JSONObject;

/**
 * Pure-Java protocol constants, credential helpers, and codecs for the open-source
 * ESP32-S3 {@code JimuOBD} companion hardware ({@code hardware/jimu-obd/}).
 * <p>
 * Zero Android framework dependency so every parser and encoder is 100% JVM unit-testable.
 */
public final class JimuObdProtocol {
    public static final String DEVICE_NAME_PREFIX = "JimuOBD";
    public static final String DEFAULT_OTA_MANIFEST_URL = "https://jimu.uestcit.com/api/ota/obd/latest.json";

    public static final String DEFAULT_PASS_PREFIX = "753";
    public static final String FALLBACK_PIN = "75305088";
    public static final String FALLBACK_AP_PASS = "75305088";

    // Service 1: System Control & On-Demand Wi-Fi Wake
    public static final UUID SVC_CTRL = UUID.fromString("a1b20001-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_AUTH = UUID.fromString("a1b21001-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_WIFI_CTRL = UUID.fromString("a1b21002-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_SYS_STATUS = UUID.fromString("a1b21003-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_FEAT_CTRL = UUID.fromString("a1b21004-4a49-4d55-4f42-443030310000");

    // Service 2: CAN Sniff / Controlled TX / DimCast Telemetry
    public static final UUID SVC_CAN = UUID.fromString("a1b20002-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_CAN_RX = UUID.fromString("a1b22001-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_CAN_TX = UUID.fromString("a1b22002-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_TELEMETRY = UUID.fromString("a1b22003-4a49-4d55-4f42-443030310000");

    // Service 3: BLE OTA v2 Channel (4KB CRC-32 + Zlib + 120s Resume)
    public static final UUID SVC_OTA = UUID.fromString("a1b20003-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_OTA_CTRL = UUID.fromString("a1b23001-4a49-4d55-4f42-443030310000");
    public static final UUID CHR_OTA_DATA = UUID.fromString("a1b23002-4a49-4d55-4f42-443030310000");

    public static final UUID CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb");

    public static final int TELE_MASK_RPM = 1;
    public static final int TELE_MASK_SPEED = 1 << 1;
    public static final int TELE_MASK_COOLANT = 1 << 2;
    public static final int TELE_MASK_THROTTLE = 1 << 3;
    public static final int TELE_MASK_INTAKE = 1 << 4;
    public static final int TELE_MASK_OIL_TEMP = 1 << 5;
    public static final int TELE_MASK_VOLTAGE = 1 << 6;

    private JimuObdProtocol() {}

    /**
     * Extracts the 4 lowercase hex digits used by JimuOBD v1.1.0+ for default credentials.
     * Prefers the broadcast name suffix (e.g. {@code JimuOBD-B8B5 -> "b8b5"}) because ESP32-S3
     * derives defaults from the SoftAP MAC while BLE advertises BT MAC (SoftAP + 1).
     */
    public static String deriveMacSuffix4(String deviceName, String bleMac) {
        if (deviceName != null) {
            String trimmed = deviceName.trim();
            int dash = trimmed.lastIndexOf('-');
            if (dash >= 0 && trimmed.length() - dash - 1 == 4) {
                String tail = trimmed.substring(dash + 1).toLowerCase(Locale.ROOT);
                if (isHex4(tail)) {
                    return tail;
                }
            }
        }
        if (bleMac != null) {
            String clean = bleMac.replace(":", "").replace("-", "").trim().toLowerCase(Locale.ROOT);
            if (clean.length() >= 4) {
                String tail = clean.substring(clean.length() - 4);
                if (isHex4(tail)) {
                    return tail;
                }
            }
        }
        return "";
    }

    /**
     * Derives the unified 8-digit pure-numeric password matching JimuOBD v1.2.1+:
     * {@code "753" + decimal(uint16(macSuffix4), 5 digits zero-padded)}.
     * Example: {@code JimuOBD-B8B4} ({@code 0xB8B4 = 47284}) -> {@code "75347284"}.
     */
    public static String deriveDefaultPass(String deviceName, String bleMac) {
        String suf = deriveMacSuffix4(deviceName, bleMac);
        if (suf.isEmpty()) return FALLBACK_PIN;
        int tail = Integer.parseInt(suf, 16);
        return String.format(Locale.ROOT, "%s%05d", DEFAULT_PASS_PREFIX, tail);
    }

    public static String deriveDefaultPin(String deviceName, String bleMac) {
        return deriveDefaultPass(deviceName, bleMac);
    }

    public static String deriveDefaultApPass(String deviceName, String bleMac) {
        return deriveDefaultPass(deviceName, bleMac);
    }

    public static boolean isValidMac(String mac) {
        if (mac == null) return false;
        String s = mac.trim();
        if (s.length() != 17) return false;
        for (int i = 0; i < 17; i++) {
            char c = s.charAt(i);
            if (i % 3 == 2) {
                if (c != ':') return false;
            } else if (!isHexChar(c)) {
                return false;
            }
        }
        return true;
    }

    public static String normalizeMac(String raw) {
        if (raw == null) return "";
        String clean = raw.replace(":", "").replace("-", "").replace(" ", "").trim().toUpperCase(Locale.ROOT);
        if (clean.length() != 12) return "";
        StringBuilder sb = new StringBuilder(17);
        for (int i = 0; i < 12; i++) {
            char c = clean.charAt(i);
            if (!isHexChar(c)) return "";
            if (i > 0 && (i & 1) == 0) sb.append(':');
            sb.append(c);
        }
        return sb.toString();
    }

    /** Compact status payload returned by {@code CHR_SYS_STATUS} (a1b21003). */
    public static final class SysStatus {
        public final String version;
        public final String slot;
        public final boolean authenticated;
        public final boolean rescueMode;
        public final String canMode;
        public final long rxTotal;
        public final long txTotal;
        public final boolean sniffActive;
        public final boolean rssiDetectActive;
        public final boolean telemetryActive;
        public final boolean writeConfigAllowed;
        public final boolean writeUnlocked;
        public final boolean capturing;
        public final int rssi;
        public final String resetReason;

        public SysStatus(String version, String slot, boolean authenticated, boolean rescueMode,
                         String canMode, long rxTotal, long txTotal, boolean sniffActive,
                         boolean rssiDetectActive, boolean telemetryActive,
                         boolean writeConfigAllowed, boolean writeUnlocked,
                         boolean capturing, int rssi, String resetReason) {
            this.version = safe(version);
            this.slot = safe(slot);
            this.authenticated = authenticated;
            this.rescueMode = rescueMode;
            this.canMode = safe(canMode);
            this.rxTotal = Math.max(0L, rxTotal);
            this.txTotal = Math.max(0L, txTotal);
            this.sniffActive = sniffActive;
            this.rssiDetectActive = rssiDetectActive;
            this.telemetryActive = telemetryActive;
            this.writeConfigAllowed = writeConfigAllowed;
            this.writeUnlocked = writeUnlocked;
            this.capturing = capturing;
            this.rssi = rssi;
            this.resetReason = safe(resetReason);
        }

        public static SysStatus fromJson(String json) {
            if (json == null || json.trim().isEmpty()) return null;
            try {
                JSONObject o = new JSONObject(json);
                return new SysStatus(
                        o.optString("ver", ""),
                        o.optString("slot", ""),
                        o.optBoolean("auth", false),
                        o.optBoolean("rescue", false),
                        o.optString("canMode", "LISTEN_ONLY"),
                        o.optLong("rx", 0L),
                        o.optLong("tx", 0L),
                        o.optBoolean("sniff", false),
                        o.optBoolean("rssiDet", false),
                        o.optBoolean("tele", false),
                        o.optBoolean("wrCfg", false),
                        o.optBoolean("wrLock", false),
                        o.optBoolean("cap", false),
                        o.optInt("rssi", 0),
                        o.optString("rst", "")
                );
            } catch (Throwable ignored) {
                return null;
            }
        }
    }

    /** Wi-Fi backend status payload returned by {@code CHR_WIFI_CTRL} (a1b21002). */
    public static final class WifiStatus {
        public final boolean ok;
        public final String error;
        public final String mode;
        public final String ssid;
        public final String ip;
        public final String apIp;
        public final String staIp;
        public final boolean staConnected;
        public final String apAuthMode;
        public final boolean captivePortal;
        public final int clients;
        public final int ttlSec;

        public WifiStatus(boolean ok, String error, String mode, String ssid, String ip,
                          String apIp, String staIp, boolean staConnected,
                          String apAuthMode, boolean captivePortal, int clients, int ttlSec) {
            this.ok = ok;
            this.error = safe(error);
            this.mode = safe(mode);
            this.ssid = safe(ssid);
            this.ip = safe(ip);
            this.apIp = safe(apIp);
            this.staIp = safe(staIp);
            this.staConnected = staConnected;
            this.apAuthMode = safe(apAuthMode);
            this.captivePortal = captivePortal;
            this.clients = Math.max(0, clients);
            this.ttlSec = Math.max(0, ttlSec);
        }

        public static WifiStatus fromJson(String json) {
            if (json == null || json.trim().isEmpty()) return null;
            try {
                JSONObject o = new JSONObject(json);
                boolean ok = o.optBoolean("ok", true);
                return new WifiStatus(
                        ok,
                        o.optString("err", ""),
                        o.optString("mode", "OFF"),
                        o.optString("ssid", ""),
                        o.optString("ip", ""),
                        o.optString("apIp", ""),
                        o.optString("staIp", ""),
                        o.optBoolean("staConnected", false),
                        o.optString("apAuthMode", ""),
                        o.optBoolean("captivePortal", false),
                        o.optInt("clients", 0),
                        o.optInt("ttl", 0)
                );
            } catch (Throwable ignored) {
                return null;
            }
        }

        public boolean isActive() {
            return !mode.isEmpty() && !"OFF".equalsIgnoreCase(mode);
        }
    }

    /** Single CAN frame decoded from {@code CHR_CAN_RX} binary batch notifications. */
    public static final class CanFrame {
        public final long tsMs;
        public final long id;
        public final int dlc;
        public final boolean extended;
        public final boolean rtr;
        public final boolean tx;
        public final byte[] data;

        public CanFrame(long tsMs, long id, int dlc, boolean extended, boolean rtr, boolean tx, byte[] data) {
            this.tsMs = tsMs;
            this.id = id;
            this.dlc = Math.max(0, Math.min(8, dlc));
            this.extended = extended;
            this.rtr = rtr;
            this.tx = tx;
            this.data = data == null ? new byte[0] : data;
        }

        public String formatLine() {
            StringBuilder sb = new StringBuilder(48);
            sb.append(tx ? "TX " : "RX ");
            sb.append('[').append(tsMs).append("ms] ");
            sb.append(extended
                    ? String.format(Locale.ROOT, "0x%08X", id)
                    : String.format(Locale.ROOT, "0x%03X", id));
            sb.append(" (").append(dlc).append(')');
            for (int i = 0; i < dlc && i < data.length; i++) {
                sb.append(String.format(Locale.ROOT, " %02X", data[i] & 0xFF));
            }
            return sb.toString();
        }
    }

    /**
     * Decodes a binary CAN batch packet from {@code CHR_CAN_RX}:
     * {@code [0xCA][count] + count * 17B (tsMs:u32LE, id:u32LE, df:u8, data:8B)}.
     */
    public static List<CanFrame> decodeCanRxBatch(byte[] raw) {
        if (raw == null || raw.length < 2 || (raw[0] & 0xFF) != 0xCA) {
            return Collections.emptyList();
        }
        int count = raw[1] & 0xFF;
        if (count == 0) return Collections.emptyList();
        List<CanFrame> out = new ArrayList<>(Math.min(count, 16));
        for (int i = 0; i < count; i++) {
            int off = 2 + i * 17;
            if (off + 17 > raw.length) break;
            long tsMs = getU32Le(raw, off);
            long id = getU32Le(raw, off + 4);
            int df = raw[off + 8] & 0xFF;
            int dlc = Math.min(8, df & 0x0F);
            boolean ext = (df & 0x10) != 0;
            boolean rtr = (df & 0x20) != 0;
            boolean tx = (df & 0x40) != 0;
            byte[] data = new byte[dlc];
            if (dlc > 0) {
                System.arraycopy(raw, off + 9, data, 0, dlc);
            }
            out.add(new CanFrame(tsMs, id, dlc, ext, rtr, tx, data));
        }
        return out;
    }

    /** Decoded OBD telemetry values for UI readout alongside SignalArbiter samples. */
    public static final class TelemetryReading {
        public final float rpm;
        public final float speedKmh;
        public final float coolantC;
        public final float throttlePct;
        public final float intakeC;
        public final float oilTempC;
        public final float voltageV;
        public final String gear;
        public final int validMask;
        public final long deviceTsMs;

        public TelemetryReading(float rpm, float speedKmh, float coolantC, float throttlePct,
                                float intakeC, float oilTempC, float voltageV, String gear,
                                int validMask, long deviceTsMs) {
            this.rpm = rpm;
            this.speedKmh = speedKmh;
            this.coolantC = coolantC;
            this.throttlePct = throttlePct;
            this.intakeC = intakeC;
            this.oilTempC = oilTempC;
            this.voltageV = voltageV;
            this.gear = safe(gear);
            this.validMask = validMask;
            this.deviceTsMs = deviceTsMs;
        }
    }

    public static final class TelemetryDecodeResult {
        public final TelemetryReading reading;
        public final List<SignalSample> samples;

        public TelemetryDecodeResult(TelemetryReading reading, List<SignalSample> samples) {
            this.reading = reading;
            this.samples = samples == null ? Collections.emptyList() : samples;
        }
    }

    /**
     * Unified dual-format telemetry decoder for {@code CHR_TELEMETRY} (a1b22003):
     * <ul>
     *   <li>Binary {@code "JM"} frames -> delegates to {@link BleTelemetryFrameCodec}.</li>
     *   <li>JSON payload from JimuOBD v1.0/v1.1 ({@code canGetTelemetryJson()}) -> maps valid fields
     *       to {@link SignalSample} under {@link SignalSource#BLE_GATT} and explicitly marks absent
     *       fields as {@code UNAVAILABLE}.</li>
     * </ul>
     */
    public static TelemetryDecodeResult decodeTelemetry(
            byte[] raw, boolean sessionAuthenticated, long receiveElapsedMs) {
        if (raw == null || raw.length < 2) {
            return null;
        }
        // Format 1: Binary "JM" frame (BleTelemetryFrameCodec)
        if (raw.length >= BleTelemetryFrameCodec.MIN_FRAME_LEN
                && raw[0] == BleTelemetryFrameCodec.MAGIC_0
                && raw[1] == BleTelemetryFrameCodec.MAGIC_1) {
            BleTelemetryFrameCodec.DecodedFrame frame = BleTelemetryFrameCodec.decodeFrame(raw);
            if (frame == null) return null;
            List<SignalSample> samples = BleTelemetryFrameCodec.decodeToSamples(
                    raw, SignalSource.BLE_GATT, receiveElapsedMs);
            float rpm = Float.NaN, spd = Float.NaN, cool = Float.NaN, thr = Float.NaN;
            String gear = "";
            int mask = 0;
            for (SignalSample s : samples) {
                if (!s.isValid()) continue;
                if (s.key == SignalKey.RPM) { rpm = s.floatVal; mask |= TELE_MASK_RPM; }
                else if (s.key == SignalKey.SPEED_KMH) { spd = s.floatVal; mask |= TELE_MASK_SPEED; }
                else if (s.key == SignalKey.COOLANT_TEMP_C) { cool = s.floatVal; mask |= TELE_MASK_COOLANT; }
                else if (s.key == SignalKey.ACCELERATOR_PCT) { thr = s.floatVal; mask |= TELE_MASK_THROTTLE; }
                else if (s.key == SignalKey.GEAR) { gear = s.strVal; }
            }
            TelemetryReading reading = new TelemetryReading(
                    rpm, spd, cool, thr, Float.NaN, Float.NaN, Float.NaN, gear, mask, frame.uptimeMs);
            return new TelemetryDecodeResult(reading, samples);
        }

        // Format 2: JimuOBD JSON telemetry string
        String txt = new String(raw, StandardCharsets.UTF_8).trim();
        if (!txt.startsWith("{")) {
            return null;
        }
        try {
            JSONObject o = new JSONObject(txt);
            int mask = o.optInt("validMask", 0);
            long ts = o.optLong("ts", 0L);
            float rpm = readMaskedFloat(o, "rpm", (mask & TELE_MASK_RPM) != 0);
            float spd = readMaskedFloat(o, "speed", (mask & TELE_MASK_SPEED) != 0);
            float cool = readMaskedFloat(o, "coolant", (mask & TELE_MASK_COOLANT) != 0);
            float thr = readMaskedFloat(o, "throttle", (mask & TELE_MASK_THROTTLE) != 0);
            float intake = readMaskedFloat(o, "intake", (mask & TELE_MASK_INTAKE) != 0);
            float oil = readMaskedFloat(o, "oilTemp", (mask & TELE_MASK_OIL_TEMP) != 0);
            float volt = readMaskedFloat(o, "voltage", (mask & TELE_MASK_VOLTAGE) != 0);
            String gear = o.optString("gear", "").trim().toUpperCase(Locale.ROOT);

            SignalSource.TrustLevel trust = sessionAuthenticated
                    ? SignalSource.TrustLevel.BLE_AUTHENTICATED
                    : SignalSource.TrustLevel.BLE_UNAUTHENTICATED;

            List<SignalSample> samples = new ArrayList<>(7);
            addFloatOrUnavailable(samples, SignalKey.RPM, rpm, trust, receiveElapsedMs);
            addFloatOrUnavailable(samples, SignalKey.SPEED_KMH, spd, trust, receiveElapsedMs);
            addFloatOrUnavailable(samples, SignalKey.COOLANT_TEMP_C, cool, trust, receiveElapsedMs);
            addFloatOrUnavailable(samples, SignalKey.ACCELERATOR_PCT, thr, trust, receiveElapsedMs);
            addFloatOrUnavailable(samples, SignalKey.OIL_TEMP_C, oil, trust, receiveElapsedMs);
            addFloatOrUnavailable(samples, SignalKey.BATTERY_12V_VOLT, volt, trust, receiveElapsedMs);
            if (!gear.isEmpty()) {
                samples.add(SignalSample.ofString(SignalKey.GEAR, gear, SignalSource.BLE_GATT, trust, receiveElapsedMs, 0L));
            }
            TelemetryReading reading = new TelemetryReading(rpm, spd, cool, thr, intake, oil, volt, gear, mask, ts);
            return new TelemetryDecodeResult(reading, samples);
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Parsed BLE OTA v2 firmware package ({@code .jota} JOT1 compressed or raw {@code .bin}). */
    public static final class OtaPackage {
        public final String mode;      // "ZLIB" or "RAW"
        public final byte[] payload;
        public final int rawSize;
        public final String rawSha256;

        public OtaPackage(String mode, byte[] payload, int rawSize, String rawSha256) {
            this.mode = mode;
            this.payload = payload;
            this.rawSize = rawSize;
            this.rawSha256 = rawSha256;
        }

        public static OtaPackage parse(byte[] bytes) {
            if (bytes == null || bytes.length < 32) {
                throw new IllegalArgumentException("固件文件过小或为空");
            }
            if (bytes.length > 48
                    && bytes[0] == 'J' && bytes[1] == 'O' && bytes[2] == 'T' && bytes[3] == '1') {
                ByteBuffer hdr = ByteBuffer.wrap(bytes, 0, 16).order(ByteOrder.LITTLE_ENDIAN);
                hdr.getInt(); // magic
                int flags = hdr.getInt();
                int rawSize = hdr.getInt();
                int paySize = hdr.getInt();
                if (rawSize <= 0 || paySize <= 0 || 48 + paySize != bytes.length) {
                    throw new IllegalArgumentException(".jota 固件包头损坏（长度不匹配）");
                }
                String shaHex = toHexLower(bytes, 16, 32);
                byte[] payload = new byte[paySize];
                System.arraycopy(bytes, 48, payload, 0, paySize);
                String mode = (flags & 1) != 0 ? "ZLIB" : "RAW";
                return new OtaPackage(mode, payload, rawSize, shaHex);
            }
            if ((bytes[0] & 0xFF) != 0xE9) {
                throw new IllegalArgumentException("不支持的固件格式（需要 .jota 或以 0xE9 开头的 ESP32 .bin）");
            }
            String shaHex = sha256Hex(bytes);
            return new OtaPackage("RAW", bytes, bytes.length, shaHex);
        }
    }

    /** Builds a framed BLE OTA v2 data packet: {@code [blockIdx:u16LE][offsetInBlock:u16LE][payload]}. */
    public static byte[] buildOtaV2Packet(int blockIdx, int offsetInBlock, byte[] src, int srcOffset, int length) {
        byte[] pkt = new byte[4 + length];
        pkt[0] = (byte) (blockIdx & 0xFF);
        pkt[1] = (byte) ((blockIdx >>> 8) & 0xFF);
        pkt[2] = (byte) (offsetInBlock & 0xFF);
        pkt[3] = (byte) ((offsetInBlock >>> 8) & 0xFF);
        if (length > 0) {
            System.arraycopy(src, srcOffset, pkt, 4, length);
        }
        return pkt;
    }

    public static String crc32Hex(byte[] data, int offset, int length) {
        CRC32 crc = new CRC32();
        crc.update(data, offset, length);
        return String.format(Locale.ROOT, "%08x", crc.getValue() & 0xFFFFFFFFL);
    }

    public static String sha256Hex(byte[] data) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(data);
            return toHexLower(d, 0, d.length);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static void addFloatOrUnavailable(
            List<SignalSample> out, SignalKey key, float val,
            SignalSource.TrustLevel trust, long elapsedMs) {
        if (Float.isFinite(val)) {
            out.add(SignalSample.ofFloat(key, val, SignalSource.BLE_GATT, trust, elapsedMs, 0L));
        } else {
            out.add(SignalSample.unavailable(key, SignalSource.BLE_GATT, elapsedMs));
        }
    }

    private static float readMaskedFloat(JSONObject o, String key, boolean maskBitSet) {
        if (!maskBitSet || o.isNull(key)) return Float.NaN;
        double v = o.optDouble(key, Double.NaN);
        return Double.isFinite(v) ? (float) v : Float.NaN;
    }

    private static long getU32Le(byte[] src, int off) {
        return (src[off] & 0xFFL)
                | ((src[off + 1] & 0xFFL) << 8)
                | ((src[off + 2] & 0xFFL) << 16)
                | ((src[off + 3] & 0xFFL) << 24);
    }

    private static String toHexLower(byte[] buf, int off, int len) {
        StringBuilder sb = new StringBuilder(len * 2);
        for (int i = 0; i < len; i++) {
            sb.append(String.format(Locale.ROOT, "%02x", buf[off + i] & 0xFF));
        }
        return sb.toString();
    }

    private static boolean isHex4(String s) {
        if (s == null || s.length() != 4) return false;
        for (int i = 0; i < 4; i++) {
            if (!isHexChar(s.charAt(i))) return false;
        }
        return true;
    }

    private static boolean isHexChar(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
