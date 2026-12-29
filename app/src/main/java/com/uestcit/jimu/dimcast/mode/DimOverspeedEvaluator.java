package com.uestcit.jimu.dimcast.mode;

/**
 * Pure-Java evaluator determining cluster edge red-flash overspeed alert level.
 *
 * <p>Source priority (single-source authority prevents false alerts from cluster speedometer offset):
 * <ol>
 *   <li>Local settings preview ({@code nowElapsedMs < previewUntilElapsedMs}): always returns {@code SEVERE (2)}.</li>
 *   <li>Native Amap 9.5 {@code KEY_TYPE=60074} signal from patched {@code libInstrumentPannelLarge.so} (r32+):
 *       authoritative whenever updated within {@link #NATIVE_AUTHORITY_WINDOW_MS}; active alerts auto-expire
 *       after {@link #NATIVE_ACTIVE_TIMEOUT_MS} without heartbeat to prevent sticky red borders.</li>
 *   <li>Fallback {@code KEY_TYPE=10001} speed-camera telemetry via {@code ecarx.naviservice} (for devices not
 *       yet updated to r32): prefers Amap GPS {@code curSpeed} over CAN {@code speedKmh} (which applies a
 *       {@value #CAN_SPEED_OFFSET_KMH} km/h tolerance + hysteresis to match GPS speed).</li>
 * </ol>
 */
public final class DimOverspeedEvaluator {
    public static final int LEVEL_NONE = 0;
    public static final int LEVEL_MILD = 1;
    public static final int LEVEL_SEVERE = 2;

    /** Active native 60074 alert must receive a heartbeat (2.5s cadence) within this window or clear. */
    public static final long NATIVE_ACTIVE_TIMEOUT_MS = 8_000L;
    /** After receiving any native 60074 frame (including explicit all-zero clear), suppress fallback for 12s. */
    public static final long NATIVE_AUTHORITY_WINDOW_MS = 12_000L;
    /** Fallback camera distance cap (matches Amap highway 1000m camera lookahead). */
    public static final int FALLBACK_MAX_CAMERA_DIST_M = 1_000;
    /** CAN cluster speedometer typically reads 3-5 km/h above GPS on 820A; require +5 enter / +2 hold. */
    public static final float CAN_SPEED_OFFSET_KMH = 5.0f;
    public static final float CAN_SPEED_HOLD_OFFSET_KMH = 2.0f;
    /** Anti-ticket threshold: >= +9% overspeed leaves ~1% braking margin before 10% enforcement. */
    public static final int OVER_9_PCT_ENTER = 109;
    public static final int OVER_9_PCT_HOLD = 107;
    /** Severe threshold: >= +20% overspeed (aligns with Amap camType==2). */
    public static final int SEVERE_PCT_ENTER = 120;
    public static final int SEVERE_PCT_HOLD = 118;

    // Calibrated Lynk & Co 12.3" cockpit defaults:
    // +15% daylight punch, +10% curved veil depth, 120% responsive pulse (1.67s L1 / 0.96s L2),
    // 65% night scale (115% * 65% ≈ 75% glare-safe night level), +5 km/h 820A CAN offset.
    public static final int DEFAULT_OVERSPEED_INTENSITY_PCT = 115;
    public static final int MIN_OVERSPEED_INTENSITY_PCT = 40;
    public static final int MAX_OVERSPEED_INTENSITY_PCT = 150;
    public static final int DEFAULT_OVERSPEED_WIDTH_PCT = 110;
    public static final int MIN_OVERSPEED_WIDTH_PCT = 50;
    public static final int MAX_OVERSPEED_WIDTH_PCT = 160;
    public static final int DEFAULT_OVERSPEED_PULSE_SPEED_PCT = 120;
    public static final int MIN_OVERSPEED_PULSE_SPEED_PCT = 50;
    public static final int MAX_OVERSPEED_PULSE_SPEED_PCT = 180;
    public static final int DEFAULT_OVERSPEED_NIGHT_INTENSITY_PCT = 65;
    public static final int MIN_OVERSPEED_NIGHT_INTENSITY_PCT = 30;
    public static final int MAX_OVERSPEED_NIGHT_INTENSITY_PCT = 100;
    public static final int DEFAULT_OVERSPEED_CAN_OFFSET_KMH = 5;
    public static final int MIN_OVERSPEED_CAN_OFFSET_KMH = 0;
    public static final int MAX_OVERSPEED_CAN_OFFSET_KMH = 15;
    /** Max duration for continuous preview mode in settings (2 min failsafe). */
    public static final long MAX_CONTINUOUS_PREVIEW_MS = 120_000L;

