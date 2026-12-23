package com.uestcit.jimu.dimcast.bridge;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Fallback receiver for legacy standard Android music broadcasts ({@code com.android.music.*}).
 * Kept unpermissioned for third-party legacy players, hardened with length caps and active-session guard.
 */
public class DimLegacyMediaReceiver extends BroadcastReceiver {
    private static String clamp(String s, int maxLen) {
        if (s == null) return null;
        return s.length() > maxLen ? s.substring(0, maxLen) : s;
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        DimDataHub hub = DimDataHub.get();
        String pkg = clamp(intent.getStringExtra("package"), 128);
        if (pkg == null) pkg = "";
        if ("com.android.music.playbackcomplete".equals(action)) {
            if (!pkg.isEmpty() && !hub.isMediaActivelyPlaying()) {
                hub.clearGenericLyricIfPkg(pkg);
            }
            return;
        }
        // Do not overwrite an active MediaSession / protocol lyric stream
        if (hub.isMediaActivelyPlaying()) {
            return;
        }
        String track = clamp(intent.getStringExtra("track"), 200);
        String artist = clamp(intent.getStringExtra("artist"), 200);
        String album = clamp(intent.getStringExtra("album"), 200);
        long dur = Math.max(0L, intent.getLongExtra("duration", 0L));
        long pos = Math.max(0L, intent.getLongExtra("position", 0L));
        boolean playing = intent.getBooleanExtra("playing", true);
        String lyric = clamp(intent.getStringExtra("lyric"), 256);
        boolean hasMeta = (track != null && !track.trim().isEmpty())
                || (artist != null && !artist.trim().isEmpty());
        if (hasMeta) {
            hub.updateMediaSession(pkg, track, artist, album, dur, playing, pos, 1f, null, false, lyric);
        }
    }
}
