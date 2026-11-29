package dev.sonora.lyrics;

import java.util.List;

/** Result of a lyrics lookup. Only SYNCED tracks drive the floating lyrics; PLAIN is reported but never faked into sync. */
public final class LyricsTrack {
    public enum Kind { SYNCED, PLAIN, INSTRUMENTAL, NONE }

    public final Kind kind;
    public final String source;
    public final List<LyricLine> lines;
    public final String plain;
    public final String rawLrc;

    private LyricsTrack(Kind kind, String source, List<LyricLine> lines, String plain, String rawLrc) {
        this.kind = kind; this.source = source; this.lines = lines; this.plain = plain; this.rawLrc = rawLrc;
    }

    public static LyricsTrack synced(String source, List<LyricLine> lines, String rawLrc) {
        return new LyricsTrack(Kind.SYNCED, source, List.copyOf(lines), null, rawLrc);
    }
    public static LyricsTrack plain(String source, String text) { return new LyricsTrack(Kind.PLAIN, source, List.of(), text, null); }
    public static LyricsTrack instrumental(String source) { return new LyricsTrack(Kind.INSTRUMENTAL, source, List.of(), null, null); }
    public static LyricsTrack none() { return new LyricsTrack(Kind.NONE, "-", List.of(), null, null); }

    public boolean isSynced() { return kind == Kind.SYNCED && !lines.isEmpty(); }

    /** Index of the last line whose timestamp is <= posMs, or -1 before the first line. */
    public int indexAt(long posMs) {
        int lo = 0, hi = lines.size() - 1, ans = -1;
        while (lo <= hi) {
            int mid = (lo + hi) >>> 1;
            if (lines.get(mid).timeMs() <= posMs) { ans = mid; lo = mid + 1; } else hi = mid - 1;
        }
        return ans;
    }

    public String text(int idx) {
        return idx >= 0 && idx < lines.size() ? lines.get(idx).text() : "";
    }
}