    public enum AlertPolicy {
        /** Trigger whenever exceeding speed limit (>0%) on speed camera or interval camera. */
        CAMERA_ANY,
        /** Recommended anti-ticket default: trigger at >=9% overspeed on both point & interval cameras. */
        CAMERA_OVER_9_PCT,
        /** Severe only: trigger at >=20% overspeed on both point & interval cameras. */
        AMAP_STRICT,
        /** Disable cluster overspeed edge glow completely. */
        OFF;

        public static AlertPolicy fromName(String raw, AlertPolicy fallback) {
            if (raw == null || raw.trim().isEmpty()) {
                return fallback;
            }
            String norm = raw.trim().toUpperCase();
            for (AlertPolicy p : values()) {
                if (p.name().equals(norm)) {
                    return p;
                }
            }
            return fallback;
        }
    }

    public enum ColorStyle {
        /** Classic pure crimson red for both mild (softer) and severe (intense). */
        CRIMSON,
        /** Tiered palette: warm amber-orange for mild (L1), urgent deep crimson for severe/interval (L2). */
        AMBER_RED;

        public static ColorStyle fromName(String raw, ColorStyle fallback) {
            if (raw == null || raw.trim().isEmpty()) {
                return fallback;
            }
            String norm = raw.trim().toUpperCase();
            for (ColorStyle s : values()) {
                if (s.name().equals(norm)) {
                    return s;
                }
            }
            return fallback;
        }
    }

    public enum EdgeScope {
        /** Full 360-degree curved outline hugging the physical 12.3" cluster bezel. */
        FULL_CURVE,
        /** Left & right curved wings only (soft horizontal fade-out across top Zone A and bottom Zone H). */
        SIDES_ONLY;

        public static EdgeScope fromName(String raw, EdgeScope fallback) {
            if (raw == null || raw.trim().isEmpty()) {
                return fallback;
            }
            String norm = raw.trim().toUpperCase();
            for (EdgeScope s : values()) {
                if (s.name().equals(norm)) {
                    return s;
                }
            }
            return fallback;
        }
    }

    /** Normalizes pulse speed: 0 = steady non-flashing rim, otherwise clamped to [50, 180]. */
    public static int normalizePulseSpeedPct(int raw) {
        if (raw <= 0) {
            return 0;
        }
        return Math.max(MIN_OVERSPEED_PULSE_SPEED_PCT, Math.min(MAX_OVERSPEED_PULSE_SPEED_PCT, raw));
    }

    /**
     * Safety guardrail: continuous local preview must auto-stop when the vehicle starts moving
     * or enters a driving gear (D / R / numeric forward gear), so the driver never drives off
     * with a stuck preview halo.
     */
    public static boolean isContinuousPreviewBlockedByDriving(float speedKmh, String gear) {
        if (Float.isFinite(speedKmh) && speedKmh > 1.0f) {
            return true;
        }
        if (gear == null) {
            return false;
        }
        String g = gear.trim().toUpperCase();
        if (g.isEmpty() || "P".equals(g) || "N".equals(g)) {
            return false;
        }
        return "D".equals(g) || "R".equals(g) || g.matches("\\d+");
    }

    public static final String SOURCE_NONE = "NONE";
    public static final String SOURCE_PREVIEW = "PREVIEW";
    public static final String SOURCE_AMAP_NATIVE = "AMAP_NATIVE";
    public static final String SOURCE_FALLBACK_10001 = "FALLBACK_10001";

    public static final class Input {
        public final AlertPolicy policy;
        public final long nowElapsedMs;
        public final long previewUntilElapsedMs;
        public final int previewLevel;        // LEVEL_MILD (1) or LEVEL_SEVERE (2)

