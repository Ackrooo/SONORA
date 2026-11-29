package dev.sonora;

import dev.sonora.config.*;
import dev.sonora.config.SonoraConfig.*;
import dev.sonora.engine.*;
import dev.sonora.lyrics.*;
import dev.sonora.mc.*;
import dev.sonora.render.HudRenderer;
import dev.sonora.spotify.*;
import dev.sonora.ui.*;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.net.http.HttpClient;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;

/**
 * Drives the renderer and control panel through hand-written Minecraft API stubs (dev-tests/stubs) to catch crashes,
 * NaN/garbage coordinates, unbalanced matrix pushes and runaway draw counts. It cannot judge how anything LOOKS.
 */
public final class RenderSmokeTest {
    static int failures;
    static void check(boolean ok, String m) { if (!ok) { failures++; System.out.println("  FAIL: " + m); } }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("sonora-smoke");
        ScheduledExecutorService io = Executors.newScheduledThreadPool(2);
        ConfigManager cm = new ConfigManager(dir, io, s -> {});
        cm.load();
        HttpClient http = HttpClient.newHttpClient();
        LyricsStore store = new LyricsStore(dir);
        TrackInfo track = new TrackInfo("t1", "A Rather Long Song Title For Wrapping Tests", "Some Artist, Another Artist", "Album", 60_000, null, false, TrackInfo.Kind.TRACK);
        StringBuilder lrc = new StringBuilder();
        for (int i = 0; i < 40; i++) lrc.append(String.format("[00:%02d.%02d]Line number %d which is deliberately quite long so that it has to wrap across more than one row on screen\n", i / 2, (i % 2) * 50, i));
        lrc.append("[00:21.00]\n[00:22.00]\u3053\u3093\u306b\u3061\u306f\u4e16\u754c \u0645\u0631\u062d\u0628\u0627 emoji-free\n");
        store.put(track.key(), LrcParser.parse("test", lrc.toString()));
        LyricsService ls = new LyricsService(store, new LrclibClient(http, "t"), Runnable::run, () -> cm.cfg);
        SonoraEngine eng = new SonoraEngine(() -> cm.cfg, ls, new ArtService(http, io));
        SonoraSounds sounds = new SonoraSounds(() -> cm.cfg);
        HudRenderer hud = new HudRenderer(() -> cm.cfg, eng, sounds);
        SpotifyService sp = new SpotifyService(http, io, () -> cm.cfg, new TokenStore(dir), new SpotifyAuth(http, io), eng, () -> true, u -> {}, s -> {});
        Ui ui = new Ui(cm, eng, sp, hud, store);

        long t0 = System.nanoTime();
        eng.onStatus(ConnStatus.CONNECTED, "");
        eng.onPlayback(track, true, 0, 0, t0);

        // ---- HUD across every transition style x quality x anchor
        int frames = 0, maxTexts = 0;
        for (TransitionStyle ts : TransitionStyle.values()) for (Quality q : Quality.values()) for (Anchor an : Anchor.values()) {
            cm.cfg.lyrics.transition = ts; cm.cfg.performance.renderQuality = q; cm.cfg.lyrics.anchor = an;
            cm.cfg.lyrics.showNext = q == Quality.HIGH; cm.cfg.lyrics.showPrevious = q != Quality.LOW;
            cm.cfg.lyrics.treatment = Treatment.values()[(frames / 7) % Treatment.values().length];
            for (int f = 0; f < 12; f++) {
                GuiGraphicsExtractor.texts = 0;
                Gfx g = new Gfx(new GuiGraphicsExtractor());
                hud.render(g, 0.5f);
                maxTexts = Math.max(maxTexts, GuiGraphicsExtractor.texts);
                frames++;
                Thread.sleep(9);
            }
        }
        System.out.println("HUD: " + frames + " frames OK, max text draws per frame = " + maxTexts);
        check(maxTexts < 220, "text draws per frame stays bounded (" + maxTexts + ")");

