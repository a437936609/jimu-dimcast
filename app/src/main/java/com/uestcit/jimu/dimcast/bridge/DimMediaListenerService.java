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
    private String lastArtSignature = "";
    private Bitmap lastLoadedArt;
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
        detachController();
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
        super.onListenerDisconnected();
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
        String candidate = extractNotificationLyric(n);
        if (!TextUtils.isEmpty(candidate)) {
            DimDataHub.get().updateGenericLyric(pkg, candidate);
        }

        // Notification LargeIcon fallback for cover art if art is not loaded
        if (DimDataHub.get().getCoverArt() == null && n.getLargeIcon() != null) {
            try {
                Drawable d = n.getLargeIcon().loadDrawable(this);
                if (d != null) {
                    int w = Math.max(1, Math.min(256, d.getIntrinsicWidth() > 0 ? d.getIntrinsicWidth() : 256));
                    int h = Math.max(1, Math.min(256, d.getIntrinsicHeight() > 0 ? d.getIntrinsicHeight() : 256));
                    Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
                    Canvas canvas = new Canvas(b);
                    d.setBounds(0, 0, w, h);
                    d.draw(canvas);
                    DimDataHub.get().updateCoverArt(pkg, b);
                }
            } catch (Throwable t) {
                LogUtils.w(TAG, "Failed to load notification largeIcon: " + t.getMessage());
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

    private void pickActiveController(List<MediaController> controllers) {
        MediaController best = null;
        if (controllers != null) {
            for (MediaController c : controllers) {
                if (c == null) continue;
                PlaybackState st = c.getPlaybackState();
                if (st != null && st.getState() == PlaybackState.STATE_PLAYING) {
                    best = c;
                    break;
                }
                if (best == null) {
                    best = c;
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

    private void pushFromController(MediaController c, boolean maybeArtChanged) {
        if (c == null) return;
        try {
            MediaMetadata meta = c.getMetadata();
            PlaybackState st = c.getPlaybackState();
            String pkg = c.getPackageName();
            String title = meta != null ? firstNonEmpty(
                    meta.getString(MediaMetadata.METADATA_KEY_TITLE),
                    meta.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)) : "";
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
            String artSig = pkg + "|" + title + "|" + album + "|" + artUriStr;
            boolean sigChanged = !artSig.equals(lastArtSignature);
            if (maybeArtChanged || sigChanged || (lastLoadedArt == null && meta != null)) {
                lastArtSignature = artSig;
                if (meta != null) {
                    Bitmap raw = meta.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART);
                    if (raw == null) raw = meta.getBitmap(MediaMetadata.METADATA_KEY_ART);
                    if (raw == null) raw = meta.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON);
                    if (raw == null && meta.getDescription() != null) {
                        raw = meta.getDescription().getIconBitmap();
                    }
                    if (raw != null) {
                        art = downscaleIfNeeded(raw, 256);
                        lastLoadedArt = art;
                        artChanged = true;
                    } else if (!TextUtils.isEmpty(artUriStr) && (sigChanged || maybeArtChanged || lastLoadedArt == null)) {
                        art = null;
                        lastLoadedArt = null;
                        artChanged = true;
                        loadArtFromUriAsync(artSig, artUriStr, pkg, title, artist, album, dur, playing, pos, speed);
                    } else if ("com.uestcit.jimu.music".equals(pkg) || sigChanged) {
                        art = null;
                        lastLoadedArt = null;
                        artChanged = true;
                        loadArtFromUriAsync(artSig, "content://com.uestcit.jimu.music.artwork/cover", pkg, title, artist, album, dur, playing, pos, speed);
                    }
                } else if (sigChanged) {
                    lastLoadedArt = null;
                    artChanged = true;
                }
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
        ensureArtExec().execute(() -> {
            Bitmap loaded = null;
            try {
                Uri uri = Uri.parse(uriStr);
                String scheme = uri.getScheme();
                if ("content".equalsIgnoreCase(scheme) || "file".equalsIgnoreCase(scheme)) {
                    loaded = decodeStreamWithDownscale(() -> getContentResolver().openInputStream(uri), 256);
                } else if ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme)) {
                    LogUtils.d(TAG, "Ignoring remote cover URI (offline system UID): " + uriStr);
                }
            } catch (Throwable t) {
                LogUtils.w(TAG, "loadArtFromUri failed uri=" + uriStr + ": " + t.getMessage());
            }
            // Fallback: if online art failed or was null, and source is jimu music, probe content provider
            if (loaded == null && "com.uestcit.jimu.music".equals(pkg) && !"content://com.uestcit.jimu.music.artwork/cover".equals(uriStr)) {
                try {
                    Uri cpUri = Uri.parse("content://com.uestcit.jimu.music.artwork/cover");
                    loaded = decodeStreamWithDownscale(() -> getContentResolver().openInputStream(cpUri), 256);
                } catch (Throwable t) {
                    LogUtils.w(TAG, "fallback to jimu artwork provider failed: " + t.getMessage());
                }
            }
            if (loaded != null) {
                final Bitmap finalArt = loaded;
                main.post(() -> {
                    if (expectedSig.equals(lastArtSignature)) {
                        lastLoadedArt = finalArt;
                        DimDataHub.get().updateCoverArt(pkg, finalArt);
                    }
                });
            }
        });
    }

    private interface StreamSupplier {
        InputStream get() throws Exception;
    }

    private Bitmap decodeStreamWithDownscale(StreamSupplier supplier, int maxPx) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream is = supplier.get()) {
                if (is == null) return null;
                BitmapFactory.decodeStream(is, null, bounds);
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null;
            int sample = 1;
            int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
            while (maxDim / sample > (maxPx * 2)) {
                sample *= 2;
            }
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            opts.inPreferredConfig = Bitmap.Config.RGB_565;
            try (InputStream is = supplier.get()) {
                if (is == null) return null;
                Bitmap raw = BitmapFactory.decodeStream(is, null, opts);
                if (raw != null) {
                    return downscaleIfNeeded(raw, maxPx);
                }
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
