package dev.sonora.render;

import dev.sonora.config.SonoraConfig;
import dev.sonora.config.SonoraConfig.*;
import dev.sonora.engine.SonoraEngine;
import dev.sonora.mc.*;
import dev.sonora.spotify.ConnStatus;
import dev.sonora.spotify.TrackInfo;
import dev.sonora.util.Text;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/** Draws everything SONORA puts on screen and reacts to engine events (animations + HUD sounds). Render thread only. */
public final class HudRenderer implements SonoraEngine.Listener {
    private static final String[] SAMPLE_LYRICS = {"Your lyrics float right here", "inside your Minecraft world", "in sync with every beat"};

    private final Supplier<SonoraConfig> cfg;
    private final SonoraEngine engine;
    private final SonoraSounds sounds;
    public final ArtTexture art = new ArtTexture();
    public final LyricsView lyricsView = new LyricsView();
    public final TitleView titleView = new TitleView();
    private final LyricsView previewLyrics = new LyricsView();
    private int previewIdx = -1;
    private long previewNext;

    private boolean anchorInit;
    private float lyYaw, lyPitch, ttYaw, ttPitch;
    private long lastNs;
    private float timeSec;

    private TrackInfo notifTrack;
    private long notifStart;
    private int notifAccent = 0xA78BFA;
    private boolean notifActive;
    private final List<long[]> soundQueue = new ArrayList<>();

    public HudRenderer(Supplier<SonoraConfig> cfg, SonoraEngine engine, SonoraSounds sounds) {
        this.cfg = cfg; this.engine = engine; this.sounds = sounds;
        engine.setListener(this);
    }

    // ------------------------------------------------------------------ engine events
    @Override
    public void onTrack(TrackInfo t, boolean restart) {
        SonoraConfig c = cfg.get();
        long now = System.nanoTime();
        if (!c.enabled) return;
        if (t.kind() == TrackInfo.Kind.AD) { titleView.clear(now); return; }
        sounds.play(SonoraSounds.Kind.SONG_CHANGE);
        if (c.sky.mode != TitleMode.DISABLED) {
            titleView.onTrack(t, c.sky.active(), now);
            soundQueue.add(new long[]{now + 700_000_000L, SonoraSounds.Kind.TITLE.ordinal()});
        }
        if (c.hud.notification.visible) {
            notifTrack = t; notifStart = now; notifActive = true;
            soundQueue.add(new long[]{now + 250_000_000L, SonoraSounds.Kind.NOTIFICATION.ordinal()});
        }
    }

    @Override public void onTrackCleared() { long n = System.nanoTime(); titleView.clear(n); lyricsView.clear(n); notifActive = false; }

    @Override
    public void onLine(SonoraEngine.LineEvent e) {
        long now = System.nanoTime();
        lyricsView.onEvent(e, now);
        SonoraConfig c = cfg.get();
        if (e.natural() && !e.text().isEmpty() && c.enabled && c.lyrics.enabled) sounds.play(SonoraSounds.Kind.LYRIC);
    }

    // ------------------------------------------------------------------ main render
    public void render(Gfx g, float partial) {
        long now = System.nanoTime();
        engine.frame(now);
        art.sync(engine.art());
        tickAccent();
        SonoraConfig c = cfg.get();
        float dt = lastNs == 0 ? 0.016f : Math.min(0.1f, (now - lastNs) / 1e9f);
        lastNs = now; timeSec += dt;
        drainSounds(now);
        if (!c.enabled) return;

        McCompat.Cam cam = McCompat.camera(partial);
        updateAnchors(cam, dt, c);

        if (c.lyrics.enabled && lyricsView.hasContent()) drawLyrics(g, c, cam, now);
        if (c.sky.mode != TitleMode.DISABLED && titleView.active()) {
            TitleLayout lay = c.sky.active();
            titleView.draw(g, c, lay, c.sky.mode == TitleMode.SKY && lay.worldFixed, cam, ttYaw, ttPitch, art, now, timeSec, false);
        }
        SonoraEngine.Snapshot s = engine.snapshot(now);
        drawElements(g, c, s, now, false, null);
    }

    private void drainSounds(long now) {
        for (int i = soundQueue.size() - 1; i >= 0; i--) {
            long[] q = soundQueue.get(i);
            if (now >= q[0]) { sounds.play(SonoraSounds.Kind.values()[(int) q[1]]); soundQueue.remove(i); }
        }
    }