        // Native 60074 state from libInstrumentPannelLarge.so r32
        public final int nativeCamType;       // 0=none, 1=mild (>limit), 2=severe (>=1.2*limit)
        public final int nativeInterval;      // 0/1
        public final int nativeRoad;          // 0/1
        public final int nativeFullScreen;    // 0/1
        public final int nativeLimitCamKmh;
        public final int nativeIntervalLimKmh;
        public final int nativeAvgSpeedKmh;
        public final long nativeUpdatedElapsedMs;

        // Fallback 10001 + vehicle speed state
        public final boolean amapActive;      // amapPresenting || navigating || cruising
        public final int cameraType;
        public final int cameraDistM;
        public final int cameraSpeedKmh;
        public final int naviCurSpeedKmh;     // Amap GPS speed from 10001/30407 (0 when unknown)
        public final float vehicleSpeedKmh;   // CAN speedKmh (Float.NaN when unknown)
        public final boolean prevFallbackActive;
        public final int prevAlertLevel;      // 0=none, 1=mild, 2=severe (prevents L1 latch lowering L2 enter threshold)
        public final float canSpeedOffsetKmh; // Configurable CAN speedometer compensation (default 5.0)

        public Input(
                AlertPolicy policy,
                long nowElapsedMs,
                long previewUntilElapsedMs,
                int nativeCamType,
                int nativeInterval,
                int nativeRoad,
                int nativeFullScreen,
                int nativeLimitCamKmh,
                int nativeIntervalLimKmh,
                int nativeAvgSpeedKmh,
                long nativeUpdatedElapsedMs,
                boolean amapActive,
                int cameraType,
                int cameraDistM,
                int cameraSpeedKmh,
                int naviCurSpeedKmh,
                float vehicleSpeedKmh,
                boolean prevFallbackActive) {
            this(policy, nowElapsedMs, previewUntilElapsedMs, LEVEL_SEVERE,
                    nativeCamType, nativeInterval, nativeRoad, nativeFullScreen,
                    nativeLimitCamKmh, nativeIntervalLimKmh, nativeAvgSpeedKmh, nativeUpdatedElapsedMs,
                    amapActive, cameraType, cameraDistM, cameraSpeedKmh, naviCurSpeedKmh,
                    vehicleSpeedKmh, prevFallbackActive, CAN_SPEED_OFFSET_KMH);
        }

        public Input(
                AlertPolicy policy,
                long nowElapsedMs,
                long previewUntilElapsedMs,
                int previewLevel,
                int nativeCamType,
                int nativeInterval,
                int nativeRoad,
                int nativeFullScreen,
                int nativeLimitCamKmh,
                int nativeIntervalLimKmh,
                int nativeAvgSpeedKmh,
                long nativeUpdatedElapsedMs,
                boolean amapActive,
                int cameraType,
                int cameraDistM,
                int cameraSpeedKmh,
                int naviCurSpeedKmh,
                float vehicleSpeedKmh,
                boolean prevFallbackActive,
                float canSpeedOffsetKmh) {
            this(policy, nowElapsedMs, previewUntilElapsedMs, previewLevel,
                    nativeCamType, nativeInterval, nativeRoad, nativeFullScreen,
                    nativeLimitCamKmh, nativeIntervalLimKmh, nativeAvgSpeedKmh, nativeUpdatedElapsedMs,
                    amapActive, cameraType, cameraDistM, cameraSpeedKmh, naviCurSpeedKmh,
                    vehicleSpeedKmh, prevFallbackActive,
                    prevFallbackActive ? (policy == AlertPolicy.AMAP_STRICT ? LEVEL_SEVERE : LEVEL_MILD) : LEVEL_NONE,
                    canSpeedOffsetKmh);
        }

