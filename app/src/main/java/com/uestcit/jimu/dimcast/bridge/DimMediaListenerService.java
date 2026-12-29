package com.uestcit.jimu.dimcast.bridge;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.drawable.Drawable;
import android.media.MediaMetadata;
import android.net.Uri;
import android.media.session.MediaController;
import android.media.session.MediaSessionManager;
import android.media.session.PlaybackState;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;
import android.text.TextUtils;
import com.ecarx.log.LogUtils;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Standard Android {@link NotificationListenerService} + {@link MediaSessionManager} bridge.
 * Works generically with ANY media player (Jimu Music, NetEase, QQ Music, Kugou, Soda, Bluetooth AVRCP).
 */
public class DimMediaListenerService extends NotificationListenerService {
    private static final String TAG = "DimMediaListener";
    private static final String[] LYRIC_METADATA_KEYS = {
            "android.media.metadata.LYRIC",
            "LYRIC",
            "lyric",
            "lyrics",
            "com.tencent.qqmusic.LYRIC",
            "com.netease.cloudmusic.LYRIC"
    };

    private MediaSessionManager sessionManager;
    private MediaController activeController;
    private String lastTrackSignature = "";
    private String lastArtSignature = "";
    private Bitmap lastLoadedArt;
    private volatile boolean alive;
    private final Handler main = new Handler(Looper.getMainLooper());
    private ExecutorService artExec = newArtExecutor();

