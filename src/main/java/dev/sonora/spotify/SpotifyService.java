package dev.sonora.spotify;

import dev.sonora.config.SonoraConfig;
import dev.sonora.util.Json;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;

/** Owns the Spotify session: auth, token refresh and the adaptive polling loop. All network work is off-thread. */
public final class SpotifyService {
    public interface Sink {
        void onPlayback(TrackInfo track, boolean playing, long progressMs, long rttNanos, long recvNanos);
        void onNothingPlaying(long nowNanos);
        void onPollFailed(long nowNanos);
        void onStatus(ConnStatus status, String detail);
    }

    static final String DEFAULT_API = "https://api.spotify.com/v1/me/player/currently-playing?additional_types=episode";

    private final HttpClient http;
    private final ScheduledExecutorService exec;
    private final Supplier<SonoraConfig> cfg;
    private final TokenStore store;
    private final SpotifyAuth auth;
    private final Sink sink;
    private final BooleanSupplier windowFocused;
    private final Consumer<String> authUrlHandler;
    private final Consumer<String> log;
    private final String apiUrl;

    private volatile TokenStore.Tokens tokens;
    private volatile boolean running;
    private volatile boolean pollScheduled;
    private int failures;
    private volatile ConnStatus status = ConnStatus.DISCONNECTED;
    private volatile String detail = "";
    private volatile long lastRemainingMs = -1;
    private volatile boolean lastPlaying;

    public SpotifyService(HttpClient http, ScheduledExecutorService exec, Supplier<SonoraConfig> cfg, TokenStore store,
                          SpotifyAuth auth, Sink sink, BooleanSupplier windowFocused, Consumer<String> authUrlHandler,
                          Consumer<String> log) {
        this(http, exec, cfg, store, auth, sink, windowFocused, authUrlHandler, log, DEFAULT_API);
    }

    SpotifyService(HttpClient http, ScheduledExecutorService exec, Supplier<SonoraConfig> cfg, TokenStore store,
                   SpotifyAuth auth, Sink sink, BooleanSupplier windowFocused, Consumer<String> authUrlHandler,
                   Consumer<String> log, String apiUrl) {
        this.apiUrl = apiUrl;
        this.http = http; this.exec = exec; this.cfg = cfg; this.store = store; this.auth = auth;
        this.sink = sink; this.windowFocused = windowFocused; this.authUrlHandler = authUrlHandler; this.log = log;
    }

    public ConnStatus status() { return status; }
    public String detail() { return detail; }
    public boolean hasTokens() { return tokens != null; }
    public long tokenExpiresAtMs() { TokenStore.Tokens t = tokens; return t == null ? 0 : t.expiresAtMs(); }

    // ------------------------------------------------------------------ lifecycle
    public void start() {
        running = true;
        if (cfg.get().general.clientId.isEmpty()) { setStatus(ConnStatus.NO_CLIENT_ID, ""); return; }
        tokens = store.load();
        if (tokens == null) { setStatus(ConnStatus.DISCONNECTED, ""); return; }
        if (cfg.get().general.autoConnect) { setStatus(ConnStatus.CONNECTED, ""); schedulePoll(0); }
        else setStatus(ConnStatus.DISCONNECTED, "Auto-connect is off");
    }

    /** Called when the user (or autoConnect) wants the stored session used. */
    public void resume() {
        if (cfg.get().general.clientId.isEmpty()) { setStatus(ConnStatus.NO_CLIENT_ID, ""); return; }
        if (tokens == null) tokens = store.load();
        if (tokens == null) { setStatus(ConnStatus.DISCONNECTED, ""); return; }
        setStatus(ConnStatus.CONNECTED, "");
        schedulePoll(0);
    }

