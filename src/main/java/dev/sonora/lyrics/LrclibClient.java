package dev.sonora.lyrics;

import dev.sonora.config.SonoraConfig.ScriptPref;
import dev.sonora.util.Json;
import dev.sonora.util.Text;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.*;

/** Client for https://lrclib.net (free, timestamped lyrics). Blocking; call from a worker thread. */
public final class LrclibClient {
    public static final String DEFAULT_BASE = "https://lrclib.net/api";
    private final HttpClient http;
    private final String userAgent;
    private final String base;

    public LrclibClient(HttpClient http, String userAgent) { this(http, userAgent, DEFAULT_BASE); }

    public LrclibClient(HttpClient http, String userAgent, String base) { this.http = http; this.userAgent = userAgent; this.base = base; }

    /** @throws IOException on network/server problems (callers must NOT negative-cache those). */
    public LyricsTrack fetch(TrackKey k, ScriptPref pref) throws IOException, InterruptedException {
        // 1) exact signature lookup
        String q = "artist_name=" + enc(k.artist()) + "&track_name=" + enc(k.title())
                + (k.album() != null && !k.album().isBlank() ? "&album_name=" + enc(k.album()) : "")
                + "&duration=" + Math.round(k.durationMs() / 1000.0);
        HttpResponse<String> r = get(base + "/get?" + q);
        if (r.statusCode() == 200) {
            LyricsTrack t = fromRecord(Json.obj(parseSafe(r.body())));
            if (t != null && (t.isSynced() || t.kind == LyricsTrack.Kind.INSTRUMENTAL)) return t;
        } else if (r.statusCode() != 404) {
            throw new IOException("LRCLIB HTTP " + r.statusCode());
        }
        // 2) fuzzy search
        HttpResponse<String> s = get(base + "/search?track_name=" + enc(k.title()) + "&artist_name=" + enc(k.artist()));
        if (s.statusCode() != 200) {
            if (s.statusCode() == 404) return LyricsTrack.none();
            throw new IOException("LRCLIB HTTP " + s.statusCode());
        }
        List<Object> list = Json.arr(parseSafe(s.body()));
        if (list == null) return LyricsTrack.none();
        Map<String, Object> best = pick(list, k, pref);
        if (best != null) {
            LyricsTrack t = fromRecord(best);
            if (t != null) return t;
        }
        // 3) plain lyrics fallback (reported, never synced)
        for (Object o : list) {
            Map<String, Object> m = Json.obj(o);
            String plain = Json.str(m, "plainLyrics");
            if (plain != null && !plain.isBlank() && durationOk(m, k, 5)) return LyricsTrack.plain("LRCLIB", plain);
        }
        return LyricsTrack.none();
    }

    static Map<String, Object> pick(List<Object> list, TrackKey k, ScriptPref pref) {
        Map<String, Object> best = null;
        double bestScore = Double.MAX_VALUE;
        String wantArtist = Text.normalize(k.artist());
        String wantTitle = Text.normalize(k.title());
        for (Object o : list) {
            Map<String, Object> m = Json.obj(o);
            if (m == null) continue;
            String synced = Json.str(m, "syncedLyrics");
            if (synced == null || synced.isBlank()) continue;
            if (!durationOk(m, k, 4)) continue;
            double score = 0;
            if (k.durationMs() > 0 && m.get("duration") instanceof Number)
                score += Math.abs(((Number) m.get("duration")).doubleValue() * 1000 - k.durationMs()) / 1000.0;
            String a = Text.normalize(Json.str(m, "artistName"));
            String t = Text.normalize(Json.str(m, "trackName"));
            if (!a.equals(wantArtist) && !a.contains(wantArtist) && !wantArtist.contains(a)) score += 6;
            if (!t.equals(wantTitle)) score += 2;
            if (pref != ScriptPref.ANY && !matches(Text.dominantScript(synced), pref)) score += 5;
            if (score < bestScore) { bestScore = score; best = m; }
        }
        return best;
    }

    private static boolean matches(Text.ScriptGroup g, ScriptPref p) {
        return switch (p) {
            case LATIN -> g == Text.ScriptGroup.LATIN;
            case CJK -> g == Text.ScriptGroup.CJK;
            case CYRILLIC -> g == Text.ScriptGroup.CYRILLIC;
            case ARABIC -> g == Text.ScriptGroup.ARABIC;
            default -> true;
        };
    }

    private static boolean durationOk(Map<String, Object> m, TrackKey k, double tolSeconds) {
        if (k.durationMs() <= 0 || !(m.get("duration") instanceof Number)) return true;
        return Math.abs(((Number) m.get("duration")).doubleValue() - k.durationMs() / 1000.0) <= tolSeconds;
    }

    static LyricsTrack fromRecord(Map<String, Object> m) {
        if (m == null) return null;
        if (Json.bool(m, "instrumental", false)) return LyricsTrack.instrumental("LRCLIB");
        String synced = Json.str(m, "syncedLyrics");
        if (synced != null && !synced.isBlank()) {
            LyricsTrack t = LrcParser.parse("LRCLIB", synced);
            if (t != null) return t;
        }
        String plain = Json.str(m, "plainLyrics");
        if (plain != null && !plain.isBlank()) return LyricsTrack.plain("LRCLIB", plain);
        return null;
    }

    private HttpResponse<String> get(String url) throws IOException, InterruptedException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .header("User-Agent", userAgent)
                .header("Accept", "application/json")
                .GET().build();
        return http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
    }

    private static Object parseSafe(String body) throws IOException {
        try { return Json.parse(body); } catch (IllegalArgumentException e) { throw new IOException("Bad LRCLIB JSON", e); }
    }

    private static String enc(String s) { return URLEncoder.encode(s == null ? "" : s, StandardCharsets.UTF_8); }
}
