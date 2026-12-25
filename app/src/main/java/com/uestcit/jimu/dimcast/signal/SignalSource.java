package com.uestcit.jimu.dimcast.signal;

/**
 * Origin of a normalized vehicle/environment signal sample, paired with its default trust tier.
 */
public enum SignalSource {
    VHAL(TrustLevel.OEM_BUS, "V"),
    ADAPT_API(TrustLevel.OEM_BUS, "A"),
    SYSTEM(TrustLevel.OEM_SYSTEM, "S"),
    WEATHER_CLOUD(TrustLevel.CLOUD, "W"),
    BLE_IPC(TrustLevel.BLE_UNAUTHENTICATED, "B"),
    BLE_GATT(TrustLevel.BLE_UNAUTHENTICATED, "G"),
    DERIVED(TrustLevel.DERIVED, "D");

    public enum TrustLevel {
        OEM_BUS,
        OEM_SYSTEM,
        BLE_AUTHENTICATED,
        BLE_UNAUTHENTICATED,
        DERIVED,
        CLOUD
    }

    public final TrustLevel defaultTrust;
    public final String shortBadge;

    SignalSource(TrustLevel defaultTrust, String shortBadge) {
        this.defaultTrust = defaultTrust;
        this.shortBadge = shortBadge;
    }

    public boolean isBleSource() {
        return this == BLE_IPC || this == BLE_GATT;
    }

    public static SignalSource fromName(String raw) {
        if (raw == null) return null;
        String norm = raw.trim().toUpperCase(java.util.Locale.ROOT);
        for (SignalSource s : values()) {
            if (s.name().equals(norm)) return s;
        }
        return null;
    }
}
