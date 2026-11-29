package dev.sonora.spotify;

import com.sun.net.httpserver.HttpServer;
import dev.sonora.config.*;
import dev.sonora.engine.*;
import dev.sonora.lyrics.*;
import dev.sonora.util.*;

import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/**
 * Dependency-free self test for everything that doesn't touch Minecraft. Run with dev-tests/run.sh.
 * Spotify and LRCLIB are replaced by local fake servers, so this proves SONORA's own logic (PKCE flow, token refresh,
 * polling, lyric lookup, caching, sync) but NOT that the real Spotify/LRCLIB services accept the requests.
 */
public final class CoreSelfTest {
    static int failures = 0, checks = 0;
    static void check(boolean ok, String msg) { checks++; if (!ok) { failures++; System.out.println("  FAIL: " + msg); } }
    static void section(String s) { System.out.println("== " + s); }

    public static void main(String[] a) throws Exception {
        testJsonAndConfig();
        testLrc();
        testWrapAndNormalize();
        testClock();
        testPkceVector();
        testTokenStore();
        testStore();
        testFullFlow();
        System.out.println(checks + " checks, " + failures + " failures");
        System.exit(failures == 0 ? 0 : 1);
    }

    // ---------------------------------------------------------------------------------------------
    static void testJsonAndConfig() throws Exception {
        section("Json + config");
        Object o = Json.parse("{\"a\":[1,2.5,\"x\\n\\u00e9\",true,null],\"b\":{\"c\":-3e2}}");
        Map<String, Object> m = Json.obj(o);
        check(Json.arr(m.get("a")).size() == 5, "array size");
        check("x\n\u00e9".equals(Json.arr(m.get("a")).get(2)), "string escapes");
        check(Json.parse(Json.write(o, false)).toString().equals(o.toString()), "roundtrip");
        boolean threw = false;
        try { Json.parse("{\"a\":"); } catch (IllegalArgumentException e) { threw = true; }
        check(threw, "malformed rejected");

        SonoraConfig c = new SonoraConfig();
        c.lyrics.size = 2.25f; c.lyrics.transition = SonoraConfig.TransitionStyle.TYPEWRITER; c.hud.art.visible = true;
        c.general.clientId = "abc"; c.sky.mode = SonoraConfig.TitleMode.FRONT; c.sounds.lyric.volume = 0.123f;
        SonoraConfig d = new SonoraConfig();
        Json.fromMap(d, Json.obj(Json.parse(Json.write(Json.toMap(c), true))));
        check(d.lyrics.size == 2.25f && d.lyrics.transition == SonoraConfig.TransitionStyle.TYPEWRITER, "lyrics roundtrip");
        check(d.hud.art.visible && d.general.clientId.equals("abc") && d.sky.mode == SonoraConfig.TitleMode.FRONT, "other sections");
        check(Math.abs(d.sounds.lyric.volume - 0.123f) < 1e-6, "float precision");

        SonoraConfig e = new SonoraConfig();
        Json.fromMap(e, Json.obj(Json.parse("{\"lyrics\":{\"size\":99,\"transition\":\"NOPE\",\"opacity\":-4,\"maxLines\":100},\"hud\":{\"notifSeconds\":0},\"unknown\":1}")));
        e.sanitize();
        check(e.lyrics.size == 3f && e.lyrics.opacity == 0.05f && e.lyrics.maxLines == 6, "sanitize clamps");
        check(e.lyrics.transition == SonoraConfig.TransitionStyle.FLOATING_FADE, "bad enum keeps default");
        check(e.hud.notifSeconds == 2, "notif clamp");

        for (StylePresets.Preset p : StylePresets.ALL) {
            SonoraConfig x = new SonoraConfig(); StylePresets.apply(x, p.name);
            check(x.lyrics.color == p.color && x.stylePreset.equals(p.name), "preset " + p.name);
        }

        Path tmp = Files.createTempDirectory("sonora-cfg");
        ScheduledExecutorService io = Executors.newSingleThreadScheduledExecutor();
        ConfigManager cm = new ConfigManager(tmp, io, s -> {});
        cm.load();
        cm.cfg.lyrics.size = 1.7f; cm.cfg.general.clientId = "secretid"; cm.saveNow();
        ConfigManager cm2 = new ConfigManager(tmp, io, s -> {});
        cm2.load();
        check(cm2.cfg.lyrics.size == 1.7f, "persisted across 'sessions'");
        String ex = cm.export();
        check(!ex.contains("secretid"), "export omits client id");
        cm2.cfg.lyrics.size = 1.0f;
        check(cm2.importJson(ex) == null && cm2.cfg.lyrics.size == 1.7f && cm2.cfg.general.clientId.equals("secretid"), "import keeps local client id");
        check(cm2.importJson("{\"nope\":1}") != null, "import rejects non-config");
        check(cm2.importJson("not json") != null, "import rejects garbage");
        cm2.reset(ConfigManager.Section.LYRICS);
        check(cm2.cfg.lyrics.size == 1.0f, "reset section");
        Files.writeString(tmp.resolve("config.json"), "{ broken");
        ConfigManager cm3 = new ConfigManager(tmp, io, s -> {});
        cm3.load();
        check(Files.exists(tmp.resolve("config.json.bak")) && cm3.cfg.lyrics.size == 1.0f, "corrupt config backed up");
        io.shutdownNow();
    }

