package dev.sonora.spotify;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import dev.sonora.util.Json;

import java.io.IOException;
import java.net.*;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/**
 * Spotify Authorization Code flow with PKCE (no client secret needed). Uses a one-shot loopback server on
 * 127.0.0.1 for the redirect, as required by Spotify for desktop apps.
 */
public final class SpotifyAuth {
    public static final String SCOPES = "user-read-currently-playing user-read-playback-state";
    static final String DEFAULT_TOKEN_URL = "https://accounts.spotify.com/api/token";
    static final String DEFAULT_AUTHORIZE_URL = "https://accounts.spotify.com/authorize";

    public static final class AuthException extends Exception {
        private static final long serialVersionUID = 1L;
        public final boolean fatal;
        public AuthException(String m, boolean fatal) { super(m); this.fatal = fatal; }
    }

    private final HttpClient http;
    private final ScheduledExecutorService exec;
    private final SecureRandom rnd = new SecureRandom();
    private final String tokenUrl;
    private final String authorizeUrl;
    private volatile HttpServer server;
    private volatile CompletableFuture<TokenStore.Tokens> active;

    public SpotifyAuth(HttpClient http, ScheduledExecutorService exec) { this(http, exec, DEFAULT_TOKEN_URL, DEFAULT_AUTHORIZE_URL); }

    /** Endpoints are injectable so the whole flow can be tested against a local fake server. */
    SpotifyAuth(HttpClient http, ScheduledExecutorService exec, String tokenUrl, String authorizeUrl) {
        this.http = http; this.exec = exec; this.tokenUrl = tokenUrl; this.authorizeUrl = authorizeUrl;
    }

    public static String redirectUri(int port) { return "http://127.0.0.1:" + port + "/callback"; }

    public synchronized CompletableFuture<TokenStore.Tokens> authorize(String clientId, int port, Consumer<String> urlSink) {
        cancel();
        CompletableFuture<TokenStore.Tokens> result = new CompletableFuture<>();
        active = result;
        String verifier = randomString(96);
        String challenge = b64url(sha256(verifier));
        String state = randomString(24);
        String redirect = redirectUri(port);
        try {
            HttpServer s = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
            server = s;
            s.createContext("/callback", ex -> handle(ex, state, clientId, redirect, verifier, result));
            s.setExecutor(exec);
            s.start();
        } catch (IOException e) {
            result.completeExceptionally(new AuthException("Port " + port + " is unavailable (" + e.getMessage() + "). Change the callback port in Settings.", false));
            return result;
        }
        String url = authorizeUrl + "?response_type=code"
                + "&client_id=" + enc(clientId)
                + "&scope=" + enc(SCOPES)
                + "&redirect_uri=" + enc(redirect)
                + "&state=" + enc(state)
                + "&code_challenge_method=S256&code_challenge=" + challenge;
        urlSink.accept(url);
        ScheduledFuture<?> timeout = exec.schedule(
                () -> result.completeExceptionally(new AuthException("Login timed out. Try again.", false)), 3, TimeUnit.MINUTES);
        result.whenComplete((t, e) -> { timeout.cancel(false); exec.schedule(this::stopServer, 1, TimeUnit.SECONDS); });
        return result;
    }

    public synchronized void cancel() {
        CompletableFuture<TokenStore.Tokens> a = active;
        if (a != null && !a.isDone()) a.completeExceptionally(new AuthException("Cancelled.", false));
        stopServer();
    }

    private void stopServer() {
        HttpServer s = server;
        server = null;
        if (s != null) s.stop(0);
    }

    private void handle(HttpExchange ex, String state, String clientId, String redirect, String verifier,
                        CompletableFuture<TokenStore.Tokens> result) throws IOException {
        Map<String, String> q = parseQuery(ex.getRequestURI().getRawQuery());
        String err = q.get("error");
        String code = q.get("code");
        boolean ok = false;
        String msg;
        if (err != null) msg = "Spotify said: " + err + ". You can close this tab and try again.";
        else if (code == null || !state.equals(q.get("state"))) msg = "This login link was invalid or expired. Start again from SONORA.";
        else { msg = "SONORA is connected. You can close this tab and return to Minecraft."; ok = true; }
        byte[] body = page(ok, msg).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        ex.sendResponseHeaders(ok ? 200 : 400, body.length);
        try (var os = ex.getResponseBody()) { os.write(body); }
        if (!ok) {
            result.completeExceptionally(new AuthException(err != null ? "Spotify login " + err : "Invalid login callback", false));
            return;
        }
        try {
            Map<String, String> form = new LinkedHashMap<>();
            form.put("grant_type", "authorization_code");
            form.put("code", code);
            form.put("redirect_uri", redirect);
            form.put("client_id", clientId);
            form.put("code_verifier", verifier);
            result.complete(tokenRequest(form, null));
        } catch (Exception e) {
            result.completeExceptionally(e);
        }
    }

