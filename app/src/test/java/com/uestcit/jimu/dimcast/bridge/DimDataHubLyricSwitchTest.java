package com.uestcit.jimu.dimcast.bridge;

import static org.junit.Assert.assertEquals;

import com.uestcit.jimu.dimcast.data.DimDataSnapshot;
import org.junit.Test;

public class DimDataHubLyricSwitchTest {

    @Test
    public void fullLrcParsedAndOverridesStaleOtherPackageProto() {
        DimDataHub hub = DimDataHub.get();
        hub.onLyricSync("com.uestcit.jimu.music", "jm:1", true, 5000L, 1.0f, 100L, 0);
        hub.onLyricWindowUpdate("com.uestcit.jimu.music", "jm:1", "p", "积木旧歌词", "", "n", 0);

        StringBuilder lrc = new StringBuilder();
        for (int i = 0; i < 20; i++) {
            lrc.append(String.format("[%02d:%02d.00]QQ Lyric Line Number %02d Padding Text\r\n", 0, i * 2, i));
        }
        assertEquals(true, lrc.length() > 300);

        hub.updateMediaSession(
                "com.tencent.qqmusiccar", "刚刚好", "薛之谦", "初学者",
                250000L, true, 6500L, 1.0f, null, false, lrc.toString());

        DimDataSnapshot snap = hub.snapshot();
        assertEquals("QQ Lyric Line Number 03 Padding Text", snap.lyricCurr);
        assertEquals("QQ Lyric Line Number 02 Padding Text", snap.lyricPrev);
        assertEquals("QQ Lyric Line Number 04 Padding Text", snap.lyricNext);

        // Loading placeholder must not wipe out parsed LRC
        hub.updateSessionLyricRaw("com.tencent.qqmusiccar", "刚刚好|薛之谦", "加载歌词中...");
        assertEquals("QQ Lyric Line Number 03 Padding Text", hub.snapshot().lyricCurr);

        // Track switch clears old sessionDoc
        hub.updateMediaSession(
                "com.netease.cloudmusic.iot", "下坠Falling", "Corki", "下坠Falling",
                225000L, true, 1000L, 1.0f, null, false, null);
        assertEquals("", hub.snapshot().lyricCurr);

        // Cleanup singleton state for other tests
        hub.onLyricSync("com.uestcit.jimu.music", "", false, 0L, 1.0f, 0L, 3);
        hub.clearMediaFrom("com.netease.cloudmusic.iot");
    }
}