    // ---------------------------------------------------------------------------------------------
    static void testLrc() {
        section("LRC parser + index lookup");
        String lrc = "[ar:Someone]\n[ti:Thing]\n[offset:+500]\n[00:10.00]First\n[00:12.5]Second <00:12.80>word\n[01:00.123][00:20.00]Repeated\n[00:30.00]\n\nnot a lyric line\n[00:05]Early";
        LyricsTrack t = LrcParser.parse("test", lrc);
        check(t != null && t.isSynced(), "parsed");
        List<LyricLine> l = t.lines;
        check(l.size() == 6, "line count " + l.size());
        check(l.get(0).timeMs() == 4500 && l.get(0).text().equals("Early"), "offset applied and sorted");
        check(l.get(2).timeMs() == 12000 && l.get(2).text().equals("Second word"), "fraction 1 digit + word tag stripped: " + l.get(2));
        check(l.get(3).timeMs() == 19500 && l.get(3).text().equals("Repeated"), "multi-timestamp 1");
        check(l.get(4).text().isEmpty(), "empty line kept as gap");
        check(l.get(5).timeMs() == 59623, "ms precision " + l.get(5).timeMs());
        check(t.indexAt(0) == -1 && t.indexAt(4499) == -1 && t.indexAt(4500) == 0 && t.indexAt(9_499) == 0 && t.indexAt(9_500) == 1, "indexAt boundaries");
        check(t.indexAt(10_000_000) == 5, "indexAt end");
        check(LrcParser.parse("x", "just words\nno stamps") == null, "no timestamps -> null");
        check(LrcParser.parse("x", "") == null && LrcParser.parse("x", null) == null, "empty -> null");
    }

    static void testWrapAndNormalize() {
        section("Text helpers");
        java.util.function.ToIntFunction<String> w = String::length;
        check(Text.wrap("hello brave new world", 11, w, 5).equals(List.of("hello brave", "new world")), "wrap words");
        List<String> cut = Text.wrap("aaa bbb ccc ddd eee fff", 7, w, 2);
        check(cut.size() == 2 && cut.get(1).endsWith("\u2026"), "truncates with ellipsis " + cut);
        check(Text.wrap("", 10, w, 3).isEmpty(), "empty");
        check(Text.wrap("\u3053\u3093\u306b\u3061\u306f\u4e16\u754c", 3, w, 5).size() >= 2, "CJK wraps without spaces");
        check(Text.wrap("supercalifragilistic", 5, w, 2).get(0).equals("supercalifragilistic"), "long word not dropped");
        check(Text.normalize("Song Name (feat. X) - Remastered 2011").equals("song name"), "normalize " + Text.normalize("Song Name (feat. X) - Remastered 2011"));
        check(Text.normalize("Beyonc\u00e9").equals("beyonc\u00e9"), "keeps accents");
        check(Text.fmtTime(65_000).equals("1:05") && Text.fmtTime(-5).equals("0:00"), "fmtTime");
        check(Text.dominantScript("\u043f\u0440\u0438\u0432\u0435\u0442 hi") == Text.ScriptGroup.CYRILLIC, "script detect");
    }

