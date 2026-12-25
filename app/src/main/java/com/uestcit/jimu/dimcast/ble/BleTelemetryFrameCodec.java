package com.uestcit.jimu.dimcast.ble;

import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pure-Java binary frame codec aligned with the ESP32-S3 BLE 5.0 telemetry spec (MTU 247, little-endian).
 * <p>
 * Frame layout:
 * <ul>
 *   <li>0..1: magic {@code 0x4A 0x4D} ("JM")</li>
 *   <li>2: protocol version ({@code 0x01})</li>
 *   <li>3: msgType ({@code 0x01=FAST_DRIVE}, {@code 0x02=MEDIUM_BODY}, {@code 0x03=SLOW_DIAG}, {@code 0x04=HEARTBEAT})</li>
 *   <li>4..5: seq ({@code u16} LE, wrap-safe monotonic packet counter)</li>
 *   <li>6..9: uptimeMs ({@code u32} LE, peer diagnostic clock only; NEVER used for Android TTL)</li>
 *   <li>10: flags ({@code bit0=authValid}, {@code bit1=simTest}, {@code bit2=passiveCan})</li>
 *   <li>11: payloadLen ({@code u8})</li>
 *   <li>12..12+N-1: payload</li>
 *   <li>12+N..13+N: CRC-16/CCITT-FALSE (LE)</li>
 * </ul>
 * Decoded samples are always stamped with the caller's local monotonic {@code receiveElapsedMs}.
 */
public final class BleTelemetryFrameCodec {
    public static final byte MAGIC_0 = 0x4A; // 'J'
    public static final byte MAGIC_1 = 0x4D; // 'M'
    public static final int PROTOCOL_VERSION = 0x01;

    public static final int HEADER_LEN = 12;
    public static final int FOOTER_LEN = 2;
    public static final int MIN_FRAME_LEN = HEADER_LEN + FOOTER_LEN;
    public static final int MAX_MTU_PAYLOAD_LEN = 230; // MTU 247 - 3 ATT - 14 frame overhead

    public static final int MSG_FAST_DRIVE = 0x01;
    public static final int MSG_MEDIUM_BODY = 0x02;
    public static final int MSG_SLOW_DIAG = 0x03;
    public static final int MSG_HEARTBEAT = 0x04;

    public static final int FAST_DRIVE_PAYLOAD_LEN = 12;

    public static final int FLAG_AUTH_VALID = 0x01;
    public static final int FLAG_SIM_TEST = 0x02;
    public static final int FLAG_PASSIVE_CAN = 0x04;

    public static final int UNAVAILABLE_U8 = 0xFF;
    public static final int UNAVAILABLE_U16 = 0xFFFF;
    public static final int UNAVAILABLE_I16 = 0x7FFF;

    private static final String[] GEAR_CODES = {"", "P", "R", "N", "D", "M", "S"};

    private BleTelemetryFrameCodec() {}

    public static final class DecodedFrame {
        public final int version;
        public final int msgType;
        public final int seq;
        public final long uptimeMs;
        public final int flags;
        public final byte[] payload;

        DecodedFrame(int version, int msgType, int seq, long uptimeMs, int flags, byte[] payload) {
            this.version = version;
            this.msgType = msgType;
            this.seq = seq;
            this.uptimeMs = uptimeMs;
            this.flags = flags;
            this.payload = payload;
        }

        public boolean isAuthValid() {
            return (flags & FLAG_AUTH_VALID) != 0;
        }

        public boolean isSimTest() {
            return (flags & FLAG_SIM_TEST) != 0;
        }

        public boolean isPassiveCan() {
            return (flags & FLAG_PASSIVE_CAN) != 0;
        }

        public SignalSource.TrustLevel trustLevel() {
            return isAuthValid()
                    ? SignalSource.TrustLevel.BLE_AUTHENTICATED
                    : SignalSource.TrustLevel.BLE_UNAUTHENTICATED;
        }
    }

    public static final class FastDriveData {
        public final float speedKmh;
        public final float rpm;
        public final String gear;
        public final float accelPedalPct;
        public final float brakePedalPct;
        public final float steerAngleDeg;
        public final float lonAccelMps2;
        public final float coolantTempC;

