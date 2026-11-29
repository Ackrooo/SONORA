package dev.sonora.ui;

import dev.sonora.config.ConfigManager;
import dev.sonora.config.SonoraConfig;
import dev.sonora.engine.SonoraEngine;
import dev.sonora.lyrics.LyricsStore;
import dev.sonora.render.HudRenderer;
import dev.sonora.spotify.SpotifyService;

import java.util.function.IntConsumer;
import java.util.function.Supplier;

/** Shared context handed to every page/widget. */
public final class Ui {
    public static final String PROJECT_URL = "https://modrinth.com/mod/sonora";
    public static final String SUPPORT_URL = "https://modrinth.com/mod/sonora";
    public static volatile String lastAuthUrl = "";

    public final ConfigManager cm;
    public final SonoraEngine engine;
    public final SpotifyService spotify;
    public final HudRenderer hud;
    public final LyricsStore lyricsStore;
    public Runnable openHudEditor = () -> { };
    public Supplier<String> keyLabel = () -> "UP";
    public IntConsumer rebind = k -> { };
    public boolean rebinding;
    private String toast = "";
    private long toastUntil;

    public Ui(ConfigManager cm, SonoraEngine engine, SpotifyService spotify, HudRenderer hud, LyricsStore store) {
        this.cm = cm; this.engine = engine; this.spotify = spotify; this.hud = hud; this.lyricsStore = store;
    }

    public SonoraConfig c() { return cm.cfg; }
    public void save() { cm.save(); }
    public void toast(String s) { toast = s; toastUntil = System.currentTimeMillis() + 3200; }
    public String toastText() { return System.currentTimeMillis() < toastUntil ? toast : null; }
    public float toastFade() { return Math.min(1f, Math.max(0f, (toastUntil - System.currentTimeMillis()) / 400f)); }
}
