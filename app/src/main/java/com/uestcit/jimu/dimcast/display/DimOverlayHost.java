package com.uestcit.jimu.dimcast.display;

import android.content.Context;
import android.graphics.PixelFormat;
import android.hardware.display.DisplayManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.Display;
import android.view.Gravity;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.FrameLayout;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.bridge.DimDataHub;
import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimSafetyGate;
import com.uestcit.jimu.dimcast.mode.DimVisualState;
import com.uestcit.jimu.dimcast.signal.SignalKey;
import com.uestcit.jimu.dimcast.theme.DimThemeModel;
import com.uestcit.jimu.dimcast.theme.DimThemePackageReader;
import com.uestcit.jimu.dimcast.theme.TightBoundsCalculator;
import java.io.File;

/**
 * Single reused Window/View overlay host strictly targeting physical DIM {@code Display 1}.
 * <ul>
 *   <li>{@code MAP_OVERLAY}: tight union bounding box ({@code TRANSLUCENT}, ~0.5 MB gralloc)</li>
 *   <li>{@code FULL_THEME} / {@code IDLE_THEME}: fullscreen {@code 1920x720} ({@code OPAQUE})</li>
 *   <li>{@code OFF} / {@code PURE_MAP} / {@code IDLE_DEFAULT}: detached cleanly (0 gralloc, 0 FPS)</li>
 * </ul>
 */
public final class DimOverlayHost {
    private static final String TAG = "DimOverlayHost";
    private static final long FAST_TICK_MS = 50L;   // 20 FPS max for karaoke lyric / spin
    private static final long MIN_RENDER_INTERVAL_MS = FAST_TICK_MS; // 20 FPS coalescing cap for high-rate signal ingress
    private static final long SLOW_TICK_MS = 1000L; // 1 Hz for clock
    private static final long MISSING_DISPLAY_WARN_INTERVAL_MS = 15_000L;

    private final Context appContext;
    private final DisplayManager displayManager;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Runnable onAttachStateChanged;
    private long lastMissingDisplayWarnMs;
    private boolean renderCoalescedPending;
    private long lastRenderElapsedMs;

    private Display dimDisplay;
    private WindowManager dimWm;
    private FrameLayout rootView;
    private DimParkVideoController parkVideo;
    private DimSceneView sceneView;
    private boolean attached;
    private WindowManager.LayoutParams lastLp;

    private DimVisualState currentState = DimVisualState.OFF;
    private DimThemePackageReader.LoadedPackage themePkg;
    private DimThemePackageReader.LoadedPackage boundScenePkg;
    private File parkVideoFile;
    private int lastWinX = -1, lastWinY = -1, lastWinW = -1, lastWinH = -1, lastFormat = -1;

