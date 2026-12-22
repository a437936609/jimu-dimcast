package com.uestcit.jimu.dimcast.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Generic subscriber for the standard {@code ecarx.xsf.mediacenter.lrc.*} lyric protocol.
 * Any player publishing UPDATE / DOC / SYNC under {@code OPENAPI_MEDIACENTER_PERMISSION} works automatically.
 */
public class DimLyricReceiver extends BroadcastReceiver {
    public static final String ACTION_LYRIC_UPDATE = "ecarx.xsf.mediacenter.lrc.UPDATE";
    public static final String ACTION_LYRIC_DOC = "ecarx.xsf.mediacenter.lrc.DOC";
    public static final String ACTION_LYRIC_SYNC = "ecarx.xsf.mediacenter.lrc.SYNC";
    public static final String ACTION_REQUEST_SYNC = "ecarx.xsf.mediacenter.lrc.REQUEST_SYNC";
    public static final String PERMISSION_MEDIACENTER = "ecarx.oem.permission.OPENAPI_MEDIACENTER_PERMISSION";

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
            hub.onLyricDoc(
                    pkg,
                    trackKey,
                    intent.getStringExtra("doc_json"),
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
        }
    }
}
