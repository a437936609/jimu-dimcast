package com.uestcit.jimu.dimcast.signal;

/**
 * Immutable, zero-boxing typed sample carrying value, source, quality, trust tier,
 * monotonic receive timestamp ({@code elapsedRealtime}), and optional source sequence number.
 */
public final class SignalSample {
    public final SignalKey key;
    public final SignalSource source;
    public final SignalQuality quality;
    public final SignalSource.TrustLevel trust;
    public final long timestampElapsedMs;
    public final long seq;
    public final float floatVal;
    public final int intVal;
    public final boolean boolVal;
    public final String strVal;

    private SignalSample(SignalKey key, SignalSource source, SignalQuality quality,
                         SignalSource.TrustLevel trust, long timestampElapsedMs, long seq,
                         float floatVal, int intVal, boolean boolVal, String strVal) {
        this.key = key;
        this.source = source;
        this.quality = quality;
        this.trust = trust != null ? trust : (source != null ? source.defaultTrust : SignalSource.TrustLevel.DERIVED);
        this.timestampElapsedMs = timestampElapsedMs;
        this.seq = seq;
        this.floatVal = floatVal;
        this.intVal = intVal;
        this.boolVal = boolVal;
        this.strVal = strVal == null ? "" : strVal;
    }

    public static SignalSample ofFloat(SignalKey key, float val, SignalSource src, long tsMs) {
        return ofFloat(key, val, src, src.defaultTrust, tsMs, 0L);
    }

    public static SignalSample ofFloat(SignalKey key, float val, SignalSource src,
                                       SignalSource.TrustLevel trust, long tsMs, long seq) {
        SignalQuality q = key.isInRange(val) ? SignalQuality.OK : SignalQuality.SANITY_REJECTED;
        return new SignalSample(key, src, q, trust, tsMs, seq,
                q == SignalQuality.OK ? val : Float.NaN, 0, false, "");
    }

    public static SignalSample ofInt(SignalKey key, int val, SignalSource src, long tsMs) {
        return ofInt(key, val, src, src.defaultTrust, tsMs, 0L);
    }

    public static SignalSample ofInt(SignalKey key, int val, SignalSource src,
                                     SignalSource.TrustLevel trust, long tsMs, long seq) {
        SignalQuality q = key.isInRange(val) ? SignalQuality.OK : SignalQuality.SANITY_REJECTED;
        return new SignalSample(key, src, q, trust, tsMs, seq,
                Float.NaN, q == SignalQuality.OK ? val : 0, false, "");
    }

    public static SignalSample ofBool(SignalKey key, boolean val, SignalSource src, long tsMs) {
        return ofBool(key, val, src, src.defaultTrust, tsMs, 0L);
    }

    public static SignalSample ofBool(SignalKey key, boolean val, SignalSource src,
                                      SignalSource.TrustLevel trust, long tsMs, long seq) {
        return new SignalSample(key, src, SignalQuality.OK, trust, tsMs, seq,
                Float.NaN, 0, val, "");
    }

    public static SignalSample ofString(SignalKey key, String val, SignalSource src, long tsMs) {
        return ofString(key, val, src, src.defaultTrust, tsMs, 0L);
    }

    public static SignalSample ofString(SignalKey key, String val, SignalSource src,
                                        SignalSource.TrustLevel trust, long tsMs, long seq) {
        return new SignalSample(key, src, SignalQuality.OK, trust, tsMs, seq,
                Float.NaN, 0, false, val);
    }

    public static SignalSample unavailable(SignalKey key, SignalSource src, long tsMs) {
        return new SignalSample(key, src, SignalQuality.UNAVAILABLE,
                src != null ? src.defaultTrust : null, tsMs, 0L, Float.NaN, 0, false, "");
    }

    public static SignalSample error(SignalKey key, SignalSource src, long tsMs) {
        return new SignalSample(key, src, SignalQuality.ERROR,
                src != null ? src.defaultTrust : null, tsMs, 0L, Float.NaN, 0, false, "");
    }

    public SignalSample withQuality(SignalQuality nextQuality) {
        if (nextQuality == this.quality) return this;
        return new SignalSample(key, source, nextQuality, trust, timestampElapsedMs, seq,
                floatVal, intVal, boolVal, strVal);
    }

    public boolean isValid() {
        return quality == SignalQuality.OK;
    }

    public String formatValue() {
        if (!isValid()) return "";
        switch (key.valueType) {
            case FLOAT: return Float.isFinite(floatVal) ? String.valueOf(floatVal) : "";
            case INT: return String.valueOf(intVal);
            case BOOL: return String.valueOf(boolVal);
            case STRING: return strVal;
            default: return "";
        }
    }
}
