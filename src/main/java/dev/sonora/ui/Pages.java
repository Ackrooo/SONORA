package dev.sonora.ui;

import dev.sonora.config.ConfigManager;
import dev.sonora.config.SonoraConfig;
import dev.sonora.config.SonoraConfig.*;
import dev.sonora.config.StylePresets;
import dev.sonora.engine.SonoraEngine;
import dev.sonora.mc.Gfx;
import dev.sonora.mc.McCompat;
import dev.sonora.render.Colors;
import dev.sonora.spotify.ConnStatus;
import dev.sonora.spotify.TrackInfo;
import dev.sonora.util.Text;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** Builds the rows of every control-panel page. All widgets read/write config through lambdas so reset/import just work. */
public final class Pages {
    private Pages() {}

    public static final String[] NAMES = {"Overview", "Skies", "Lyrics", "Styles", "HUD", "Performance", "Settings", "Information"};
    public static final String[] SUBTITLES = {
        "Everything at a glance", "Song title in the sky", "Floating lyrics, your way", "One-click looks",
        "Place and size on-screen elements", "Smooth and light", "Spotify, lyrics and configuration", "About SONORA"};

    public static List<Row> build(int page, Ui ui) {
        return switch (page) {
            case 0 -> overview(ui); case 1 -> skies(ui); case 2 -> lyrics(ui); case 3 -> styles(ui);
            case 4 -> hud(ui); case 5 -> performance(ui); case 6 -> settings(ui); default -> information(ui);
        };
    }

    // ------------------------------------------------------------------ helpers
    private static Function<Float, String> f2 = v -> String.format("%.2f", v);
    private static Function<Float, String> f1 = v -> String.format("%.1f", v);
    private static Function<Float, String> deg = v -> Math.round(v) + "\u00B0";
    private static Function<Float, String> pct = v -> Math.round(v * 100) + "%";
    private static Function<Float, String> whole = v -> String.valueOf(Math.round(v));

    private static Widget sl(float min, float max, float step, Supplier<Float> g, Consumer<Float> s, Function<Float, String> fmt) { return W.slider(min, max, step, g, s, fmt); }
    private static Widget ti(int min, int max, int step, Supplier<Integer> g, Consumer<Integer> s, Function<Float, String> fmt) {
        return W.slider(min, max, step, () -> (float) g.get(), v -> s.accept(Math.round(v)), fmt);
    }

    private static void reset(List<Row> rows, Ui ui, String what, ConfigManager.Section sec) {
        rows.add(Row.header("Reset"));
        rows.add(Row.of("Reset " + what, "Restores defaults for this section only", W.button("Reset", () -> { ui.cm.reset(sec); ui.toast(what + " reset"); })));
    }

    private static Row.Custom preview(boolean lyrics) {
        return new Row.Custom() {
            public float height(float w) { return 78; }
            public void draw(Gfx g, float x, float y, float w, int mx, int my, float dt, Ui ui) {
                g.rrect(x, y, w, 74, 8, 0xFF0F0E15);
                g.gradV(x + 1, y + 1, w - 2, 36, 0xFF2B2250, 0xFF5A3E7A);
                g.gradV(x + 1, y + 37, w - 2, 36, 0xFF5A3E7A, 0xFFE29C6B);
                g.rrectBorder(x, y, w, 74, 8, 0xFF34304A);
                g.text("LIVE PREVIEW", x + 8, y + 6, Colors.argb(0xFFFFFF, 0.55f));
                g.scissor(x + 1, y + 1, x + w - 1, y + 73);
                if (lyrics) ui.hud.drawLyricsPreview(g, x, y + 8, w, 66, 0.9f);
                else ui.hud.drawTitlePreview(g, x, y + 8, w, 66, 0.8f);
                g.unscissor();
            }
        };
    }

    private static Row title(String s) { return Row.header(s); }