    public TokenStore.Tokens refresh(String clientId, TokenStore.Tokens old) throws IOException, AuthException, InterruptedException {
        Map<String, String> form = new LinkedHashMap<>();
        form.put("grant_type", "refresh_token");
        form.put("refresh_token", old.refresh());
        form.put("client_id", clientId);
        return tokenRequest(form, old.refresh());
    }

    private TokenStore.Tokens tokenRequest(Map<String, String> form, String fallbackRefresh) throws IOException, AuthException, InterruptedException {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : form.entrySet()) {
            if (b.length() > 0) b.append('&');
            b.append(enc(e.getKey())).append('=').append(enc(e.getValue()));
        }
        HttpRequest req = HttpRequest.newBuilder(URI.create(tokenUrl))
                .timeout(Duration.ofSeconds(15))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(b.toString())).build();
        HttpResponse<String> r = http.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (r.statusCode() != 200) {
            String d = "";
            try { Map<String, Object> m = Json.obj(Json.parse(r.body())); d = Json.str(m, "error_description"); if (d == null) d = Json.str(m, "error"); } catch (Exception ignored) { }
            boolean fatal = r.statusCode() == 400 || r.statusCode() == 401;
            if (r.statusCode() >= 500) throw new IOException("Spotify auth server error " + r.statusCode());
            throw new AuthException("Spotify auth failed: " + (d == null || d.isEmpty() ? "HTTP " + r.statusCode() : d), fatal);
        }
        Map<String, Object> m = Json.obj(Json.parse(r.body()));
        String access = Json.str(m, "access_token");
        String refresh = Json.str(m, "refresh_token");
        if (refresh == null) refresh = fallbackRefresh;
        if (access == null || refresh == null) throw new AuthException("Spotify returned an incomplete token response.", true);
        long expires = System.currentTimeMillis() + Json.num(m, "expires_in", 3600) * 1000L;
        return new TokenStore.Tokens(access, refresh, expires);
    }

    // ----------------------------------------------------------- helpers
    private String randomString(int n) {
        String a = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-._~";
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(a.charAt(rnd.nextInt(a.length())));
        return b.toString();
    }

    static byte[] sha256(String s) {
        try { return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.US_ASCII)); }
        catch (Exception e) { throw new IllegalStateException(e); }
    }

    static String b64url(byte[] b) { return Base64.getUrlEncoder().withoutPadding().encodeToString(b); }
    static String enc(String s) { return URLEncoder.encode(s, StandardCharsets.UTF_8); }

    static Map<String, String> parseQuery(String raw) {
        Map<String, String> m = new HashMap<>();
        if (raw == null) return m;
        for (String p : raw.split("&")) {
            int i = p.indexOf('=');
            if (i <= 0) continue;
            m.put(URLDecoder.decode(p.substring(0, i), StandardCharsets.UTF_8), URLDecoder.decode(p.substring(i + 1), StandardCharsets.UTF_8));
        }
        return m;
    }

    private static String page(boolean ok, String msg) {
        String accent = ok ? "#a78bfa" : "#f87171";
        String safe = msg.replace("&", "&amp;").replace("<", "&lt;");
        return "<!doctype html><meta charset=utf-8><title>SONORA</title><body style=\"margin:0;height:100vh;display:grid;place-items:center;"
                + "background:#17151f;color:#eee;font-family:system-ui,sans-serif\"><div style=\"text-align:center;padding:40px 56px;border-radius:22px;"
                + "background:#211e2c;border:1px solid " + accent + "55\"><div style=\"font-size:13px;letter-spacing:.35em;color:" + accent
                + "\">SONORA</div><h1 style=\"font-weight:600;margin:14px 0 8px\">" + (ok ? "Connected" : "Couldn't connect")
                + "</h1><p style=\"color:#b9b4c9;margin:0\">" + safe + "</p></div>";
    }
}