    private final DisplayManager.DisplayListener displayListener = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int displayId) {
            if (findDimDisplay() != null) {
                renderNow();
            }
        }

        @Override
        public void onDisplayRemoved(int displayId) {
            if (dimDisplay != null && dimDisplay.getDisplayId() == displayId) {
                LogUtils.w(TAG, "DIM display removed id=" + displayId + " state=" + currentState);
                detachWindow();
                dimDisplay = null;
                dimWm = null;
            }
        }

        @Override
        public void onDisplayChanged(int displayId) {
            if (dimDisplay != null && dimDisplay.getDisplayId() == displayId) {
                renderNow();
            }
        }
    };

    private final Runnable tickTask = new Runnable() {
        @Override
        public void run() {
            if (!stateUsesOverlay(currentState) || !attached) {
                return;
            }
            renderNow();
        }
    };

    private final Runnable coalescedRenderTask = new Runnable() {
        @Override
        public void run() {
            renderCoalescedPending = false;
            if (!stateUsesOverlay(currentState)) {
                return;
            }
            renderNow();
        }
    };

    public DimOverlayHost(Context context) {
        this.appContext = context.getApplicationContext();
        this.displayManager = (DisplayManager) appContext.getSystemService(Context.DISPLAY_SERVICE);
        if (displayManager != null) {
            displayManager.registerDisplayListener(displayListener, main);
        }
        findDimDisplay();
    }

    public void setThemePackage(DimThemePackageReader.LoadedPackage pkg) {
        setThemePackage(pkg, null);
    }

    public void setThemePackage(DimThemePackageReader.LoadedPackage pkg, File videoFile) {
        this.themePkg = pkg;
        this.parkVideoFile = videoFile;
        syncScenePackage();
        renderNow();
    }

    private DimThemePackageReader.LoadedPackage activePackageForState(DimVisualState state) {
        return themePkg;
    }

    private File activeParkVideoForState(DimVisualState state) {
        return state.isFullscreenTheme() ? parkVideoFile : null;
    }

    private static boolean stateUsesOverlay(DimVisualState state) {
        return state == DimVisualState.FULL_THEME
                || state == DimVisualState.IDLE_THEME
                || state == DimVisualState.MAP_OVERLAY;
    }

    private void syncScenePackage() {
        DimThemePackageReader.LoadedPackage target = activePackageForState(currentState);
        if (sceneView != null && target != null && target != boundScenePkg) {
            boundScenePkg = target;
            sceneView.setThemePackage(target);
        }
    }

    public void setVisualState(DimVisualState state) {
        DimVisualState next = state == null ? DimVisualState.OFF : state;
        boolean leavingFullscreen = currentState.isFullscreenTheme() && !next.isFullscreenTheme();
        this.currentState = next;
        if (leavingFullscreen) {
            if (parkVideo != null) {
                parkVideo.setAllowed(false);
            }
            if (sceneView != null) {
                sceneView.setVideoUnderlayActive(false);
                sceneView.releaseBitmaps();
            }
        }
        main.removeCallbacks(tickTask);
        renderNow();
    }

    public boolean isAttached() {
        return attached;
    }

    public void setOnAttachStateChanged(Runnable listener) {
        this.onAttachStateChanged = listener;
    }

    private void notifyAttachStateChanged() {
        Runnable cb = this.onAttachStateChanged;
        if (cb != null) {
            try {
                cb.run();
            } catch (Throwable ignored) {
            }
        }
    }

    public void requestRender() {
        main.post(() -> {
            if (renderCoalescedPending || !stateUsesOverlay(currentState)) {
                return;
            }
            long now = android.os.SystemClock.elapsedRealtime();
            long elapsed = now - lastRenderElapsedMs;
            if (lastRenderElapsedMs == 0L || elapsed < 0L || elapsed >= MIN_RENDER_INTERVAL_MS) {
                renderNow();
            } else {
                renderCoalescedPending = true;
                main.postDelayed(coalescedRenderTask, MIN_RENDER_INTERVAL_MS - elapsed);
            }
        });
    }

    /** Pure-Java helper deciding render delay (0 = render now, &gt;0 = coalesce delay ms). */
    public static long computeCoalesceDelayMs(long lastRenderMs, long nowMs, long minIntervalMs) {
        if (minIntervalMs <= 0L || lastRenderMs <= 0L || nowMs < lastRenderMs) {
            return 0L;
        }
        long elapsed = nowMs - lastRenderMs;
        return elapsed >= minIntervalMs ? 0L : (minIntervalMs - elapsed);
    }

    public void destroy() {
        main.removeCallbacks(tickTask);
        main.removeCallbacks(coalescedRenderTask);
        renderCoalescedPending = false;
        detachWindow();
        if (displayManager != null) {
            try {
                displayManager.unregisterDisplayListener(displayListener);
            } catch (Throwable ignored) {
            }
        }
        if (parkVideo != null) {
            parkVideo.releaseAll();
            parkVideo = null;
        }
        if (sceneView != null) {
            sceneView.releaseBitmaps();
            sceneView = null;
        }
        rootView = null;
    }

    public boolean hasDimDisplay() {
        return findDimDisplay() != null;
    }

    private Display findDimDisplay() {
        if (dimDisplay != null && dimDisplay.isValid()) {
            return dimDisplay;
        }
        if (displayManager == null) return null;
        Display[] displays = displayManager.getDisplays();
        Display candidate = null;
        for (Display d : displays) {
            if (d == null || d.getDisplayId() == Display.DEFAULT_DISPLAY) continue;
            if (d.getDisplayId() == 1) {
                candidate = d;
                break;
            }
            if (candidate == null) {
                candidate = d;
            }
        }
        if (candidate == null) {
            if (dimDisplay != null && !dimDisplay.isValid()) {
                detachWindow();
                dimDisplay = null;
                dimWm = null;
            }
            return null;
        }
        if (dimDisplay == null || !dimDisplay.isValid() || candidate.getDisplayId() != dimDisplay.getDisplayId()) {
            detachWindow();
            if (parkVideo != null) {
                parkVideo.releaseAll();
            }
            dimDisplay = candidate;
            Context dCtx = appContext.createDisplayContext(candidate);
            dimWm = (WindowManager) dCtx.getSystemService(Context.WINDOW_SERVICE);
            rootView = new FrameLayout(dCtx);
            sceneView = new DimSceneView(dCtx);
            parkVideo = new DimParkVideoController(dCtx, rendering -> {
                if (sceneView != null) {
                    sceneView.setVideoUnderlayActive(rendering);
                }
            });
            FrameLayout.LayoutParams full = new FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT);
            rootView.addView(parkVideo.getView(), full);
            rootView.addView(sceneView, full);
            DimThemePackageReader.LoadedPackage initial = activePackageForState(currentState);
            if (initial != null) {
                boundScenePkg = initial;
                sceneView.setThemePackage(boundScenePkg);
                parkVideo.setVideoFile(activeParkVideoForState(currentState));
            }
            lastMissingDisplayWarnMs = 0L;
            LogUtils.i(TAG, "Bound DIM display id=" + candidate.getDisplayId()
                    + " name=" + candidate.getName());
        }
        return dimDisplay;
    }

    private void warnMissingDimDisplayThrottled(boolean hasPkg, boolean canDraw) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (lastMissingDisplayWarnMs > 0L && now - lastMissingDisplayWarnMs < MISSING_DISPLAY_WARN_INTERVAL_MS) {
            return;
        }
        lastMissingDisplayWarnMs = now;
        StringBuilder sb = new StringBuilder();
        if (displayManager != null) {
            Display[] displays = displayManager.getDisplays();
            sb.append("count=").append(displays.length).append(" [");
            for (int i = 0; i < displays.length; i++) {
                Display d = displays[i];
                if (i > 0) sb.append(", ");
                if (d == null) {
                    sb.append("null");
                } else {
                    sb.append("id=").append(d.getDisplayId())
                            .append(" name=").append(d.getName())
                            .append(" state=").append(d.getState())
                            .append(" valid=").append(d.isValid());
                }
            }
            sb.append(']');
        } else {
            sb.append("displayManager=null");
        }
        LogUtils.w(TAG, "DIM display unavailable for attach state=" + currentState
                + " hasPkg=" + hasPkg + " canDraw=" + canDraw + " displays=" + sb);
    }

    private void renderNow() {
        main.removeCallbacks(coalescedRenderTask);
        renderCoalescedPending = false;
        lastRenderElapsedMs = android.os.SystemClock.elapsedRealtime();
        if (!stateUsesOverlay(currentState)) {
            lastMissingDisplayWarnMs = 0L;
            detachWindow();
            return;
        }
        DimThemePackageReader.LoadedPackage renderPkg = activePackageForState(currentState);
        if (renderPkg == null) {
            detachWindow();
            return;
        }
        boolean canDraw = Settings.canDrawOverlays(appContext);
        if (!canDraw) {
            LogUtils.w(TAG, "SYSTEM_ALERT_WINDOW not granted");
            detachWindow();
            return;
        }
        if (findDimDisplay() == null || dimWm == null || rootView == null || sceneView == null) {
            warnMissingDimDisplayThrottled(true, canDraw);
            return;
        }

        syncScenePackage();
        DimDataSnapshot snap = DimDataHub.get().snapshot();
        DimThemeModel model = renderPkg.model;

        File activeVid = activeParkVideoForState(currentState);
        boolean allowParkVideo = activeVid != null && DimSafetyGate.isParkVideoAllowed(
                currentState, snap,
                DimDataHub.get().getSignalTrust(SignalKey.SPEED_KMH),
                DimDataHub.get().getSignalTrust(SignalKey.GEAR));
        if (parkVideo != null) {
            parkVideo.setVideoFile(activeVid);
            parkVideo.setAllowed(allowParkVideo);
        }
        if (!allowParkVideo) {
            sceneView.setVideoUnderlayActive(false);
        }

        int winX, winY, winW, winH, format;
        DimMode sceneMode;
        if (currentState.isFullscreenTheme()) {
            winX = 0;
            winY = 0;
            winW = model.width;
            winH = model.height;
            format = model.hasThemeMapLayer() ? PixelFormat.TRANSLUCENT : PixelFormat.OPAQUE;
            sceneMode = DimMode.THEME;
        } else {
            if (model.hasActiveOverlayViewport()) {
                winX = 0;
                winY = 0;
                winW = model.width;
                winH = model.height;
                format = PixelFormat.TRANSLUCENT;
                sceneMode = DimMode.MAP_OVERLAY;
            } else {
                TightBoundsCalculator.Bounds b = TightBoundsCalculator.compute(
                        model.mapOverlayLayers, snap, model.width, model.height, 4);
                if (b.isEmpty()) {
                    main.removeCallbacks(tickTask);
                    detachWindow();
                    return;
                }
                winX = b.x;
                winY = b.y;
                winW = b.w;
                winH = b.h;
                format = PixelFormat.TRANSLUCENT;
                sceneMode = DimMode.MAP_OVERLAY;
            }
        }

        attachOrUpdateWindow(winX, winY, winW, winH, format);
        sceneView.setRenderState(sceneMode, winX, winY, snap, DimDataHub.get().getCoverArt());

        main.removeCallbacks(tickTask);
        long delay = computeNextTickMs();
        if (delay > 0L) {
            main.postDelayed(tickTask, delay);
        }
    }

    private void attachOrUpdateWindow(int x, int y, int w, int h, int format) {
        if (attached && x == lastWinX && y == lastWinY && w == lastWinW && h == lastWinH && format == lastFormat) {
            return;
        }
        WindowManager.LayoutParams lp = lastLp != null ? lastLp : new WindowManager.LayoutParams(
                w, h,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                format);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        lp.x = x;
        lp.y = y;
        lp.width = w;
        lp.height = h;
        lp.format = format;
        lp.setTitle("JimuDimCast");
        lastLp = lp;

        boolean wasAttached = attached;
        try {
            if (!attached) {
                dimWm.addView(rootView, lp);
                attached = true;
                lastMissingDisplayWarnMs = 0L;
                LogUtils.i(TAG, "Overlay attached " + w + "x" + h + "@(" + x + "," + y + ") fmt=" + format
                        + " state=" + currentState);
            } else {
                dimWm.updateViewLayout(rootView, lp);
            }
            lastWinX = x;
            lastWinY = y;
            lastWinW = w;
            lastWinH = h;
            lastFormat = format;
        } catch (Throwable t) {
            LogUtils.w(TAG, "Overlay attach/update failed: " + t.getMessage());
            if (parkVideo != null) {
                parkVideo.setAllowed(false);
            }
            if (sceneView != null) {
                sceneView.setVideoUnderlayActive(false);
            }
            if (attached && dimWm != null && rootView != null) {
                try { dimWm.removeViewImmediate(rootView); } catch (Throwable ignored) {}
            }
            attached = false;
            lastWinX = -1;
            lastWinY = -1;
            lastWinW = -1;
            lastWinH = -1;
            lastFormat = -1;
        }
        if (attached != wasAttached) {
            notifyAttachStateChanged();
        }
    }

    private void detachWindow() {
        boolean wasAttached = attached;
        if (parkVideo != null) {
            parkVideo.setAllowed(false);
        }
        if (sceneView != null) {
            sceneView.setVideoUnderlayActive(false);
        }
        if (attached && dimWm != null && rootView != null) {
            try {
                dimWm.removeViewImmediate(rootView);
                LogUtils.i(TAG, "Overlay detached state=" + currentState);
            } catch (Throwable ignored) {
            }
        }
        attached = false;
        lastWinX = -1;
        lastWinY = -1;
        lastWinW = -1;
        lastWinH = -1;
        lastFormat = -1;
        main.removeCallbacks(tickTask);
        main.removeCallbacks(coalescedRenderTask);
        renderCoalescedPending = false;
        if (wasAttached) {
            notifyAttachStateChanged();
        }
    }

    private boolean isParkVideoActive() {
        return parkVideo != null && currentState.isFullscreenTheme() && parkVideoFile != null
                && DimSafetyGate.isParkVideoAllowed(
                        currentState, DimDataHub.get().snapshot(),
                        DimDataHub.get().getSignalTrust(SignalKey.SPEED_KMH),
                        DimDataHub.get().getSignalTrust(SignalKey.GEAR));
    }

    private long computeNextTickMs() {
        if (!stateUsesOverlay(currentState) || !attached) {
            return 0L;
        }
        DimThemePackageReader.LoadedPackage pkg = activePackageForState(currentState);
        DimThemeModel model = pkg != null ? pkg.model : null;
        boolean isOverlay = !currentState.isFullscreenTheme();
        if (model != null && DimDataHub.get().needsFastTick() && model.hasAnimatedLayer(isOverlay)) {
            if (!isOverlay || DimSafetyGate.isAmbientAnimationAllowed(DimDataHub.get().snapshot())) {
                return FAST_TICK_MS;
            }
        }
        if (model != null && model.hasClockLayer(isOverlay, true)) {
            return SLOW_TICK_MS;
        }
        if (isParkVideoActive()) {
            return SLOW_TICK_MS;
        }
        if (model != null && model.hasClockLayer(isOverlay, false)) {
            long now = System.currentTimeMillis();
            return Math.max(1000L, 60_000L - (now % 60_000L) + 50L);
        }
        return 0L;
    }
}
