package com.uestcit.jimu.dimcast.signal;

import java.util.Collection;

/**
 * Pluggable telemetry source SPI (AdaptAPI, VHAL, Android system, Weather AIDL, BLE IPC/GATT, Derived).
 */
public interface VehicleSignalProvider {
    interface SignalSink {
        void onSample(SignalSample sample);
        void onSamples(Collection<SignalSample> samples);
        void onSourceDisconnected(SignalSource source);
    }

    SignalSource source();
    void start(SignalSink sink, VehicleProfile profile);
    void setFastMode(boolean fast);
    void stop();
    boolean isConnected();
}
