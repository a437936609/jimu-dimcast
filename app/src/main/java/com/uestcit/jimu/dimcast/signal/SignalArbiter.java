package com.uestcit.jimu.dimcast.signal;

import java.util.Collection;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

/**
 * Pure-Java, thread-safe multi-source signal arbiter.
 * Selects the highest-priority fresh, valid sample per {@link SignalKey} according to
 * {@link VehicleSignalProfile}, enforces monotonic sequence ordering per source (with u16 wrap handling),
 * and atomically drops all samples from a disconnected source via {@link #invalidateSource(SignalSource)}.
 */
public final class SignalArbiter {
    private final Object lock = new Object();
    private final LongSupplier clockElapsedMs;
    private volatile VehicleSignalProfile policy;
    private final EnumMap<SignalKey, EnumMap<SignalSource, SignalSample>> table = new EnumMap<>(SignalKey.class);

    public SignalArbiter(VehicleSignalProfile policy, LongSupplier clockElapsedMs) {
        this.policy = policy != null ? policy : VehicleSignalProfile.forProfile(VehicleProfile.unknown());
        this.clockElapsedMs = clockElapsedMs != null ? clockElapsedMs : () -> System.nanoTime() / 1_000_000L;
    }

    public void setPolicy(VehicleSignalProfile nextPolicy) {
        if (nextPolicy != null) {
            this.policy = nextPolicy;
        }
    }

    public VehicleSignalProfile getPolicy() {
        return policy;
    }

    public boolean submit(SignalSample sample) {
        if (sample == null || sample.key == null || sample.source == null) return false;
        synchronized (lock) {
            return submitLocked(sample);
        }
    }

    public int submitBatch(Collection<SignalSample> samples) {
        if (samples == null || samples.isEmpty()) return 0;
        int accepted = 0;
        synchronized (lock) {
            for (SignalSample s : samples) {
                if (submitLocked(s)) accepted++;
            }
        }
        return accepted;
    }

    private boolean submitLocked(SignalSample sample) {
        if (sample == null || sample.key == null || sample.source == null) return false;
        EnumMap<SignalSource, SignalSample> slots = table.get(sample.key);
        if (slots == null) {
            slots = new EnumMap<>(SignalSource.class);
            table.put(sample.key, slots);
        }
        SignalSample prev = slots.get(sample.source);
        // Drop strictly older out-of-order packets from sequenced BLE streams (u16 wrap-safe).
        if (prev != null && sample.seq > 0L && prev.seq > 0L && sample.seq != prev.seq) {
            long diff = (sample.seq - prev.seq) & 0xFFFFL;
            if (sample.seq <= 0xFFFFL && prev.seq <= 0xFFFFL && diff >= 0x8000L) {
                return false;
            }
        }
        // Explicitly clear on UNAVAILABLE/ERROR only if caller reports loss from this source.
        slots.put(sample.source, sample);
        return true;
    }

    public int invalidateSource(SignalSource source) {
        if (source == null) return 0;
        int removed = 0;
        synchronized (lock) {
            for (EnumMap<SignalSource, SignalSample> slots : table.values()) {
                if (slots.remove(source) != null) {
                    removed++;
                }
            }
        }
        return removed;
    }

    public void clearAll() {
        synchronized (lock) {
            table.clear();
        }
    }

    public SignalSample resolve(SignalKey key) {
        return resolve(key, clockElapsedMs.getAsLong());
    }

    public SignalSample resolve(SignalKey key, long nowElapsedMs) {
        synchronized (lock) {
            return resolveLocked(key, nowElapsedMs);
        }
    }

    private SignalSample resolveLocked(SignalKey key, long nowElapsedMs) {
        EnumMap<SignalSource, SignalSample> slots = table.get(key);
        if (slots == null || slots.isEmpty()) {
            return SignalSample.unavailable(key, null, nowElapsedMs);
        }
        List<SignalSource> order = policy.priorityOrder(key);
        SignalSample staleCandidate = null;
        for (SignalSource src : order) {
            SignalSample s = slots.get(src);
            if (s == null) continue;
            if (s.quality == SignalQuality.OK) {
                boolean fresh = s.timestampElapsedMs > 0L
                        && s.timestampElapsedMs <= nowElapsedMs
                        && (nowElapsedMs - s.timestampElapsedMs) <= key.ttlMs;
                if (fresh) {
                    return s;
                }
                if (staleCandidate == null) {
                    staleCandidate = s.withQuality(SignalQuality.STALE);
                }
            }
        }
        return staleCandidate != null ? staleCandidate : SignalSample.unavailable(key, null, nowElapsedMs);
    }

    public Map<SignalKey, SignalSample> snapshotAll() {
        return snapshotAll(clockElapsedMs.getAsLong());
    }

    public Map<SignalKey, SignalSample> snapshotAll(long nowElapsedMs) {
        EnumMap<SignalKey, SignalSample> out = new EnumMap<>(SignalKey.class);
        synchronized (lock) {
            for (SignalKey key : table.keySet()) {
                SignalSample resolved = resolveLocked(key, nowElapsedMs);
                if (resolved.quality != SignalQuality.UNAVAILABLE) {
                    out.put(key, resolved);
                }
            }
        }
        return Collections.unmodifiableMap(out);
    }
}
