package com.uestcit.jimu.dimcast.service;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.res.Configuration;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.SystemClock;
import com.ecarx.log.LogUtils;
import com.uestcit.jimu.dimcast.R;
import com.uestcit.jimu.dimcast.ble.JimuObdBleManager;
import com.uestcit.jimu.dimcast.bridge.DimDataHub;
import com.uestcit.jimu.dimcast.bridge.DimLyricReceiver;
import com.uestcit.jimu.dimcast.bridge.DimMediaListenerService;
import com.uestcit.jimu.dimcast.bridge.DimNaviStateReceiver;
import com.uestcit.jimu.dimcast.bridge.DimTrafficLightReceiver;
import com.uestcit.jimu.dimcast.bridge.DimVehicleObserver;
import com.uestcit.jimu.dimcast.data.DimPreferences;
import com.uestcit.jimu.dimcast.display.DimOverlayHost;
import com.uestcit.jimu.dimcast.display.DimPresentationOwner;
import com.uestcit.jimu.dimcast.display.DimQuickBallController;
import com.uestcit.jimu.dimcast.mode.DimMode;
import com.uestcit.jimu.dimcast.mode.DimModeController;
import com.uestcit.jimu.dimcast.mode.DimVisualState;
import com.uestcit.jimu.dimcast.theme.DimThemePackageReader;
import com.uestcit.jimu.dimcast.theme.DimThemeRepository;
import com.uestcit.jimu.dimcast.ui.DimCastSettingsActivity;

/**
 * Foreground runtime hosting the DIM overlay engine, strict 4-mode state machine,
 * vehicle signal observer, and optional quick-toggle ball.
 */
public class DimCastService extends Service implements DimDataHub.Listener {
    private static final String TAG = "DimCastService";
    private static final String CHANNEL_ID = "dimcast_runtime";
    private static final int NOTIF_ID = 7531;

    public static final String ACTION_START = "com.uestcit.jimu.dimcast.ACTION_START";
    public static final String ACTION_AUTO_START = "com.uestcit.jimu.dimcast.ACTION_AUTO_START";
    public static final String ACTION_APPLY_PREFS = "com.uestcit.jimu.dimcast.ACTION_APPLY_PREFS";
    public static final String ACTION_SET_MODE = "com.uestcit.jimu.dimcast.ACTION_SET_MODE";
    public static final String ACTION_SET_THEME = "com.uestcit.jimu.dimcast.ACTION_SET_THEME";
    public static final String ACTION_DELETE_THEME = "com.uestcit.jimu.dimcast.ACTION_DELETE_THEME";
    public static final String EXTRA_THEME_FILE_NAME = "themeFileName";
    public static final String EXTRA_THEME_URI = "themeUri";
    public static final String ACTION_SET_IDLE_FALLBACK = "com.uestcit.jimu.dimcast.ACTION_SET_IDLE_FALLBACK";
    public static final String ACTION_SET_OVERLAY_THEME = "com.uestcit.jimu.dimcast.ACTION_SET_OVERLAY_THEME";
    public static final String ACTION_SET_IDLE_THEME = "com.uestcit.jimu.dimcast.ACTION_SET_IDLE_THEME";
    public static final String ACTION_TOGGLE_YIELD = "com.uestcit.jimu.dimcast.ACTION_TOGGLE_YIELD";
    public static final String ACTION_RELOAD_THEMES = "com.uestcit.jimu.dimcast.ACTION_RELOAD_THEMES";
    public static final String ACTION_SYNC_XTZ_DIM = "com.uestcit.jimu.dimcast.ACTION_SYNC_XTZ_DIM";
    public static final String ACTION_QUERY_STATE = "com.uestcit.jimu.dimcast.ACTION_QUERY_STATE";
    public static final String ACTION_STATE_CHANGED = "com.uestcit.jimu.dimcast.ACTION_STATE_CHANGED";
    public static final String ACTION_OBD_CMD = "com.uestcit.jimu.dimcast.ACTION_OBD_CMD";
    public static final String ACTION_OBD_BLE_OTA = "com.uestcit.jimu.dimcast.ACTION_OBD_BLE_OTA";
    public static final String ACTION_SET_OVERSPEED_MODE = "com.uestcit.jimu.dimcast.ACTION_SET_OVERSPEED_MODE";
    public static final String ACTION_TEST_OVERSPEED = "com.uestcit.jimu.dimcast.ACTION_TEST_OVERSPEED";
    public static final String EXTRA_OBD_CMD = "cmd";
    public static final String EXTRA_OBD_LABEL = "label";
    private static final int MAX_OBD_OTA_BYTES = 4 * 1024 * 1024;
    private static final String THEME_MANAGER_PKG = "com.ecarx.thememanager";

