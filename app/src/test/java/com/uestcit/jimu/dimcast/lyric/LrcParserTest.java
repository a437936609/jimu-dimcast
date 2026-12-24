package com.uestcit.jimu.dimcast.lyric;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LrcParserTest {

    @Test
    public void parsesQqAndNeteaseFormats() {
        String qq = "[ti:刚刚好]\r\n[00:00.00]刚刚好 - 薛之谦\r\n[00:37.73]如果有人在灯塔\r\n[00:39.89]拨弄她的头发\r\n";
        assertTrue(LrcParser.looksLikeLrc(qq));
        LyricDocModel doc = LrcParser.parse("qq:17", qq);
        assertEquals(3, doc.lines.size());
        LyricDocModel.Cursor cur = doc.locate(38500L);
        assertEquals("刚刚好 - 薛之谦", cur.prev);
        assertEquals("如果有人在灯塔", cur.curr);
        assertEquals("拨弄她的头发", cur.next);
    }

    @Test
    public void mergesTranslationAndAppliesOffset() {
        String ne = "[offset:500]\n[00:17.151]当我拿起笔\n[00:17.151]When I pick up the pen\n[00:20.903]看到了尽头\n";
        LyricDocModel doc = LrcParser.parse("ne:1", ne);
        assertEquals(2, doc.lines.size());
        assertEquals(16651L, doc.lines.get(0).startMs);
        assertEquals("When I pick up the pen", doc.lines.get(0).translation);
    }

    @Test
    public void rejectsPlainTextAndLoadingPlaceholder() {
        assertFalse(LrcParser.looksLikeLrc("普通单句歌词"));
        assertTrue(LrcParser.isLoadingPlaceholder("加载歌词中..."));
        assertTrue(LrcParser.isLoadingPlaceholder("加载中…"));
        assertTrue(LrcParser.parse("empty", "普通单句").isEmpty());
    }

    @Test
    public void enforcesLineCap() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < 600; i++) {
            sb.append(String.format("[%02d:%02d.00]Line %d\n", i / 60, i % 60, i));
        }
        LyricDocModel doc = LrcParser.parse("big", sb.toString());
        assertEquals(LrcParser.MAX_LINES, doc.lines.size());
    }
}
