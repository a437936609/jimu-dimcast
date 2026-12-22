package com.uestcit.jimu.dimcast.lyric;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LyricDocModelTest {
    @Test
    public void parseAndLocate_handlesWordByWordKaraokeProgress() {
        String json = "{\"lines\":["
                + "{\"s\":1000,\"d\":2000,\"t\":\"你好世界\",\"tr\":\"hello\",\"w\":[[1000,1000,\"你好\"],[2000,1000,\"世界\"]]},"
                + "{\"s\":3000,\"d\":2000,\"t\":\"再见\"}"
                + "]}";
        LyricDocModel doc = LyricDocModel.parse("k1", json, false, true);
        assertEquals(2, doc.lines.size());

        LyricDocModel.Cursor intro = doc.locate(500L);
        assertEquals(-1, intro.index);
        assertEquals("你好世界", intro.next);

        LyricDocModel.Cursor mid = doc.locate(2000L);
        assertEquals(0, mid.index);
        assertEquals("你好世界", mid.curr);
        assertEquals("hello", mid.trans);
        assertEquals("再见", mid.next);
        assertEquals(0.5f, mid.lineProgress, 0.01f);

        LyricDocModel.Cursor end = doc.locate(3500L);
        assertEquals(1, end.index);
        assertEquals("你好世界", end.prev);
        assertTrue(end.lineProgress > 0.2f && end.lineProgress < 0.3f);
    }
}