    private static volatile DimCastService sInstance;

    public static DimCastService getInstance() {
        return sInstance;
    }

    public static void ensureStarted(Context context) {
        Intent i = new Intent(context, DimCastService.class).setAction(ACTION_START);
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(i);
            } else {
                context.startService(i);
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "ensureStarted failed: " + t.getMessage());
        }
    }

    private final Handler main = new Handler(Looper.getMainLooper());
    private final java.util.concurrent.ExecutorService importExec =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "DimThemeImport");
                t.setDaemon(true);
                return t;
            });
    private DimPreferences prefs;
    private DimThemeRepository themeRepo;
    private DimModeController modeController;
    private DimOverlayHost overlayHost;
    private DimPresentationOwner presentationOwner;
    private DimVehicleObserver vehicleObserver;
    private DimQuickBallController quickBall;
    private DimNaviStateReceiver dynamicNaviReceiver;
    private DimTrafficLightReceiver dynamicTrafficLightReceiver;
    private String loadedThemeId = "";
    private boolean mainHasLyric = true;
    private String lastBroadcastSignature = "";
    private volatile boolean destroyed;

    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;
        startForeground(NOTIF_ID, buildNotification());

        prefs = new DimPreferences(this);
        themeRepo = new DimThemeRepository(this);
        modeController = new DimModeController();
        overlayHost = new DimOverlayHost(this);
        presentationOwner = new DimPresentationOwner(this, overlayHost::hasDimDisplay);
        overlayHost.setOnAttachStateChanged(() -> {
            if (modeController != null) {
                broadcastStateChanged(modeController.resolveVisualState());
            }
        });
        vehicleObserver = new DimVehicleObserver(this);
        quickBall = new DimQuickBallController(this, this::toggleThemeAndMap);

        DimMediaListenerService.ensureEnabled(this);
        DimDataHub.get().addListener(this);
        DimDataHub.get().reloadPrefs(this);
        loadPrefsIntoController();
        ensureThemeLoaded(false);
        if (prefs.getUserMode() != DimMode.OFF) {
            vehicleObserver.start();
            JimuObdBleManager.get(this).ensureAutoConnect();
        }
        registerDynamicReceivers();
        applyEffectiveState();
        requestGenericLyricSync();
        LogUtils.i(TAG, "DimCastService created mode=" + modeController.getUserMode()
                + " idleFallbackToTheme=" + prefs.isIdleFallbackToTheme());
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent != null && intent.getAction() != null) {
            String action = intent.getAction();
            if (ACTION_AUTO_START.equals(action) || ACTION_START.equals(action)) {
                if (!DimMediaListenerService.isEnabled(this)) {
                    LogUtils.w(TAG, "DimMediaListenerService missing on " + action + ", re-enabling");
                    DimMediaListenerService.ensureEnabled(this);
                }
                if (prefs.getUserMode() == DimMode.OFF) {
                    presentationOwner.releaseToOemNormal();
                    if (vehicleObserver != null) vehicleObserver.stop();
                    LogUtils.i(TAG, action + " released to OEM normal and stopping self");
                    stopSelf(startId);
                    return START_NOT_STICKY;
                } else {
                    if (vehicleObserver != null) vehicleObserver.start();
                    applyEffectiveState();
                    if (presentationOwner != null) {
                        presentationOwner.reassertSwitch();
                    }
                }
            } else if (ACTION_SET_MODE.equals(action)) {
                DimMode m = DimMode.fromName(intent.getStringExtra("mode"), null);
                if (m != null) {
                    setUserMode(m);
                }
            } else if (ACTION_SET_THEME.equals(action)) {
                String id = intent.getStringExtra("themeId");
                android.net.Uri uri = extractThemeUri(intent);
                if (uri != null) {
                    importThemeAsync(uri, intent.getStringExtra(EXTRA_THEME_FILE_NAME), ok -> {
                        if (ok && id != null && !id.isEmpty()) setActiveTheme(id);
                    });
                } else if (id != null && !id.isEmpty()) {
                    setActiveTheme(id);
                }
            } else if (ACTION_DELETE_THEME.equals(action)) {
                handleDeleteTheme(
                        intent.getStringExtra("themeId"),
                        intent.getStringExtra(EXTRA_THEME_FILE_NAME));
            } else if (ACTION_SET_IDLE_FALLBACK.equals(action)) {
                setIdleFallbackToTheme(intent.getBooleanExtra("fallbackToTheme", false));
            } else if (ACTION_SET_OVERLAY_THEME.equals(action)) {
                LogUtils.i(TAG, "ACTION_SET_OVERLAY_THEME ignored (overlay now always follows active theme)");
                broadcastStateChanged(modeController.resolveVisualState());
            } else if (ACTION_SET_IDLE_THEME.equals(action)) {
                String legacy = intent.getStringExtra("themeId");
                boolean fb = legacy != null && !legacy.trim().isEmpty();
                LogUtils.i(TAG, "ACTION_SET_IDLE_THEME mapped to binary fallbackToTheme=" + fb);
                setIdleFallbackToTheme(fb);
            } else if (ACTION_TOGGLE_YIELD.equals(action)) {
                LogUtils.i(TAG, "ACTION_TOGGLE_YIELD ignored (autoYieldOnNavi removed; THEME always renders FULL_THEME)");
                broadcastStateChanged(modeController.resolveVisualState());
            } else if (ACTION_RELOAD_THEMES.equals(action)) {
                reloadThemesAndRefresh();
            } else if (ACTION_SYNC_XTZ_DIM.equals(action)) {
                String id = intent.getStringExtra("themeId");
                android.net.Uri uri = extractThemeUri(intent);
                if (uri != null) {
                    importThemeAsync(uri, intent.getStringExtra(EXTRA_THEME_FILE_NAME), ok -> {
                        if (ok) syncFromThemeManager(id);
                        else broadcastStateChanged(modeController.resolveVisualState());
                    });
                } else {
                    syncFromThemeManager(id);
                }
            } else if (ACTION_QUERY_STATE.equals(action)) {
                broadcastStateChanged(modeController.resolveVisualState());
            } else if (ACTION_OBD_CMD.equals(action)) {
                handleExternalObdCmd(intent);
            } else if (ACTION_OBD_BLE_OTA.equals(action)) {
                handleExternalObdBleOta(intent);
            } else if (ACTION_SET_OVERSPEED_MODE.equals(action)) {
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy policy =
                        com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy.fromName(
                                intent.getStringExtra("mode"), null);
                if (policy != null) {
                    setOverspeedAlertPolicy(policy);
                }
            } else if (ACTION_TEST_OVERSPEED.equals(action)) {
                if (intent.getBooleanExtra("stop", false)) {
                    stopOverspeedPreview();
                } else {
                    boolean continuous = intent.getBooleanExtra("continuous", false);
                    long defaultDur = continuous
                            ? com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_CONTINUOUS_PREVIEW_MS
                            : 5_000L;
                    long dur = intent.getLongExtra("durationMs", defaultDur);
                    int level = intent.getIntExtra("level",
                            com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_SEVERE);
                    boolean nightSim = intent.getBooleanExtra("nightSim", false);
                    triggerOverspeedPreview(dur, level, nightSim, continuous);
                }
            } else if (ACTION_APPLY_PREFS.equals(action)) {
                DimDataHub.get().reloadPrefs(this);
                loadPrefsIntoController();
                ensureThemeLoaded(false);
                applyEffectiveState();
            }
        }
        return START_STICKY;
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (vehicleObserver != null) {
            vehicleObserver.updateNightFromConfig(newConfig);
        }
    }

    @Override
    public void onDestroy() {
        destroyed = true;
        sInstance = null;
        main.removeCallbacksAndMessages(null);
        DimDataHub.get().removeListener(this);
        unregisterDynamicReceivers();
        if (quickBall != null) quickBall.hide();
        if (vehicleObserver != null) vehicleObserver.stop();
        if (!settingsActive && JimuObdBleManager.get(this).getState() != JimuObdBleManager.ConnState.OTA_RUNNING) {
            JimuObdBleManager.get(this).disconnect(false);
        }
        if (presentationOwner != null) presentationOwner.destroy();
        if (overlayHost != null) overlayHost.destroy();
        importExec.shutdownNow();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    @Override
    public void onDataChanged(boolean naviChanged) {
        if (destroyed) return;
        if (naviChanged) {
            main.post(() -> {
                if (destroyed || modeController == null) return;
                syncNaviStateIntoController();
                applyEffectiveState();
            });
        } else {
            if (modeController != null) {
                main.post(() -> {
                    if (!destroyed && modeController != null) {
                        syncVehicleFastPolling(modeController.resolveVisualState());
                    }
                });
            }
            if (overlayHost != null) {
                overlayHost.requestRender();
            }
        }
    }

    public void setUserMode(DimMode mode) {
        if (mode == null) return;
        prefs.setUserMode(mode);
        modeController.setUserMode(mode);
        if (quickBall != null) quickBall.updateLabel(mode);
        if (vehicleObserver != null) {
            if (mode == DimMode.OFF && !settingsActive) {
                vehicleObserver.stop();
            } else {
                vehicleObserver.start();
            }
        }
        applyEffectiveState();
        broadcastStateChanged(modeController.resolveVisualState());
    }

    private android.net.Uri extractThemeUri(Intent intent) {
        if (intent == null) return null;
        android.net.Uri uri = intent.getData();
        if (uri == null) {
            try {
                uri = intent.getParcelableExtra(EXTRA_THEME_URI);
            } catch (Throwable ignored) {
            }
        }
        return (uri != null && "content".equalsIgnoreCase(uri.getScheme())) ? uri : null;
    }

    private interface ImportCallback {
        void onDone(boolean ok);
    }

    private void importThemeAsync(android.net.Uri uri, String rawFileName, ImportCallback onDoneMain) {
        final String fileName = (rawFileName == null || rawFileName.trim().isEmpty())
                ? uri.getLastPathSegment() : rawFileName;
        if (importExec.isShutdown() || destroyed) return;
        try {
            importExec.execute(() -> {
                boolean ok = false;
                try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
                    if (is == null) {
                        LogUtils.w(TAG, "URI import failed: openInputStream returned null for " + uri);
                    } else {
                        java.io.File imported = themeRepo.importThemeStream(is, fileName);
                        LogUtils.i(TAG, "Imported theme via content URI into private dir: " + imported.getName());
                        ok = true;
                    }
                } catch (Throwable t) {
                    LogUtils.w(TAG, "URI import failed for " + uri + ": " + t.getMessage());
                }
                if (!ok) {
                    Intent err = new Intent("com.uestcit.jimu.dimcast.ACTION_IMPORT_RESULT");
                    err.setPackage("com.ecarx.thememanager");
                    err.putExtra("ok", false);
                    err.putExtra("fileName", fileName == null ? "" : fileName);
                    try { sendBroadcast(err, DimNaviStateReceiver.PERMISSION_NAVI); } catch (Throwable ignored) {}
                }
                final boolean result = ok;
                if (onDoneMain != null && !destroyed) {
                    main.post(() -> {
                        if (!destroyed) onDoneMain.onDone(result);
                    });
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    private void handleExternalObdCmd(Intent intent) {
        if (intent == null) return;
        String cmd = intent.getStringExtra(EXTRA_OBD_CMD);
        if (cmd == null || cmd.trim().isEmpty()) return;
        String norm = cmd.trim().toUpperCase(java.util.Locale.ROOT);
        JimuObdBleManager mgr = JimuObdBleManager.get(this);
        if ("CONNECT".equals(norm)) {
            mgr.ensureAutoConnect();
        } else if ("DISCONNECT".equals(norm)) {
            mgr.disconnect(true);
        } else if ("WIFI_AP".equals(norm)) {
            mgr.sendWifiCommand("AP");
        } else if ("WIFI_STA".equals(norm)) {
            mgr.sendWifiCommand("STA");
        } else if ("WIFI_APSTA".equals(norm)) {
            mgr.sendWifiCommand("APSTA");
        } else if ("WIFI_OFF".equals(norm)) {
            mgr.sendWifiCommand("OFF");
        } else if ("TELE_ON".equals(norm)) {
            mgr.sendFeatureCommand("TELE:1");
        } else if ("TELE_OFF".equals(norm)) {
            mgr.sendFeatureCommand("TELE:0");
        } else if ("CAP_START".equals(norm)) {
            String lbl = intent.getStringExtra(EXTRA_OBD_LABEL);
            mgr.sendFeatureCommand((lbl != null && !lbl.trim().isEmpty()) ? ("CAP:START:" + lbl.trim()) : "CAP:START:auto");
        } else if ("CAP_STOP".equals(norm)) {
            mgr.sendFeatureCommand("CAP:STOP");
        } else if ("CAP_SAVE60".equals(norm)) {
            mgr.sendFeatureCommand("CAP:SAVE60");
        } else if ("MARK".equals(norm)) {
            String lbl = intent.getStringExtra(EXTRA_OBD_LABEL);
            mgr.sendFeatureCommand("MARK:" + ((lbl != null && !lbl.trim().isEmpty()) ? lbl.trim() : "AUTO_MARK"));
        } else {
            LogUtils.w(TAG, "Unsupported ACTION_OBD_CMD: " + cmd);
        }
    }

    private void handleExternalObdBleOta(Intent intent) {
        android.net.Uri uri = extractThemeUri(intent);
        if (uri == null || importExec.isShutdown() || destroyed) return;
        final String name = uri.getLastPathSegment() != null ? uri.getLastPathSegment() : "ota.jota";
        importExec.execute(() -> {
            try (java.io.InputStream is = getContentResolver().openInputStream(uri)) {
                if (is == null) return;
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                int total = 0;
                while ((n = is.read(buf)) > 0) {
                    total += n;
                    if (total > MAX_OBD_OTA_BYTES) {
                        LogUtils.w(TAG, "ACTION_OBD_BLE_OTA rejected: file > 4MB");
                        return;
                    }
                    bos.write(buf, 0, n);
                }
                JimuObdBleManager.get(this).startBleOta(bos.toByteArray(), name);
            } catch (Throwable t) {
                LogUtils.w(TAG, "ACTION_OBD_BLE_OTA read failed: " + t.getMessage());
            }
        });
    }

    private void handleDeleteTheme(String themeKeyOrId, String fileName) {
        boolean removed = themeRepo.deleteInternalTheme(themeKeyOrId, fileName);
        LogUtils.i(TAG, "DELETE_THEME key=" + themeKeyOrId + " file=" + fileName + " removed=" + removed);
        String curMain = prefs.getThemeId();
        if (!curMain.isEmpty() && !themeRepo.hasTheme(curMain)) {
            prefs.setThemeId(DimPreferences.DEFAULT_THEME_ID);
        }
        ensureThemeLoaded(true);
        applyEffectiveState();
        broadcastStateChanged(modeController.resolveVisualState());
    }

    public void setActiveTheme(String themeId) {
        if (themeId == null || themeId.isEmpty()) {
            return;
        }
        if (!themeRepo.hasTheme(themeId)) {
            themeRepo.reloadCatalog();
        }
        if (themeRepo.hasTheme(themeId)) {
            prefs.setThemeId(themeId);
            ensureThemeLoaded(true);
        } else {
            LogUtils.w(TAG, "SET_THEME kept current theme (not found after reload: requested=" + themeId
                    + " catalogSize=" + themeRepo.listThemes().size() + ")");
        }
        applyEffectiveState();
        broadcastStateChanged(modeController.resolveVisualState());
    }

    public void setIdleFallbackToTheme(boolean fallbackToTheme) {
        prefs.setIdleFallbackToTheme(fallbackToTheme);
        modeController.setIdleFallbackToTheme(fallbackToTheme);
        applyEffectiveState();
        broadcastStateChanged(modeController.resolveVisualState());
    }

    public void setOverspeedAlertPolicy(com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.AlertPolicy policy) {
        if (policy == null) return;
        prefs.setOverspeedAlertPolicy(policy);
        DimDataHub.get().setOverspeedAlertPolicy(policy);
        applyEffectiveState();
    }

    private final Runnable overspeedPreviewExpireTask = () -> {
        if (!destroyed && overlayHost != null) {
            overlayHost.requestRender();
        }
    };

    public void triggerOverspeedPreview(long durationMs) {
        triggerOverspeedPreview(
                durationMs,
                com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.LEVEL_SEVERE,
                false,
                false);
    }

    public boolean triggerOverspeedPreview(long durationMs, int level, boolean nightSim, boolean continuous) {
        long maxDur = continuous
                ? com.uestcit.jimu.dimcast.mode.DimOverspeedEvaluator.MAX_CONTINUOUS_PREVIEW_MS
                : 15_000L;
        long clamped = Math.max(1_000L, Math.min(maxDur, durationMs));
        long until = DimDataHub.get().triggerOverspeedPreview(clamped, level, nightSim, continuous);
        main.removeCallbacks(overspeedPreviewExpireTask);
        if (overlayHost != null) {
            overlayHost.requestRender();
        }
        if (until > 0L) {
            main.postDelayed(overspeedPreviewExpireTask, clamped + 80L);
            return true;
        }
        return false;
    }

    public void stopOverspeedPreview() {
        main.removeCallbacks(overspeedPreviewExpireTask);
        DimDataHub.get().clearOverspeedPreview();
        if (overlayHost != null) {
            overlayHost.requestRender();
        }
    }

    public void reloadThemesAndRefresh() {
        themeRepo.reloadCatalog();
        String curMain = prefs.getThemeId();
        if (!curMain.isEmpty() && !themeRepo.hasTheme(curMain)) {
            prefs.setThemeId(DimPreferences.DEFAULT_THEME_ID);
        }
        ensureThemeLoaded(true);
        applyEffectiveState();
        broadcastStateChanged(modeController.resolveVisualState());
    }

    private void syncFromThemeManager(String themeId) {
        themeRepo.reloadCatalog();
        if (themeId != null && !themeId.isEmpty() && themeRepo.hasTheme(themeId)) {
            prefs.setThemeId(themeId);
            ensureThemeLoaded(true);
            LogUtils.i(TAG, "Synced XTZ DIM theme id=" + themeId);
        } else {
            LogUtils.w(TAG, "SYNC_XTZ_DIM kept current theme (requested=" + themeId
                    + " catalogSize=" + themeRepo.listThemes().size() + ")");
        }
        applyEffectiveState();
        broadcastStateChanged(modeController.resolveVisualState());
    }

    public DimThemeRepository getThemeRepository() {
        return themeRepo;
    }

    public DimVisualState getVisualState() {
        return modeController.resolveVisualState();
    }

    public DimMode getEffectiveMode() {
        return modeController.resolveEffectiveMode();
    }

    public int getShowPresentationOption() {
        return modeController != null
                ? modeController.getShowPresentationOption()
                : DimModeController.SHOW_OPT_UNKNOWN;
    }

    public boolean isAmapPhysicallyVisible() {
        return modeController != null && modeController.isAmapPhysicallyVisible();
    }

    public boolean isOemModeHintForTheme() {
        return modeController != null && modeController.isOemModeHintForTheme();
    }

    public boolean isOverlayThemeMissingLyric() {
        return !mainHasLyric;
    }

    public boolean hasDimDisplay() {
        return overlayHost != null && overlayHost.hasDimDisplay();
    }

    private void toggleThemeAndMap() {
        DimMode cur = prefs.getUserMode();
        DimMode next = (cur == DimMode.THEME) ? DimMode.MAP_OVERLAY : DimMode.THEME;
        setUserMode(next);
    }

    private void loadPrefsIntoController() {
        modeController.setUserMode(prefs.getUserMode());
        modeController.setIdleFallbackToTheme(prefs.isIdleFallbackToTheme());
        syncNaviStateIntoController();
        if (quickBall != null) {
            quickBall.setVisible(prefs.isShowQuickBall(), prefs.getUserMode());
        }
    }

    private void syncNaviStateIntoController() {
        DimDataHub hub = DimDataHub.get();
        modeController.setAmapPresenting(hub.isAmapPresenting());
        modeController.setNavigating(hub.isNavigating());
        modeController.setShowPresentationOption(hub.getShowPresentationOption());
    }

    private void ensureThemeLoaded(boolean forceReload) {
        String wantId = prefs.getThemeId();
        String wantKey = themeRepo.loadThemeKeyFallback(wantId);
        if (forceReload || !wantKey.equals(loadedThemeId)) {
            DimThemePackageReader.LoadedPackage pkg = themeRepo.loadThemeById(wantKey);
            if (pkg != null) {
                loadedThemeId = wantKey;
                mainHasLyric = pkg.model != null && pkg.model.hasOverlayLyricLayer();
                java.io.File videoFile = themeRepo.prepareParkVideoFile(pkg);
                overlayHost.setThemePackage(pkg, videoFile);
                LogUtils.i(TAG, "Loaded theme key=" + loadedThemeId + " id=" + pkg.model.id
                        + " kind=" + pkg.sourceKind + " parkVideo=" + (videoFile != null)
                        + " ovLyric=" + mainHasLyric);
            }
        }
        modeController.setIdleFallbackToTheme(prefs.isIdleFallbackToTheme());
    }

    private boolean settingsActive;
    private boolean lastVehicleFastPolling;

    private void syncVehicleFastPolling(DimVisualState vs) {
        if (vehicleObserver == null || vs == null) return;
        boolean needFast = vs.isDisplayActive() || settingsActive
                || (vs == DimVisualState.PURE_MAP && DimDataHub.get().hasActiveCameraOrNativeOverspeed());
        if (needFast != lastVehicleFastPolling) {
            lastVehicleFastPolling = needFast;
            vehicleObserver.setFastPolling(needFast);
        }
    }

    public void setSettingsActive(boolean active) {
        this.settingsActive = active;
        if (vehicleObserver != null && prefs != null && prefs.getUserMode() == DimMode.OFF) {
            if (active) {
                vehicleObserver.start();
            } else {
                vehicleObserver.stop();
            }
        }
        if (modeController != null) {
            syncVehicleFastPolling(modeController.resolveVisualState());
        }
    }

    private void applyEffectiveState() {
        DimVisualState vs = modeController.resolveVisualState();
        syncVehicleFastPolling(vs);
        overlayHost.setVisualState(vs);
        presentationOwner.updateVisualState(vs);
        String sig = buildStateSignature(vs);
        if (!sig.equals(lastBroadcastSignature)) {
            lastBroadcastSignature = sig;
            LogUtils.i(TAG, "state=" + sig);
            broadcastStateChanged(vs);
        }
    }

    private String buildStateSignature(DimVisualState vs) {
        String mainKey = themeRepo.loadThemeKeyFallback(prefs.getThemeId());
        boolean idleFallback = prefs.isIdleFallbackToTheme();
        boolean amap = DimDataHub.get().isAmapPresenting();
        boolean navi = DimDataHub.get().isNavigating();
        int showOpt = DimDataHub.get().getShowPresentationOption();
        boolean amapVisible = modeController.isAmapPhysicallyVisible();
        boolean oemHint = modeController.isOemModeHintForTheme();
        boolean attached = overlayHost != null && overlayHost.isAttached();
        return prefs.getUserMode().name() + "|" + vs.name()
                + "|" + amap + "|" + navi + "|opt=" + showOpt
                + "|vis=" + amapVisible + "|hint=" + oemHint + "|" + attached
                + "|" + mainKey + "|" + idleFallback
                + "|" + isOverlayThemeMissingLyric();
    }

    private void broadcastStateChanged(DimVisualState vs) {
        DimVisualState safeVs = vs != null ? vs : modeController.resolveVisualState();
        DimMode userMode = prefs.getUserMode();
        DimMode effMode = safeVs.toLegacyEffectiveMode();
        String mainKey = themeRepo.loadThemeKeyFallback(prefs.getThemeId());
        DimThemeRepository.ThemeEntry mainEntry = themeRepo.findEntryExactOrRaw(mainKey);
        String mainId = mainEntry != null ? mainEntry.id : prefs.getThemeId();
        boolean idleFallback = prefs.isIdleFallbackToTheme();
        String idleKey = idleFallback ? mainKey : "";
        boolean amap = DimDataHub.get().isAmapPresenting();
        boolean navi = DimDataHub.get().isNavigating();
        int showOpt = DimDataHub.get().getShowPresentationOption();
        boolean amapVisible = modeController.isAmapPhysicallyVisible();
        boolean oemHint = modeController.isOemModeHintForTheme();
        boolean attached = overlayHost != null && overlayHost.isAttached();
        boolean missingLyric = isOverlayThemeMissingLyric();

        Intent base = new Intent(ACTION_STATE_CHANGED);
        base.putExtra("userMode", userMode.name());
        base.putExtra("effectiveMode", effMode.name());
        base.putExtra("visualState", safeVs.name());
        base.putExtra("amapPresenting", amap);
        base.putExtra("navigating", navi);
        base.putExtra("showPresentationOption", showOpt);
        base.putExtra("amapPhysicallyVisible", amapVisible);
        base.putExtra("oemModeHintForTheme", oemHint);
        base.putExtra("overlayAttached", attached);
        base.putExtra("overlayMissingLyric", missingLyric);
        base.putExtra("idleFallbackToTheme", idleFallback);
        base.putExtra("themeId", mainId);
        base.putExtra("themeKey", mainKey);
        base.putExtra("overlayThemeKey", "");
        base.putExtra("idleThemeKey", idleKey);

        try {
            Intent toTm = new Intent(base);
            toTm.setPackage(THEME_MANAGER_PKG);
            sendBroadcast(toTm);
        } catch (Throwable ignored) {
        }
        try {
            // Permission-gated broadcast for authorized dynamic observers (no hardcoded package names).
            Intent toObs = new Intent(base);
            sendBroadcast(toObs, DimNaviStateReceiver.PERMISSION_NAVI);
        } catch (Throwable ignored) {
        }
        lastBroadcastSignature = buildStateSignature(safeVs);
    }

    private void requestGenericLyricSync() {
        try {
            Intent req = new Intent(DimLyricReceiver.ACTION_REQUEST_SYNC);
            req.putExtra("pkg", getPackageName());
            sendBroadcast(req, DimLyricReceiver.PERMISSION_MEDIACENTER);
        } catch (Throwable ignored) {
        }
    }

    private void registerDynamicReceivers() {
        try {
            if (dynamicNaviReceiver == null) {
                dynamicNaviReceiver = new DimNaviStateReceiver();
                IntentFilter naviFilter = new IntentFilter(DimNaviStateReceiver.ACTION_NAVI_DIM_STATE);
                registerReceiver(dynamicNaviReceiver, naviFilter, DimNaviStateReceiver.PERMISSION_NAVI, main);
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "register dynamicNaviReceiver failed: " + t.getMessage());
            dynamicNaviReceiver = null;
        }
        try {
            if (dynamicTrafficLightReceiver == null) {
                dynamicTrafficLightReceiver = new DimTrafficLightReceiver();
                IntentFilter tlFilter = new IntentFilter(DimTrafficLightReceiver.ACTION_AMAP_BROADCAST_SEND);
                // Unpermissioned to match ecarx.naviservice and receive Amap / r28 .so 60073 broadcasts concurrently.
                registerReceiver(dynamicTrafficLightReceiver, tlFilter, null, main);
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "register dynamicTrafficLightReceiver failed: " + t.getMessage());
            dynamicTrafficLightReceiver = null;
        }
    }

    private void unregisterDynamicReceivers() {
        if (dynamicNaviReceiver != null) {
            try { unregisterReceiver(dynamicNaviReceiver); } catch (Throwable ignored) {}
            dynamicNaviReceiver = null;
        }
        if (dynamicTrafficLightReceiver != null) {
            try { unregisterReceiver(dynamicTrafficLightReceiver); } catch (Throwable ignored) {}
            dynamicTrafficLightReceiver = null;
        }
    }

    private Notification buildNotification() {
        NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            NotificationChannel ch = new NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.notif_channel_name),
                    NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
        }
        Intent open = new Intent(this, DimCastSettingsActivity.class);
        PendingIntent pi = PendingIntent.getActivity(
                this, 0, open,
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.M
                        ? (PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)
                        : PendingIntent.FLAG_UPDATE_CURRENT);
        Notification.Builder b = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_dimcast_notif)
                .setContentTitle(getString(R.string.app_name))
                .setContentText(getString(R.string.notif_running))
                .setContentIntent(pi)
                .setOngoing(true)
                .build();
    }
}