        public FastDriveData(float speedKmh, float rpm, String gear, float accelPedalPct,
                             float brakePedalPct, float steerAngleDeg, float lonAccelMps2,
                             float coolantTempC) {
            this.speedKmh = speedKmh;
            this.rpm = rpm;
            this.gear = gear == null ? "" : gear;
            this.accelPedalPct = accelPedalPct;
            this.brakePedalPct = brakePedalPct;
            this.steerAngleDeg = steerAngleDeg;
            this.lonAccelMps2 = lonAccelMps2;
            this.coolantTempC = coolantTempC;
        }
    }

    public static int crc16CcittFalse(byte[] data, int offset, int length) {
        int crc = 0xFFFF;
        for (int i = offset; i < offset + length; i++) {
            crc ^= (data[i] & 0xFF) << 8;
            for (int bit = 0; bit < 8; bit++) {
                if ((crc & 0x8000) != 0) {
                    crc = ((crc << 1) ^ 0x1021) & 0xFFFF;
                } else {
                    crc = (crc << 1) & 0xFFFF;
                }
            }
        }
        return crc & 0xFFFF;
    }

    public static byte[] encodeFrame(int msgType, int seq, long uptimeMs, int flags, byte[] payload) {
        int payloadLen = payload == null ? 0 : payload.length;
        if (payloadLen > MAX_MTU_PAYLOAD_LEN) {
            throw new IllegalArgumentException("payloadLen exceeds MTU limit: " + payloadLen);
        }
        byte[] out = new byte[HEADER_LEN + payloadLen + FOOTER_LEN];
        out[0] = MAGIC_0;
        out[1] = MAGIC_1;
        out[2] = (byte) (PROTOCOL_VERSION & 0xFF);
        out[3] = (byte) (msgType & 0xFF);
        putU16Le(out, 4, seq);
        putU32Le(out, 6, uptimeMs);
        out[10] = (byte) (flags & 0xFF);
        out[11] = (byte) (payloadLen & 0xFF);
        if (payloadLen > 0) {
            System.arraycopy(payload, 0, out, HEADER_LEN, payloadLen);
        }
        int crc = crc16CcittFalse(out, 0, HEADER_LEN + payloadLen);
        putU16Le(out, HEADER_LEN + payloadLen, crc);
        return out;
    }

    public static byte[] encodeHeartbeat(int seq, long uptimeMs, int flags) {
        return encodeFrame(MSG_HEARTBEAT, seq, uptimeMs, flags, null);
    }

    public static byte[] encodeFastDrive(int seq, long uptimeMs, int flags, FastDriveData d) {
        if (d == null) {
            throw new IllegalArgumentException("FastDriveData must not be null");
        }
        byte[] p = new byte[FAST_DRIVE_PAYLOAD_LEN];
        int speedRaw = (Float.isFinite(d.speedKmh) && d.speedKmh >= 0f && d.speedKmh <= 655.34f)
                ? Math.round(d.speedKmh * 100f) : UNAVAILABLE_U16;
        int rpmRaw = (Float.isFinite(d.rpm) && d.rpm >= 0f && d.rpm <= 65534f)
                ? Math.round(d.rpm) : UNAVAILABLE_U16;
        int gearCode = encodeGear(d.gear);
        int accelRaw = (Float.isFinite(d.accelPedalPct) && d.accelPedalPct >= 0f && d.accelPedalPct <= 100f)
                ? Math.round(d.accelPedalPct) : UNAVAILABLE_U8;
        int brakeRaw = (Float.isFinite(d.brakePedalPct) && d.brakePedalPct >= 0f && d.brakePedalPct <= 100f)
                ? Math.round(d.brakePedalPct) : UNAVAILABLE_U8;
        int steerRaw = (Float.isFinite(d.steerAngleDeg) && d.steerAngleDeg >= -3276.8f && d.steerAngleDeg <= 3276.6f)
                ? Math.round(d.steerAngleDeg * 10f) : UNAVAILABLE_I16;
        int lonRaw = (Float.isFinite(d.lonAccelMps2) && d.lonAccelMps2 >= -327.68f && d.lonAccelMps2 <= 327.66f)
                ? Math.round(d.lonAccelMps2 * 100f) : UNAVAILABLE_I16;
        int coolantRaw = (Float.isFinite(d.coolantTempC) && d.coolantTempC >= -40f && d.coolantTempC <= 214f)
                ? Math.round(d.coolantTempC + 40f) : UNAVAILABLE_U8;

        putU16Le(p, 0, speedRaw);
        putU16Le(p, 2, rpmRaw);
        p[4] = (byte) (gearCode & 0xFF);
        p[5] = (byte) (accelRaw & 0xFF);
        p[6] = (byte) (brakeRaw & 0xFF);
        putI16Le(p, 7, steerRaw);
        putI16Le(p, 9, lonRaw);
        p[11] = (byte) (coolantRaw & 0xFF);
        return encodeFrame(MSG_FAST_DRIVE, seq, uptimeMs, flags, p);
    }