    private void updateAnchors(McCompat.Cam cam, float dt, SonoraConfig c) {
        float tp = cam.pitchUp() * 0.35f;
        if (!anchorInit) { lyYaw = ttYaw = cam.yaw(); lyPitch = ttPitch = tp; anchorInit = true; return; }
        float kl = 1f - (float) Math.exp(-dt * 3.0 * c.lyrics.followSpeed);
        float kt = 1f - (float) Math.exp(-dt * 6.0);
        lyYaw += Projector.wrap(cam.yaw() - lyYaw) * kl; lyPitch += (tp - lyPitch) * kl * 0.7f;
        ttYaw += Projector.wrap(cam.yaw() - ttYaw) * kt; ttPitch += (tp - ttPitch) * kt;
    }

    private void drawLyrics(Gfx g, SonoraConfig c, McCompat.Cam cam, long now) {
        Lyrics l = c.lyrics;
        float scale = 1.5f * l.size * Colors.clamp(10f / l.distance, 0.25f, 3f);
        float cx, cy, fade = 1f;
        if (l.anchor == Anchor.WORLD) {
            Projector.Point p = Projector.project(g.w(), g.h(), cam, lyYaw + l.horizontal, lyPitch + l.vertical);
            if (!p.visible()) return;
            cx = p.x(); cy = p.y(); fade = p.edgeFade();
        } else {
            cx = g.w() / 2f + Projector.degToPx(l.horizontal, g.h(), cam.fovDeg());
            cy = g.h() / 2f - Projector.degToPx(l.vertical, g.h(), cam.fovDeg());
        }
        lyricsView.draw(g, c, cx, cy, scale, fade, now, timeSec, g.w() * 0.62f);
    }

    // ------------------------------------------------------------------ 2D elements
    /** Draws connection / art / progress / notification. In edit mode all are forced visible with sample data. */
    private void drawElements(Gfx g, SonoraConfig c, SonoraEngine.Snapshot s, long now, boolean edit, Map<String, float[]> rects) {
        Hud h = c.hud;
        if (h.connection.visible || edit) put(rects, "connection", drawConnection(g, h.connection, s.status(), edit));
        TrackInfo t = s.track();
        boolean sample = edit && t == null;
        if (h.art.visible || edit) {
            if (t != null || sample) put(rects, "art", drawArtCard(g, h.art, t, sample));
        }
        if (h.progress.visible || edit) {
            if (t != null && t.durationMs() > 0 || sample)
                put(rects, "progress", drawProgress(g, h.progress, sample ? 62000 : s.positionMs(), sample ? 210000 : t.durationMs()));
        }
        if (edit) {
            put(rects, "notification", drawNotificationCard(g, c, sample || t == null ? null : t, 1f, 0f, 1f, sample || t == null));
        } else if (notifActive && notifTrack != null) {
            long ms = (now - notifStart) / 1_000_000L;
            float in = 380f, hold = h.notifSeconds * 1000f;
            if (ms > in + hold + in) { notifActive = false; return; }
            float p, alpha;
            if (ms < in) { p = Colors.easeOutCubic(ms / in); alpha = p; }
            else if (ms < in + hold) { p = 1f; alpha = 1f; }
            else { p = 1f - Colors.easeInOutSine((ms - in - hold) / in); alpha = p; }
            if (!c.performance.motion()) { p = 1f; }
            drawNotificationCard(g, c, notifTrack, alpha, 1f - p, p, false);
        }
    }

    private static void put(Map<String, float[]> m, String k, float[] r) { if (m != null && r != null) m.put(k, r); }

    private float[] place(Gfx g, Element e, float w, float h) {
        float x = Colors.clamp(e.x * g.w() - w / 2f, 2, g.w() - w - 2);
        float y = Colors.clamp(e.y * g.h() - h / 2f, 2, g.h() - h - 2);
        return new float[]{x, y, w, h};
    }

    private void card(Gfx g, float x, float y, float w, float h, float a) {
        g.rrect(x, y, w, h, 5, Colors.argb(0x14121C, 0.78f * a));
        g.rrectBorder(x, y, w, h, 5, Colors.argb(0x8B5CF6, 0.45f * a));
    }

    private float[] drawConnection(Gfx g, Element e, ConnStatus st, boolean edit) {
        String label = st.connected() ? "Spotify" : st.label;
        float sc = e.scale;
        float w = (g.textW(label) + 20) * sc, h = 15 * sc;
        float[] r = place(g, e, w, h);
        float a = e.opacity;
        card(g, r[0], r[1], w, h, a);
        int dot = switch (st) {
            case CONNECTED -> Colors.GOOD; case IDLE -> Colors.WARN; case RECONNECTING, RATE_LIMITED -> Colors.WARN;
            case AUTHORIZING -> Colors.ACCENT_SOFT; default -> Colors.BAD;
        };
        g.rrect(r[0] + 5 * sc, r[1] + h / 2f - 2 * sc, 4 * sc, 4 * sc, 2 * sc, Colors.mulA(0xFF000000 | dot, a));
        g.text(label, r[0] + 13 * sc, r[1] + (h - 8 * sc) / 2f + 0.5f, sc, Colors.argb(0xECE9F5, a), false, FontStyle.DEFAULT);
        return r;
    }

