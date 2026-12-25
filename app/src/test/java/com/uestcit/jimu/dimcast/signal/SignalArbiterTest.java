package com.uestcit.jimu.dimcast.signal;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import com.uestcit.jimu.dimcast.bridge.providers.DerivedSignalProvider;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.Test;

public class SignalArbiterTest {

    @Test
    public void prioritySelection_andTtlFallback() {
        AtomicLong clock = new AtomicLong(1_000L);
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);

        // SPEED_KMH priority: ADAPT_API > VHAL > BLE_IPC > BLE_GATT
        arbiter.submit(SignalSample.ofFloat(SignalKey.SPEED_KMH, 40f, SignalSource.VHAL, 1_000L));
        arbiter.submit(SignalSample.ofFloat(SignalKey.SPEED_KMH, 42f, SignalSource.ADAPT_API, 1_000L));
        SignalSample best = arbiter.resolve(SignalKey.SPEED_KMH);
        assertTrue(best.isValid());
        assertEquals(SignalSource.ADAPT_API, best.source);
        assertEquals(42f, best.floatVal, 0.001f);

        // Advance so ADAPT_API expires (> 3500ms) while VHAL is freshly updated
        clock.set(5_000L);
        arbiter.submit(SignalSample.ofFloat(SignalKey.SPEED_KMH, 45f, SignalSource.VHAL, 4_800L));
        SignalSample fallback = arbiter.resolve(SignalKey.SPEED_KMH);
        assertTrue(fallback.isValid());
        assertEquals(SignalSource.VHAL, fallback.source);
        assertEquals(45f, fallback.floatVal, 0.001f);

