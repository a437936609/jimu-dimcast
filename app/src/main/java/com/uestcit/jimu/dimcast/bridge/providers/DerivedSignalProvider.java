package com.uestcit.jimu.dimcast.bridge.providers;

import com.uestcit.jimu.dimcast.bridge.DimSignalMapper;
import com.uestcit.jimu.dimcast.signal.SignalArbiter;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.signal.SignalSample;
import com.uestcit.jimu.dimcast.signal.SignalSource;
import java.util.ArrayList;
import java.util.List;

/**
 * Pure-Java derived signal synthesizer.
 * Computes HJ 633-2012 AQI levels from ambient/indoor AQI and ICE fuel-range fallback from total range.
 * Future hooks: speed-derivative longitudinal acceleration and RPM-derived engine state.
 */
public final class DerivedSignalProvider {
    private DerivedSignalProvider() {}

    public static void recompute(SignalArbiter arbiter, long nowElapsedMs) {
        if (arbiter == null) return;
        List<SignalSample> derived = new ArrayList<>(3);

        SignalSample aqiAmb = arbiter.resolve(SignalKey.AQI_AMBIENT, nowElapsedMs);
        if (aqiAmb.isValid()) {
            int lvl = DimSignalMapper.deriveAqiLevelFromValue(aqiAmb.floatVal);
            if (lvl > 0) {
                derived.add(SignalSample.ofInt(SignalKey.AQI_AMBIENT_LEVEL, lvl, SignalSource.DERIVED, nowElapsedMs));
            } else {
                derived.add(SignalSample.unavailable(SignalKey.AQI_AMBIENT_LEVEL, SignalSource.DERIVED, nowElapsedMs));
            }
        } else {
            derived.add(SignalSample.unavailable(SignalKey.AQI_AMBIENT_LEVEL, SignalSource.DERIVED, nowElapsedMs));
        }

        SignalSample aqiInd = arbiter.resolve(SignalKey.AQI_INDOOR, nowElapsedMs);
        if (aqiInd.isValid()) {
            int lvl = DimSignalMapper.deriveAqiLevelFromValue(aqiInd.floatVal);
            if (lvl > 0) {
                derived.add(SignalSample.ofInt(SignalKey.AQI_INDOOR_LEVEL, lvl, SignalSource.DERIVED, nowElapsedMs));
            } else {
                derived.add(SignalSample.unavailable(SignalKey.AQI_INDOOR_LEVEL, SignalSource.DERIVED, nowElapsedMs));
            }
        } else {
            derived.add(SignalSample.unavailable(SignalKey.AQI_INDOOR_LEVEL, SignalSource.DERIVED, nowElapsedMs));
        }

        // Preserve ICE fuel-range fallback: when EV range is unavailable and total range exists, mirror to RANGE_FUEL_KM.
        SignalSample evR = arbiter.resolve(SignalKey.RANGE_EV_KM, nowElapsedMs);
        SignalSample totalR = arbiter.resolve(SignalKey.RANGE_KM, nowElapsedMs);
        if (!evR.isValid() && totalR.isValid()) {
            derived.add(SignalSample.ofFloat(SignalKey.RANGE_FUEL_KM, totalR.floatVal, SignalSource.DERIVED, nowElapsedMs));
        } else if (!evR.isValid() && !totalR.isValid()) {
            derived.add(SignalSample.unavailable(SignalKey.RANGE_FUEL_KM, SignalSource.DERIVED, nowElapsedMs));
        }

        // If total range is absent while split ranges exist (e.g. from future BLE / TS_DTE*), sum them.
        SignalSample fuelR = arbiter.resolve(SignalKey.RANGE_FUEL_KM, nowElapsedMs);
        boolean hasNonDerivedFuel = fuelR.isValid() && fuelR.source != SignalSource.DERIVED;
        if (!totalR.isValid() && (hasNonDerivedFuel || evR.isValid())) {
            float sum = (hasNonDerivedFuel ? fuelR.floatVal : 0f) + (evR.isValid() ? evR.floatVal : 0f);
            derived.add(SignalSample.ofFloat(SignalKey.RANGE_KM, sum, SignalSource.DERIVED, nowElapsedMs));
        }

        arbiter.submitBatch(derived);
    }
}
