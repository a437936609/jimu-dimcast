package com.uestcit.jimu.dimcast.lyric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Pure Java parser & time-sync cursor for the standard {@code ecarx.xsf.mediacenter.lrc.DOC}
 * JSON format ({@code {"lines":[{"s":startMs,"d":durMs,"t":"text","tr":"trans","w":[[s,d,"x"]]}]}}).
 */
public final class LyricDocModel {
    public static final class Word {
        public final long startMs;
        public final long durationMs;
        public final String text;

        public Word(long startMs, long durationMs, String text) {
            this.startMs = startMs;
            this.durationMs = Math.max(1L, durationMs);
            this.text = text == null ? "" : text;
        }
    }

    public static final class Line {
        public final long startMs;
        public final long durationMs;
        public final String text;
        public final String translation;
        public final List<Word> words;

        public Line(long startMs, long durationMs, String text, String translation, List<Word> words) {
            this.startMs = startMs;
            this.durationMs = Math.max(1L, durationMs);
            this.text = text == null ? "" : text;
            this.translation = translation == null ? "" : translation;
            this.words = words == null ? Collections.emptyList() : Collections.unmodifiableList(words);
        }

        public boolean hasWords() {
            return !words.isEmpty();
        }
    }

    public static final class Cursor {
        public final int index;
        public final String prev;
        public final String curr;
        public final String trans;
        public final String next;
        public final float lineProgress;

        public Cursor(int index, String prev, String curr, String trans, String next, float lineProgress) {
            this.index = index;
            this.prev = prev == null ? "" : prev;
            this.curr = curr == null ? "" : curr;
            this.trans = trans == null ? "" : trans;
            this.next = next == null ? "" : next;
            this.lineProgress = Math.max(0f, Math.min(1f, lineProgress));
        }
    }

    public final String trackKey;
    public final boolean untimed;
    public final boolean wordByWord;
    public final List<Line> lines;

    public LyricDocModel(String trackKey, boolean untimed, boolean wordByWord, List<Line> lines) {
        this.trackKey = trackKey == null ? "" : trackKey;
        this.untimed = untimed;
        this.wordByWord = wordByWord;
        this.lines = lines == null ? Collections.emptyList() : Collections.unmodifiableList(lines);
    }

    public boolean isEmpty() {
        return lines.isEmpty();
    }

    public static LyricDocModel parse(String trackKey, String json, boolean untimed, boolean wordByWord) {
        if (json == null || json.isEmpty()) {
            return new LyricDocModel(trackKey, untimed, wordByWord, Collections.emptyList());
        }
        try {
            JSONObject root = new JSONObject(json);
            JSONArray arr = root.optJSONArray("lines");
            if (arr == null || arr.length() == 0) {
                return new LyricDocModel(trackKey, untimed, wordByWord, Collections.emptyList());
            }
            List<Line> out = new ArrayList<>(arr.length());
            for (int i = 0; i < arr.length(); i++) {
                JSONObject o = arr.optJSONObject(i);
                if (o == null) continue;
                long s = o.optLong("s", 0L);
                long d = o.optLong("d", 3000L);
                String t = o.optString("t", "").trim();
                String tr = o.optString("tr", "").trim();
                JSONArray wArr = o.optJSONArray("w");
                List<Word> words = Collections.emptyList();
                if (wArr != null && wArr.length() > 0) {
                    words = new ArrayList<>(wArr.length());
                    for (int j = 0; j < wArr.length(); j++) {
                        JSONArray wItem = wArr.optJSONArray(j);
                        if (wItem != null && wItem.length() >= 3) {
                            words.add(new Word(
                                    wItem.optLong(0, s),
                                    wItem.optLong(1, 200L),
                                    wItem.optString(2, "")));
                        }
                    }
                }
                out.add(new Line(s, d, t, tr, words));
            }
            return new LyricDocModel(trackKey, untimed, wordByWord, out);
        } catch (Throwable ignored) {
            return new LyricDocModel(trackKey, untimed, wordByWord, Collections.emptyList());
        }
    }

    public Cursor locate(long positionMs) {
        if (lines.isEmpty()) {
            return new Cursor(-1, "", "", "", "", 0f);
        }
        if (untimed) {
            Line l0 = lines.get(0);
            String next = lines.size() > 1 ? lines.get(1).text : "";
            return new Cursor(0, "", l0.text, l0.translation, next, 0f);
        }
        int active = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).startMs <= positionMs) {
                active = i;
            } else {
                break;
            }
        }
        if (active < 0) {
            return new Cursor(-1, "", "", "", lines.get(0).text, 0f);
        }
        Line cur = lines.get(active);
        String prev = active > 0 ? lines.get(active - 1).text : "";
        String next = active + 1 < lines.size() ? lines.get(active + 1).text : "";
        float progress = computeLineProgress(cur, positionMs);
        return new Cursor(active, prev, cur.text, cur.translation, next, progress);
    }

    private static float computeLineProgress(Line line, long posMs) {
        if (!line.hasWords()) {
            long elapsed = posMs - line.startMs;
            return Math.max(0f, Math.min(1f, elapsed / (float) line.durationMs));
        }
        int totalChars = 0;
        float sungChars = 0f;
        for (Word w : line.words) {
            int len = Math.max(1, w.text.length());
            totalChars += len;
            if (posMs >= w.startMs + w.durationMs) {
                sungChars += len;
            } else if (posMs > w.startMs) {
                sungChars += len * ((posMs - w.startMs) / (float) w.durationMs);
            }
        }
        return totalChars <= 0 ? 0f : Math.max(0f, Math.min(1f, sungChars / totalChars));
    }
}