    /**
     * Validates magic, version, length, and CRC-16/CCITT-FALSE. Returns {@code null} on any malformed frame.
     */
    public static DecodedFrame decodeFrame(byte[] raw) {
        if (raw == null || raw.length < MIN_FRAME_LEN) {
            return null;
        }
        if (raw[0] != MAGIC_0 || raw[1] != MAGIC_1) {
            return null;
        }
        int version = raw[2] & 0xFF;
        if (version != PROTOCOL_VERSION) {
            return null;
        }
        int msgType = raw[3] & 0xFF;
        int seq = getU16Le(raw, 4);
        long uptimeMs = getU32Le(raw, 6);
        int flags = raw[10] & 0xFF;
        int payloadLen = raw[11] & 0xFF;
        int expectedLen = HEADER_LEN + payloadLen + FOOTER_LEN;
        if (raw.length != expectedLen || payloadLen > MAX_MTU_PAYLOAD_LEN) {
            return null;
        }
        int expectedCrc = getU16Le(raw, HEADER_LEN + payloadLen);
        int actualCrc = crc16CcittFalse(raw, 0, HEADER_LEN + payloadLen);
        if (actualCrc != expectedCrc) {
            return null;
        }
        byte[] payload = new byte[payloadLen];
        if (payloadLen > 0) {
            System.arraycopy(raw, HEADER_LEN, payload, 0, payloadLen);
        }
        return new DecodedFrame(version, msgType, seq, uptimeMs, flags, payload);
    }