        // all transition mid-states with a sample title, notification and sky title
        cm.cfg.sky.mode = TitleMode.SKY; cm.cfg.hud.art.visible = true; cm.cfg.hud.progress.visible = true;
        eng.onPlayback(new TrackInfo("t2", "Second Song", "Artist", "Alb", 60_000, null, false, TrackInfo.Kind.TRACK), true, 0, 0, System.nanoTime());
        for (TransitionStyle ts : TransitionStyle.values()) for (NotifAnim na : NotifAnim.values()) {
            cm.cfg.sky.sky.animation = ts; cm.cfg.hud.notifAnim = na;
            eng.onPlayback(new TrackInfo("x" + ts + na, "Song " + ts, "Artist", "Alb", 60_000, null, false, TrackInfo.Kind.TRACK), true, 0, 0, System.nanoTime());
            for (int f = 0; f < 8; f++) { hud.render(new Gfx(new GuiGraphicsExtractor()), 0.1f); Thread.sleep(40); }
        }
        cm.cfg.performance.lowPerformance = true;
        hud.render(new Gfx(new GuiGraphicsExtractor()), 0f);
        cm.cfg.performance.lowPerformance = false;
        System.out.println("Titles/notifications OK");

        // ---- layout editor
        HudEditor ed = new HudEditor(ui);
        Gfx g = new Gfx(new GuiGraphicsExtractor());
        ed.render(g, 200, 100, 0f);
        for (int i = 0; i < 400; i += 25) { ed.click(i, i / 2, 0); ed.drag(7, -3, 427, 240); ed.scroll(i, i / 2, 1); ed.release(); ed.render(g, i, i / 2, 0f); }
        ed.click(10, 10, 1);
        System.out.println("Layout editor OK");

        // ---- control panel: click everywhere on every page, drag, scroll
        UiRoot root = new UiRoot(ui);
        for (int page = 0; page < Pages.NAMES.length; page++) {
            root.setPage(page);
            for (int f = 0; f < 5; f++) root.draw(new Gfx(new GuiGraphicsExtractor()), 200, 100, 0.016f);
            int draws0 = GuiGraphicsExtractor.fills;
            for (int y = 30; y < 230; y += 9) for (int x = 20; x < 410; x += 17) {
                root.click(x, y, 0); root.drag(x + 9, y); root.release();
                root.draw(new Gfx(new GuiGraphicsExtractor()), x, y, 0.016f);
            }
            for (int s = 0; s < 40; s++) { root.scroll(250, 120, (s % 7) - 3); root.draw(new Gfx(new GuiGraphicsExtractor()), 250, 120, 0.016f); }
            root.key(65, 0); root.chr('x'); root.click(250, 120, 1);
            System.out.println("Page " + Pages.NAMES[page] + " OK");
        }
        // tiny screen (GUI scale 4 on a small window) must not crash either
        root.setPage(2);
        root.draw(new Gfx(new GuiGraphicsExtractor() { }), 10, 10, 0.016f);
        // exports and config still sane after being hammered
        cm.cfg.sanitize();
        check(cm.cfg.lyrics.size >= 0.5f && cm.cfg.lyrics.size <= 3f, "config in range after UI abuse");
        // screen bridge resolves the Gui-based API reflectively
        {
            net.minecraft.client.gui.screens.Screen probe = new net.minecraft.client.gui.screens.Screen(net.minecraft.network.chat.Component.literal("x")) {};
            dev.sonora.mc.McCompat.showScreen(probe);
            check(dev.sonora.mc.McCompat.currentScreen() == probe, "showScreen/currentScreen bridge");
            dev.sonora.mc.McCompat.closeScreen();
            check(dev.sonora.mc.McCompat.currentScreen() == null, "closeScreen bridge");
        }
        cm.saveNow();
        io.shutdownNow();
        System.out.println(failures == 0 ? "SMOKE TEST PASSED" : failures + " FAILURES");
        System.exit(failures == 0 ? 0 : 1);
    }
}
