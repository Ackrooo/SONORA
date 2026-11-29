package dev.sonora.lyrics;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class LrcParser {
    private LrcParser() {}

    private static final Pattern TS = Pattern.compile("\\[(\\d{1,3}):(\\d{1,2})(?:[.:](\\d{1,3}))?]");
    private static final Pattern OFFSET = Pattern.compile("^\\[offset:\\s*([+-]?\\d+)\\s*]", Pattern.CASE_INSENSITIVE);
    private static final Pattern WORD_TAG = Pattern.compile("<\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?>");

    /** @return a SYNCED track or null if the text holds no timestamps. */
    public static LyricsTrack parse(String source, String lrc) {
        if (lrc == null || lrc.isBlank()) return null;
        long offset = 0;
        List<LyricLine> out = new ArrayList<>();
        for (String raw : lrc.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            Matcher om = OFFSET.matcher(line);
            if (om.find()) { offset = Long.parseLong(om.group(1)); continue; }
            Matcher m = TS.matcher(line);
            List<Long> times = new ArrayList<>();
            int end = 0;
            while (m.find() && m.start() == end) {
                times.add(toMs(m.group(1), m.group(2), m.group(3)));
                end = m.end();
            }
            if (times.isEmpty()) continue;
            String text = WORD_TAG.matcher(line.substring(end)).replaceAll("").strip();
            for (long t : times) out.add(new LyricLine(Math.max(0, t - offset), text));
        }
        if (out.isEmpty()) return null;
        out.sort((a, b) -> Long.compare(a.timeMs(), b.timeMs()));
        return LyricsTrack.synced(source, out, lrc);
    }

    private static long toMs(String mm, String ss, String frac) {
        long ms = 0;
        if (frac != null) {
            ms = Long.parseLong(frac);
            if (frac.length() == 1) ms *= 100; else if (frac.length() == 2) ms *= 10;
        }
        return (Long.parseLong(mm) * 60 + Long.parseLong(ss)) * 1000 + ms;
    }
}
