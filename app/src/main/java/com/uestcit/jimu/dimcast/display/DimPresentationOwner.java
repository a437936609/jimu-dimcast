package com.uestcit.jimu.dimcast.display;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.bridge.DimDataHub;
import com.uestcit.jimu.dimcast.bridge.DimNaviStateReceiver;
import com.uestcit.jimu.dimcast.mode.DimVisualState;
import java.lang.reflect.Method;

/**
 * Coordinates DIM HDMI ownership & force-off policy with {@code ecarx.naviservice}
 * and wakes/closes Display 1 via {@code DimInteraction.setPresentationToDimSwitch}.
 * <p>
 * Note: On 820A firmware ({@code DimInteractionImpl}), {@code setPresentationToDimSwitch}
 * takes only a global boolean {@code on} (ignoring {@code pkg/cls}). Policies:
 * <ul>
 *   <li>{@code OFF}: persistent {@code forceOff=true} + unconditional {@code Switch(false)}</li>
 *   <li>{@code THEME}: lease keeps HDMI {@code ON} and suppresses {@code naviservice OFF}</li>
 *   <li>{@code FALLBACK}: lease keeps HDMI {@code ON} for idle theme while still letting Amap report {@code amapPresenting}</li>
 *   <li>{@code NORMAL}: clears {@code forceOff} and lets Amap control {@code Switch(true/false)}</li>
 * </ul>
 */
public final class DimPresentationOwner {
    public interface DisplayProbe {
        boolean hasDimDisplay();
    }

    private static final String TAG = "DimPresOwner";
    private static final String NAVI_PKG = "ecarx.naviservice";
    static final String POLICY_OFF = "OFF";
    static final String POLICY_NORMAL = "NORMAL";
    static final String POLICY_THEME = "THEME";
    static final String POLICY_FALLBACK = "FALLBACK";
    static final long HEARTBEAT_MS = 2500L;
    static final long FAST_REASSERT_INTERVAL_MS = 2500L;
    static final long SWITCH_REASSERT_INTERVAL_MS = 30_000L;

    private final Context appContext;
    private final DisplayProbe displayProbe;
    private final Handler main = new Handler(Looper.getMainLooper());
    private String currentPolicy = "";
    private boolean initialized;
    private long lastSwitchTrueMs;
    private Object dimInteraction;
    private Method setSwitchMethod;

    private final Runnable heartbeatTask = new Runnable() {
        @Override
        public void run() {
            if (!POLICY_THEME.equals(currentPolicy) && !POLICY_FALLBACK.equals(currentPolicy)) {
                return;
            }
            boolean hasDisplay = hasDimDisplaySafe();
            long now = android.os.SystemClock.elapsedRealtime();
            boolean presentationReady = DimDataHub.get().isPresentationReady();
            boolean reassert = shouldReassertSwitchOnHeartbeat(
                    hasDisplay,
                    presentationReady,
                    now - lastSwitchTrueMs,
                    FAST_REASSERT_INTERVAL_MS,
                    SWITCH_REASSERT_INTERVAL_MS);
            // Always ask naviservice to re-open MCU mux on keep-alive ticks: Display 1 existing
            // does NOT mean the physical cluster center is showing Android HDMI.
            sendPolicy(currentPolicy, true, false, reassert || !hasDisplay);
            if (reassert) {
                lastSwitchTrueMs = now;
                invokePresentationSwitch(true);
            }
            main.postDelayed(this, HEARTBEAT_MS);
        }
    };

    public DimPresentationOwner(Context context) {
        this(context, null);
    }

    public DimPresentationOwner(Context context, DisplayProbe displayProbe) {
        this.appContext = context.getApplicationContext();
        this.displayProbe = displayProbe;
    }

    static String resolvePolicy(DimVisualState state) {
        DimVisualState safe = state == null ? DimVisualState.IDLE_DEFAULT : state;
        switch (safe) {
            case OFF:
                return POLICY_OFF;
            case FULL_THEME:
                return POLICY_THEME;
            case IDLE_THEME:
                return POLICY_FALLBACK;
            case PURE_MAP:
            case MAP_OVERLAY:
            case IDLE_DEFAULT:
            default:
                return POLICY_NORMAL;
        }
    }

    /**
     * Pure reassert decision for THEME/FALLBACK heartbeats.
     * <p>
     * Critical: {@code hasDimDisplay} / {@code presentationReady} only mean Android has a Display 1
     * surface and naviservice thinks the switch was applied. On 820A the MCU can still show an empty
     * center hole (OEM chrome + black) while JimuDimCast paints Display 1 — so "both ready" must
     * NOT silence keep-alive {@code setPresentationToDimSwitch(true)}.
     * <ul>
     *   <li>No Display 1 yet: fast reassert every {@code fastIntervalMs}.</li>
     *   <li>Display 1 present (ready or not): slow keep-alive every {@code slowIntervalMs}.</li>
     * </ul>
     */
    static boolean shouldReassertSwitchOnHeartbeat(
            boolean hasDimDisplay,
            boolean presentationReady,
            long elapsedSinceLastSwitchMs,
            long fastIntervalMs,
            long slowIntervalMs) {
        if (!hasDimDisplay) {
            return elapsedSinceLastSwitchMs >= fastIntervalMs;
        }
        // presentationReady is advisory only; always keep slow MCU mux keep-alive.
        return elapsedSinceLastSwitchMs >= slowIntervalMs;
    }

    private boolean hasDimDisplaySafe() {
        return displayProbe != null && displayProbe.hasDimDisplay();
    }