    public void connect() {
        String id = cfg.get().general.clientId;
        if (id.isEmpty()) { setStatus(ConnStatus.NO_CLIENT_ID, ""); return; }
        setStatus(ConnStatus.AUTHORIZING, "");
        auth.authorize(id, cfg.get().general.callbackPort, authUrlHandler).whenComplete((t, e) -> {
            if (e != null) {
                Throwable c = e.getCause() != null ? e.getCause() : e;
                setStatus(ConnStatus.ERROR, c.getMessage() == null ? c.toString() : c.getMessage());
                return;
            }
            tokens = t;
            try { store.save(t); } catch (IOException ex) { log.accept("Could not persist tokens: " + ex.getMessage()); }
            failures = 0;
            setStatus(ConnStatus.CONNECTED, "");
            schedulePoll(0);
        });
    }

    public void disconnect() {
        auth.cancel();
        tokens = null;
        store.clear();
        setStatus(cfg.get().general.clientId.isEmpty() ? ConnStatus.NO_CLIENT_ID : ConnStatus.DISCONNECTED, "");
        sink.onNothingPlaying(System.nanoTime());
    }

    public void pollSoon() { if (tokens != null && running) schedulePoll(0); }

    public void shutdown() { running = false; auth.cancel(); }

    // ------------------------------------------------------------------ polling
    private synchronized void schedulePoll(long delayMs) {
        if (!running) return;
        if (pollScheduled && delayMs > 0) return;
        pollScheduled = true;
        exec.schedule(this::poll, Math.max(0, delayMs), TimeUnit.MILLISECONDS);
    }