        // Both expired -> STALE
        clock.set(10_000L);
        SignalSample stale = arbiter.resolve(SignalKey.SPEED_KMH);
        assertEquals(SignalQuality.STALE, stale.quality);
        assertFalse(stale.isValid());
    }

    @Test
    public void invalidateSource_failsClosedAndFallsBackImmediately() {
        AtomicLong clock = new AtomicLong(2_000L);
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);

        // RPM prefers BLE_IPC over ADAPT_API
        arbiter.submit(SignalSample.ofFloat(SignalKey.RPM, 900f, SignalSource.ADAPT_API, 2_000L));
        arbiter.submit(SignalSample.ofFloat(SignalKey.RPM, 2400f, SignalSource.BLE_IPC, 2_000L));
        arbiter.submit(SignalSample.ofFloat(SignalKey.STEERING_ANGLE, 15f, SignalSource.BLE_IPC, 2_000L));

        assertEquals(SignalSource.BLE_IPC, arbiter.resolve(SignalKey.RPM).source);
        assertEquals(2400f, arbiter.resolve(SignalKey.RPM).floatVal, 0.001f);

        int removed = arbiter.invalidateSource(SignalSource.BLE_IPC);
        assertEquals(2, removed);

        SignalSample rpmAfter = arbiter.resolve(SignalKey.RPM);
        assertTrue(rpmAfter.isValid());
        assertEquals(SignalSource.ADAPT_API, rpmAfter.source);
        assertEquals(900f, rpmAfter.floatVal, 0.001f);

        SignalSample steerAfter = arbiter.resolve(SignalKey.STEERING_ANGLE);
        assertEquals(SignalQuality.UNAVAILABLE, steerAfter.quality);
        assertFalse(steerAfter.isValid());
    }

    @Test
    public void sanityRejectsOutOfRangeValues() {
        AtomicLong clock = new AtomicLong(1_000L);
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);

        SignalSample bad = SignalSample.ofFloat(SignalKey.SPEED_KMH, 999f, SignalSource.ADAPT_API, 1_000L);
        assertEquals(SignalQuality.SANITY_REJECTED, bad.quality);
        assertFalse(bad.isValid());

        SignalSample nan = SignalSample.ofFloat(SignalKey.SPEED_KMH, Float.NaN, SignalSource.ADAPT_API, 1_000L);
        assertEquals(SignalQuality.SANITY_REJECTED, nan.quality);

        arbiter.submit(bad);
        arbiter.submit(SignalSample.ofFloat(SignalKey.SPEED_KMH, 30f, SignalSource.VHAL, 1_000L));
        SignalSample resolved = arbiter.resolve(SignalKey.SPEED_KMH);
        assertTrue(resolved.isValid());
        assertEquals(SignalSource.VHAL, resolved.source);
        assertEquals(30f, resolved.floatVal, 0.001f);
    }

    @Test
    public void sequencedBleStream_dropsOlderAndHandlesU16Wrap() {
        AtomicLong clock = new AtomicLong(1_000L);
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);

        assertTrue(arbiter.submit(SignalSample.ofFloat(
                SignalKey.RPM, 1000f, SignalSource.BLE_IPC, SignalSource.TrustLevel.BLE_UNAUTHENTICATED, 1_000L, 65_534L)));
        assertTrue(arbiter.submit(SignalSample.ofFloat(
                SignalKey.RPM, 1200f, SignalSource.BLE_IPC, SignalSource.TrustLevel.BLE_UNAUTHENTICATED, 1_010L, 65_535L)));
        // Wrap forward: 65535 -> 1
        assertTrue(arbiter.submit(SignalSample.ofFloat(
                SignalKey.RPM, 1500f, SignalSource.BLE_IPC, SignalSource.TrustLevel.BLE_UNAUTHENTICATED, 1_020L, 1L)));
        // Strictly older wrapped packet: 65535 relative to 1 must be dropped
        assertFalse(arbiter.submit(SignalSample.ofFloat(
                SignalKey.RPM, 1100f, SignalSource.BLE_IPC, SignalSource.TrustLevel.BLE_UNAUTHENTICATED, 1_030L, 65_535L)));
        assertEquals(1500f, arbiter.resolve(SignalKey.RPM, 1_030L).floatVal, 0.001f);

        // Strictly older linear packet: 99 relative to 100 must be dropped
        assertTrue(arbiter.submit(SignalSample.ofFloat(
                SignalKey.RPM, 2000f, SignalSource.BLE_IPC, SignalSource.TrustLevel.BLE_UNAUTHENTICATED, 1_040L, 100L)));
        assertFalse(arbiter.submit(SignalSample.ofFloat(
                SignalKey.RPM, 1800f, SignalSource.BLE_IPC, SignalSource.TrustLevel.BLE_UNAUTHENTICATED, 1_050L, 99L)));
        assertEquals(2000f, arbiter.resolve(SignalKey.RPM, 1_050L).floatVal, 0.001f);
    }

    @Test
    public void derivedSignalProvider_computesAqiLevelsAndRangeFallbacks() {
        AtomicLong clock = new AtomicLong(5_000L);
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);

        arbiter.submitBatch(Arrays.asList(
                SignalSample.ofFloat(SignalKey.AQI_INDOOR, 25f, SignalSource.ADAPT_API, 5_000L),
                SignalSample.ofFloat(SignalKey.AQI_AMBIENT, 350f, SignalSource.WEATHER_CLOUD, 5_000L),
                SignalSample.ofFloat(SignalKey.RANGE_KM, 420f, SignalSource.ADAPT_API, 5_000L)
        ));
        DerivedSignalProvider.recompute(arbiter, 5_000L);

        assertEquals(1, arbiter.resolve(SignalKey.AQI_INDOOR_LEVEL, 5_000L).intVal);
        assertEquals(SignalSource.DERIVED, arbiter.resolve(SignalKey.AQI_INDOOR_LEVEL, 5_000L).source);
        assertEquals(6, arbiter.resolve(SignalKey.AQI_AMBIENT_LEVEL, 5_000L).intVal);
        assertEquals(420f, arbiter.resolve(SignalKey.RANGE_FUEL_KM, 5_000L).floatVal, 0.001f);
        assertEquals(SignalSource.DERIVED, arbiter.resolve(SignalKey.RANGE_FUEL_KM, 5_000L).source);

        // When total range is absent and split ranges exist, derive their sum.
        SignalArbiter phevArbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);
        phevArbiter.submitBatch(Arrays.asList(
                SignalSample.ofFloat(SignalKey.RANGE_FUEL_KM, 380f, SignalSource.VHAL, 5_000L),
                SignalSample.ofFloat(SignalKey.RANGE_EV_KM, 72f, SignalSource.VHAL, 5_000L)
        ));
        DerivedSignalProvider.recompute(phevArbiter, 5_000L);
        SignalSample total = phevArbiter.resolve(SignalKey.RANGE_KM, 5_000L);
        assertTrue(total.isValid());
        assertEquals(SignalSource.DERIVED, total.source);
        assertEquals(452f, total.floatVal, 0.001f);
    }

    @Test
    public void concurrentSubmitAndSnapshot_remainsConsistent() throws Exception {
        AtomicLong clock = new AtomicLong(10_000L);
        SignalArbiter arbiter = new SignalArbiter(
                VehicleSignalProfile.forProfile(VehicleProfile.unknown()), clock::get);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch done = new CountDownLatch(4);
        AtomicInteger errors = new AtomicInteger(0);
        for (int t = 0; t < 4; t++) {
            final int id = t;
            pool.execute(() -> {
                try {
                    for (int i = 0; i < 200; i++) {
                        long ts = 10_000L + i;
                        SignalSource src = (id % 2 == 0) ? SignalSource.ADAPT_API : SignalSource.VHAL;
                        arbiter.submit(SignalSample.ofFloat(SignalKey.SPEED_KMH, (i % 120), src, ts));
                        arbiter.snapshotAll(ts);
                    }
                } catch (Throwable ex) {
                    errors.incrementAndGet();
                } finally {
                    done.countDown();
                }
            });
        }
        assertTrue(done.await(5, TimeUnit.SECONDS));
        pool.shutdownNow();
        assertEquals(0, errors.get());
        assertTrue(arbiter.resolve(SignalKey.SPEED_KMH, 10_200L).isValid());
    }
}