    private float[] drawArtCard(Gfx g, Element e, TrackInfo t, boolean sample) {
        float sc = e.scale, a = e.opacity;
        float w = 128 * sc, h = 34 * sc;
        float[] r = place(g, e, w, h);
        card(g, r[0], r[1], w, h, a);
        float as = 26 * sc;
        if (art.ready() && !sample) art.draw(g, r[0] + 4 * sc, r[1] + 4 * sc, as, a);
        else { g.rrect(r[0] + 4 * sc, r[1] + 4 * sc, as, as, 3, Colors.argb(0x2A2736, a)); g.text("\u266A", r[0] + 13 * sc, r[1] + 12 * sc, sc, Colors.argb(0xA78BFA, a), false, FontStyle.DEFAULT); }
        float tx = r[0] + 34 * sc, mw = (w - 38 * sc) / sc;
        g.text(g.fit(sample ? "Song Title" : t.title(), mw), tx, r[1] + 7 * sc, sc, Colors.argb(0xFFFFFF, a), false, FontStyle.BOLD);
        g.text(g.fit(sample ? "Artist" : t.artist(), mw / 0.8f), tx, r[1] + 19 * sc, sc * 0.8f, Colors.argb(0xB9B4C9, a), false, FontStyle.DEFAULT);
        return r;
    }

    private float[] drawProgress(Gfx g, Element e, long pos, long dur) {
        float sc = e.scale, a = e.opacity;
        float w = 170 * sc, h = 14 * sc;
        float[] r = place(g, e, w, h);
        float frac = dur > 0 ? Colors.clamp01(pos / (float) dur) : 0;
        float by = r[1] + h - 4 * sc;
        g.rrect(r[0], by, w, 3 * sc, 1.5f, Colors.argb(0xFFFFFF, 0.18f * a));
        g.rrect(r[0], by, Math.max(2, w * frac), 3 * sc, 1.5f, Colors.argb(0xA78BFA, a));
        g.text(Text.fmtTime(pos), r[0], r[1], sc * 0.75f, Colors.argb(0xD0CCE0, a), false, FontStyle.DEFAULT);
        String d = Text.fmtTime(dur);
        g.text(d, r[0] + w - g.textW(d) * 0.75f * sc, r[1], sc * 0.75f, Colors.argb(0xD0CCE0, a), false, FontStyle.DEFAULT);
        return r;
    }

    private float[] drawNotificationCard(Gfx g, SonoraConfig c, TrackInfo t, float alpha, float slideOut, float pop, boolean sample) {
        Element e = c.hud.notification;
        float sc = e.scale;
        float w = 156 * sc, h = 38 * sc;
        NotifAnim an = c.hud.notifAnim;
        float s2 = an == NotifAnim.POP ? sc * (0.85f + 0.15f * Colors.easeOutBack(pop)) : sc;
        float[] r = place(g, e, 156 * s2, 38 * s2);
        if (an == NotifAnim.SLIDE) r[0] += slideOut * 70f;
        float a = (an == NotifAnim.SLIDE ? Math.max(alpha, 0.0f) : alpha) * e.opacity;
        if (a < 0.02f) return r;
        float x = r[0], y = r[1];
        g.rrect(x, y, r[2], r[3], 6 * s2, Colors.argb(0x14121C, 0.86f * a));
        g.rrectBorder(x, y, r[2], r[3], 6 * s2, Colors.argb(notifAccent, 0.6f * a));
        g.rrect(x + 3 * s2, y + 5 * s2, 2 * s2, r[3] - 10 * s2, 1, Colors.argb(notifAccent, a));
        float as = 28 * s2;
        if (art.ready() && !sample) art.draw(g, x + 9 * s2, y + 5 * s2, as, a);
        else { g.rrect(x + 9 * s2, y + 5 * s2, as, as, 3, Colors.argb(0x2A2736, a)); g.text("\u266A", x + 19 * s2, y + 14 * s2, s2, Colors.argb(0xA78BFA, a), false, FontStyle.DEFAULT); }
        float tx = x + 42 * s2, mw = (r[2] - 46 * s2) / s2;
        g.text("NOW PLAYING", tx, y + 5 * s2, s2 * 0.6f, Colors.argb(notifAccent, a), false, FontStyle.BOLD);
        g.text(g.fit(sample || t == null ? "Song Title" : t.title(), mw), tx, y + 14 * s2, s2, Colors.argb(0xFFFFFF, a), false, FontStyle.BOLD);
        g.text(g.fit(sample || t == null ? "Artist" : t.artist(), mw / 0.8f), tx, y + 25 * s2, s2 * 0.8f, Colors.argb(0xB9B4C9, a), false, FontStyle.DEFAULT);
        return r;
    }