        public Input(
                AlertPolicy policy,
                long nowElapsedMs,
                long previewUntilElapsedMs,
                int previewLevel,
                int nativeCamType,
                int nativeInterval,
                int nativeRoad,
                int nativeFullScreen,
                int nativeLimitCamKmh,
                int nativeIntervalLimKmh,
                int nativeAvgSpeedKmh,
                long nativeUpdatedElapsedMs,
                boolean amapActive,
                int cameraType,
                int cameraDistM,
                int cameraSpeedKmh,
                int naviCurSpeedKmh,
                float vehicleSpeedKmh,
                boolean prevFallbackActive,
                int prevAlertLevel,
                float canSpeedOffsetKmh) {
            this.policy = policy == null ? AlertPolicy.CAMERA_OVER_9_PCT : policy;
            this.nowElapsedMs = nowElapsedMs;
            this.previewUntilElapsedMs = previewUntilElapsedMs;
            this.previewLevel = previewLevel == LEVEL_MILD ? LEVEL_MILD : LEVEL_SEVERE;
            this.nativeCamType = nativeCamType;
            this.nativeInterval = nativeInterval;
            this.nativeRoad = nativeRoad;
            this.nativeFullScreen = nativeFullScreen;
            this.nativeLimitCamKmh = nativeLimitCamKmh;
            this.nativeIntervalLimKmh = nativeIntervalLimKmh;
            this.nativeAvgSpeedKmh = nativeAvgSpeedKmh;
            this.nativeUpdatedElapsedMs = nativeUpdatedElapsedMs;
            this.amapActive = amapActive;
            this.cameraType = cameraType;
            this.cameraDistM = cameraDistM;
            this.cameraSpeedKmh = cameraSpeedKmh;
            this.naviCurSpeedKmh = naviCurSpeedKmh;
            this.vehicleSpeedKmh = vehicleSpeedKmh;
            this.prevFallbackActive = prevFallbackActive;
            this.prevAlertLevel = Math.max(LEVEL_NONE, Math.min(LEVEL_SEVERE, prevAlertLevel));
            this.canSpeedOffsetKmh = Float.isFinite(canSpeedOffsetKmh)
                    ? Math.max(MIN_OVERSPEED_CAN_OFFSET_KMH, Math.min(MAX_OVERSPEED_CAN_OFFSET_KMH, canSpeedOffsetKmh))
                    : CAN_SPEED_OFFSET_KMH;
        }
    }

    public static final class Result {
        public final int level;
        public final int limitKmh;
        public final String source;
        public final boolean nativeFresh;
        public final boolean previewActive;
        public final boolean fallbackActive;
        /** Monotonic deadline when this alert automatically expires without renewal (0 = none). */
        public final long expiresAtElapsedMs;

        public Result(
                int level,
                int limitKmh,
                String source,
                boolean nativeFresh,
                boolean previewActive,
                boolean fallbackActive,
                long expiresAtElapsedMs) {
            this.level = level;
            this.limitKmh = Math.max(0, limitKmh);
            this.source = source == null ? SOURCE_NONE : source;
            this.nativeFresh = nativeFresh;
            this.previewActive = previewActive;
            this.fallbackActive = fallbackActive;
            this.expiresAtElapsedMs = Math.max(0L, expiresAtElapsedMs);
        }

        public boolean isActive() {
            return level > LEVEL_NONE;
        }
    }

    private DimOverspeedEvaluator() {}

    /**
     * Checks whether a {@code 10001} / {@code AIDL 30407} camera type represents speed enforcement.
     * Matches {@code ecarx.naviservice.entity.CameraType}:
     * {@code 0=SPEED_CAMERA}, {@code 6=CONTINUOUS_CAMERA}, {@code 100/105/107=interval/speed}.
     * Excludes red-light (2), violation (3), bus-lane (4), emergency-lane (5), non-motor (7).
     */
    public static boolean isSpeedCameraType(int cameraType) {
        return cameraType == 0
                || cameraType == 6
                || cameraType == 100
                || cameraType == 105
                || cameraType == 107;
    }

    /** Exact percentage check avoiding IEEE-754 float rounding bugs (e.g. 109 vs 100*1.09f). */
    private static boolean isAtOrAbovePct(double speedKmh, int limitKmh, int targetPct) {
        return limitKmh > 0
                && Double.isFinite(speedKmh)
                && speedKmh > 0.0
                && (speedKmh * 100.0) >= (limitKmh * (double) targetPct - 1e-6);
    }

    /** Resolves best instantaneous GPS-equivalent speed (prefers Amap GPS curSpeed over CAN - offset). */
    private static double resolveEffectiveInstantSpeed(Input in) {
        if (in.naviCurSpeedKmh > 0) {
            return (double) in.naviCurSpeedKmh;
        }
        if (Float.isFinite(in.vehicleSpeedKmh) && in.vehicleSpeedKmh > 0f) {
            return Math.max(0.0, (double) in.vehicleSpeedKmh - (double) in.canSpeedOffsetKmh);
        }
        return Double.NaN;
    }

