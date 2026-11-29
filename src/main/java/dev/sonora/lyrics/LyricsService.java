package dev.sonora.lyrics;

import dev.sonora.config.SonoraConfig;
import dev.sonora.config.SonoraConfig.Provider;

import java.io.IOException;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Supplier;

/** Resolves lyrics for a track: manual files -> cache -> LRCLIB. Deduplicates in-flight requests. */
public final class LyricsService {
    public static final class Result {
        public final LyricsTrack track;     // null when networkError
        public final boolean networkError;
        Result(LyricsTrack t, boolean err) { this.track = t; this.networkError = err; }
    }

    private final LyricsStore store;
    private final LrclibClient client;
    private final Executor exec;
    private final Supplier<SonoraConfig> cfg;
    private final Map<String, CompletableFuture<Result>> inflight = new ConcurrentHashMap<>();

    public LyricsService(LyricsStore store, LrclibClient client, Executor exec, Supplier<SonoraConfig> cfg) {
        this.store = store; this.client = client; this.exec = exec; this.cfg = cfg;
    }

    public LyricsStore store() { return store; }

    public CompletableFuture<Result> load(TrackKey k, boolean forceRefresh) {
        String id = k.cacheId();
        CompletableFuture<Result> existing = inflight.get(id);
        if (existing != null && !forceRefresh) return existing;
        CompletableFuture<Result> f = CompletableFuture.supplyAsync(() -> resolve(k, forceRefresh), exec);
        inflight.put(id, f);
        f.whenComplete((r, e) -> inflight.remove(id, f));
        return f;
    }

    private Result resolve(TrackKey k, boolean force) {
        LyricsTrack manual = store.findManual(k);
        if (manual != null) return new Result(manual, false);
        SonoraConfig c = cfg.get();
        if (c.general.provider == Provider.LOCAL_ONLY) return new Result(LyricsTrack.none(), false);
        if (!force) {
            LyricsTrack cached = store.getCached(k);
            if (cached != null) return new Result(cached, false);
        }
        if (!c.general.autoLyrics && !force) return new Result(LyricsTrack.none(), false);
        try {
            LyricsTrack t = client.fetch(k, c.general.scriptPref);
            store.put(k, t);
            return new Result(t, false);
        } catch (IOException e) {
            return new Result(null, true);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Result(null, true);
        }
    }

    public LyricsTrack importManual(TrackKey k, String text) { return store.importManual(k, text); }
}
