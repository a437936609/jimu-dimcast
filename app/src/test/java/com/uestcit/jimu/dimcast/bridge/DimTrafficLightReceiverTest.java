package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DimTrafficLightReceiverTest {
    @Test
    public void parseLightsDataJsonPreservesOrderAndClampsMax4() {
        String json = "["
                + "{\"trafficLightStatus\":0,\"dir\":1,\"redLightCountDownSeconds\":25,\"greenLightLastSecond\":-1,\"waitRound\":1},"
                + "{\"trafficLightStatus\":1,\"dir\":2,\"redLightCountDownSeconds\":-1,\"greenLightLastSecond\":12,\"waitRound\":0},"
                + "{\"trafficLightStatus\":2,\"dir\":4,\"redLightCountDownSeconds\":-1,\"greenLightLastSecond\":8,\"waitRound\":0},"
                + "{\"trafficLightStatus\":0,\"dir\":99,\"redLightCountDownSeconds\":40,\"greenLightLastSecond\":-1,\"waitRound\":-3},"
                + "{\"trafficLightStatus\":1,\"dir\":3,\"redLightCountDownSeconds\":-1,\"greenLightLastSecond\":5,\"waitRound\":0}"
                + "]";
        DimTrafficLightReceiver.ParsedPayload p = DimTrafficLightReceiver.parseLightsDataJson(json);
        assertFalse(p.clear);
        assertEquals(4, p.lights.size());
        assertEquals(0, p.lights.get(0).status);
        assertEquals(1, p.lights.get(0).dir);
        assertEquals(25, p.lights.get(0).displaySeconds());
        assertEquals(1, p.lights.get(0).waitRound);
        assertEquals(1, p.lights.get(1).status);
        assertEquals(2, p.lights.get(1).dir);
        assertEquals(12, p.lights.get(1).displaySeconds());
        assertEquals(2, p.lights.get(2).status);
        assertEquals(4, p.lights.get(2).dir);
        assertEquals(8, p.lights.get(2).displaySeconds());
        assertEquals(0, p.lights.get(3).dir);
        assertEquals(0, p.lights.get(3).waitRound);
    }

    @Test
    public void parseLightsDataJsonRejectsInvalidStatusesAndMalformedJson() {
        String rawInvalid = "[{\"trafficLightStatus\":4,\"dir\":2,\"redLightCountDownSeconds\":10},"
                + "{\"trafficLightStatus\":-1,\"dir\":0,\"redLightCountDownSeconds\":0}]";
        DimTrafficLightReceiver.ParsedPayload p1 = DimTrafficLightReceiver.parseLightsDataJson(rawInvalid);
        assertTrue(p1.clear);
        assertTrue(p1.lights.isEmpty());
        assertEquals("", p1.normalizedJson);

        DimTrafficLightReceiver.ParsedPayload p2 = DimTrafficLightReceiver.parseLightsDataJson("{bad json");
        assertTrue(p2.clear);
        assertTrue(p2.lights.isEmpty());
    }

    @Test
    public void parseOverspeedValuesClampsAndNormalizesFields() {
        DimTrafficLightReceiver.OverspeedPayload p1 = DimTrafficLightReceiver.parseOverspeedValues(
                2, 1, 0, 1, 120, 100, 128);
        assertEquals(2, p1.cameraOverSpeedType);
        assertEquals(1, p1.intervalOverSpeed);
        assertEquals(0, p1.roadOverSpeed);
        assertEquals(1, p1.fullScreenOverSpeed);
        assertEquals(120, p1.limitCameraSpeed);
        assertEquals(100, p1.intervalCameraSpeed);
        assertEquals(128, p1.avgSpeed);

        DimTrafficLightReceiver.OverspeedPayload p2 = DimTrafficLightReceiver.parseOverspeedValues(
                99, -3, 5, 0, -10, 999, 999);
        assertEquals(2, p2.cameraOverSpeedType);
        assertEquals(1, p2.intervalOverSpeed);
        assertEquals(1, p2.roadOverSpeed);
        assertEquals(0, p2.fullScreenOverSpeed);
        assertEquals(0, p2.limitCameraSpeed);
        assertEquals(255, p2.intervalCameraSpeed);
        assertEquals(400, p2.avgSpeed);
    }
}