    private void poll() {
        pollScheduled = false;
        if (!running || tokens == null) return;
        long next = baseInterval();
        try {
            ensureFreshToken(false);
            long t0 = System.nanoTime();
            HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(apiUrl))
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "Bearer " + tokens.access())
                    .GET().build(), HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            long t1 = System.nanoTime();
            int sc = r.statusCode();
            if (sc == 200) {
                failures = 0;
                handle200(r.body(), t1 - t0, t1);
                if (status != ConnStatus.CONNECTED) setStatus(ConnStatus.CONNECTED, "");
                next = adaptiveInterval();
            } else if (sc == 204) {
                failures = 0;
                lastPlaying = false; lastRemainingMs = -1;
                sink.onNothingPlaying(t1);
                setStatus(ConnStatus.IDLE, "");
                next = Math.max(baseInterval() * 2, 4000);
            } else if (sc == 401) {
                ensureFreshToken(true);
                next = 0;
            } else if (sc == 429) {
                long ra = r.headers().firstValue("Retry-After").map(s -> { try { return Long.parseLong(s.trim()); } catch (Exception e) { return 5L; } }).orElse(5L);
                next = Math.max(ra * 1000L, 5000L);
                setStatus(ConnStatus.RATE_LIMITED, "Retrying in " + ra + "s");
            } else if (sc == 403) {
                setStatus(ConnStatus.ERROR, "Spotify refused access (403). If your app is in development mode, add your account under User Management in the Spotify dashboard.");
                next = 30_000;
            } else {
                throw new IOException("Spotify HTTP " + sc);
            }
        } catch (SpotifyAuth.AuthException e) {
            if (e.fatal) {
                tokens = null; store.clear();
                setStatus(ConnStatus.DISCONNECTED, "Session expired \u2013 please reconnect.");
                sink.onNothingPlaying(System.nanoTime());
                return;
            }
            fail(e.getMessage());
            next = backoff();
        } catch (IOException e) {
            fail(e.getMessage());
            next = backoff();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return;
        } catch (RuntimeException e) {
            log.accept("Poll error: " + e);
            fail(e.getClass().getSimpleName());
            next = backoff();
        }
        schedulePoll(next);
    }

    private void fail(String why) {
        failures++;
        sink.onPollFailed(System.nanoTime());
        setStatus(ConnStatus.RECONNECTING, why == null ? "" : why);
    }

    private long backoff() { return Math.min(30_000L, 1000L << Math.min(failures, 5)); }

    private long baseInterval() {
        SonoraConfig c = cfg.get();
        long v = c.performance.pollMs;
        if (c.performance.lowPerformance) v = Math.max(v, 4000);
        if (!c.performance.backgroundSync && !windowFocused.getAsBoolean()) v = Math.max(v, 10_000);
        return v;
    }

    private long adaptiveInterval() {
        long base = baseInterval();
        if (!lastPlaying) return Math.max(base * 2, 4000);
        long rem = lastRemainingMs;
        if (rem > 0 && rem < base + 600) return Math.max(400, rem + 300); // land just after the track ends
        return base;
    }

    private void ensureFreshToken(boolean force) throws IOException, SpotifyAuth.AuthException, InterruptedException {
        TokenStore.Tokens t = tokens;
        if (t == null) return;
        if (!force && t.expiresAtMs() - System.currentTimeMillis() > 60_000) return;
        TokenStore.Tokens n = auth.refresh(cfg.get().general.clientId, t);
        tokens = n;
        try { store.save(n); } catch (IOException e) { log.accept("Could not persist refreshed tokens: " + e.getMessage()); }
    }

    private void handle200(String body, long rttNanos, long recvNanos) {
        Map<String, Object> m = Json.obj(Json.parse(body));
        if (m == null) { sink.onNothingPlaying(recvNanos); return; }
        boolean playing = Json.bool(m, "is_playing", false);
        long progress = Json.num(m, "progress_ms", 0);
        String type = Json.str(m, "currently_playing_type");
        Map<String, Object> item = Json.obj(m.get("item"));
        TrackInfo ti;
        if ("ad".equals(type) || item == null) {
            ti = new TrackInfo("ad", "Advertisement", "Spotify", "", 0, null, false, TrackInfo.Kind.AD);
        } else {
            boolean episode = "episode".equals(Json.str(item, "type"));
            String artist = "";
            String album = "";
            String art = null;
            if (episode) {
                Map<String, Object> show = Json.obj(item.get("show"));
                artist = Json.str(show, "publisher") == null ? "" : Json.str(show, "publisher");
                album = Json.str(show, "name") == null ? "" : Json.str(show, "name");
                art = pickImage(Json.arr(item.get("images")));
            } else {
                List<Object> as = Json.arr(item.get("artists"));
                StringBuilder sb = new StringBuilder();
                if (as != null) for (Object o : as) {
                    String n = Json.str(Json.obj(o), "name");
                    if (n != null) { if (sb.length() > 0) sb.append(", "); sb.append(n); }
                }
                artist = sb.toString();
                Map<String, Object> al = Json.obj(item.get("album"));
                album = Json.str(al, "name") == null ? "" : Json.str(al, "name");
                art = al == null ? null : pickImage(Json.arr(al.get("images")));
            }
            ti = new TrackInfo(Json.str(item, "id"), nz(Json.str(item, "name")), artist, album,
                    Json.num(item, "duration_ms", 0), art, Json.bool(item, "is_local", false),
                    episode ? TrackInfo.Kind.EPISODE : TrackInfo.Kind.TRACK);
        }
        lastPlaying = playing;
        lastRemainingMs = ti.durationMs() > 0 ? ti.durationMs() - progress : -1;
        sink.onPlayback(ti, playing, progress, rttNanos, recvNanos);
    }

    private static String nz(String s) { return s == null ? "" : s; }

    /** Smallest image that is at least ~200px wide (falls back to the first). */
    private static String pickImage(List<Object> images) {
        if (images == null || images.isEmpty()) return null;
        String best = null; long bestW = Long.MAX_VALUE;
        for (Object o : images) {
            Map<String, Object> im = Json.obj(o);
            long w = Json.num(im, "width", 300);
            String u = Json.str(im, "url");
            if (u != null && w >= 200 && w < bestW) { best = u; bestW = w; }
        }
        return best != null ? best : Json.str(Json.obj(images.get(0)), "url");
    }

    private void setStatus(ConnStatus s, String d) {
        status = s; detail = d == null ? "" : d;
        sink.onStatus(s, detail);
    }
}