    // ---------------------------------------------------------------------------------------------
    static void testClock() {
        section("SyncClock");
        SyncClock c = new SyncClock();
        long ms = 1_000_000L;
        check(c.update(10_000, true, 0, 0, 200_000) == SyncClock.Result.INITIAL, "initial");
        check(c.position(5_000 * ms) == 15_000, "interpolates");
        check(c.update(15_100, true, 0, 5_000 * ms, 200_000) == SyncClock.Result.NORMAL && c.position(5_000 * ms) == 15_000, "deadband ignores jitter");
        c.update(15_400, true, 0, 5_000 * ms, 200_000);
        long p = c.position(5_000 * ms);
        check(p > 15_000 && p < 15_400, "slew is partial: " + p);
        check(c.update(60_000, true, 0, 6_000 * ms, 200_000) == SyncClock.Result.SEEK && c.position(6_000 * ms) == 60_000, "seek snaps");
        check(c.update(61_000, false, 0, 7_000 * ms, 200_000) == SyncClock.Result.PAUSED, "pause");
        check(c.position(99_000 * ms) == 61_000, "frozen while paused");
        check(c.update(61_000, true, 100 * ms, 8_000 * ms, 200_000) == SyncClock.Result.RESUMED, "resume");
        check(c.position(8_000 * ms) == 61_050, "rtt compensation " + c.position(8_000 * ms));
        c.update(61_000 + 2_000, true, 0, 8_000 * ms + 2_000 * ms, 200_000);
        check(c.update(5_000, true, 0, 11_000 * ms, 200_000) == SyncClock.Result.SEEK, "seek back");
        c.update(5_000, false, 0, 12_000 * ms, 200_000);
        check(c.update(90_000, false, 0, 13_000 * ms, 200_000) == SyncClock.Result.SEEK && c.position(13_000 * ms) == 90_000, "seek while paused");
        c.freeze(14_000 * ms);
        check(!c.isPlaying(), "freeze");
        SyncClock d = new SyncClock();
        d.update(199_000, true, 0, 0, 200_000);
        check(d.position(60_000 * ms) == 200_000, "clamped to duration");
    }

    static void testPkceVector() throws Exception {
        section("PKCE");
        String v = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"; // RFC 7636 appendix B
        check(SpotifyAuth.b64url(SpotifyAuth.sha256(v)).equals("E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM"), "RFC 7636 vector");
    }

    static void testTokenStore() throws Exception {
        section("TokenStore");
        Path d = Files.createTempDirectory("sonora-tok");
        TokenStore ts = new TokenStore(d);
        check(ts.load() == null && !ts.hasTokens(), "empty");
        TokenStore.Tokens t = new TokenStore.Tokens("acc\u00e9ss", "refresh", 123456789L);
        ts.save(t);
        check(ts.load().equals(t), "roundtrip");
        byte[] raw = Files.readAllBytes(d.resolve("spotify.dat"));
        check(!new String(raw, StandardCharsets.ISO_8859_1).contains("refresh"), "not plaintext");
        raw[raw.length - 1] ^= 1;
        Files.write(d.resolve("spotify.dat"), raw);
        check(new TokenStore(d).load() == null, "tamper detected");
        ts.clear();
        check(!ts.hasTokens(), "clear");
    }

    static void testStore() throws Exception {
        section("LyricsStore");
        Path d = Files.createTempDirectory("sonora-ly");
        LyricsStore s = new LyricsStore(d);
        TrackKey k = new TrackKey("id1", "Song (Live)", "The Artist", "Alb", 200_000);
        TrackKey k2 = new TrackKey("id2", "Song", "The Artist", "Other Album", 200_400);
        check(k.cacheId().equals(k2.cacheId()), "re-release shares cache id");
        check(s.getCached(k) == null && s.findManual(k) == null, "miss");
        LyricsTrack syn = LrcParser.parse("LRCLIB", "[00:01.00]hi\n[00:02.00]there");
        s.put(k, syn);
        check(new LyricsStore(d).getCached(k2).isSynced(), "disk hit in fresh instance");
        s.put(new TrackKey("n", "None", "X", "", 1000), LyricsTrack.none());
        check(new LyricsStore(d).getCached(new TrackKey("n", "None", "X", "", 1000)).kind == LyricsTrack.Kind.NONE, "negative cache");
        check(s.importManual(k, "no stamps") == null, "import rejects untimed text");
        check(s.importManual(k, "[00:03.00]mine") != null && s.findManual(k).lines.get(0).text().equals("mine"), "manual import");
        check(s.removeManual(k) && s.findManual(k) == null, "remove manual");
        Files.writeString(d.resolve("lrc").resolve("The Artist - Song.lrc"), "[00:01.00]local");
        check(s.findManual(k).source.equals("Local file"), "local file by name");
        check(s.diskEntries() >= 2, "disk entries");
    }