    /** Called when art colour is known; keeps the notification accent in sync. */
    public void setAccent(int rgb) { notifAccent = rgb; }
    public void tickAccent() { var a = engine.art(); if (a != null) notifAccent = a.accentRgb(); }

    // ------------------------------------------------------------------ layout editor + previews
    /** Draws every element with sample data and returns their screen rectangles (name -> x,y,w,h). */
    public void renderEdit(Gfx g, float partial, Map<String, float[]> rects) {
        SonoraConfig c = cfg.get();
        long now = System.nanoTime();
        timeSec += 0.016f;
        art.sync(engine.art());
        McCompat.Cam cam = McCompat.camera(partial);
        Lyrics l = c.lyrics;
        float ls = 1.5f * l.size * Colors.clamp(10f / l.distance, 0.25f, 3f);
        float cx = g.w() / 2f + Projector.degToPx(l.horizontal, g.h(), cam.fovDeg());
        float cy = g.h() / 2f - Projector.degToPx(l.vertical, g.h(), cam.fovDeg());
        String txt = "Your lyrics appear here";
        float tw = g.textW(txt, l.font) * ls;
        TextFx.draw(g, txt, cx - tw / 2f, cy - g.lineH() * ls / 2f, ls,
                new TextFx.Style(l.color, l.glowColor, l.opacity, l.treatment, l.font, 0, c.performance.effectiveRender()));
        rects.put("lyrics", new float[]{cx - tw / 2f, cy - g.lineH() * ls / 2f, tw, g.lineH() * ls});

        TitleLayout lay = c.sky.mode == TitleMode.DISABLED ? c.sky.sky : c.sky.active();
        Projector.Point p = Projector.project(g.w(), g.h(), cam, cam.yaw() + lay.horizontal, lay.vertical + (lay.worldFixed ? 0 : cam.pitchUp() * 0.35f));
        float ts = 1.25f * lay.size * Colors.clamp(10f / lay.distance, 0.25f, 3f);
        float px = p.visible() ? p.x() : g.w() / 2f, py = p.visible() ? p.y() : 20;
        titleView.drawSample(g, c, lay, "Song Title", "Artist", px, py, ts, lay.opacity, art);
        float bw = Math.max(g.textW("Song Title") * ts * 1.3f, 60), bh = g.lineH() * ts * 2.2f;
        rects.put("title", new float[]{px - bw / 2f, py - bh / 2f, bw, bh});

        SonoraEngine.Snapshot s = engine.snapshot(now);
        drawElements(g, c, s, now, true, rects);
    }

    /** Live preview of the lyrics inside a rectangle of the control panel. */
    public void drawLyricsPreview(Gfx g, float x, float y, float w, float h, float scaleMul) {
        SonoraConfig c = cfg.get();
        long now = System.nanoTime();
        LyricsView v = lyricsView.hasContent() ? lyricsView : previewLyrics;
        if (v == previewLyrics && now > previewNext) {
            previewIdx = (previewIdx + 1) % SAMPLE_LYRICS.length;
            String cur = SAMPLE_LYRICS[previewIdx];
            String prv = previewIdx > 0 ? SAMPLE_LYRICS[previewIdx - 1] : "";
            String nxt = previewIdx + 1 < SAMPLE_LYRICS.length ? SAMPLE_LYRICS[previewIdx + 1] : "";
            previewLyrics.onEvent(new SonoraEngine.LineEvent(previewIdx, cur, prv, nxt, false), now);
            previewNext = now + 2_600_000_000L;
        }
        float scale = 1.5f * c.lyrics.size * Colors.clamp(10f / c.lyrics.distance, 0.25f, 3f) * scaleMul;
        v.draw(g, c, x + w / 2f, y + h / 2f, scale, 1f, now, timeSec, w * 0.92f);
    }

    public void drawTitlePreview(Gfx g, float x, float y, float w, float h, float scaleMul) {
        SonoraConfig c = cfg.get();
        TitleLayout lay = c.sky.mode == TitleMode.DISABLED ? c.sky.sky : c.sky.active();
        TrackInfo t = engine.currentTrack();
        float ts = 1.25f * lay.size * Colors.clamp(10f / lay.distance, 0.25f, 3f) * scaleMul;
        titleView.drawSample(g, c, lay, t == null ? "Song Title" : t.title(), t == null ? "Artist" : t.artist(), x + w / 2f, y + h / 2f, ts, lay.opacity, art);
    }
}
