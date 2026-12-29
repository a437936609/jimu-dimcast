package com.uestcit.jimu.dimcast.mode;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class DimOverspeedEvaluatorTest {

    private static DimOverspeedEvaluator.Input baseInput(DimOverspeedEvaluator.AlertPolicy policy, long nowMs) {
        return new DimOverspeedEvaluator.Input(
                policy, nowMs, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 0, 0, 0, Float.NaN, false);
    }

    @Test
    public void previewOverridesOffPolicyAndAutoExpires() {
        DimOverspeedEvaluator.Input active = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.OFF, 10_000L, 15_000L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                false, 0, 0, 0, 0, Float.NaN, false);
        DimOverspeedEvaluator.Result r1 = DimOverspeedEvaluator.evaluate(active);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, r1.level);
        assertEquals(DimOverspeedEvaluator.SOURCE_PREVIEW, r1.source);
        assertTrue(r1.previewActive);
        assertEquals(15_000L, r1.expiresAtElapsedMs);

        DimOverspeedEvaluator.Input expired = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.OFF, 15_000L, 15_000L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 200, 120, 140, 145f, false);
        DimOverspeedEvaluator.Result r2 = DimOverspeedEvaluator.evaluate(expired);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, r2.level);
        assertFalse(r2.previewActive);
    }

    @Test
    public void native60074CameraAnyVsAmapStrictAndIntervalCamera() {
        // Mild camera overspeed (camType=1, e.g. 125 km/h at 120 camera): CAMERA_ANY=MILD, AMAP_STRICT=NONE
        DimOverspeedEvaluator.Input mildAny = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 20_000L, 0L,
                1, 0, 1, 0, 120, 0, 0, 19_000L,
                true, 0, 300, 120, 125, 130f, false);
        DimOverspeedEvaluator.Result rAny = DimOverspeedEvaluator.evaluate(mildAny);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, rAny.level);
        assertEquals(120, rAny.limitKmh);
        assertEquals(DimOverspeedEvaluator.SOURCE_AMAP_NATIVE, rAny.source);
        assertTrue(rAny.nativeFresh);

        DimOverspeedEvaluator.Input mildStrict = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.AMAP_STRICT, 20_000L, 0L,
                1, 0, 1, 0, 120, 0, 0, 19_000L,
                true, 0, 300, 120, 125, 130f, false);
        DimOverspeedEvaluator.Result rStrict = DimOverspeedEvaluator.evaluate(mildStrict);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, rStrict.level);
        assertEquals(DimOverspeedEvaluator.SOURCE_AMAP_NATIVE, rStrict.source);

        // Severe (>=20% -> camType=2, fullScreen=1) -> SEVERE under both policies
        DimOverspeedEvaluator.Input severeStrict = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.AMAP_STRICT, 20_000L, 0L,
                2, 0, 1, 1, 120, 0, 0, 19_500L,
                true, 0, 0, 0, 0, Float.NaN, false);
        DimOverspeedEvaluator.Result rSev = DimOverspeedEvaluator.evaluate(severeStrict);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, rSev.level);
        assertEquals(120, rSev.limitKmh);

        // Interval camera average overspeed applies the active policy rule (even with amapPresenting=false in THEME):
        // avg=108 vs limit=100 (+8%): CAMERA_ANY=SEVERE, CAMERA_OVER_9_PCT=NONE, AMAP_STRICT=NONE (even if fullScreen=1)
        DimOverspeedEvaluator.Input intervalAny = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 25_000L, 0L,
                0, 1, 0, 1, 0, 100, 108, 24_000L,
                false, 0, 0, 0, 0, Float.NaN, false);
        DimOverspeedEvaluator.Result rIntAny = DimOverspeedEvaluator.evaluate(intervalAny);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, rIntAny.level);
        assertEquals(100, rIntAny.limitKmh);
        assertEquals(DimOverspeedEvaluator.SOURCE_AMAP_NATIVE, rIntAny.source);

        DimOverspeedEvaluator.Input intervalStrictLow = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.AMAP_STRICT, 25_000L, 0L,
                0, 1, 0, 1, 0, 100, 108, 24_000L,
                false, 0, 0, 0, 0, Float.NaN, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(intervalStrictLow).level);

        // avg=120 vs limit=100 (+20%) triggers SEVERE under AMAP_STRICT
        DimOverspeedEvaluator.Input intervalStrictHigh = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.AMAP_STRICT, 25_000L, 0L,
                0, 1, 0, 1, 0, 100, 120, 24_000L,
                false, 0, 0, 0, 0, Float.NaN, false);
        DimOverspeedEvaluator.Result rIntHigh = DimOverspeedEvaluator.evaluate(intervalStrictHigh);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, rIntHigh.level);
        assertEquals(100, rIntHigh.limitKmh);

        // Road-only overspeed (no camera, road=1) does NOT trigger red flash
        DimOverspeedEvaluator.Input roadOnly = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 25_000L, 0L,
                0, 0, 1, 0, 0, 0, 0, 24_500L,
                true, 0, 0, 0, 0, Float.NaN, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(roadOnly).level);
    }

    @Test
    public void native60074ExplicitZeroSuppressesFallbackAndActiveExpiresAt8s() {
        // Explicit all-zero 60074 frame within 12s authority window suppresses noisy CAN speedometer fallback
        DimOverspeedEvaluator.Input clearNative = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 30_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 25_000L,
                true, 0, 200, 120, 0, 130f, false);
        DimOverspeedEvaluator.Result rClear = DimOverspeedEvaluator.evaluate(clearNative);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, rClear.level);
        assertEquals(DimOverspeedEvaluator.SOURCE_AMAP_NATIVE, rClear.source);

        // Active 60074 frame without heartbeat past 8000ms auto-clears (anti-sticky)
        DimOverspeedEvaluator.Input staleNative = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 40_000L, 0L,
                2, 0, 1, 1, 120, 0, 0, 31_000L, // age = 9000ms > 8000ms, still within 12000ms authority
                true, 0, 200, 120, 0, 130f, false);
        DimOverspeedEvaluator.Result rStale = DimOverspeedEvaluator.evaluate(staleNative);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, rStale.level);
        assertFalse(rStale.nativeFresh);
    }

    @Test
    public void fallback10001UsesGpsSpeedFirstAndAppliesCanOffsetHysteresis() {
        // GPS curSpeed = 123 vs 120 speed camera -> MILD
        DimOverspeedEvaluator.Input gpsMild = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 50_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 450, 120, 123, 128f, false);
        DimOverspeedEvaluator.Result r1 = DimOverspeedEvaluator.evaluate(gpsMild);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, r1.level);
        assertEquals(DimOverspeedEvaluator.SOURCE_FALLBACK_10001, r1.source);
        assertTrue(r1.fallbackActive);

        // GPS curSpeed = 144 (>= 120 * 1.2) -> SEVERE
        DimOverspeedEvaluator.Input gpsSev = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.AMAP_STRICT, 50_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 450, 120, 144, 150f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, DimOverspeedEvaluator.evaluate(gpsSev).level);

        // CAN-only fallback: 124 km/h on 120 camera does NOT trigger (within +5 km/h speedometer offset)
        DimOverspeedEvaluator.Input canWithinOffset = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 50_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 450, 120, 0, 124f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(canWithinOffset).level);

        // CAN-only fallback: 126 km/h triggers; 123 km/h holds while latched; 121 km/h releases
        DimOverspeedEvaluator.Input canEnter = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 50_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 450, 120, 0, 126f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(canEnter).level);

        DimOverspeedEvaluator.Input canHold = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 50_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 450, 120, 0, 123f, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(canHold).level);

        DimOverspeedEvaluator.Input canRelease = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 50_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 450, 120, 0, 121f, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(canRelease).level);
    }

    @Test
    public void fallback10001FiltersNonSpeedCamerasAndFarDistance() {
        // Red-light camera (type=2) or violation camera (type=3) should not trigger speed-camera flash
        DimOverspeedEvaluator.Input redLightCam = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 60_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 2, 200, 60, 80, 85f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(redLightCam).level);

        // Speed camera beyond 1000m is ignored
        DimOverspeedEvaluator.Input farCam = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 60_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 1200, 120, 140, 145f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(farCam).level);
    }

    @Test
    public void previewSupportsMildAndSevereLevels() {
        DimOverspeedEvaluator.Input mildPreview = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 10_000L, 15_000L,
                DimOverspeedEvaluator.LEVEL_MILD,
                0, 0, 0, 0, 0, 0, 0, 0L,
                false, 0, 0, 0, 0, Float.NaN, false, 5.0f);
        DimOverspeedEvaluator.Result r = DimOverspeedEvaluator.evaluate(mildPreview);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, r.level);
        assertTrue(r.previewActive);
        assertEquals(DimOverspeedEvaluator.SOURCE_PREVIEW, r.source);
    }

    @Test
    public void configurableCanOffsetAndDrivingSafetyGuardrail() {
        // Custom +10 km/h CAN speedometer offset: 129 km/h on 120 camera does NOT trigger; 131 km/h DOES trigger
        DimOverspeedEvaluator.Input belowCustom = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 70_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 0, 129f, false, 10.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(belowCustom).level);

        DimOverspeedEvaluator.Input aboveCustom = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 70_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 0, 131f, false, 10.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(aboveCustom).level);

        // Hold hysteresis at custom offset=10 -> holdOffset=7 -> 128 holds while latched, 126 releases
        DimOverspeedEvaluator.Input holdCustom = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 70_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 0, 128f, true, 10.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(holdCustom).level);

        DimOverspeedEvaluator.Input releaseCustom = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_ANY, 70_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 0, 126f, true, 10.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(releaseCustom).level);

        // Enum parsers & pulse speed normalization
        assertEquals(DimOverspeedEvaluator.ColorStyle.AMBER_RED,
                DimOverspeedEvaluator.ColorStyle.fromName("amber_red", DimOverspeedEvaluator.ColorStyle.CRIMSON));
        assertEquals(DimOverspeedEvaluator.ColorStyle.CRIMSON,
                DimOverspeedEvaluator.ColorStyle.fromName("bogus", DimOverspeedEvaluator.ColorStyle.CRIMSON));
        assertEquals(DimOverspeedEvaluator.EdgeScope.SIDES_ONLY,
                DimOverspeedEvaluator.EdgeScope.fromName("SIDES_ONLY", DimOverspeedEvaluator.EdgeScope.FULL_CURVE));
        assertEquals(0, DimOverspeedEvaluator.normalizePulseSpeedPct(0));
        assertEquals(0, DimOverspeedEvaluator.normalizePulseSpeedPct(-10));
        assertEquals(50, DimOverspeedEvaluator.normalizePulseSpeedPct(20));
        assertEquals(180, DimOverspeedEvaluator.normalizePulseSpeedPct(250));
        assertEquals(120, DimOverspeedEvaluator.normalizePulseSpeedPct(120));

        // Continuous preview safety guardrail
        assertFalse(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(0f, "P"));
        assertFalse(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(Float.NaN, ""));
        assertFalse(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(0.5f, "N"));
        assertTrue(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(5.0f, "P"));
        assertTrue(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(0f, "D"));
        assertTrue(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(0f, "R"));
        assertTrue(DimOverspeedEvaluator.isContinuousPreviewBlockedByDriving(0f, "3"));

        // Calibrated recommended cockpit defaults stay in sync with DimDataSnapshot.Builder
        com.uestcit.jimu.dimcast.data.DimDataSnapshot defSnap =
                com.uestcit.jimu.dimcast.data.DimDataSnapshot.builder().build();
        assertEquals(DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT,
                com.uestcit.jimu.dimcast.data.DimPreferences.DEFAULT_OVERSPEED_ALERT_POLICY);
        assertEquals("CAMERA_OVER_9_PCT", defSnap.overspeedAlertPolicy);
        assertEquals(115, DimOverspeedEvaluator.DEFAULT_OVERSPEED_INTENSITY_PCT);
        assertEquals(110, DimOverspeedEvaluator.DEFAULT_OVERSPEED_WIDTH_PCT);
        assertEquals(120, DimOverspeedEvaluator.DEFAULT_OVERSPEED_PULSE_SPEED_PCT);
        assertEquals(65, DimOverspeedEvaluator.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT);
        assertEquals(5, DimOverspeedEvaluator.DEFAULT_OVERSPEED_CAN_OFFSET_KMH);
        assertEquals(DimOverspeedEvaluator.DEFAULT_OVERSPEED_INTENSITY_PCT, defSnap.overspeedIntensityPct);
        assertEquals(DimOverspeedEvaluator.DEFAULT_OVERSPEED_WIDTH_PCT, defSnap.overspeedWidthPct);
        assertEquals(DimOverspeedEvaluator.DEFAULT_OVERSPEED_PULSE_SPEED_PCT, defSnap.overspeedPulseSpeedPct);
        assertEquals(DimOverspeedEvaluator.DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT, defSnap.overspeedNightIntensityPct);
        assertEquals(DimOverspeedEvaluator.DEFAULT_OVERSPEED_CAN_OFFSET_KMH, defSnap.overspeedCanOffsetKmh);
    }

    @Test
    public void over9PctPolicyAppliesToPointAndIntervalCamerasAndFallback() {
        // 1. Native 60074 point camera at limit=120 (9% = 130.8 -> 130 quiet, 131 mild, 144 severe)
        DimOverspeedEvaluator.Input cam130 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                1, 0, 1, 0, 120, 0, 0, 79_000L,
                true, 0, 300, 120, 130, 135f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(cam130).level);

        DimOverspeedEvaluator.Input cam131 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                1, 0, 1, 0, 120, 0, 0, 79_000L,
                true, 0, 300, 120, 131, 136f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(cam131).level);

        // Exact boundary 100 km/h * 1.09 = 109 (no IEEE-754 float rounding miss!)
        DimOverspeedEvaluator.Input cam108 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                1, 0, 1, 0, 100, 0, 0, 79_000L,
                true, 0, 300, 100, 108, 113f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(cam108).level);

        DimOverspeedEvaluator.Input cam109 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                1, 0, 1, 0, 100, 0, 0, 79_000L,
                true, 0, 300, 100, 109, 114f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(cam109).level);

        // Native camType=2 (>=20%) always SEVERE
        DimOverspeedEvaluator.Input camSevere = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                2, 0, 1, 1, 120, 0, 0, 79_000L,
                true, 0, 300, 120, 144, 149f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, DimOverspeedEvaluator.evaluate(camSevere).level);

        // 2. Native 60074 interval camera applies the exact same >=9% / >=20% rule (fullScreen=1 does not bypass!)
        DimOverspeedEvaluator.Input iv130 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                0, 1, 0, 1, 0, 120, 130, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(iv130).level);

        DimOverspeedEvaluator.Input iv131 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                0, 1, 0, 1, 0, 120, 131, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(iv131).level);

        DimOverspeedEvaluator.Input iv144 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                0, 1, 0, 1, 0, 120, 144, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, DimOverspeedEvaluator.evaluate(iv144).level);

        // Native 60074 boundary hysteresis: latched at 131 holds down to 129 (+7.5%), releases at 128 (+6.7%)
        DimOverspeedEvaluator.Input camHold129 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                1, 0, 1, 0, 120, 0, 0, 79_000L,
                true, 0, 300, 120, 129, 134f, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(camHold129).level);

        DimOverspeedEvaluator.Input camRel128 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 80_000L, 0L,
                1, 0, 1, 0, 120, 0, 0, 79_000L,
                true, 0, 300, 120, 128, 133f, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(camRel128).level);

        // Native 60074 interval camera boundary hysteresis: latched holds at 129, releases at 128
        DimOverspeedEvaluator.Input ivHold129 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                0, 1, 0, 1, 0, 120, 129, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(ivHold129).level);

        DimOverspeedEvaluator.Input ivRel128 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                0, 1, 0, 1, 0, 120, 128, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(ivRel128).level);

        // Per-level hysteresis isolation: L1 latch at 142 km/h (+18.3%) must NOT prematurely escalate to L2;
        // whereas L2 latch holds L2 at 142 km/h and steps down to L1 at 141 km/h (+17.5%)
        DimOverspeedEvaluator.Input l1At142 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 1, 0, 1, 0, 120, 142, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, true, DimOverspeedEvaluator.LEVEL_MILD, 5.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(l1At142).level);

        DimOverspeedEvaluator.Input l2Hold142 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 1, 0, 1, 0, 120, 142, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, true, DimOverspeedEvaluator.LEVEL_SEVERE, 5.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_SEVERE, DimOverspeedEvaluator.evaluate(l2Hold142).level);

        DimOverspeedEvaluator.Input l2Drop141 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 85_000L, 0L,
                DimOverspeedEvaluator.LEVEL_SEVERE,
                0, 1, 0, 1, 0, 120, 141, 84_000L,
                true, 0, 0, 0, 0, Float.NaN, true, DimOverspeedEvaluator.LEVEL_SEVERE, 5.0f);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(l2Drop141).level);

        // 3. Fallback 10001 with >=9% enter (131) / >=7% hold (129) / release (128) on limit=120
        DimOverspeedEvaluator.Input fb130 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 90_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 130, 135f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(fb130).level);

        DimOverspeedEvaluator.Input fb131 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 90_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 131, 136f, false);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(fb131).level);

        DimOverspeedEvaluator.Input fbHold129 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 90_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 129, 134f, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_MILD, DimOverspeedEvaluator.evaluate(fbHold129).level);

        DimOverspeedEvaluator.Input fbRel128 = new DimOverspeedEvaluator.Input(
                DimOverspeedEvaluator.AlertPolicy.CAMERA_OVER_9_PCT, 90_000L, 0L,
                0, 0, 0, 0, 0, 0, 0, 0L,
                true, 0, 400, 120, 128, 133f, true);
        assertEquals(DimOverspeedEvaluator.LEVEL_NONE, DimOverspeedEvaluator.evaluate(fbRel128).level);
    }
}