    public void updateVisualState(DimVisualState state) {
        DimVisualState safe = state == null ? DimVisualState.IDLE_DEFAULT : state;
        String nextPolicy = resolvePolicy(safe);
        String prevPolicy = currentPolicy;
        boolean changed = !initialized || !nextPolicy.equals(prevPolicy);
        if (!changed) {
            return;
        }
        initialized = true;
        currentPolicy = nextPolicy;
        main.removeCallbacks(heartbeatTask);

        if (POLICY_OFF.equals(nextPolicy)) {
            lastSwitchTrueMs = 0L;
            sendPolicy(POLICY_OFF, false, true, false);
            invokePresentationSwitch(false);
        } else if (POLICY_THEME.equals(nextPolicy) || POLICY_FALLBACK.equals(nextPolicy)) {
            // needSwitchOn=true even when Display 1 already exists: Android surface ≠ MCU mux open.
            sendPolicy(nextPolicy, true, false, true);
            // Always assert Switch(true) once on entering THEME/FALLBACK (even if Display 1 pre-exists)
            lastSwitchTrueMs = android.os.SystemClock.elapsedRealtime();
            invokePresentationSwitch(true);
            main.postDelayed(heartbeatTask, HEARTBEAT_MS);
        } else {
            // NORMAL (PURE_MAP / MAP_OVERLAY / IDLE_DEFAULT): always send once so naviservice clears
            // forceOff/theme lease and immediately replies with live amapPresenting snapshot.
            lastSwitchTrueMs = 0L;
            sendPolicy(POLICY_NORMAL, false, false, false);
            if (safe == DimVisualState.IDLE_DEFAULT && !DimDataHub.get().isAmapPresenting()) {
                invokePresentationSwitch(false);
            }
        }
    }

    public void forceOffNow() {
        initialized = true;
        currentPolicy = POLICY_OFF;
        lastSwitchTrueMs = 0L;
        main.removeCallbacks(heartbeatTask);
        sendPolicy(POLICY_OFF, false, true, false);
        invokePresentationSwitch(false);
    }

    /**
     * Unconditionally reasserts DIM HDMI presentation switch back to Display 1.
     * Crucial for wake-up from Suspend-to-RAM (STR), screen-on, and boot autostart
     * when the hardware MCU resets HDMI display back to the OEM cluster graphics.
     */
    public void reassertSwitch() {
        if (POLICY_THEME.equals(currentPolicy) || POLICY_FALLBACK.equals(currentPolicy)) {
            lastSwitchTrueMs = android.os.SystemClock.elapsedRealtime();
            sendPolicy(currentPolicy, true, false, true);
            invokePresentationSwitch(true);
            main.removeCallbacks(heartbeatTask);
            main.postDelayed(heartbeatTask, HEARTBEAT_MS);
            LogUtils.i(TAG, "reassertSwitch invoked for policy=" + currentPolicy);
        }
    }

    public void destroy() {
        main.removeCallbacks(heartbeatTask);
        if (POLICY_THEME.equals(currentPolicy) || POLICY_FALLBACK.equals(currentPolicy)) {
            currentPolicy = POLICY_NORMAL;
            sendPolicy(POLICY_NORMAL, false, false, false);
        }
    }

    private void sendPolicy(String policy, boolean active, boolean forceOff, boolean needSwitchOn) {
        try {
            Intent intent = new Intent(DimNaviStateReceiver.ACTION_NAVI_DIM_OWNERSHIP);
            intent.setPackage(NAVI_PKG);
            intent.putExtra("ownerPkg", appContext.getPackageName());
            intent.putExtra("policy", policy);
            intent.putExtra("active", active);
            intent.putExtra("forceOff", forceOff);
            intent.putExtra("needSwitchOn", needSwitchOn);
            appContext.sendBroadcast(intent, DimNaviStateReceiver.PERMISSION_NAVI);
            LogUtils.i(TAG, "Sent OWNERSHIP policy=" + policy + " active=" + active
                    + " forceOff=" + forceOff + " needSwitchOn=" + needSwitchOn);
        } catch (Throwable t) {
            LogUtils.w(TAG, "sendPolicy failed: " + t.getMessage());
        }
    }

    private void invokePresentationSwitch(boolean on) {
        try {
            if (dimInteraction == null) {
                Class<?> cls = Class.forName("com.ecarx.xui.adaptapi.diminteraction.DimInteraction");
                Method create = cls.getMethod("create", Context.class);
                dimInteraction = create.invoke(null, appContext);
                if (dimInteraction != null) {
                    // Firmware DimInteractionImpl.setPresentationToDimSwitch dereferences static mNaviInteraction
                    // which is lazily initialized only by getNaviInteraction().
                    try {
                        Method getNavi = dimInteraction.getClass().getMethod("getNaviInteraction");
                        getNavi.invoke(dimInteraction);
                    } catch (Throwable ignored) {
                    }
                    setSwitchMethod = dimInteraction.getClass().getMethod(
                            "setPresentationToDimSwitch", int.class, String.class, String.class, boolean.class);
                }
            }
            if (dimInteraction != null && setSwitchMethod != null) {
                String pkg = appContext.getPackageName();
                setSwitchMethod.invoke(dimInteraction, 1, pkg, pkg, on);
                LogUtils.i(TAG, "Requested DIM presentation switch=" + on);
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            LogUtils.w(TAG, "invokePresentationSwitch unavailable: " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
        }
    }
}