    /**
     * Decodes a raw frame directly into {@link SignalSample} instances stamped with {@code receiveElapsedMs}.
     * Unknown sentinel values ({@code 0xFF / 0xFFFF / 0x7FFF}) emit explicit {@code UNAVAILABLE} samples
     * so stale peer data cannot silently linger.
     */
    public static List<SignalSample> decodeToSamples(byte[] raw, SignalSource source, long receiveElapsedMs) {
        DecodedFrame frame = decodeFrame(raw);
        if (frame == null || source == null) {
            return Collections.emptyList();
        }
        if (frame.msgType != MSG_FAST_DRIVE || frame.payload.length != FAST_DRIVE_PAYLOAD_LEN) {
            return Collections.emptyList();
        }
        byte[] p = frame.payload;
        SignalSource.TrustLevel trust = frame.trustLevel();
        long seq = frame.seq & 0xFFFFL;
        List<SignalSample> out = new ArrayList<>(8);

        int speedRaw = getU16Le(p, 0);
        out.add(speedRaw == UNAVAILABLE_U16
                ? SignalSample.unavailable(SignalKey.SPEED_KMH, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.SPEED_KMH, speedRaw * 0.01f, source, trust, receiveElapsedMs, seq));

        int rpmRaw = getU16Le(p, 2);
        out.add(rpmRaw == UNAVAILABLE_U16
                ? SignalSample.unavailable(SignalKey.RPM, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.RPM, (float) rpmRaw, source, trust, receiveElapsedMs, seq));

        String gear = decodeGear(p[4] & 0xFF);
        out.add(gear.isEmpty()
                ? SignalSample.unavailable(SignalKey.GEAR, source, receiveElapsedMs)
                : SignalSample.ofString(SignalKey.GEAR, gear, source, trust, receiveElapsedMs, seq));

        int accelRaw = p[5] & 0xFF;
        out.add(accelRaw == UNAVAILABLE_U8
                ? SignalSample.unavailable(SignalKey.ACCELERATOR_PCT, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.ACCELERATOR_PCT, (float) accelRaw, source, trust, receiveElapsedMs, seq));

        int brakeRaw = p[6] & 0xFF;
        out.add(brakeRaw == UNAVAILABLE_U8
                ? SignalSample.unavailable(SignalKey.BRAKE_PCT, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.BRAKE_PCT, (float) brakeRaw, source, trust, receiveElapsedMs, seq));

        int steerRaw = getI16Le(p, 7);
        out.add(steerRaw == UNAVAILABLE_I16
                ? SignalSample.unavailable(SignalKey.STEERING_ANGLE, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.STEERING_ANGLE, steerRaw * 0.1f, source, trust, receiveElapsedMs, seq));

        int lonRaw = getI16Le(p, 9);
        out.add(lonRaw == UNAVAILABLE_I16
                ? SignalSample.unavailable(SignalKey.ACCEL_MPS2, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.ACCEL_MPS2, lonRaw * 0.01f, source, trust, receiveElapsedMs, seq));

        int coolantRaw = p[11] & 0xFF;
        out.add(coolantRaw == UNAVAILABLE_U8
                ? SignalSample.unavailable(SignalKey.COOLANT_TEMP_C, source, receiveElapsedMs)
                : SignalSample.ofFloat(SignalKey.COOLANT_TEMP_C, (float) (coolantRaw - 40), source, trust, receiveElapsedMs, seq));

        return out;
    }

    /** Returns true when {@code nextSeq} is strictly older than {@code prevSeq} in modulo-65536 space. */
    public static boolean isSeqStrictlyOlder(int prevSeq, int nextSeq) {
        int diff = (nextSeq - prevSeq) & 0xFFFF;
        return diff >= 0x8000;
    }

    private static int encodeGear(String gear) {
        if (gear == null || gear.trim().isEmpty()) return UNAVAILABLE_U8;
        String g = gear.trim().toUpperCase(java.util.Locale.ROOT);
        for (int i = 1; i < GEAR_CODES.length; i++) {
            if (GEAR_CODES[i].equals(g)) return i;
        }
        return UNAVAILABLE_U8;
    }

    private static String decodeGear(int code) {
        if (code <= 0 || code >= GEAR_CODES.length) return "";
        return GEAR_CODES[code];
    }

    private static void putU16Le(byte[] dst, int offset, int val) {
        dst[offset] = (byte) (val & 0xFF);
        dst[offset + 1] = (byte) ((val >>> 8) & 0xFF);
    }

    private static void putI16Le(byte[] dst, int offset, int val) {
        putU16Le(dst, offset, val & 0xFFFF);
    }

    private static void putU32Le(byte[] dst, int offset, long val) {
        dst[offset] = (byte) (val & 0xFFL);
        dst[offset + 1] = (byte) ((val >>> 8) & 0xFFL);
        dst[offset + 2] = (byte) ((val >>> 16) & 0xFFL);
        dst[offset + 3] = (byte) ((val >>> 24) & 0xFFL);
    }

    private static int getU16Le(byte[] src, int offset) {
        return (src[offset] & 0xFF) | ((src[offset + 1] & 0xFF) << 8);
    }

    private static int getI16Le(byte[] src, int offset) {
        return (short) getU16Le(src, offset);
    }

    private static long getU32Le(byte[] src, int offset) {
        return (src[offset] & 0xFFL)
                | ((src[offset + 1] & 0xFFL) << 8)
                | ((src[offset + 2] & 0xFFL) << 16)
                | ((src[offset + 3] & 0xFFL) << 24);
    }
}
