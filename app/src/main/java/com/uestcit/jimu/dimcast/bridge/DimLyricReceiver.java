package com.uestcit.jimu.dimcast.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ProviderInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import com.ecarx.log.LogUtils;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Generic subscriber for the standard {@code ecarx.xsf.mediacenter.lrc.*} lyric & artwork protocol.
 * Any player (or {@code ecarx.xsf.mediacenter} bridge) publishing UPDATE / DOC / SYNC / ARTWORK
 * under {@code OPENAPI_MEDIACENTER_PERMISSION} works automatically.
 */
public class DimLyricReceiver extends BroadcastReceiver {
    private static final String TAG = "DimLyricReceiver";
    public static final String ACTION_LYRIC_UPDATE = "ecarx.xsf.mediacenter.lrc.UPDATE";
    public static final String ACTION_LYRIC_DOC = "ecarx.xsf.mediacenter.lrc.DOC";
    public static final String ACTION_LYRIC_SYNC = "ecarx.xsf.mediacenter.lrc.SYNC";
    public static final String ACTION_LYRIC_ARTWORK = "ecarx.xsf.mediacenter.lrc.ARTWORK";
    public static final String ACTION_REQUEST_SYNC = "ecarx.xsf.mediacenter.lrc.REQUEST_SYNC";
    public static final String PERMISSION_MEDIACENTER = "ecarx.oem.permission.OPENAPI_MEDIACENTER_PERMISSION";

    static final String TRUSTED_ARTWORK_AUTHORITY = "ecarx.xsf.mediacenter.sessionartwork";
    static final String TRUSTED_ARTWORK_PKG = "ecarx.xsf.mediacenter";
    private static final int MAX_COVER_BYTES = 4 * 1024 * 1024;
    private static final int MAX_COVER_PX = 256;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService ART_EXEC = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "DimBridgeArtLoader");
        t.setDaemon(true);
        return t;
    });
    private static volatile long sArtSeq = 0L;

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        DimDataHub hub = DimDataHub.get();
        String pkg = intent.getStringExtra("pkg");
        String trackKey = intent.getStringExtra("track_key");
        int status = intent.getIntExtra("status", 0);

        if (ACTION_LYRIC_UPDATE.equals(action)) {
            String curr = intent.getStringExtra("curr");
            if (curr == null) curr = intent.getStringExtra("lyric");
            hub.onLyricWindowUpdate(
                    pkg,
                    trackKey,
                    intent.getStringExtra("prev1"),
                    curr,
                    intent.getStringExtra("trans"),
                    intent.getStringExtra("next1"),
                    status);
        } else if (ACTION_LYRIC_DOC.equals(action)) {
            String json = intent.getStringExtra("doc_json");
            LogUtils.i(TAG, "DOC pkg=" + pkg + " track=" + trackKey
                    + " status=" + status + " len=" + (json == null ? 0 : json.length()));
            hub.onLyricDoc(
                    pkg,
                    trackKey,
                    json,
                    intent.getBooleanExtra("untimed", false),
                    intent.getBooleanExtra("word_by_word", false),
                    status);
        } else if (ACTION_LYRIC_SYNC.equals(action)) {
            hub.onLyricSync(
                    pkg,
                    trackKey,
                    intent.getBooleanExtra("playing", false),
                    intent.getLongExtra("pos_ms", 0L),
                    intent.getFloatExtra("speed", 1.0f),
                    intent.getLongExtra("updated_elapsed", 0L),
                    status);
        } else if (ACTION_LYRIC_ARTWORK.equals(action)) {
            String uriStr = intent.getStringExtra("artwork_uri");
            LogUtils.i(TAG, "ARTWORK pkg=" + pkg + " uri=" + uriStr);
            handleArtwork(context, pkg, uriStr);
        }
    }

    public static boolean isAllowedBridgeArtworkUri(String uriStr) {
        if (TextUtils.isEmpty(uriStr)) {
            return false;
        }
        try {
            Uri uri = Uri.parse(uriStr.trim());
            return "content".equalsIgnoreCase(uri.getScheme())
                    && TRUSTED_ARTWORK_AUTHORITY.equals(uri.getAuthority())
                    && uri.getPath() != null
                    && uri.getPath().startsWith("/cover/");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void handleArtwork(Context context, String pkg, String uriStr) {
        if (context == null || TextUtils.isEmpty(uriStr)) {
            return;
        }
        if (!isAllowedBridgeArtworkUri(uriStr)) {
            LogUtils.d(TAG, "Rejected untrusted bridge artwork uri=" + uriStr);
            return;
        }
        final Context app = context.getApplicationContext();
        final Uri uri = Uri.parse(uriStr.trim());
        final long seq = ++sArtSeq;
        ART_EXEC.execute(() -> {
            if (seq != sArtSeq) {
                return;
            }
            try {
                ProviderInfo pi = app.getPackageManager().resolveContentProvider(TRUSTED_ARTWORK_AUTHORITY, 0);
                if (pi == null || !TRUSTED_ARTWORK_PKG.equals(pi.packageName)) {
                    return;
                }
                byte[] data;
                try (InputStream is = app.getContentResolver().openInputStream(uri)) {
                    if (is == null) return;
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[8192];
                    int total = 0;
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        total += n;
                        if (total > MAX_COVER_BYTES) return;
                        bos.write(buf, 0, n);
                    }
                    data = bos.toByteArray();
                }
                if (data.length == 0 || seq != sArtSeq) {
                    return;
                }
                BitmapFactory.Options bounds = new BitmapFactory.Options();
                bounds.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(data, 0, data.length, bounds);
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0
                        || bounds.outWidth > 8192 || bounds.outHeight > 8192) {
                    return;
                }
                int sample = 1;
                int maxDim = Math.max(bounds.outWidth, bounds.outHeight);
                while (maxDim / sample > MAX_COVER_PX * 2 && sample < 1024) {
                    sample *= 2;
                }
                BitmapFactory.Options opts = new BitmapFactory.Options();
                opts.inSampleSize = sample;
                opts.inPreferredConfig = Bitmap.Config.ARGB_8888;
                Bitmap raw = BitmapFactory.decodeByteArray(data, 0, data.length, opts);
                if (raw == null || seq != sArtSeq) {
                    return;
                }
                final Bitmap finalArt = downscaleIfNeeded(raw, MAX_COVER_PX);
                MAIN.post(() -> {
                    if (seq == sArtSeq) {
                        DimDataHub.get().updateCoverArt(pkg, finalArt);
                    }
                });
            } catch (Throwable t) {
                LogUtils.w(TAG, "load bridge artwork failed uri=" + uriStr + ": " + t.getMessage());
            }
        });
    }

    private static Bitmap downscaleIfNeeded(Bitmap src, int maxPx) {
        int w = src.getWidth(), h = src.getHeight();
        if (w <= maxPx && h <= maxPx) return src;
        float scale = maxPx / (float) Math.max(w, h);
        return Bitmap.createScaledBitmap(
                src,
                Math.max(1, Math.round(w * scale)),
                Math.max(1, Math.round(h * scale)),
                true);
    }
}
