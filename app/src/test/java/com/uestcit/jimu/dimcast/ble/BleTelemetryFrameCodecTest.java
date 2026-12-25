package com.uestcit.jimu.dimcast.ble;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalQuality;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class BleTelemetryFrameCodecTest {

    private static Map<SignalKey, SignalSample> index(List<SignalSample> samples) {
        Map<SignalKey, SignalSample> map = new EnumMap<>(SignalKey.class);
        for (SignalSample s : samples) {
            map.put(s.key, s);
        }
        return map;
    }

    @Test
    public void fastDrive_roundTripsAndStampsLocalReceiveClock() {
        BleTelemetryFrameCodec.FastDriveData in = new BleTelemetryFrameCodec.FastDriveData(
                88.35f, 2450f, "D", 42f, 0f, -12.5f, 1.23f, 91f);
        byte[] frame = BleTelemetryFrameCodec.encodeFastDrive(
                1024, 999_999L, BleTelemetryFrameCodec.FLAG_AUTH_VALID | BleTelemetryFrameCodec.FLAG_PASSIVE_CAN, in);

        assertEquals(26, frame.length);
        BleTelemetryFrameCodec.DecodedFrame dec = BleTelemetryFrameCodec.decodeFrame(frame);
        assertNotNull(dec);
        assertEquals(BleTelemetryFrameCodec.MSG_FAST_DRIVE, dec.msgType);
        assertEquals(1024, dec.seq);
        assertEquals(999_999L, dec.uptimeMs);
        assertTrue(dec.isAuthValid());
        assertTrue(dec.isPassiveCan());
        assertFalse(dec.isSimTest());
        assertEquals(SignalSource.TrustLevel.BLE_AUTHENTICATED, dec.trustLevel());

        long androidElapsed = 54_321L;
        Map<SignalKey, SignalSample> m = index(
                BleTelemetryFrameCodec.decodeToSamples(frame, SignalSource.BLE_IPC, androidElapsed));
        assertEquals(8, m.size());
        assertEquals(88.35f, m.get(SignalKey.SPEED_KMH).floatVal, 0.01f);
        assertEquals(2450f, m.get(SignalKey.RPM).floatVal, 0.1f);
        assertEquals("D", m.get(SignalKey.GEAR).strVal);
        assertEquals(42f, m.get(SignalKey.ACCELERATOR_PCT).floatVal, 0.1f);
        assertEquals(0f, m.get(SignalKey.BRAKE_PCT).floatVal, 0.1f);
        assertEquals(-12.5f, m.get(SignalKey.STEERING_ANGLE).floatVal, 0.1f);
        assertEquals(1.23f, m.get(SignalKey.ACCEL_MPS2).floatVal, 0.01f);
        assertEquals(91f, m.get(SignalKey.COOLANT_TEMP_C).floatVal, 0.1f);
        for (SignalSample s : m.values()) {
            assertEquals(androidElapsed, s.timestampElapsedMs);
            assertEquals(SignalSource.TrustLevel.BLE_AUTHENTICATED, s.trust);
            assertEquals(1024L, s.seq);
        }
    }

    @Test
    public void unauthenticatedFrame_mapsToUnauthenticatedTrustAndUnavailableSentinels() {
        BleTelemetryFrameCodec.FastDriveData partial = new BleTelemetryFrameCodec.FastDriveData(
                Float.NaN, Float.NaN, "", Float.NaN, 15f, Float.NaN, Float.NaN, Float.NaN);
        byte[] frame = BleTelemetryFrameCodec.encodeFastDrive(7, 100L, 0, partial);
        Map<SignalKey, SignalSample> m = index(
                BleTelemetryFrameCodec.decodeToSamples(frame, SignalSource.BLE_GATT, 2_000L));

        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.SPEED_KMH).quality);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.RPM).quality);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.GEAR).quality);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.ACCELERATOR_PCT).quality);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.STEERING_ANGLE).quality);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.ACCEL_MPS2).quality);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.COOLANT_TEMP_C).quality);

        SignalSample brake = m.get(SignalKey.BRAKE_PCT);
        assertTrue(brake.isValid());
        assertEquals(15f, brake.floatVal, 0.1f);
        assertEquals(SignalSource.TrustLevel.BLE_UNAUTHENTICATED, brake.trust);
    }

    @Test
    public void heartbeat_andMalformedFrames_andSeqWrap() {
        byte[] hb = BleTelemetryFrameCodec.encodeHeartbeat(65535, 12_345L, BleTelemetryFrameCodec.FLAG_SIM_TEST);
        assertEquals(14, hb.length);
        BleTelemetryFrameCodec.DecodedFrame dec = BleTelemetryFrameCodec.decodeFrame(hb);
        assertNotNull(dec);
        assertEquals(BleTelemetryFrameCodec.MSG_HEARTBEAT, dec.msgType);
        assertEquals(65535, dec.seq);
        assertTrue(dec.isSimTest());
        assertEquals(0, dec.payload.length);

        // Bad CRC
        byte[] badCrc = hb.clone();
        badCrc[badCrc.length - 1] ^= 0x01;
        assertNull(BleTelemetryFrameCodec.decodeFrame(badCrc));

        // Bad magic
        byte[] badMagic = hb.clone();
        badMagic[0] = 0x00;
        assertNull(BleTelemetryFrameCodec.decodeFrame(badMagic));

        // Bad version
        byte[] badVer = hb.clone();
        badVer[2] = 0x02;
        assertNull(BleTelemetryFrameCodec.decodeFrame(badVer));

        // Truncated
        byte[] trunc = new byte[hb.length - 1];
        System.arraycopy(hb, 0, trunc, 0, trunc.length);
        assertNull(BleTelemetryFrameCodec.decodeFrame(trunc));

        // u16 seq wrap helpers
        assertFalse(BleTelemetryFrameCodec.isSeqStrictlyOlder(65535, 0));
        assertTrue(BleTelemetryFrameCodec.isSeqStrictlyOlder(0, 65535));
        assertTrue(BleTelemetryFrameCodec.isSeqStrictlyOlder(100, 99));
        assertFalse(BleTelemetryFrameCodec.isSeqStrictlyOlder(99, 100));
    }
}
