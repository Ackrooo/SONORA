package dev.sonora;

import dev.sonora.config.ConfigManager;
import dev.sonora.engine.ArtService;
import dev.sonora.engine.SonoraEngine;
import dev.sonora.lyrics.LrclibClient;
import dev.sonora.lyrics.LyricsService;
import dev.sonora.lyrics.LyricsStore;
import dev.sonora.mc.*;
import dev.sonora.render.HudRenderer;
import dev.sonora.spotify.SpotifyAuth;
import dev.sonora.spotify.SpotifyService;
import dev.sonora.spotify.TokenStore;
import dev.sonora.ui.Ui;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.http.HttpClient;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

public final class SonoraMod implements ClientModInitializer {
    public static final String ID = "sonora";
    private static final Logger LOG = LoggerFactory.getLogger("SONORA");

    private static ScheduledExecutorService daemonPool(String name, int n) {
        AtomicInteger i = new AtomicInteger();
        ThreadFactory tf = r -> { Thread t = new Thread(r, name + "-" + i.incrementAndGet()); t.setDaemon(true); return t; };
        return Executors.newScheduledThreadPool(n, tf);
    }

    @Override
    public void onInitializeClient() {
        Path dir = McCompat.configDir().resolve("sonora");
        ScheduledExecutorService io = daemonPool("sonora-io", 3);
        ScheduledExecutorService spotThread = daemonPool("sonora-spotify", 1);

        ConfigManager cm = new ConfigManager(dir, io, LOG::warn);
        cm.load();

        HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(8))
                .followRedirects(HttpClient.Redirect.NORMAL).executor(io).build();
        LyricsStore store = new LyricsStore(dir);
        String ua = "SONORA/" + McCompat.modVersion(ID) + " (" + Ui.PROJECT_URL + ")";
        LyricsService lyrics = new LyricsService(store, new LrclibClient(http, ua), io, () -> cm.cfg);
        SonoraEngine engine = new SonoraEngine(() -> cm.cfg, lyrics, new ArtService(http, io));

        SpotifyAuth auth = new SpotifyAuth(http, io);
        SpotifyService spotify = new SpotifyService(http, spotThread, () -> cm.cfg, new TokenStore(dir), auth, engine,
                McCompat::windowFocused, url -> {
                    Ui.lastAuthUrl = url;
                    McCompat.mc().execute(() -> McCompat.openUri(url));
                }, LOG::warn);

        SonoraSounds.register();
        SonoraSounds sounds = new SonoraSounds(() -> cm.cfg);
        HudRenderer hud = new HudRenderer(() -> cm.cfg, engine, sounds);
        Keybinds.register();

        Ui ui = new Ui(cm, engine, spotify, hud, store);
        ui.keyLabel = Keybinds::label;
        ui.rebind = Keybinds::rebind;
        ui.openHudEditor = () -> McCompat.showScreen(new HudEditScreen(ui, 4));

        HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(ID, "hud"),
                (graphics, delta) -> hud.render(new Gfx(graphics), delta.getGameTimeDeltaPartialTick(false)));

        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            while (Keybinds.OPEN.consumeClick()) {
                if (McCompat.currentScreen() == null) McCompat.showScreen(new SonoraScreen(ui, 0));
            }
        });

        ClientLifecycleEvents.CLIENT_STOPPING.register(mc -> {
            spotify.shutdown();
            cm.saveNow();
            hud.art.release();
            io.shutdownNow();
            spotThread.shutdownNow();
        });

        spotify.start();
        LOG.info("SONORA ready");
    }
}
