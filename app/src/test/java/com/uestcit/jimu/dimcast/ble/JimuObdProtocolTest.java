package com.uestcit.jimu.dimcast.ble;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.signal.SignalArbiter;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalQuality;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import com.uestcit.jimu.dimcast.signal.VehicleProfile;
import com.uestcit.jimu.dimcast.signal.VehicleSignalProfile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class JimuObdProtocolTest {

    private static Map<SignalKey, SignalSample> index(List<SignalSample> samples) {
        Map<SignalKey, SignalSample> map = new EnumMap<>(SignalKey.class);
        for (SignalSample s : samples) {
            map.put(s.key, s);
        }
        return map;
    }

    @Test
    public void macDerivedCredentials_prefersBroadcastNameOverBtMac() {
        // Real device JimuOBD-B8B4 (0xB8B4 = 47284) -> unified 8-digit numeric "75347284"
        assertEquals("b8b4", JimuObdProtocol.deriveMacSuffix4("JimuOBD-B8B4", "1C:29:04:2B:B8:B6"));
        assertEquals("75347284", JimuObdProtocol.deriveDefaultPass("JimuOBD-B8B4", "1C:29:04:2B:B8:B6"));
        assertEquals("75347284", JimuObdProtocol.deriveDefaultPin("JimuOBD-B8B4", "1C:29:04:2B:B8:B6"));
        assertEquals("75347284", JimuObdProtocol.deriveDefaultApPass("JimuOBD-B8B4", "1C:29:04:2B:B8:B6"));

        // Fallback to MAC suffix when SSID was customized (0xB8B6 = 47286 -> 75347286)
        assertEquals("75347286", JimuObdProtocol.deriveDefaultPin("MyCustomObd", "1C:29:04:2B:B8:B6"));
        assertEquals("75347286", JimuObdProtocol.deriveDefaultApPass("MyCustomObd", "1C:29:04:2B:B8:B6"));

        // Zero-padding check for small tail values (0x000F = 15 -> 75300015)
        assertEquals("75300015", JimuObdProtocol.deriveDefaultPass("JimuOBD-000F", ""));

        // Fallback constants when neither is valid
        assertEquals(JimuObdProtocol.FALLBACK_PIN, JimuObdProtocol.deriveDefaultPin("NoHex", ""));
        assertEquals(JimuObdProtocol.FALLBACK_AP_PASS, JimuObdProtocol.deriveDefaultApPass("", null));

        // MAC normalization & validation
        assertEquals("1C:29:04:2B:B8:B6", JimuObdProtocol.normalizeMac("1c-29-04-2b-b8-b6"));
        assertTrue(JimuObdProtocol.isValidMac("1C:29:04:2B:B8:B6"));
        assertFalse(JimuObdProtocol.isValidMac("invalid"));
    }

    @Test
    public void statusAndWifiJson_parseV110Payloads() {
        String sysJson = "{\"ver\":\"1.1.0\",\"slot\":\"app1\",\"auth\":true,\"rescue\":false,"
                + "\"canMode\":\"LISTEN_ONLY\",\"rx\":12345,\"tx\":3,\"sniff\":false,\"rssiDet\":true,"
                + "\"tele\":true,\"wrCfg\":false,\"wrLock\":false,\"cap\":true,\"rssi\":-58,\"rst\":\"POWERON\"}";
        JimuObdProtocol.SysStatus st = JimuObdProtocol.SysStatus.fromJson(sysJson);
        assertNotNull(st);
        assertEquals("1.1.0", st.version);
        assertEquals("app1", st.slot);
        assertTrue(st.authenticated);
        assertFalse(st.rescueMode);
        assertEquals("LISTEN_ONLY", st.canMode);
        assertEquals(12345L, st.rxTotal);
        assertEquals(3L, st.txTotal);
        assertTrue(st.telemetryActive);
        assertTrue(st.capturing);
        assertEquals(-58, st.rssi);
        assertEquals("POWERON", st.resetReason);

        String wifiJson = "{\"mode\":\"AP\",\"ssid\":\"JimuOBD-B8B5\",\"ip\":\"192.168.4.1\","
                + "\"apIp\":\"192.168.4.1\",\"staIp\":\"\",\"staConnected\":false,"
                + "\"apAuthMode\":\"WPA2_PSK\",\"captivePortal\":false,\"clients\":1,\"ttl\":840}";
        JimuObdProtocol.WifiStatus ws = JimuObdProtocol.WifiStatus.fromJson(wifiJson);
        assertNotNull(ws);
        assertTrue(ws.ok);
        assertTrue(ws.isActive());
        assertEquals("AP", ws.mode);
        assertEquals("JimuOBD-B8B5", ws.ssid);
        assertEquals("192.168.4.1", ws.ip);
        assertEquals("WPA2_PSK", ws.apAuthMode);
        assertFalse(ws.captivePortal);
        assertEquals(1, ws.clients);
        assertEquals(840, ws.ttlSec);
    }

    @Test
    public void canRxBatch_decodesStandardAndExtendedFrames() {
        byte[] pkt = new byte[2 + 2 * 17];
        pkt[0] = (byte) 0xCA;
        pkt[1] = 2;
        ByteBuffer bb = ByteBuffer.wrap(pkt).order(ByteOrder.LITTLE_ENDIAN);
        // Frame 0: RX standard 0x7E8 DLC=4
        bb.putInt(2, 1000);
        bb.putInt(6, 0x7E8);
        pkt[10] = 0x04;
        pkt[11] = 0x04; pkt[12] = 0x41; pkt[13] = 0x0C; pkt[14] = 0x1A;
        // Frame 1: TX extended 0x18DAF110 DLC=2
        bb.putInt(19, 1020);
        bb.putInt(23, 0x18DAF110);
        pkt[27] = (byte) (0x40 | 0x10 | 0x02);
        pkt[28] = (byte) 0xAA; pkt[29] = (byte) 0x55;

        List<JimuObdProtocol.CanFrame> frames = JimuObdProtocol.decodeCanRxBatch(pkt);
        assertEquals(2, frames.size());
        assertFalse(frames.get(0).tx);
        assertFalse(frames.get(0).extended);
        assertEquals(0x7E8L, frames.get(0).id);
        assertEquals(4, frames.get(0).dlc);
        assertTrue(frames.get(0).formatLine().contains("RX [1000ms] 0x7E8 (4) 04 41 0C 1A"));

        assertTrue(frames.get(1).tx);
        assertTrue(frames.get(1).extended);
        assertEquals(0x18DAF110L, frames.get(1).id);
        assertTrue(frames.get(1).formatLine().contains("TX [1020ms] 0x18DAF110 (2) AA 55"));
    }

    @Test
    public void telemetryJson_feedsArbiterAndFailsClosedOnDisconnect() {
        String json = "{\"validMask\":109,\"ts\":5500,\"rpm\":2150.5,\"speed\":null,"
                + "\"coolant\":89.0,\"throttle\":24.5,\"intake\":null,\"oilTemp\":96.5,\"voltage\":14.12}";
        long now = 10_000L;
        JimuObdProtocol.TelemetryDecodeResult res = JimuObdProtocol.decodeTelemetry(
                json.getBytes(StandardCharsets.UTF_8), true, now);
        assertNotNull(res);
        assertEquals(2150.5f, res.reading.rpm, 0.1f);
        assertTrue(Float.isNaN(res.reading.speedKmh));
        assertEquals(89.0f, res.reading.coolantC, 0.1f);
        assertEquals(24.5f, res.reading.throttlePct, 0.1f);
        assertEquals(96.5f, res.reading.oilTempC, 0.1f);
        assertEquals(14.12f, res.reading.voltageV, 0.01f);

        Map<SignalKey, SignalSample> m = index(res.samples);
        assertEquals(SignalSource.TrustLevel.BLE_AUTHENTICATED, m.get(SignalKey.RPM).trust);
        assertEquals(SignalQuality.UNAVAILABLE, m.get(SignalKey.SPEED_KMH).quality);

        // Verify SignalArbiter resolves BLE_GATT RPM & Coolant and clears immediately on disconnect
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), () -> now);
        arbiter.submitBatch(res.samples);
        SignalSample resolvedRpm = arbiter.resolve(SignalKey.RPM, now);
        assertTrue(resolvedRpm.isValid());
        assertEquals(SignalSource.BLE_GATT, resolvedRpm.source);
        assertEquals(2150.5f, resolvedRpm.floatVal, 0.1f);

        assertEquals(6, arbiter.invalidateSource(SignalSource.BLE_GATT));
        assertFalse(arbiter.resolve(SignalKey.RPM, now).isValid());
    }

    @Test
    public void telemetryBinaryJm_delegatesToBleTelemetryFrameCodec() {
        BleTelemetryFrameCodec.FastDriveData fd = new BleTelemetryFrameCodec.FastDriveData(
                66.5f, 1800f, "D", 18f, 0f, 5.5f, 0.4f, 88f);
        byte[] frame = BleTelemetryFrameCodec.encodeFastDrive(
                12, 4321L, BleTelemetryFrameCodec.FLAG_AUTH_VALID, fd);
        JimuObdProtocol.TelemetryDecodeResult res = JimuObdProtocol.decodeTelemetry(frame, true, 9000L);
        assertNotNull(res);
        assertEquals(1800f, res.reading.rpm, 0.1f);
        assertEquals(66.5f, res.reading.speedKmh, 0.05f);
        assertEquals("D", res.reading.gear);
        assertEquals(8, res.samples.size());
    }

    @Test
    public void otaPackage_parsesJotaAndRawBinAndFramesPackets() {
        byte[] payload = new byte[]{0x78, (byte) 0x9C, 0x01, 0x02, 0x03, 0x04};
        byte[] jota = new byte[48 + payload.length];
        jota[0] = 'J'; jota[1] = 'O'; jota[2] = 'T'; jota[3] = '1';
        ByteBuffer hdr = ByteBuffer.wrap(jota, 0, 16).order(ByteOrder.LITTLE_ENDIAN);
        hdr.putInt(4, 1);            // ZLIB flag
        hdr.putInt(8, 1024);         // rawSize
        hdr.putInt(12, payload.length);
        for (int i = 0; i < 32; i++) jota[16 + i] = (byte) i;
        System.arraycopy(payload, 0, jota, 48, payload.length);

        JimuObdProtocol.OtaPackage pkg = JimuObdProtocol.OtaPackage.parse(jota);
        assertEquals("ZLIB", pkg.mode);
        assertEquals(1024, pkg.rawSize);
        assertEquals(payload.length, pkg.payload.length);
        assertEquals(64, pkg.rawSha256.length());

        // Raw ESP32 .bin starting with 0xE9
        byte[] rawBin = new byte[64];
        rawBin[0] = (byte) 0xE9;
        JimuObdProtocol.OtaPackage rawPkg = JimuObdProtocol.OtaPackage.parse(rawBin);
        assertEquals("RAW", rawPkg.mode);
        assertEquals(64, rawPkg.rawSize);
        assertEquals(JimuObdProtocol.sha256Hex(rawBin), rawPkg.rawSha256);

        // Framed OTA v2 packet header
        byte[] framed = JimuObdProtocol.buildOtaV2Packet(0x0102, 0x0304, payload, 1, 3);
        assertEquals(7, framed.length);
        assertEquals(0x02, framed[0] & 0xFF);
        assertEquals(0x01, framed[1] & 0xFF);
        assertEquals(0x04, framed[2] & 0xFF);
        assertEquals(0x03, framed[3] & 0xFF);
        assertEquals((byte) 0x9C, framed[4]);
        assertEquals(8, JimuObdProtocol.crc32Hex(payload, 0, payload.length).length());
    }

    @Test(expected = IllegalArgumentException.class)
    public void otaPackage_rejectsInvalidHeader() {
        JimuObdProtocol.OtaPackage.parse(new byte[64]);
    }

    @Test
    public void decodeTelemetry_ignoresMalformedPayload() {
        assertNull(JimuObdProtocol.decodeTelemetry(new byte[]{0x00, 0x01}, false, 100L));
        assertNull(JimuObdProtocol.decodeTelemetry("not-json".getBytes(StandardCharsets.UTF_8), false, 100L));
    }
}
