package com.uestcit.jimu.dimcast.lyric;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure Java LRC parser outputting {@link LyricDocModel} for direct MediaSession fallback
 * (when {@code ecarx.xsf.mediacenter} bridge is not yet running or reconnecting).
 */
public final class LrcParser {
    public static final int MAX_RAW_CHARS = 65_536;
    public static final int MAX_LINES = 500;
    private static final long MIN_LINE_DURATION_MS = 500L;
    private static final long DEFAULT_LAST_LINE_MS = 5_000L;
    private static final long MAX_LINE_DURATION_MS = 15_000L;

    private static final Pattern TIMESTAMP_PATTERN =
            Pattern.compile("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?\\]");
    private static final Pattern OFFSET_PATTERN =
            Pattern.compile("^\\[offset\\s*:\\s*([+-]?\\d+)\\s*\\]$", Pattern.CASE_INSENSITIVE);
    private static final Pattern META_TAG_PATTERN =
            Pattern.compile("^\\[[a-zA-Z][a-zA-Z0-9_-]*\\s*:.*\\]$");

    private LrcParser() {}

    private static final class RawEntry {
        final long startMs;
        final String text;
        final int order;

        RawEntry(long startMs, String text, int order) {
            this.startMs = startMs;
            this.text = text;
            this.order = order;
        }
    }

    public static boolean looksLikeLrc(String raw) {
        if (raw == null || raw.isEmpty()) {
            return false;
        }
        String sample = raw.length() > 4096 ? raw.substring(0, 4096) : raw;
        return TIMESTAMP_PATTERN.matcher(sample).find();
    }

    public static boolean isLoadingPlaceholder(String raw) {
        if (raw == null) {
            return false;
        }
        String t = raw.trim();
        return "加载歌词中...".equals(t)
                || "加载歌词中…".equals(t)
                || "加载中...".equals(t)
                || "加载中…".equals(t)
                || "正在加载歌词...".equals(t)
                || "歌词加载中".equals(t)
                || "歌词加载中…".equals(t);
    }

    public static LyricDocModel parse(String trackKey, String raw) {
        if (raw == null || raw.isEmpty()) {
            return new LyricDocModel(trackKey, false, false, Collections.<LyricDocModel.Line>emptyList());
        }
        String capped = raw.length() > MAX_RAW_CHARS ? raw.substring(0, MAX_RAW_CHARS) : raw;
        if (!capped.isEmpty() && capped.charAt(0) == '\uFEFF') {
            capped = capped.substring(1);
        }
        String[] rawLines = capped.split("\\r\\n|\\n|\\r");
        long offsetMs = 0L;
        List<RawEntry> entries = new ArrayList<>();
        int seq = 0;

        for (String rawLine : rawLines) {
            if (rawLine == null) {
                continue;
            }
            String line = rawLine.trim();
            if (line.isEmpty()) {
                continue;
            }
            Matcher offMatcher = OFFSET_PATTERN.matcher(line);
            if (offMatcher.matches()) {
                try {
                    offsetMs = Long.parseLong(offMatcher.group(1));
                } catch (NumberFormatException ignored) {
                }
                continue;
            }
            Matcher tsMatcher = TIMESTAMP_PATTERN.matcher(line);
            List<Long> times = new ArrayList<>(2);
            int lastEnd = 0;
            while (tsMatcher.find()) {
                if (tsMatcher.start() != lastEnd) {
                    break;
                }
                long ms = parseTimestampMs(tsMatcher.group(1), tsMatcher.group(2), tsMatcher.group(3));
                if (ms >= 0L) {
                    times.add(ms);
                }
                lastEnd = tsMatcher.end();
            }
            if (times.isEmpty()) {
                if (META_TAG_PATTERN.matcher(line).matches()) {
                    continue;
                }
                continue;
            }
            String text = line.substring(lastEnd).trim();
            if (text.isEmpty() || "//".equals(text)) {
                continue;
            }
            for (Long t : times) {
                entries.add(new RawEntry(t, text, seq++));
            }
        }

        if (entries.isEmpty()) {
            return new LyricDocModel(trackKey, false, false, Collections.<LyricDocModel.Line>emptyList());
        }

        List<RawEntry> adjusted = new ArrayList<>(entries.size());
        for (RawEntry e : entries) {
            long start = Math.max(0L, e.startMs - offsetMs);
            adjusted.add(new RawEntry(start, e.text, e.order));
        }

        Collections.sort(adjusted, new Comparator<RawEntry>() {
            @Override
            public int compare(RawEntry a, RawEntry b) {
                int c = Long.compare(a.startMs, b.startMs);
                return c != 0 ? c : Integer.compare(a.order, b.order);
            }
        });

        List<Long> starts = new ArrayList<>(Math.min(MAX_LINES, adjusted.size()));
        List<String> texts = new ArrayList<>(Math.min(MAX_LINES, adjusted.size()));
        List<String> trans = new ArrayList<>(Math.min(MAX_LINES, adjusted.size()));

        for (RawEntry e : adjusted) {
            int n = starts.size();
            if (n > 0 && starts.get(n - 1) == e.startMs) {
                if (!e.text.equals(texts.get(n - 1)) && trans.get(n - 1).isEmpty()) {
                    trans.set(n - 1, clampLine(e.text));
                }
                continue;
            }
            if (n >= MAX_LINES) {
                break;
            }
            starts.add(e.startMs);
            texts.add(clampLine(e.text));
            trans.add("");
        }

        List<LyricDocModel.Line> out = new ArrayList<>(starts.size());
        for (int i = 0; i < starts.size(); i++) {
            long s = starts.get(i);
            long dur;
            if (i + 1 < starts.size()) {
                dur = starts.get(i + 1) - s;
                if (dur < MIN_LINE_DURATION_MS) {
                    dur = MIN_LINE_DURATION_MS;
                } else if (dur > MAX_LINE_DURATION_MS) {
                    dur = MAX_LINE_DURATION_MS;
                }
            } else {
                dur = DEFAULT_LAST_LINE_MS;
            }
            out.add(new LyricDocModel.Line(
                    s, dur, texts.get(i), trans.get(i), Collections.<LyricDocModel.Word>emptyList()));
        }

        return new LyricDocModel(trackKey, false, false, out);
    }

    private static long parseTimestampMs(String minStr, String secStr, String fracStr) {
        try {
            long min = Long.parseLong(minStr);
            long sec = Long.parseLong(secStr);
            if (sec >= 60L) {
                return -1L;
            }
            long ms = 0L;
            if (fracStr != null && !fracStr.isEmpty()) {
                if (fracStr.length() == 1) {
                    ms = Long.parseLong(fracStr) * 100L;
                } else if (fracStr.length() == 2) {
                    ms = Long.parseLong(fracStr) * 10L;
                } else {
                    ms = Long.parseLong(fracStr.substring(0, 3));
                }
            }
            return (min * 60L + sec) * 1000L + ms;
        } catch (NumberFormatException e) {
            return -1L;
        }
    }

    private static String clampLine(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() > 160 ? t.substring(0, 160) : t;
    }
}
