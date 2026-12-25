package com.uestcit.jimu.dimcast.display;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DimOverlayCoalesceTest {

    @Test
    public void computeCoalesceDelayMs_handlesBoundaries() {
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(0L, 1_000L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 900L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_050L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_200L, 50L));
        assertEquals(0L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_010L, 0L));
        assertEquals(50L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_000L, 50L));
        assertEquals(30L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_020L, 50L));
        assertEquals(1L, DimOverlayHost.computeCoalesceDelayMs(1_000L, 1_049L, 50L));
    }

    @Test
    public void simulated50HzBurst_capsRendersAt20Fps() {
        long lastRenderMs = 0L;
        long pendingUntilMs = 0L;
        int renders = 0;

        // 1 second of 50Hz (every 20ms) requests
        for (long now = 1_000L; now < 2_000L; now += 20L) {
            if (pendingUntilMs > 0L && now >= pendingUntilMs) {
                renders++;
                lastRenderMs = pendingUntilMs;
                pendingUntilMs = 0L;
            }
            if (pendingUntilMs == 0L) {
                long delay = DimOverlayHost.computeCoalesceDelayMs(lastRenderMs, now, 50L);
                if (delay == 0L) {
                    renders++;
                    lastRenderMs = now;
                } else {
                    pendingUntilMs = now + delay;
                }
            }
        }
        assertTrue("expected <= 20 renders/sec, got " + renders, renders <= 20);
        assertTrue("expected responsive >= 15 renders/sec, got " + renders, renders >= 15);
    }
}
