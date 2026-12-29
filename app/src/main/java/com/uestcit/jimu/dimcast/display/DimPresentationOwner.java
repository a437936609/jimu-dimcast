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
 * Coordinates DIM HDMI ownership & theme lease with {@code ecarx.naviservice}
 * and wakes/closes Display 1 via {@code DimInteraction.setPresentationToDimSwitch}.
 * <p>
 * Note: On 820A firmware ({@code DimInteractionImpl}), {@code setPresentationToDimSwitch}
 * takes only a global boolean {@code on} (ignoring {@code pkg/cls}). Policies:
 * <ul>
 *   <li>{@code THEME}: lease keeps HDMI {@code ON} and suppresses {@code naviservice OFF}</li>
 *   <li>{@code FALLBACK}: lease keeps HDMI {@code ON} for idle theme while still letting Amap report {@code amapPresenting}</li>
 *   <li>{@code NORMAL}: used by {@code OFF} (原车仪表), {@code PURE_MAP}, {@code MAP_OVERLAY}, and
 *       {@code IDLE_DEFAULT}; releases theme lease (and clears any legacy {@code forceOff} on older
 *       {@code naviservice}) so {@code naviservice} restores Amap / 3-finger fly-screen when ready or
 *       releases theme HDMI to OEM cluster when idle (never {@code Switch(true)} blindly on empty
 *       Display 1, which would expose Android's 1280×720 IVI mirror)</li>
 * </ul>
 */
public final class DimPresentationOwner {
    public interface DisplayProbe {
        boolean hasDimDisplay();
    }

    private static final String TAG = "DimPresOwner";
    private static final String NAVI_PKG = "ecarx.naviservice";
    private static final String DEFAULT_AMAP_PKG = "com.autonavi.amapauto";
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
    private DimVisualState currentState;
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
            sendPolicy(currentPolicy, true, false, !hasDisplay);
            long now = android.os.SystemClock.elapsedRealtime();
            boolean presentationReady = DimDataHub.get().isPresentationReady();
            if (shouldReassertSwitchOnHeartbeat(
                    hasDisplay,
                    presentationReady,
                    now - lastSwitchTrueMs,
                    FAST_REASSERT_INTERVAL_MS,
                    SWITCH_REASSERT_INTERVAL_MS)) {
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
            case FULL_THEME:
                return POLICY_THEME;
            case IDLE_THEME:
                return POLICY_FALLBACK;
            case OFF:
            case PURE_MAP:
            case MAP_OVERLAY:
            case IDLE_DEFAULT:
            default:
                return POLICY_NORMAL;
        }
    }

    /**
     * Pure decision: whether an outgoing {@link #POLICY_NORMAL} ownership broadcast should carry
     * {@code leavingTheme=true} so {@code naviservice} atomically releases a theme-held HDMI slot
     * when Amap is not presenting (without risking killing a live Amap session on cold start or
     * {@code MAP_OVERLAY/PURE_MAP -> OFF}).
     */
    static boolean shouldMarkLeavingTheme(
            boolean wasInitialized, String prevPolicy, String nextPolicy) {
        return wasInitialized
                && POLICY_NORMAL.equals(nextPolicy)
                && (POLICY_THEME.equals(prevPolicy) || POLICY_FALLBACK.equals(prevPolicy));
    }

    /**
     * Pure reassert decision for THEME/FALLBACK heartbeats:
     * <ul>
     *   <li>No Display 1 yet: fast reassert every {@code fastIntervalMs} regardless of {@code presentationReady}.</li>
     *   <li>Display 1 present but naviservice still reports not ready: slow fallback every {@code slowIntervalMs}.</li>
     *   <li>Both ready: steady state, zero switch spam.</li>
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
        if (!presentationReady) {
            return elapsedSinceLastSwitchMs >= slowIntervalMs;
        }
        return false;
    }

    private boolean hasDimDisplaySafe() {
        return displayProbe != null && displayProbe.hasDimDisplay();
    }

    /**
     * Decides whether {@link DimPresentationOwner} itself should invoke {@code Switch(false)}
     * when entering {@link DimVisualState#IDLE_DEFAULT}:
     * <ul>
     *   <li>{@code MAP_OVERLAY / PURE_MAP -> IDLE_DEFAULT} ({@code amapPresenting=false}): returns
     *       {@code true} to reinforce {@code naviAppOff} so the cluster returns to OEM graphics.</li>
     *   <li>Cold start ({@code !initialized}): returns {@code false} — {@link DimDataHub} starts
     *       with {@code amapPresenting=false} before receiving {@code dim.STATE}, so calling
     *       {@code Switch(false)} on startup/update would kill a live Amap cluster projection.</li>
     *   <li>{@code OFF / FULL_THEME / IDLE_THEME -> IDLE_DEFAULT}: returns {@code false} — the
     *       accompanying {@code POLICY_NORMAL} broadcast delegates atomic decision to
     *       {@code naviservice} (either restore ready Amap via {@code Switch(true)} or release
     *       theme via {@code Switch(false)}), eliminating cross-process switch races.</li>
     * </ul>
     */
    static boolean shouldInvokeSwitchOffOnStateChange(
            boolean initialized,
            DimVisualState prevState,
            DimVisualState nextState,
            boolean amapPresenting) {
        if (!initialized || nextState != DimVisualState.IDLE_DEFAULT || amapPresenting) {
            return false;
        }
        return prevState == DimVisualState.MAP_OVERLAY || prevState == DimVisualState.PURE_MAP;
    }

    public void updateVisualState(DimVisualState state) {
        DimVisualState safe = state == null ? DimVisualState.IDLE_DEFAULT : state;
        String nextPolicy = resolvePolicy(safe);
        String prevPolicy = currentPolicy;
        DimVisualState prevState = currentState;
        boolean wasInitialized = initialized;
        boolean policyChanged = !wasInitialized || !nextPolicy.equals(prevPolicy);
        boolean stateChanged = !wasInitialized || safe != prevState;
        if (!policyChanged && !stateChanged) {
            return;
        }
        initialized = true;
        currentState = safe;
        currentPolicy = nextPolicy;
        main.removeCallbacks(heartbeatTask);

        if (POLICY_THEME.equals(nextPolicy) || POLICY_FALLBACK.equals(nextPolicy)) {
            if (policyChanged) {
                boolean hasDisplay = hasDimDisplaySafe();
                sendPolicy(nextPolicy, true, false, !hasDisplay);
                // Always assert Switch(true) once on entering THEME/FALLBACK (even if Display 1 pre-exists)
                lastSwitchTrueMs = android.os.SystemClock.elapsedRealtime();
                invokePresentationSwitch(true);
            }
            main.postDelayed(heartbeatTask, HEARTBEAT_MS);
        } else {
            // NORMAL (OFF / PURE_MAP / MAP_OVERLAY / IDLE_DEFAULT): send OWNERSHIP whenever entering
            // NORMAL so naviservice clears any legacy forceOff/theme lease, restores Amap if ready or
            // releases theme HDMI, and immediately replies with live amapPresenting snapshot. Never
            // Switch(true) blindly on IDLE_DEFAULT (empty Display 1 mirrors IVI), and never Switch(false)
            // on OFF (which would kill OEM Amap cast & 3-finger fly-screen).
            lastSwitchTrueMs = 0L;
            if (policyChanged) {
                boolean leavingTheme = shouldMarkLeavingTheme(wasInitialized, prevPolicy, nextPolicy);
                sendPolicy(POLICY_NORMAL, false, false, false, leavingTheme);
            }
            if (shouldInvokeSwitchOffOnStateChange(
                    wasInitialized, prevState, safe, DimDataHub.get().isAmapPresenting())) {
                invokePresentationSwitch(false);
            }
        }
    }

    /**
     * Releases any active theme lease (or legacy {@code forceOff} on older {@code naviservice}) back
     * to OEM normal behavior without invoking {@code Switch(false)}, preserving native Amap cluster
     * cast and 3-finger fly-screen.
     */
    public void releaseToOemNormal() {
        boolean wasInitialized = initialized;
        String prevPolicy = currentPolicy;
        boolean leavingTheme = shouldMarkLeavingTheme(wasInitialized, prevPolicy, POLICY_NORMAL);
        boolean needSend = !wasInitialized || !POLICY_NORMAL.equals(prevPolicy);
        initialized = true;
        currentState = DimVisualState.OFF;
        currentPolicy = POLICY_NORMAL;
        lastSwitchTrueMs = 0L;
        main.removeCallbacks(heartbeatTask);
        if (needSend) {
            sendPolicy(POLICY_NORMAL, false, false, false, leavingTheme);
        }
    }

    /**
     * Unconditionally reasserts DIM HDMI presentation switch back to Display 1.
     * Crucial for wake-up from Suspend-to-RAM (STR), screen-on, and boot autostart
     * when the hardware MCU resets HDMI display back to the OEM cluster graphics.
     */
    public void reassertSwitch() {
        if (POLICY_THEME.equals(currentPolicy) || POLICY_FALLBACK.equals(currentPolicy)) {
            lastSwitchTrueMs = android.os.SystemClock.elapsedRealtime();
            boolean hasDisplay = hasDimDisplaySafe();
            sendPolicy(currentPolicy, true, false, !hasDisplay);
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
            sendPolicy(POLICY_NORMAL, false, false, false, true);
        }
    }

    private void sendPolicy(String policy, boolean active, boolean forceOff, boolean needSwitchOn) {
        sendPolicy(policy, active, forceOff, needSwitchOn, false);
    }

    private void sendPolicy(
            String policy, boolean active, boolean forceOff, boolean needSwitchOn, boolean leavingTheme) {
        try {
            Intent intent = new Intent(DimNaviStateReceiver.ACTION_NAVI_DIM_OWNERSHIP);
            intent.setPackage(NAVI_PKG);
            intent.putExtra("ownerPkg", appContext.getPackageName());
            intent.putExtra("policy", policy);
            intent.putExtra("active", active);
            intent.putExtra("forceOff", forceOff);
            intent.putExtra("needSwitchOn", needSwitchOn);
            if (leavingTheme) {
                intent.putExtra("leavingTheme", true);
            }
            appContext.sendBroadcast(intent, DimNaviStateReceiver.PERMISSION_NAVI);
            LogUtils.i(TAG, "Sent OWNERSHIP policy=" + policy + " active=" + active
                    + " forceOff=" + forceOff + " needSwitchOn=" + needSwitchOn
                    + (leavingTheme ? " leavingTheme=true" : ""));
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
                // Match ecarx.naviservice when turning OFF so the OEM cluster reliably drops HDMI presentation.
                String pkg = on ? appContext.getPackageName() : DEFAULT_AMAP_PKG;
                setSwitchMethod.invoke(dimInteraction, 1, pkg, pkg, on);
                LogUtils.i(TAG, "Requested DIM presentation switch=" + on + " pkg=" + pkg);
            }
        } catch (Throwable t) {
            Throwable cause = t.getCause() != null ? t.getCause() : t;
            LogUtils.w(TAG, "invokePresentationSwitch unavailable: " + cause.getClass().getSimpleName() + ": " + cause.getMessage());
        }
    }
}