    private static ExecutorService newArtExecutor() {
        return Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "DimArtLoader");
            t.setDaemon(true);
            return t;
        });
    }

    private synchronized ExecutorService ensureArtExec() {
        if (!alive) {
            return null;
        }
        if (artExec == null || artExec.isShutdown() || artExec.isTerminated()) {
            artExec = newArtExecutor();
        }
        return artExec;
    }

    private final MediaSessionManager.OnActiveSessionsChangedListener sessionsListener =
            this::pickActiveController;

    private final MediaController.Callback controllerCallback = new MediaController.Callback() {
        @Override
        public void onPlaybackStateChanged(PlaybackState state) {
            pushFromController(activeController, false);
        }

        @Override
        public void onMetadataChanged(MediaMetadata metadata) {
            pushFromController(activeController, true);
        }

        @Override
        public void onSessionEvent(String event, Bundle extras) {
            handleSessionEvent(activeController, event, extras);
        }

        @Override
        public void onSessionDestroyed() {
            DimDataHub.get().clearMediaFrom(activeController != null ? activeController.getPackageName() : null);
            refreshSessions();
        }
    };

    public static boolean isEnabled(Context context) {
        String flat = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
        if (TextUtils.isEmpty(flat)) return false;
        ComponentName cn = new ComponentName(context, DimMediaListenerService.class);
        return flat.contains(cn.flattenToString()) || flat.contains(cn.flattenToShortString());
    }

    public static boolean ensureEnabled(Context context) {
        try {
            ComponentName cn = new ComponentName(context, DimMediaListenerService.class);
            // Android 9 NotificationManagerService maintains an in-memory allowed list;
            // calling setNotificationListenerAccessGranted registers it immediately as system UID.
            try {
                android.app.NotificationManager nm =
                        (android.app.NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null) {
                    java.lang.reflect.Method m = nm.getClass().getMethod(
                            "setNotificationListenerAccessGranted", ComponentName.class, boolean.class);
                    m.invoke(nm, cn, true);
                    LogUtils.i(TAG, "Granted notification listener access via NotificationManager");
                }
            } catch (Throwable t) {
                LogUtils.w(TAG, "setNotificationListenerAccessGranted fallback: " + t.getMessage());
            }
            String flat = cn.flattenToString();
            String flatShort = cn.flattenToShortString();
            String current = Settings.Secure.getString(context.getContentResolver(), "enabled_notification_listeners");
            if (current == null) current = "";
            if (!current.contains(flat) && !current.contains(flatShort)) {
                String updated = current.isEmpty() ? flat : (current + ":" + flat);
                Settings.Secure.putString(context.getContentResolver(), "enabled_notification_listeners", updated);
                LogUtils.i(TAG, "Self-authorized notification listener: " + updated);
            }
            try {
                requestRebind(cn);
            } catch (Throwable t) {
                LogUtils.w(TAG, "requestRebind error: " + t.getMessage());
            }
            return true;
        } catch (Throwable t) {
            LogUtils.w(TAG, "ensureEnabled failed: " + t.getMessage());
            return false;
        }
    }

    @Override
    public void onListenerConnected() {
        super.onListenerConnected();
        alive = true;
        LogUtils.i(TAG, "NotificationListener connected");
        try {
            com.uestcit.jimu.dimcast.data.DimPreferences prefs = new com.uestcit.jimu.dimcast.data.DimPreferences(this);
            if (prefs.getUserMode() != com.uestcit.jimu.dimcast.mode.DimMode.OFF) {
                com.uestcit.jimu.dimcast.service.DimCastService.ensureStarted(this);
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "ensureStarted onListenerConnected failed: " + t.getMessage());
        }
        try {
            sessionManager = (MediaSessionManager) getSystemService(Context.MEDIA_SESSION_SERVICE);
            if (sessionManager != null) {
                ComponentName cn = new ComponentName(this, DimMediaListenerService.class);
                sessionManager.addOnActiveSessionsChangedListener(sessionsListener, cn, main);
                refreshSessions();
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "Failed to bind MediaSessionManager: " + t.getMessage());
        }
    }

    @Override
    public void onListenerDisconnected() {
        alive = false;
        main.removeCallbacksAndMessages(null);
        detachController();
        lastTrackSignature = "";
        lastArtSignature = "";
        lastLoadedArt = null;
        if (sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Throwable ignored) {
            }
        }
        synchronized (this) {
            if (artExec != null) {
                artExec.shutdownNow();
                artExec = null;
            }
        }
        try {
            if (!isEnabled(this)) {
                LogUtils.w(TAG, "onListenerDisconnected and disabled, re-enabling");
                ensureEnabled(this);
            }
        } catch (Throwable ignored) {
        }
        super.onListenerDisconnected();
    }

    @Override
    public void onDestroy() {
        alive = false;
        main.removeCallbacksAndMessages(null);
        detachController();
        lastTrackSignature = "";
        lastArtSignature = "";
        lastLoadedArt = null;
        if (sessionManager != null) {
            try {
                sessionManager.removeOnActiveSessionsChangedListener(sessionsListener);
            } catch (Throwable ignored) {
            }
        }
        synchronized (this) {
            if (artExec != null) {
                artExec.shutdownNow();
                artExec = null;
            }
        }
        super.onDestroy();
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        if (sbn == null || sbn.getNotification() == null) return;
        Notification n = sbn.getNotification();
        String pkg = sbn.getPackageName();
        boolean isMediaNotif = n.extras != null && n.extras.containsKey(Notification.EXTRA_MEDIA_SESSION);
        if (!isMediaNotif && !isActiveMediaPackage(pkg)) {
            return;
        }
        // Standard Bluetooth / status-bar lyric convention: tickerText or changed text
        if (!DimDataHub.get().hasActiveTimedDocFor(pkg)) {
            String candidate = extractNotificationLyric(n);
            if (!TextUtils.isEmpty(candidate)) {
                DimDataHub.get().updateGenericLyric(pkg, candidate);
            }
        }

        // Notification LargeIcon fallback for cover art if art is not loaded
        android.graphics.drawable.Icon largeIcon = n.getLargeIcon();
        if (DimDataHub.get().getCoverArt() == null && largeIcon != null && isActiveMediaPackage(pkg)) {
            boolean safeIconType = true;
            if (android.os.Build.VERSION.SDK_INT >= 28) {
                int iconType = largeIcon.getType();
                safeIconType = iconType == android.graphics.drawable.Icon.TYPE_BITMAP
                        || iconType == android.graphics.drawable.Icon.TYPE_ADAPTIVE_BITMAP;
            }
            if (safeIconType) {
                try {
                    Drawable d = largeIcon.loadDrawable(this);
                    if (d != null) {
                        int iw = d.getIntrinsicWidth();
                        int ih = d.getIntrinsicHeight();
                        if (iw <= 4096 && ih <= 4096) {
                            int w = Math.max(1, Math.min(256, iw > 0 ? iw : 256));
                            int h = Math.max(1, Math.min(256, ih > 0 ? ih : 256));
                            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                            Canvas canvas = new Canvas(b);
                            d.setBounds(0, 0, w, h);
                            d.draw(canvas);
                            lastLoadedArt = b;
                            DimDataHub.get().updateCoverArt(pkg, b);
                        }
                    }
                } catch (Throwable t) {
                    LogUtils.w(TAG, "Failed to load notification largeIcon: " + t.getMessage());
                }
            }
        }
    }

    private void refreshSessions() {
        if (sessionManager == null) return;
        try {
            ComponentName cn = new ComponentName(this, DimMediaListenerService.class);
            pickActiveController(sessionManager.getActiveSessions(cn));
        } catch (Throwable t) {
            LogUtils.w(TAG, "getActiveSessions failed: " + t.getMessage());
        }
    }

    static int sessionStateRank(int state) {
        switch (state) {
            case PlaybackState.STATE_PLAYING:
                return 4;
            case PlaybackState.STATE_BUFFERING:
            case PlaybackState.STATE_CONNECTING:
            case PlaybackState.STATE_FAST_FORWARDING:
            case PlaybackState.STATE_REWINDING:
            case PlaybackState.STATE_SKIPPING_TO_PREVIOUS:
            case PlaybackState.STATE_SKIPPING_TO_NEXT:
            case PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM:
                return 3;
            case PlaybackState.STATE_PAUSED:
                return 2;
            case PlaybackState.STATE_STOPPED:
                return 1;
            default:
                return 0;
        }
    }

    private void pickActiveController(List<MediaController> controllers) {
        MediaController best = null;
        int bestRank = -1;
        if (controllers != null) {
            for (MediaController c : controllers) {
                if (c == null) continue;
                PlaybackState st = c.getPlaybackState();
                MediaMetadata md = c.getMetadata();
                if ("ecarx.xsf.mediacenter".equals(c.getPackageName()) && st == null && md == null) {
                    continue;
                }
                int rank = st != null ? sessionStateRank(st.getState()) : 0;
                if (best == null || rank > bestRank) {
                    best = c;
                    bestRank = rank;
                }
            }
        }
        if (best == activeController) {
            pushFromController(best, false);
            return;
        }
        detachController();
        activeController = best;
        if (activeController != null) {
            try {
                activeController.registerCallback(controllerCallback, main);
            } catch (Throwable ignored) {
            }
            pushFromController(activeController, true);
        }
    }

    private void detachController() {
        if (activeController != null) {
            try {
                activeController.unregisterCallback(controllerCallback);
            } catch (Throwable ignored) {
            }
            activeController = null;
        }
    }

    private boolean isActiveMediaPackage(String pkg) {
        return activeController != null && pkg != null && pkg.equals(activeController.getPackageName());
    }

    enum CoverUpdateAction {
        NONE,
        APPLY_BITMAP,
        LOAD_URI_KEEP_LAST,
        LOAD_URI_CLEAR_OLD,
        LOAD_JIMU_FALLBACK_KEEP_LAST,
        LOAD_JIMU_FALLBACK_CLEAR_OLD,
        CLEAR_OLD
    }

    /**
     * Pure, JVM-testable cover update policy:
     * preserves {@code lastLoadedArt} while asynchronously fetching on the same track (preventing
     * play/pause or metadata-refresh blank flashes), while still clearing stale art on track switch.
     */
    static CoverUpdateAction decideCoverUpdateAction(
            boolean hasMeta,
            boolean sameTrack,
            boolean hasRawBitmap,
            boolean hasArtUri,
            boolean isJimuMusicPkg,
            boolean sigChanged,
            boolean maybeArtChanged,
            boolean hasLoadedArt) {
        if (!hasMeta) {
            return sigChanged ? CoverUpdateAction.CLEAR_OLD : CoverUpdateAction.NONE;
        }
        if (!maybeArtChanged && !sigChanged && hasLoadedArt) {
            return CoverUpdateAction.NONE;
        }
        if (hasRawBitmap) {
            return CoverUpdateAction.APPLY_BITMAP;
        }
        if (hasArtUri) {
            if (sameTrack) {
                return (sigChanged || !hasLoadedArt)
                        ? CoverUpdateAction.LOAD_URI_KEEP_LAST
                        : CoverUpdateAction.NONE;
            }
            return CoverUpdateAction.LOAD_URI_CLEAR_OLD;
        }
        if (isJimuMusicPkg) {
            if (sameTrack) {
                return (sigChanged || !hasLoadedArt)
                        ? CoverUpdateAction.LOAD_JIMU_FALLBACK_KEEP_LAST
                        : CoverUpdateAction.NONE;
            }
            return CoverUpdateAction.LOAD_JIMU_FALLBACK_CLEAR_OLD;
        }
        return (!sameTrack || sigChanged) ? CoverUpdateAction.CLEAR_OLD : CoverUpdateAction.NONE;
    }

    private void pushFromController(MediaController c, boolean maybeArtChanged) {
        if (c == null) return;
        try {
            MediaMetadata meta = c.getMetadata();
            PlaybackState st = c.getPlaybackState();
            String pkg = c.getPackageName();
            String title = resolveSafeTitle(pkg, meta);
            String artist = meta != null ? firstNonEmpty(
                    meta.getString(MediaMetadata.METADATA_KEY_ARTIST),
                    meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE)) : "";
            String album = meta != null ? safe(meta.getString(MediaMetadata.METADATA_KEY_ALBUM)) : "";
            long dur = meta != null ? Math.max(0L, meta.getLong(MediaMetadata.METADATA_KEY_DURATION)) : 0L;
            boolean playing = st != null && st.getState() == PlaybackState.STATE_PLAYING;
            long pos = st != null ? Math.max(0L, st.getPosition()) : 0L;
            float speed = st != null && st.getPlaybackSpeed() > 0f ? st.getPlaybackSpeed() : 1f;

            String lyric = null;
            if (meta != null) {
                for (String key : LYRIC_METADATA_KEYS) {
                    String val = meta.getString(key);
                    if (!TextUtils.isEmpty(val)) {
                        lyric = val;
                        break;
                    }
                }
            }

            Bitmap art = null;
            boolean artChanged = false;
            String artUriStr = meta != null ? firstNonEmpty(
                    meta.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI),
                    firstNonEmpty(
                            meta.getString(MediaMetadata.METADATA_KEY_ART_URI),
                            meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI))) : "";
            if (meta != null && TextUtils.isEmpty(artUriStr) && meta.getDescription() != null && meta.getDescription().getIconUri() != null) {
                artUriStr = meta.getDescription().getIconUri().toString();
            }
            Bitmap rawBmp = null;
            if (meta != null) {
                rawBmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                if (rawBmp == null) rawBmp = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
                if (rawBmp == null) rawBmp = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                if (rawBmp == null && meta.getDescription() != null) {
                    rawBmp = meta.getDescription().getIconBitmap();
                }
            }
            String bmpSig = computeBitmapSignature(rawBmp);
            String trackSig = pkg + "|" + title + "|" + album;
            String artSig = trackSig + "|" + artUriStr + "|" + bmpSig;
            boolean sameTrack = !TextUtils.isEmpty(lastTrackSignature) && trackSig.equals(lastTrackSignature);
            boolean sigChanged = !artSig.equals(lastArtSignature);
            boolean hasLoadedArt = lastLoadedArt != null && !lastLoadedArt.isRecycled();
            CoverUpdateAction action = decideCoverUpdateAction(
                    meta != null,
                    sameTrack,
                    rawBmp != null,
                    !TextUtils.isEmpty(artUriStr),
                    "com.uestcit.jimu.music".equals(pkg),
                    sigChanged,
                    maybeArtChanged,
                    hasLoadedArt);
            if (meta != null) {
                lastTrackSignature = trackSig;
            } else if (sigChanged) {
                lastTrackSignature = "";
            }
            if (maybeArtChanged || sigChanged || (!hasLoadedArt && meta != null)) {
                lastArtSignature = artSig;
            }
            switch (action) {
                case APPLY_BITMAP:
                    art = downscaleIfNeeded(rawBmp, 256);
                    lastLoadedArt = art;
                    artChanged = true;
                    break;
                case LOAD_URI_KEEP_LAST:
                    lastArtSignature = artSig;
                    loadArtFromUriAsync(artSig, artUriStr, pkg, title, artist, album, dur, playing, pos, speed);
                    break;
                case LOAD_URI_CLEAR_OLD:
                    lastArtSignature = artSig;
                    art = null;
                    lastLoadedArt = null;
                    artChanged = true;
                    loadArtFromUriAsync(artSig, artUriStr, pkg, title, artist, album, dur, playing, pos, speed);
                    break;
                case LOAD_JIMU_FALLBACK_KEEP_LAST:
                    lastArtSignature = artSig;
                    loadArtFromUriAsync(artSig, "content://com.uestcit.jimu.music.artwork/cover", pkg, title, artist, album, dur, playing, pos, speed);
                    break;
                case LOAD_JIMU_FALLBACK_CLEAR_OLD:
                    lastArtSignature = artSig;
                    art = null;
                    lastLoadedArt = null;
                    artChanged = true;
                    loadArtFromUriAsync(artSig, "content://com.uestcit.jimu.music.artwork/cover", pkg, title, artist, album, dur, playing, pos, speed);
                    break;
                case CLEAR_OLD:
                    lastArtSignature = artSig;
                    art = null;
                    lastLoadedArt = null;
                    artChanged = true;
                    break;
                case NONE:
                default:
                    break;
            }

            DimDataHub.get().updateMediaSession(
                    pkg, title, artist, album, dur, playing, pos, speed, art, artChanged, lyric);
        } catch (Throwable t) {
            LogUtils.w(TAG, "pushFromController error: " + t.getMessage());
        }
    }

    private void loadArtFromUriAsync(
            String expectedSig,
            String uriStr,
            String pkg,
            String title,
            String artist,
            String album,
            long dur,
            boolean playing,
            long pos,
            float speed) {
        if (!alive) return;
        ExecutorService exec = ensureArtExec();
        if (exec == null) return;
        try {
            exec.execute(() -> {
                if (!alive) return;
                Bitmap loaded = null;
                try {
                    Uri uri = Uri.parse(uriStr);
                    String scheme = uri.getScheme();
                    if ("content".equalsIgnoreCase(scheme)) {
                        if (isAllowedCoverProvider(uri, pkg)) {
                            loaded = decodeStreamWithDownscale(() -> getContentResolver().openInputStream(uri), 256);
                        } else {
                            LogUtils.d(TAG, "Blocked untrusted cover provider URI: " + uriStr + " for pkg=" + pkg);
                        }
                    } else if ("file".equalsIgnoreCase(scheme)) {
                        LogUtils.d(TAG, "Ignoring file:// cover URI (system UID safety): " + uriStr);
                    } else if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                        LogUtils.d(TAG, "Ignoring remote cover URI (offline system UID): " + uriStr);
                    }
                } catch (Throwable t) {
                    LogUtils.w(TAG, "loadArtFromUri failed uri=" + uriStr + ": " + t.getMessage());
                }
                // Fallback: if online art failed or was null, and source is jimu music, probe content provider
                if (alive && loaded == null && "com.uestcit.jimu.music".equals(pkg)
                        && !"content://com.uestcit.jimu.music.artwork/cover".equals(uriStr)) {
                    try {
                        Uri cpUri = Uri.parse("content://com.uestcit.jimu.music.artwork/cover");
                        loaded = decodeStreamWithDownscale(() -> getContentResolver().openInputStream(cpUri), 256);
                    } catch (Throwable t) {
                        LogUtils.w(TAG, "fallback to jimu artwork provider failed: " + t.getMessage());
                    }
                }
                if (alive && loaded != null) {
                    final Bitmap finalArt = loaded;
                    main.post(() -> {
                        if (alive && expectedSig.equals(lastArtSignature)) {
                            lastLoadedArt = finalArt;
                            DimDataHub.get().updateCoverArt(pkg, finalArt);
                        }
                    });
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException ignored) {
        }
    }

    private boolean isAllowedCoverProvider(Uri uri, String sessionPkg) {
        String authority = uri != null ? uri.getAuthority() : null;
        if (TextUtils.isEmpty(authority)) return false;
        if ("com.uestcit.jimu.music.artwork".equals(authority)) {
            return "com.uestcit.jimu.music".equals(sessionPkg);
        }
        if (DimLyricReceiver.TRUSTED_ARTWORK_AUTHORITY.equals(authority)) {
            return isAuthorityOwnedBy(authority, DimLyricReceiver.TRUSTED_ARTWORK_PKG);
        }
        if (isAllowedMediaAlbumArtUri(uri)) {
            return isAuthorityOwnedBy(authority, "com.android.providers.media");
        }
        return isAuthorityOwnedBy(authority, sessionPkg);
    }

    static boolean isAllowedMediaAlbumArtUri(Uri uri) {
        if (uri == null || !"content".equalsIgnoreCase(uri.getScheme())) return false;
        if (!"media".equals(uri.getAuthority())) return false;
        String path = uri.getPath();
        return path != null && path.matches("^/external/audio/albumart/\\d+$");
    }

    private boolean isAuthorityOwnedBy(String authority, String expectedPkg) {
        if (TextUtils.isEmpty(authority) || TextUtils.isEmpty(expectedPkg)) return false;
        try {
            android.content.pm.ProviderInfo pi = getPackageManager().resolveContentProvider(authority, 0);
            if (pi == null || TextUtils.isEmpty(pi.packageName)) return false;
            return pi.packageName.equals(expectedPkg);
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void handleSessionEvent(MediaController c, String event, Bundle extras) {
        if (c == null || TextUtils.isEmpty(event) || extras == null) return;
        String pkg = c.getPackageName();
        MediaMetadata meta = null;
        try {
            meta = c.getMetadata();
        } catch (Throwable ignored) {
        }
        String trackKey = pkg + "|" + resolveSafeTitle(pkg, meta);
        if ("wt_music_lyric".equals(event)) {
            String obj = extras.getString("wt_music_lyric_obj");
            if (!TextUtils.isEmpty(obj)) {
                DimDataHub.get().updateSessionLyricRaw(pkg, trackKey, obj);
            }
        } else if ("get_lyric_action".equals(event)) {
            String[] arr = extras.getStringArray("lyric");
            if (arr != null && arr.length > 0) {
                if (arr.length >= 3) {
                    DimDataHub.get().updateSessionLyricWindow(pkg, arr[0], arr[1], "", arr[2]);
                } else {
                    DimDataHub.get().updateSessionLyricWindow(pkg, "", arr[0], "", "");
                }
            }
        } else if ("get_custom_count_lyric_action".equals(event)) {
            java.util.ArrayList<String> prev = extras.getStringArrayList("previousLyrics");
            java.util.ArrayList<String> next = extras.getStringArrayList("nextLyrics");
            String raw = extras.getString("rawLyric");
            String p1 = (prev != null && !prev.isEmpty()) ? prev.get(prev.size() - 1) : "";
            String n1 = (next != null && !next.isEmpty()) ? next.get(0) : "";
            DimDataHub.get().updateSessionLyricWindow(pkg, p1, raw, "", n1);
        }
    }

    private static String resolveSafeTitle(String pkg, MediaMetadata meta) {
        if (meta == null) return "";
        String displayTitle = meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE);
        String title = meta.getString(MediaMetadata.METADATA_KEY_TITLE);
        if ("com.tencent.wecarflow".equals(pkg)) {
            return firstNonEmpty(displayTitle, title);
        }
        if (!TextUtils.isEmpty(displayTitle) && !TextUtils.equals(displayTitle, title)) {
            return displayTitle;
        }
        return firstNonEmpty(title, displayTitle);
    }

    private static String computeBitmapSignature(Bitmap bmp) {
        if (bmp == null || bmp.isRecycled()) return "";
        int w = bmp.getWidth(), h = bmp.getHeight();
        long s = 17L * w + 31L * h;
        try {
            if (w > 0 && h > 0 && bmp.getConfig() != Bitmap.Config.HARDWARE) {
                s = s * 31L + bmp.getPixel(w / 2, h / 2);
                s = s * 31L + bmp.getPixel(w / 4, h / 4);
                s = s * 31L + bmp.getPixel((w * 3) / 4, (h * 3) / 4);
            }
        } catch (Throwable ignored) {
        }
        return w + "x" + h + "#" + Long.toHexString(s);
    }

    private interface StreamSupplier {
        InputStream get() throws Exception;
    }

    private static final int MAX_COVER_BYTES = 4 * 1024 * 1024;

    private Bitmap decodeStreamWithDownscale(StreamSupplier supplier, int maxPx) {
        try {
            byte[] data;
            try (InputStream is = supplier.get()) {
                if (is == null) return null;
                java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int total = 0;
                int n;
                while ((n = is.read(buf)) != -1) {
                    total += n;
                    if (total > MAX_COVER_BYTES) return null;
                    bos.write(buf, 0, n);
                }
                data = bos.toByteArray();
            }
            if (data.length == 0) return null;
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                    || bounds.outWidth > 8192 || bounds.outHeight > 8192) {
                return null;
            }
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > (maxPx * 2) && sample < 1024) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
            Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
            if (raw != null) {
                return downscaleIfNeeded(raw, maxPx);
            }
        } catch (Throwable t) {
            LogUtils.w(TAG, "decodeStreamWithDownscale failed: " + t.getMessage());
        }
        return null;
    }

    private static Bitmap downscaleIfNeeded(Bitmap src, int maxPx) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= maxPx && h <= maxPx) return src;
        float scale = maxPx / (float) Math.max(w, h);
        return Bitmap.createScaledBitmap(src, Math.max(1, Math.round(w * scale)), Math.max(1, Math.round(h * scale)), true);
    }

    private String extractNotificationLyric(Notification n) {
        if (n.tickerText != null && n.tickerText.length() > 0) {
            String t = n.tickerText.toString().trim();
            if (looksLikeLyric(t)) return t;
        }
        Bundle extras = n.extras;
        if (extras != null) {
            CharSequence sub = extras.getCharSequence("lyric");
            if (sub != null && sub.length() > 0) {
                return sub.toString().trim();
            }
        }
        return "";
    }

    private boolean looksLikeLyric(String candidate) {
        if (candidate.isEmpty() || candidate.length() > 140) return false;
        if (activeController != null && activeController.getMetadata() != null) {
            MediaMetadata m = activeController.getMetadata();
            String title = safe(m.getString(MediaMetadata.METADATA_KEY_TITLE));
            String artist = safe(m.getString(MediaMetadata.METADATA_KEY_ARTIST));
            if (candidate.equals(title) || candidate.equals(artist)) return false;
        }
        return true;
    }

    private static String firstNonEmpty(String a, String b) {
        if (!TextUtils.isEmpty(a)) return a;
        return b == null ? "" : b;
    }

    private static String safe(String s) {
        return s == null ? "" : s;
    }
}