    /**
     * Evaluates point-camera or interval-camera overspeed percentage against active policy,
     * applying per-level hysteresis so an L1 mild latch never prematurely triggers L2 severe at +18%.
     */
    private static int evaluateBySpeedRatio(AlertPolicy policy, double speedKmh, int limitKmh, int prevLevel) {
        if (policy == AlertPolicy.OFF || limitKmh <= 0 || !Double.isFinite(speedKmh) || speedKmh <= 0.0) {
            return LEVEL_NONE;
        }
        boolean holdSevere = prevLevel >= LEVEL_SEVERE;
        boolean holdMild = prevLevel >= LEVEL_MILD;
        boolean severe = isAtOrAbovePct(speedKmh, limitKmh, holdSevere ? SEVERE_PCT_HOLD : SEVERE_PCT_ENTER);
        if (policy == AlertPolicy.AMAP_STRICT) {
            return severe ? LEVEL_SEVERE : LEVEL_NONE;
        }
        if (policy == AlertPolicy.CAMERA_OVER_9_PCT) {
            if (severe) {
                return LEVEL_SEVERE;
            }
            return isAtOrAbovePct(speedKmh, limitKmh, holdMild ? OVER_9_PCT_HOLD : OVER_9_PCT_ENTER)
                    ? LEVEL_MILD : LEVEL_NONE;
        }
        // CAMERA_ANY (> 0%)
        return severe ? LEVEL_SEVERE : LEVEL_MILD;
    }