    // ------------------------------------------------------------------ Overview
    private static List<Row> overview(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.custom(new Row.Custom() {
            public float height(float w) { return 84; }
            public void draw(Gfx g, float x, float y, float w, int mx, int my, float dt, Ui u) {
                SonoraEngine.Snapshot s = u.engine.snapshot(System.nanoTime());
                g.rrect(x, y, w, 80, 8, Colors.CARD);
                g.rrectBorder(x, y, w, 80, 8, Colors.STROKE);
                TrackInfo t = s.track();
                float as = 56;
                if (u.hud.art.ready() && t != null) u.hud.art.draw(g, x + 8, y + 8, as, 1f);
                else { g.rrect(x + 8, y + 8, as, as, 6, 0xFF2A2736); g.text("\u266A", x + 8 + as / 2f - 3, y + 8 + as / 2f - 4, 0xFFA78BFA); }
                float tx = x + 72, mw = w - 82;
                if (t == null) {
                    g.text("Nothing playing", tx, y + 12, 1.2f, 0xFFECE9F5, false, FontStyle.BOLD);
                    g.text(g.fit(s.status().label + (s.statusDetail().isEmpty() ? "" : " \u2013 " + s.statusDetail()), mw), tx, y + 28, 0xFF9A95AD);
                } else {
                    g.text(g.fit(t.title(), mw / 1.2f), tx, y + 10, 1.2f, 0xFFECE9F5, false, FontStyle.BOLD);
                    g.text(g.fit(t.artist() + (t.album().isEmpty() ? "" : "  \u2022  " + t.album()), mw), tx, y + 25, 0xFF9A95AD);
                    float frac = t.durationMs() > 0 ? Colors.clamp01(s.positionMs() / (float) t.durationMs()) : 0;
                    g.rrect(tx, y + 42, mw, 4, 2, 0xFF34304A);
                    g.rrect(tx, y + 42, Math.max(3, mw * frac), 4, 2, 0xFFA78BFA);
                    g.text(Text.fmtTime(s.positionMs()), tx, y + 50, 0.8f, 0xFF9A95AD, false, FontStyle.DEFAULT);
                    String d = Text.fmtTime(t.durationMs());
                    g.text(d, tx + mw - g.textW(d) * 0.8f, y + 50, 0.8f, 0xFF9A95AD, false, FontStyle.DEFAULT);
                }
                chip(g, tx, y + 63, s.status().connected() ? "Spotify: " + (s.stale() ? "stale" : s.status().label) : "Spotify: " + s.status().label,
                        s.status() == ConnStatus.CONNECTED ? Colors.GOOD : (s.status().connected() ? Colors.WARN : Colors.BAD));
                String ls = lyricsStatus(s);
                chip(g, tx + g.textW("Spotify: " + (s.status().connected() ? s.status().label : s.status().label)) + 22, y + 63, ls,
                        s.lyricsState() == SonoraEngine.LyricsState.SYNCED ? Colors.GOOD : (s.lyricsState() == SonoraEngine.LyricsState.SEARCHING ? Colors.ACCENT_SOFT : Colors.WARN));
            }
        }));
        r.add(Row.of("SONORA", "Master switch for everything", W.toggle(() -> ui.c().enabled, v -> ui.c().enabled = v)));
        r.add(Row.of("Lyrics", "Floating lyrics on or off", W.toggle(() -> ui.c().lyrics.enabled, v -> ui.c().lyrics.enabled = v)));
        r.add(Row.of("Song title", "Sky, in front of you, or hidden (lyrics unaffected)", W.cycle(TitleMode.class, () -> ui.c().sky.mode, v -> setMode(ui, v))));
        r.add(Row.of("Lyrics position", "In the world, or fixed on screen", W.cycle(Anchor.class, () -> ui.c().lyrics.anchor, v -> ui.c().lyrics.anchor = v)));
        r.add(Row.custom(preview(true)));
        r.add(Row.of("Spotify", null, W.primary(() -> ui.spotify.status().connected() || ui.spotify.hasTokens() ? "Disconnect" : "Connect", () -> toggleConnect(ui))));
        r.add(Row.of("Lyrics", "Search again, ignoring the cache", W.button("Fetch now", () -> { ui.engine.reloadLyrics(); ui.toast("Searching for lyrics\u2026"); })));
        return r;
    }

    static void chip(Gfx g, float x, float y, String s, int dot) {
        float w = g.textW(s) + 16;
        g.rrect(x, y, w, 12, 6, 0xFF14131A);
        g.rrect(x + 5, y + 4, 4, 4, 2, 0xFF000000 | dot);
        g.text(s, x + 12, y + 2, 0xFFD0CCE0);
    }

    static String lyricsStatus(SonoraEngine.Snapshot s) {
        return switch (s.lyricsState()) {
            case SYNCED -> "Lyrics synced \u2022 " + s.lyricsSource();
            case SEARCHING -> "Searching lyrics\u2026";
            case PLAIN_ONLY -> "Only unsynced lyrics exist";
            case INSTRUMENTAL -> "Instrumental";
            case NOT_FOUND -> "No synced lyrics found";
            case AUTO_OFF -> "Auto lyrics is off";
            case ERROR -> "Lyrics offline \u2013 retrying";
            case NOT_APPLICABLE -> "No lyrics for this item";
            default -> "No lyrics";
        };
    }

    private static void setMode(Ui ui, TitleMode m) {
        ui.c().sky.mode = m;
        if (m != TitleMode.DISABLED) ui.c().sky.lastEnabledMode = m;
    }

    private static void toggleConnect(Ui ui) {
        if (ui.spotify.status().connected() || ui.spotify.hasTokens()) { ui.spotify.disconnect(); ui.toast("Disconnected from Spotify"); }
        else if (ui.c().general.clientId.isEmpty()) ui.toast("Enter your Spotify Client ID in Settings first");
        else { ui.spotify.connect(); ui.toast("Opening Spotify login in your browser\u2026"); }
    }

    // ------------------------------------------------------------------ Skies
    private static TitleLayout lay(Ui ui) { return ui.c().sky.mode == TitleMode.FRONT ? ui.c().sky.front : ui.c().sky.sky; }

    private static List<Row> skies(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.of("Song title display", "Sky (default), Front, or Disabled", W.cycle(TitleMode.class, () -> ui.c().sky.mode, v -> setMode(ui, v))));
        r.add(Row.custom(preview(false)));
        r.add(title("Content"));
        r.add(Row.of("Show song title", null, W.toggle(() -> lay(ui).showTitle, v -> lay(ui).showTitle = v)));
        r.add(Row.of("Show artist name", null, W.toggle(() -> lay(ui).showArtist, v -> lay(ui).showArtist = v)));
        r.add(Row.of("Show album artwork", "Optional thumbnail above the text", W.toggle(() -> lay(ui).showArt, v -> lay(ui).showArt = v)));
        r.add(title("Position (editing the active mode)"));
        r.add(Row.of("Stay fixed in the world", "Off = follows where you look", W.toggle(() -> lay(ui).worldFixed, v -> lay(ui).worldFixed = v)));
        r.add(Row.of("Text alignment", null, W.cycle(Align.class, () -> lay(ui).align, v -> lay(ui).align = v)));
        r.add(Row.of("Horizontal position", null, sl(-90, 90, 1, () -> lay(ui).horizontal, v -> lay(ui).horizontal = v, deg)));
        r.add(Row.of("Vertical position", "Height above the horizon", sl(-40, 80, 1, () -> lay(ui).vertical, v -> lay(ui).vertical = v, deg)));
        r.add(Row.of("Distance", "Further = smaller", sl(3, 60, 1, () -> lay(ui).distance, v -> lay(ui).distance = v, whole)));
        r.add(title("Look"));
        r.add(Row.of("Text size", null, sl(0.5f, 4, 0.05f, () -> lay(ui).size, v -> lay(ui).size = v, f2)));
        r.add(Row.of("Opacity", null, sl(0.05f, 1, 0.01f, () -> lay(ui).opacity, v -> lay(ui).opacity = v, pct)));
        r.add(Row.of("Text colour", null, W.color(() -> lay(ui).color, v -> lay(ui).color = v)));
        r.add(Row.of("Animation style", null, W.cycle(TransitionStyle.class, () -> lay(ui).animation, v -> lay(ui).animation = v)));
        r.add(Row.of("Fade speed", null, sl(0.3f, 3, 0.05f, () -> lay(ui).fadeSpeed, v -> lay(ui).fadeSpeed = v, f2)));
        r.add(Row.of("Visible for (seconds)", null, ti(2, 60, 1, () -> lay(ui).holdSeconds, v -> lay(ui).holdSeconds = v, whole)));
        r.add(Row.of("Keep visible while playing", null, W.toggle(() -> lay(ui).persistent, v -> lay(ui).persistent = v)));
        reset(r, ui, "Skies", ConfigManager.Section.SKY);
        return r;
    }

    // ------------------------------------------------------------------ Lyrics
    private static List<Row> lyrics(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.of("Show lyrics", "Independent of the song title", W.toggle(() -> ui.c().lyrics.enabled, v -> ui.c().lyrics.enabled = v)));
        r.add(Row.custom(preview(true)));
        r.add(title("Placement"));
        r.add(Row.of("Display position", "World = floats with you, Screen = fixed", W.cycle(Anchor.class, () -> ui.c().lyrics.anchor, v -> ui.c().lyrics.anchor = v)));
        r.add(Row.of("Distance", "Further = smaller", sl(3, 40, 1, () -> ui.c().lyrics.distance, v -> ui.c().lyrics.distance = v, whole)));
        r.add(Row.of("Vertical offset", null, sl(-50, 70, 1, () -> ui.c().lyrics.vertical, v -> ui.c().lyrics.vertical = v, deg)));
        r.add(Row.of("Horizontal offset", null, sl(-60, 60, 1, () -> ui.c().lyrics.horizontal, v -> ui.c().lyrics.horizontal = v, deg)));
        r.add(Row.of("World follow speed", "How lazily lyrics trail your view", sl(0.2f, 3, 0.05f, () -> ui.c().lyrics.followSpeed, v -> ui.c().lyrics.followSpeed = v, f2)));
        r.add(title("Text"));
        r.add(Row.of("Text size", null, sl(0.5f, 3, 0.05f, () -> ui.c().lyrics.size, v -> ui.c().lyrics.size = v, f2)));
        r.add(Row.of("Font", null, W.cycle(FontStyle.class, () -> ui.c().lyrics.font, v -> ui.c().lyrics.font = v)));
        r.add(Row.of("Text colour", null, W.color(() -> ui.c().lyrics.color, v -> ui.c().lyrics.color = v)));
        r.add(Row.of("Effect", "Shadow, glow or outline", W.cycle(Treatment.class, () -> ui.c().lyrics.treatment, v -> ui.c().lyrics.treatment = v)));
        r.add(Row.of("Effect colour", null, W.color(() -> ui.c().lyrics.glowColor, v -> ui.c().lyrics.glowColor = v)));
        r.add(Row.of("Opacity", null, sl(0.05f, 1, 0.01f, () -> ui.c().lyrics.opacity, v -> ui.c().lyrics.opacity = v, pct)));
        r.add(Row.of("Text alignment", null, W.cycle(Align.class, () -> ui.c().lyrics.align, v -> ui.c().lyrics.align = v)));
        r.add(Row.of("Line spacing", null, sl(0.9f, 2.5f, 0.05f, () -> ui.c().lyrics.lineSpacing, v -> ui.c().lyrics.lineSpacing = v, f2)));
        r.add(Row.of("Maximum visible lines", null, ti(1, 6, 1, () -> ui.c().lyrics.maxLines, v -> ui.c().lyrics.maxLines = v, whole)));
        r.add(Row.of("Show previous lyric", null, W.toggle(() -> ui.c().lyrics.showPrevious, v -> ui.c().lyrics.showPrevious = v)));
        r.add(Row.of("Show upcoming lyric", null, W.toggle(() -> ui.c().lyrics.showNext, v -> ui.c().lyrics.showNext = v)));
        r.add(title("Motion"));
        r.add(Row.of("Transition style", null, W.cycle(TransitionStyle.class, () -> ui.c().lyrics.transition, v -> ui.c().lyrics.transition = v)));
        r.add(Row.of("Fade duration", null, ti(100, 2000, 25, () -> ui.c().lyrics.fadeMs, v -> ui.c().lyrics.fadeMs = v, v -> Math.round(v) + " ms")));
        r.add(Row.of("Transition speed", null, sl(0.5f, 2, 0.05f, () -> ui.c().lyrics.transitionSpeed, v -> ui.c().lyrics.transitionSpeed = v, f2)));
        r.add(Row.of("Gentle floating", null, W.toggle(() -> ui.c().lyrics.floating, v -> ui.c().lyrics.floating = v)));
        r.add(title("Timing"));
        r.add(Row.of("Sync offset", "Positive = lyrics appear earlier", ti(-3000, 3000, 50, () -> ui.c().general.syncOffsetMs, v -> ui.c().general.syncOffsetMs = v, v -> Math.round(v) + " ms")));
        reset(r, ui, "Lyrics", ConfigManager.Section.LYRICS);
        return r;
    }

    // ------------------------------------------------------------------ Styles
    private static List<Row> styles(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.custom(preview(true)));
        r.add(Row.header("Presets \u2013 tweak anything afterwards in Lyrics / Skies"));
        r.add(Row.custom(new Row.Custom() {
            final int cols = 3;
            float lx, ly, lw;
            float cw(float w) { return (w - (cols - 1) * 6) / cols; }
            public float height(float w) { return (float) Math.ceil(StylePresets.ALL.size() / (double) cols) * 38 + 4; }
            public void draw(Gfx g, float x, float y, float w, int mx, int my, float dt, Ui u) {
                lx = x; ly = y; lw = w;
                float c = cw(w);
                for (int i = 0; i < StylePresets.ALL.size(); i++) {
                    StylePresets.Preset p = StylePresets.ALL.get(i);
                    float px = x + (i % cols) * (c + 6), py = y + (i / cols) * 38;
                    boolean sel = p.name.equals(u.c().stylePreset);
                    boolean hov = mx >= px && mx < px + c && my >= py && my < py + 34;
                    g.rrect(px, py, c, 34, 7, hov ? Colors.CARD_HOVER : Colors.CARD);
                    g.rrectBorder(px, py, c, 34, 7, sel ? Colors.ACCENT_SOFT : Colors.STROKE);
                    if (sel) g.rrect(px + 6, py + 30, c - 12, 2, 1, Colors.ACCENT);
                    FontStyle fs = p.font;
                    int tw = g.textW(p.name, fs);
                    g.text(p.name, px + (c - tw * 1.1f) / 2f, py + 7, 1.1f, 0xFF000000 | p.color, p.treatment == Treatment.SHADOW, fs);
                    String b = g.fit(p.blurb, c - 8);
                    g.text(b, px + (c - g.textW(b) * 0.75f) / 2f, py + 20, 0.75f, 0xFF9A95AD, false, FontStyle.DEFAULT);
                }
            }
            public boolean click(double mx, double my, int b, Ui u) {
                if (b != 0) return false;
                float c = cw(lw);
                for (int i = 0; i < StylePresets.ALL.size(); i++) {
                    float px = lx + (i % cols) * (c + 6), py = ly + (i / cols) * 38;
                    if (mx >= px && mx < px + c && my >= py && my < py + 34) {
                        StylePresets.apply(u.c(), StylePresets.ALL.get(i).name); u.save(); return true;
                    }
                }
                return false;
            }
        }));
        r.add(Row.header("Current"));
        r.add(Row.of("Active preset", "Changing individual settings keeps the name", W.cycle(PresetName.class, () -> PresetName.of(ui.c().stylePreset), v -> StylePresets.apply(ui.c(), v.title))));
        return r;
    }

    /** Enum mirror of the preset list so the standard cycle widget can step through presets. */
    public enum PresetName {
        LAVENDER("Lavender"), DREAMY("Dreamy"), COMIC("Comic"), SCRIPT("Script"), ICE("Ice"), ROYAL("Royal"),
        CLASSIC("Classic"), MINIMAL("Minimal"), NEON("Neon"), SUNSET("Sunset"), MONOCHROME("Monochrome");
        public final String title;
        PresetName(String t) { title = t; }
        static PresetName of(String n) { for (PresetName p : values()) if (p.title.equalsIgnoreCase(n)) return p; return LAVENDER; }
    }

    // ------------------------------------------------------------------ HUD
    private static List<Row> hud(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.of("Move and resize elements", "Drag with the mouse, scroll to resize", W.primary(() -> "Edit layout", () -> ui.openHudEditor.run())));
        r.add(title("Visibility"));
        r.add(Row.of("Song title", null, W.toggle(() -> ui.c().sky.mode != TitleMode.DISABLED, v -> setMode(ui, v ? ui.c().sky.lastEnabledMode : TitleMode.DISABLED))));
        r.add(Row.of("Lyrics", null, W.toggle(() -> ui.c().lyrics.enabled, v -> ui.c().lyrics.enabled = v)));
        r.add(Row.of("Connection indicator", null, W.toggle(() -> ui.c().hud.connection.visible, v -> ui.c().hud.connection.visible = v)));
        r.add(Row.of("Album artwork card", null, W.toggle(() -> ui.c().hud.art.visible, v -> ui.c().hud.art.visible = v)));
        r.add(Row.of("Progress indicator", null, W.toggle(() -> ui.c().hud.progress.visible, v -> ui.c().hud.progress.visible = v)));
        r.add(Row.of("Song notifications", null, W.toggle(() -> ui.c().hud.notification.visible, v -> ui.c().hud.notification.visible = v)));
        r.add(title("Scale and opacity"));
        element(r, ui, "Connection", () -> ui.c().hud.connection);
        element(r, ui, "Artwork card", () -> ui.c().hud.art);
        element(r, ui, "Progress", () -> ui.c().hud.progress);
        element(r, ui, "Notification", () -> ui.c().hud.notification);
        r.add(title("Notifications"));
        r.add(Row.of("Duration", null, ti(2, 20, 1, () -> ui.c().hud.notifSeconds, v -> ui.c().hud.notifSeconds = v, v -> Math.round(v) + " s")));
        r.add(Row.of("Animation", null, W.cycle(NotifAnim.class, () -> ui.c().hud.notifAnim, v -> ui.c().hud.notifAnim = v)));
        reset(r, ui, "HUD", ConfigManager.Section.HUD);

        r.add(title("HUD sounds (the menu itself is always silent)"));
        r.add(Row.of("Enable HUD sounds", "Master switch", W.toggle(() -> ui.c().sounds.master, v -> ui.c().sounds.master = v)));
        r.add(Row.of("Master volume", null, sl(0, 1, 0.01f, () -> ui.c().sounds.masterVolume, v -> ui.c().sounds.masterVolume = v, pct)));
        sound(r, ui, "Lyric appears", () -> ui.c().sounds.lyric);
        sound(r, ui, "Song change", () -> ui.c().sounds.songChange);
        sound(r, ui, "Song title appears", () -> ui.c().sounds.title);
        sound(r, ui, "Notification", () -> ui.c().sounds.notification);
        reset(r, ui, "HUD sounds", ConfigManager.Section.SOUNDS);
        return r;
    }

    private static void element(List<Row> r, Ui ui, String name, Supplier<Element> e) {
        r.add(Row.of(name + " scale", null, sl(0.5f, 2.5f, 0.05f, () -> e.get().scale, v -> e.get().scale = v, f2)));
        r.add(Row.of(name + " opacity", null, sl(0.1f, 1, 0.01f, () -> e.get().opacity, v -> e.get().opacity = v, pct)));
    }

    private static void sound(List<Row> r, Ui ui, String name, Supplier<Cat> c) {
        r.add(Row.of(name, null, W.toggle(() -> c.get().enabled, v -> c.get().enabled = v)));
        r.add(Row.of(name + " volume", null, sl(0, 1, 0.01f, () -> c.get().volume, v -> c.get().volume = v, pct)));
    }

    // ------------------------------------------------------------------ Performance
    private static List<Row> performance(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.of("Low-performance mode", "Cheapest effects, slower polling", W.toggle(() -> ui.c().performance.lowPerformance, v -> ui.c().performance.lowPerformance = v)));
        r.add(Row.of("Rendering quality", "Glow and blur detail", W.cycle(Quality.class, () -> ui.c().performance.renderQuality, v -> ui.c().performance.renderQuality = v)));
        r.add(Row.of("Animation quality", "Floating and drift", W.cycle(Quality.class, () -> ui.c().performance.animationQuality, v -> ui.c().performance.animationQuality = v)));
        r.add(Row.of("Reduce animation", "Quick plain fades only", W.toggle(() -> ui.c().performance.reduceAnimation, v -> ui.c().performance.reduceAnimation = v)));
        r.add(Row.of("Update frequency", "How often Spotify is asked. Lower = fewer requests, slower pause/seek detection", ti(1000, 10000, 250, () -> ui.c().performance.pollMs, v -> ui.c().performance.pollMs = v, v -> String.format("%.2fs", v / 1000f))));
        r.add(Row.of("Background synchronization", "Off = poll slowly while the window is unfocused", W.toggle(() -> ui.c().performance.backgroundSync, v -> ui.c().performance.backgroundSync = v)));
        reset(r, ui, "Performance", ConfigManager.Section.PERFORMANCE);
        return r;
    }

    // ------------------------------------------------------------------ Settings
    private static boolean confirmReset;

    private static List<Row> settings(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(title("Spotify account"));
        r.add(Row.custom(new Row.Custom() {
            public float height(float w) { return 30; }
            public void draw(Gfx g, float x, float y, float w, int mx, int my, float dt, Ui u) {
                ConnStatus st = u.spotify.status();
                int col = st == ConnStatus.CONNECTED ? Colors.GOOD : st.connected() ? Colors.WARN : st == ConnStatus.ERROR ? Colors.BAD : Colors.ACCENT_SOFT;
                g.rrect(x, y, w, 26, 6, Colors.CARD);
                g.rrect(x + 8, y + 10, 6, 6, 3, 0xFF000000 | col);
                g.text(st.label, x + 20, y + 4, 0xFFECE9F5);
                String d = u.spotify.detail();
                if (!d.isEmpty()) g.text(g.fit(d, w - 30), x + 20, y + 15, 0xFF9A95AD);
            }
        }));
        r.add(Row.of("Spotify Client ID", "From your app at developer.spotify.com (see README)", W.textField(() -> ui.c().general.clientId, v -> ui.c().general.clientId = v.strip(), "paste Client ID", 64)));
        r.add(Row.of("Account", null, W.primary(() -> ui.spotify.status().connected() || ui.spotify.hasTokens() ? "Disconnect" : "Connect", () -> toggleConnect(ui))));
        r.add(Row.of("Login link", "Copies the link if your browser didn't open", W.button("Copy link", () -> { if (Ui.lastAuthUrl.isEmpty()) ui.toast("Press Connect first"); else { McCompat.setClipboard(Ui.lastAuthUrl); ui.toast("Login link copied"); } })));
        r.add(Row.of("Connect automatically", "Reuse the saved login on startup", W.toggle(() -> ui.c().general.autoConnect, v -> ui.c().general.autoConnect = v)));
        r.add(Row.of("Callback port", "Must match the Redirect URI in your Spotify app", ti(1024, 65535, 1, () -> ui.c().general.callbackPort, v -> ui.c().general.callbackPort = v, whole)));
        r.add(title("Lyrics"));
        r.add(Row.of("Lyrics provider", "LRCLIB, or only your own .lrc files", W.cycle(Provider.class, () -> ui.c().general.provider, v -> ui.c().general.provider = v)));
        r.add(Row.of("Automatic lyric retrieval", null, W.toggle(() -> ui.c().general.autoLyrics, v -> ui.c().general.autoLyrics = v)));
        r.add(Row.of("Preferred script", "Prefers matching lyrics when several exist", W.cycle(ScriptPref.class, () -> ui.c().general.scriptPref, v -> ui.c().general.scriptPref = v)));
        r.add(Row.of("Import LRC from clipboard", "Copy a timestamped .lrc text, then press", W.button("Import", () -> importClipboard(ui))));
        r.add(Row.of("Remove imported LRC", "For the current song", W.button("Remove", () -> ui.toast(ui.engine.removeImported() ? "Imported lyrics removed" : "No imported lyrics for this song"))));
        r.add(Row.of("LRC folder", "Drop .lrc files named \"Artist - Title.lrc\" here", W.button("Open folder", () -> McCompat.openFolder(ui.lyricsStore.lrcFolder()))));
        r.add(Row.of("Clear lyrics cache", null, W.button("Clear", () -> { ui.lyricsStore.clear(); ui.toast("Lyrics cache cleared"); })));
        r.add(title("Controls"));
        r.add(Row.of("Open SONORA key", "Click, then press a key (Esc cancels)", W.dyn(() -> ui.rebinding ? "Press a key\u2026" : ui.keyLabel.get(), () -> ui.rebinding = true)));
        r.add(title("Configuration"));
        r.add(Row.of("Export", "Saves a file and copies it to the clipboard", W.button("Export", () -> export(ui))));
        r.add(Row.of("Import from clipboard", null, W.button("Import", () -> { String e = ui.cm.importJson(McCompat.clipboard()); ui.toast(e == null ? "Configuration imported" : e); })));
        r.add(Row.of("Import from file", "config/sonora/import.json", W.button("Import", () -> { String e = ui.cm.importFromFile(); ui.toast(e == null ? "Configuration imported" : e); })));
        r.add(Row.of("Reset everything", "Click twice to confirm", W.dyn(() -> confirmReset ? "Really reset?" : "Reset all", () -> {
            if (confirmReset) { ui.cm.reset(ConfigManager.Section.ALL); ui.toast("All settings reset"); confirmReset = false; } else confirmReset = true;
        })));
        return r;
    }

    private static void importClipboard(Ui ui) {
        String clip = McCompat.clipboard();
        if (ui.engine.currentTrack() == null) { ui.toast("Play a song first"); return; }
        ui.toast(ui.engine.importLrc(clip) ? "Lyrics imported for this song" : "Clipboard doesn't contain timestamped LRC text");
    }

    private static void export(Ui ui) {
        try { ui.cm.exportToFile(); } catch (IOException e) { ui.toast("Could not write file: " + e.getMessage()); return; }
        McCompat.setClipboard(ui.cm.export());
        ui.toast("Exported to config/sonora/export and clipboard");
    }

    // ------------------------------------------------------------------ Information
    private static List<Row> information(Ui ui) {
        List<Row> r = new ArrayList<>();
        r.add(Row.custom(new Row.Custom() {
            public float height(float w) { return 150; }
            public void draw(Gfx g, float x, float y, float w, int mx, int my, float dt, Ui u) {
                g.rrect(x, y, w, 146, 8, Colors.CARD);
                g.rrectBorder(x, y, w, 146, 8, Colors.STROKE);
                g.text("SONORA", x + 10, y + 8, 1.6f, 0xFFA78BFA, true, FontStyle.BOLD);
                String[][] kv = {
                    {"SONORA", McCompat.modVersion("sonora")},
                    {"Minecraft", McCompat.modVersion("minecraft")},
                    {"Fabric Loader", McCompat.modVersion("fabricloader")},
                    {"Fabric API", McCompat.modVersion("fabric-api")},
                    {"Spotify", u.spotify.status().label + (u.spotify.hasTokens() ? " (login saved, encrypted)" : "")},
                    {"Lyrics provider", u.c().general.provider == Provider.LRCLIB ? "LRCLIB (lrclib.net) + local .lrc files" : "Local .lrc files only"},
                    {"Cached lyrics", u.lyricsStore.diskEntries() + " songs"},
                };
                for (int i = 0; i < kv.length; i++) {
                    g.text(kv[i][0], x + 10, y + 30 + i * 12, 0xFF9A95AD);
                    g.text(g.fit(kv[i][1], w - 110), x + 96, y + 30 + i * 12, 0xFFECE9F5);
                }
                g.text("Lyrics via LRCLIB. Playback info via the Spotify Web API. Not affiliated with Spotify.", x + 10, y + 126, 0.8f, 0xFF6F6A82, false, FontStyle.DEFAULT);
            }
        }));
        r.add(title("Links"));
        r.add(Row.of("Project page", null, W.button("Open", () -> McCompat.openUri(Ui.PROJECT_URL))));
        r.add(Row.of("Support", null, W.button("Open", () -> McCompat.openUri(Ui.SUPPORT_URL))));
        r.add(Row.of("LRCLIB", "Free synced-lyrics database", W.button("Open", () -> McCompat.openUri("https://lrclib.net"))));
        r.add(Row.of("Spotify developer dashboard", null, W.button("Open", () -> McCompat.openUri("https://developer.spotify.com/dashboard"))));
        return r;
    }
}
