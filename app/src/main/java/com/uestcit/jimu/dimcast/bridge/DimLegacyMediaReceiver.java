package com.uestcit.jimu.dimcast.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Fallback receiver for legacy standard Android music broadcasts ({@code com.android.music.*}).
 */
public class DimLegacyMediaReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        DimDataHub hub = DimDataHub.get();
        if ("com.android.music.playbackcomplete".equals(action)) {
            hub.updateGenericLyric(null, "");
            return;
        }
        String pkg = intent.getStringExtra("package");
        if (pkg == null) pkg = "";
        String track = intent.getStringExtra("track");
        String artist = intent.getStringExtra("artist");
        String album = intent.getStringExtra("album");
        long dur = intent.getLongExtra("duration", 0L);
        long pos = intent.getLongExtra("position", 0L);
        boolean playing = intent.getBooleanExtra("playing", true);
        String lyric = intent.getStringExtra("lyric");
        if (track != null || artist != null || intent.hasExtra("playing")) {
            hub.updateMediaSession(pkg, track, artist, album, dur, playing, pos, 1f, null, false, lyric);
        }
    }
}