    public static Result evaluate(Input in) {
        if (in == null) {
            return new Result(LEVEL_NONE, 0, SOURCE_NONE, false, false, false, 0L);
        }
        long now = in.nowElapsedMs;

        // 1. Local preview test always works so the user can inspect the visual effect while parked.
        if (in.previewUntilElapsedMs > 0L && now >= 0L && now < in.previewUntilElapsedMs) {
            return new Result(
                    in.previewLevel, 120, SOURCE_PREVIEW, false, true, false, in.previewUntilElapsedMs);
        }

        if (in.policy == AlertPolicy.OFF) {
            return new Result(LEVEL_NONE, 0, SOURCE_NONE, false, false, false, 0L);
        }

        // 2. Native Amap 60074 signal (single-source authority when recently updated).
        long nativeAge = (in.nativeUpdatedElapsedMs > 0L && now >= in.nativeUpdatedElapsedMs)
                ? (now - in.nativeUpdatedElapsedMs)
                : Long.MAX_VALUE;
        boolean nativeWithinAuthority = nativeAge <= NATIVE_AUTHORITY_WINDOW_MS;
        boolean nativeActiveFresh = nativeAge <= NATIVE_ACTIVE_TIMEOUT_MS;

        if (nativeWithinAuthority) {
            if (!nativeActiveFresh) {
                return new Result(LEVEL_NONE, 0, SOURCE_AMAP_NATIVE, false, false, false, 0L);
            }
            double instSpeed = resolveEffectiveInstantSpeed(in);
            int camLimit = in.nativeLimitCamKmh > 0 ? in.nativeLimitCamKmh : in.cameraSpeedKmh;
            int ivLimit = in.nativeIntervalLimKmh > 0 ? in.nativeIntervalLimKmh : camLimit;

            // 2a. Point speed camera (nativeCamType: 1=mild >limit, 2=severe >=20%)
            int camLevel = LEVEL_NONE;
            if (in.nativeCamType >= 2) {
                camLevel = LEVEL_SEVERE;
            } else if (in.nativeCamType == 1) {
                if (in.policy == AlertPolicy.CAMERA_ANY) {
                    camLevel = LEVEL_MILD;
                } else if (in.policy == AlertPolicy.CAMERA_OVER_9_PCT) {
                    if (camLimit > 0 && Double.isFinite(instSpeed)) {
                        camLevel = evaluateBySpeedRatio(in.policy, instSpeed, camLimit, in.prevAlertLevel);
                    } else {
                        // Speed/limit temporarily missing -> fail-safe to mild warning
                        camLevel = LEVEL_MILD;
                    }
                }
                // AMAP_STRICT (>=20%) ignores camType==1
            }

            // 2b. Interval speed camera (nativeInterval==1) applies the exact same policy rule
            int ivLevel = LEVEL_NONE;
            if (in.nativeInterval != 0) {
                double ivSpeed = in.nativeAvgSpeedKmh > 0 ? (double) in.nativeAvgSpeedKmh : instSpeed;
                if (in.policy == AlertPolicy.CAMERA_ANY) {
                    ivLevel = LEVEL_SEVERE;
                } else if (ivLimit > 0 && Double.isFinite(ivSpeed)) {
                    ivLevel = evaluateBySpeedRatio(in.policy, ivSpeed, ivLimit, in.prevAlertLevel);
                } else {
                    // Avg speed & limit unavailable -> fail-safe to severe interval warning
                    ivLevel = LEVEL_SEVERE;
                }
            }

            // 2c. Standalone nativeFullScreen fallback only when neither camType nor interval is populated
            int level = Math.max(camLevel, ivLevel);
            if (level == LEVEL_NONE && in.nativeCamType == 0 && in.nativeInterval == 0 && in.nativeFullScreen != 0) {
                level = LEVEL_SEVERE;
            }

            if (level > LEVEL_NONE) {
                int limit;
                if (ivLevel >= camLevel && ivLevel > LEVEL_NONE && ivLimit > 0) {
                    limit = ivLimit;
                } else if (camLimit > 0) {
                    limit = camLimit;
                } else {
                    limit = ivLimit;
                }
                long deadline = in.nativeUpdatedElapsedMs + NATIVE_ACTIVE_TIMEOUT_MS;
                return new Result(level, limit, SOURCE_AMAP_NATIVE, true, false, false, deadline);
            }
            return new Result(LEVEL_NONE, 0, SOURCE_AMAP_NATIVE, true, false, false, 0L);
        }

        // 3. Fallback using 10001 / AIDL 30407 speed camera + GPS/CAN speed (when r32 is not installed).
        if (!in.amapActive
                || in.cameraSpeedKmh <= 0
                || in.cameraDistM <= 0
                || in.cameraDistM > FALLBACK_MAX_CAMERA_DIST_M
                || !isSpeedCameraType(in.cameraType)) {
            return new Result(LEVEL_NONE, 0, SOURCE_NONE, false, false, false, 0L);
        }

        int limit = in.cameraSpeedKmh;
        double effectiveSpeed = resolveEffectiveInstantSpeed(in);
        if (!Double.isFinite(effectiveSpeed) || effectiveSpeed <= 0.0) {
            return new Result(LEVEL_NONE, 0, SOURCE_NONE, false, false, false, 0L);
        }

        int level;
        if (in.policy == AlertPolicy.CAMERA_ANY) {
            boolean exceeded;
            if (in.naviCurSpeedKmh > 0) {
                int threshold = limit + (in.prevFallbackActive ? 0 : 1);
                exceeded = in.naviCurSpeedKmh > threshold || (in.prevFallbackActive && in.naviCurSpeedKmh >= limit + 1);
            } else {
                float enterOffset = in.canSpeedOffsetKmh;
                float holdOffset = Math.max(0f, enterOffset - 3.0f);
                float offset = in.prevFallbackActive ? holdOffset : enterOffset;
                exceeded = in.vehicleSpeedKmh > (limit + offset);
            }
            if (!exceeded) {
                return new Result(LEVEL_NONE, 0, SOURCE_NONE, false, false, false, 0L);
            }
            level = isAtOrAbovePct(
                    effectiveSpeed, limit,
                    in.prevAlertLevel >= LEVEL_SEVERE ? SEVERE_PCT_HOLD : SEVERE_PCT_ENTER)
                    ? LEVEL_SEVERE : LEVEL_MILD;
        } else {
            level = evaluateBySpeedRatio(in.policy, effectiveSpeed, limit, in.prevAlertLevel);
        }
        if (level == LEVEL_NONE) {
            return new Result(LEVEL_NONE, 0, SOURCE_NONE, false, false, false, 0L);
        }
        return new Result(level, limit, SOURCE_FALLBACK_10001, false, false, true, 0L);
    }
}