    // ---------------------------------------------------------------------------------------------
    // Fake Spotify account service + player API + LRCLIB, driving the real classes end to end.
    static volatile long trackStartMs;          // wall-clock when playback "started"
    static volatile long pausedAtPos = -1;      // >=0 while paused (position in ms)
    static volatile long seekBase = 0;          // position at trackStartMs
    static final AtomicInteger apiCalls = new AtomicInteger(), lrclibCalls = new AtomicInteger(), refreshCalls = new AtomicInteger();
    static volatile String challenge;

    static long fakePos() { return pausedAtPos >= 0 ? pausedAtPos : seekBase + (System.currentTimeMillis() - trackStartMs); }

    static void testFullFlow() throws Exception {
        section("Full flow against local fakes (auth, refresh, poll, LRCLIB, sync)");
        HttpServer fake = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int fp = fake.getAddress().getPort();
        String base = "http://127.0.0.1:" + fp;

        fake.createContext("/api/token", ex -> {
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> f = SpotifyAuth.parseQuery(body);
            String resp; int code = 200;
            if ("authorization_code".equals(f.get("grant_type"))) {
                String exp = SpotifyAuth.b64url(SpotifyAuth.sha256(f.getOrDefault("code_verifier", "")));
                if (!"CODE123".equals(f.get("code")) || !exp.equals(challenge) || !"cid".equals(f.get("client_id"))) { code = 400; resp = "{\"error\":\"invalid_grant\"}"; }
                else resp = "{\"access_token\":\"ACCESS1\",\"refresh_token\":\"REFRESH1\",\"expires_in\":3600}";
            } else if ("refresh_token".equals(f.get("grant_type")) && "REFRESH1".equals(f.get("refresh_token"))) {
                refreshCalls.incrementAndGet();
                resp = "{\"access_token\":\"ACCESS2\",\"expires_in\":3600}";
            } else { code = 400; resp = "{\"error\":\"bad\"}"; }
            byte[] b = resp.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(code, b.length); ex.getResponseBody().write(b); ex.close();
        });
        fake.createContext("/player", ex -> {
            apiCalls.incrementAndGet();
            String auth = ex.getRequestHeaders().getFirst("Authorization");
            if (!"Bearer ACCESS2".equals(auth)) { ex.sendResponseHeaders(401, -1); ex.close(); return; }
            long pos = fakePos();
            String json = "{\"is_playing\":" + (pausedAtPos < 0) + ",\"progress_ms\":" + pos + ",\"currently_playing_type\":\"track\","
                    + "\"item\":{\"id\":\"trk1\",\"name\":\"Test Song\",\"duration_ms\":20000,\"artists\":[{\"name\":\"A\"},{\"name\":\"B\"}],"
                    + "\"album\":{\"name\":\"Alb\",\"images\":[{\"url\":\"http://x/640\",\"width\":640},{\"url\":\"http://x/300\",\"width\":300},{\"url\":\"http://x/64\",\"width\":64}]}}}";
            byte[] b = json.getBytes(StandardCharsets.UTF_8);
            ex.getResponseHeaders().set("Content-Type", "application/json");
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        String synced = "[00:00.50]one\\n[00:02.00]two\\n[00:03.50]three\\n[00:05.00]four\\n[00:06.50]five";
        fake.createContext("/lrclib/api/get", ex -> {
            lrclibCalls.incrementAndGet();
            String q = ex.getRequestURI().getRawQuery();
            if (!q.contains("track_name=Test+Song") || !q.contains("artist_name=A%2C+B") || !q.contains("duration=20")) { ex.sendResponseHeaders(404, -1); ex.close(); return; }
            if (!"SONORA-test".equals(ex.getRequestHeaders().getFirst("User-Agent"))) { ex.sendResponseHeaders(403, -1); ex.close(); return; }
            byte[] b = ("{\"instrumental\":false,\"plainLyrics\":\"x\",\"syncedLyrics\":\"" + synced + "\"}").getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, b.length); ex.getResponseBody().write(b); ex.close();
        });
        fake.start();

        Path dir = Files.createTempDirectory("sonora-flow");
        ScheduledExecutorService io = Executors.newScheduledThreadPool(3);
        HttpClient http = HttpClient.newHttpClient();
        SonoraConfig cfg = new SonoraConfig();
        cfg.general.clientId = "cid";
        try (ServerSocket ss = new ServerSocket(0)) { cfg.general.callbackPort = ss.getLocalPort(); }
        cfg.performance.pollMs = 1000;

        // --- auth flow
        TokenStore store = new TokenStore(dir);
        SpotifyAuth auth = new SpotifyAuth(http, io, base + "/api/token", base + "/authorize");
        AtomicReference<String> authUrl = new AtomicReference<>();
        CompletableFuture<TokenStore.Tokens> fut = auth.authorize("cid", cfg.general.callbackPort, authUrl::set);
        Map<String, String> q = SpotifyAuth.parseQuery(URI.create(authUrl.get()).getRawQuery());
        check(q.get("code_challenge_method").equals("S256") && q.get("response_type").equals("code"), "authorize url params");
        check(q.get("redirect_uri").equals("http://127.0.0.1:" + cfg.general.callbackPort + "/callback"), "redirect uri");
        check(q.get("scope").contains("user-read-currently-playing") && !q.containsKey("client_secret"), "scope / no secret");
        challenge = q.get("code_challenge");
        String cb = "http://127.0.0.1:" + cfg.general.callbackPort + "/callback";
        HttpResponse<String> bad = http.send(HttpRequest.newBuilder(URI.create(cb + "?code=CODE123&state=WRONG")).build(), HttpResponse.BodyHandlers.ofString());
        check(bad.statusCode() == 400, "forged state rejected");
        check(fut.isCompletedExceptionally(), "auth fails on bad state");
        // second attempt, correct state
        fut = auth.authorize("cid", cfg.general.callbackPort, authUrl::set);
        q = SpotifyAuth.parseQuery(URI.create(authUrl.get()).getRawQuery());
        challenge = q.get("code_challenge");
        HttpResponse<String> good = http.send(HttpRequest.newBuilder(URI.create(cb + "?code=CODE123&state=" + q.get("state"))).build(), HttpResponse.BodyHandlers.ofString());
        check(good.statusCode() == 200 && good.body().contains("Connected"), "callback page");
        TokenStore.Tokens tok = fut.get(5, TimeUnit.SECONDS);
        check(tok.access().equals("ACCESS1") && tok.refresh().equals("REFRESH1"), "token exchange with PKCE verifier");
        // persist an already-expired access token so the service must refresh before first poll
        store.save(new TokenStore.Tokens(tok.access(), tok.refresh(), System.currentTimeMillis() - 1000));

        // --- engine + lyrics + service
        LyricsStore ls = new LyricsStore(dir);
        LrclibClient lr = new LrclibClient(http, "SONORA-test", base + "/lrclib/api");
        LyricsService lsvc = new LyricsService(ls, lr, io, () -> cfg);
        ArtService art = new ArtService(http, io);
        SonoraEngine eng = new SonoraEngine(() -> cfg, lsvc, art);
        List<String> log = Collections.synchronizedList(new ArrayList<>());
        List<SonoraEngine.LineEvent> events = Collections.synchronizedList(new ArrayList<>());
        List<String> tracks = Collections.synchronizedList(new ArrayList<>());
        eng.setListener(new SonoraEngine.Listener() {
            public void onTrack(TrackInfo t, boolean restart) { tracks.add(t.title() + "|" + t.artist() + "|" + t.artUrl() + "|restart=" + restart); }
            public void onTrackCleared() { tracks.add("cleared"); }
            public void onLine(SonoraEngine.LineEvent e) { events.add(e); }
        });
        ScheduledExecutorService spot = Executors.newSingleThreadScheduledExecutor();
        SpotifyService svc = new SpotifyService(http, spot, () -> cfg, new TokenStore(dir), auth, eng, () -> true, u -> {}, log::add, base + "/player");
        trackStartMs = System.currentTimeMillis(); seekBase = 0; pausedAtPos = -1;
        svc.start();

        AtomicBoolean run = new AtomicBoolean(true);
        Thread render = new Thread(() -> { while (run.get()) { eng.frame(System.nanoTime()); try { Thread.sleep(8); } catch (InterruptedException e) { return; } } });
        render.start();

        Thread.sleep(4600);                                // natural play through lines one, two, three (t ~ 4.6s)
        pausedAtPos = fakePos();                           // pause at ~4.6s (engine learns of it within one poll)
        Thread.sleep(1700);                                // allow detection latency (poll = 1s)
        int idxBefore = events.size();
        Thread.sleep(2300);                                // fully paused: no further lines may appear
        int duringPause = events.size();
        long frozen = eng.snapshot(System.nanoTime()).positionMs();
        long resumePos = pausedAtPos;
        seekBase = resumePos; trackStartMs = System.currentTimeMillis(); pausedAtPos = -1; // resume
        Thread.sleep(2800);                                // plays through four (5.0) and five (6.5)
        long seekWall = System.currentTimeMillis();
        seekBase = 500; trackStartMs = System.currentTimeMillis();                         // seek back to 0.5s
        Thread.sleep(3200);
        run.set(false); render.join();
        svc.shutdown();
        SonoraEngine.Snapshot snap = eng.snapshot(System.nanoTime());
        fake.stop(0); spot.shutdownNow(); io.shutdownNow();

        System.out.println("  events: " + events.stream().map(e -> e.index() + (e.natural() ? "n" : "j")).toList());
        System.out.println("  tracks: " + tracks + "  api calls: " + apiCalls + " lrclib: " + lrclibCalls + " refreshes: " + refreshCalls);
        check(refreshCalls.get() == 1, "expired token refreshed exactly once");
        check(lrclibCalls.get() == 1, "lyrics fetched once, not per poll");
        check(tracks.size() == 1 && tracks.get(0).startsWith("Test Song|A, B|http://x/300|restart=false"), "track change event, artists joined, art size picked: " + tracks);
        check(snap.lyricsState() == SonoraEngine.LyricsState.SYNCED && snap.lyricsLines() == 5, "lyrics synced state");
        check(snap.status() == ConnStatus.CONNECTED, "status connected: " + snap.status());
        // sequence checks (ignore the clearing event idx -1 at track start)
        List<Integer> idx = new ArrayList<>();
        for (SonoraEngine.LineEvent e : events) idx.add(e.index());
        for (int i = 1; i < idx.size(); i++) check(!idx.get(i).equals(idx.get(i - 1)), "no consecutive repeat at " + i + " " + idx);
        check(idx.containsAll(List.of(0, 1, 2, 3, 4)), "all lines shown: " + idx);
        check(idx.indexOf(0) < idx.indexOf(1) && idx.indexOf(1) < idx.indexOf(2) && idx.indexOf(2) < idx.indexOf(3) && idx.indexOf(3) < idx.indexOf(4), "in order, none skipped");
        check(duringPause == idxBefore, "no new line while paused (" + idxBefore + " -> " + duringPause + ")");
        check(Math.abs(frozen - resumePos) < 400, "position frozen while paused: " + frozen + " vs " + resumePos);
        int lastIdx = idx.size() - 1;
        check(idx.get(lastIdx) == 2, "after seek to 0.5s + ~3.2s the current line is 'three': " + idx.get(lastIdx));
        int four = idx.lastIndexOf(4);
        check(four >= 0 && idx.get(four + 1) <= 1 && !events.get(four + 1).natural(), "seek back jumps to an early line without a 'natural' flag (no sound)");
        int naturalCount = 0; for (SonoraEngine.LineEvent e : events) if (e.natural()) naturalCount++;
        check(naturalCount >= 3, "natural advances flagged: " + naturalCount);
        check(apiCalls.get() < 40, "poll rate sane: " + apiCalls.get() + " calls in ~14s");
    }
}
