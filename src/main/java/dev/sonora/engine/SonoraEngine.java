package dev.sonora.engine;

import dev.sonora.config.SonoraConfig;
import dev.sonora.lyrics.LyricsService;
import dev.sonora.lyrics.LyricsTrack;
import dev.sonora.lyrics.TrackKey;
import dev.sonora.spotify.ConnStatus;
import dev.sonora.spotify.SpotifyService;
import dev.sonora.spotify.SyncClock;
import dev.sonora.spotify.TrackInfo;

import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Supplier;

/**
 * The single source of truth for "what is playing and which lyric is current".
 * Spotify callbacks arrive on the poll thread; {@link #frame(long)} runs on the render thread and is the only place
 * listener callbacks fire, so the renderer never needs locking.
 */
public final class SonoraEngine implements SpotifyService.Sink {
    public enum LyricsState { NO_TRACK, SEARCHING, SYNCED, PLAIN_ONLY, INSTRUMENTAL, NOT_FOUND, AUTO_OFF, ERROR, NOT_APPLICABLE }

    public record LineEvent(int index, String text, String prev, String next, boolean natural) {}

    public interface Listener {
        void onTrack(TrackInfo track, boolean restart);
        void onTrackCleared();
        void onLine(LineEvent e);
    }

    public record Snapshot(TrackInfo track, boolean playing, long positionMs, ConnStatus status, String statusDetail,
                           LyricsState lyricsState, String lyricsSource, int lyricsLines, boolean stale) {}

    private static final long NATURAL_SETTLE_NS = 1_200_000_000L;
    private static final long STALE_NS = 30_000_000_000L;
    private static final long CLEAR_AFTER_IDLE_NS = 15_000_000_000L;

    private final Object lock = new Object();
    private final SyncClock clock = new SyncClock();
    private final Supplier<SonoraConfig> cfg;
    private final LyricsService lyricsService;
    private final ArtService artService;
    private final ConcurrentLinkedQueue<Runnable> ui = new ConcurrentLinkedQueue<>();

    private volatile Listener listener;
    private volatile ArtService.ArtImage art;
    private volatile ConnStatus status = ConnStatus.DISCONNECTED;
    private volatile String statusDetail = "";

    // guarded by lock
    private TrackInfo track;
    private boolean playing;
    private boolean failing;
    private boolean stale;
    private long lastSuccessNs;
    private long nothingSinceNs;
    private long discontinuityNs;
    private long retryAtNs;
    private int gen;
    private int lineIdx = -2;
    private LyricsTrack lyrics = LyricsTrack.none();
    private LyricsState lyricsState = LyricsState.NO_TRACK;

    public SonoraEngine(Supplier<SonoraConfig> cfg, LyricsService lyricsService, ArtService artService) {
        this.cfg = cfg; this.lyricsService = lyricsService; this.artService = artService;
    }

    public void setListener(Listener l) { this.listener = l; }
    public ArtService.ArtImage art() { return art; }

    // ------------------------------------------------------------------ Spotify sink (poll thread)
    @Override
    public void onPlayback(TrackInfo t, boolean nowPlaying, long progressMs, long rttNanos, long recvNanos) {
        synchronized (lock) {
            lastSuccessNs = recvNanos; failing = false; stale = false; nothingSinceNs = 0;
            boolean fresh = track == null || !t.sameAs(track);
            long before = fresh ? 0 : clock.position(recvNanos);
            if (fresh) beginTrack(t, recvNanos, false);
            SyncClock.Result res = clock.update(progressMs, nowPlaying, rttNanos, recvNanos, t.durationMs());
            playing = nowPlaying;
            if (!fresh && (res == SyncClock.Result.SEEK || res == SyncClock.Result.RESUMED || res == SyncClock.Result.PAUSED)) {
                discontinuityNs = recvNanos;
                boolean repeat = res == SyncClock.Result.SEEK && progressMs < 3000 && t.durationMs() > 0 && before > t.durationMs() - 8000;
                if (repeat) { beginTrack(t, recvNanos, true); clock.reset(); clock.update(progressMs, nowPlaying, rttNanos, recvNanos, t.durationMs()); }
            }
        }
    }

    @Override
    public void onNothingPlaying(long nowNanos) {
        synchronized (lock) {
            if (track == null) return;
            clock.freeze(nowNanos);
            playing = false;
            if (nothingSinceNs == 0) nothingSinceNs = nowNanos;
        }
    }

    @Override
    public void onPollFailed(long nowNanos) {
        synchronized (lock) { failing = true; }
    }

    @Override
    public void onStatus(ConnStatus s, String detail) {
        status = s; statusDetail = detail == null ? "" : detail;
        if (s == ConnStatus.DISCONNECTED || s == ConnStatus.NO_CLIENT_ID) {
            synchronized (lock) { if (track != null) clearTrack(); }
        }
    }

    private void beginTrack(TrackInfo t, long now, boolean restart) {
        track = t;
        gen++;
        final int g = gen;
        lyrics = LyricsTrack.none();
        lineIdx = -2;
        discontinuityNs = now;
        clock.reset();
        art = null;
        if (t.artUrl() != null) artService.load(t.artUrl()).thenAccept(a -> { synchronized (lock) { if (g == gen) art = a; } });
        if (t.lyricsApplicable()) { lyricsState = LyricsState.SEARCHING; startLyrics(false); }
        else lyricsState = LyricsState.NOT_APPLICABLE;
        final TrackInfo tt = t;
        ui.add(() -> { Listener l = listener; if (l != null) { l.onLine(new LineEvent(-1, "", "", "", false)); l.onTrack(tt, restart); } });
    }

    private void clearTrack() {
        track = null; gen++; lyrics = LyricsTrack.none(); lyricsState = LyricsState.NO_TRACK; lineIdx = -2;
        clock.reset(); playing = false; art = null;
        ui.add(() -> { Listener l = listener; if (l != null) { l.onLine(new LineEvent(-1, "", "", "", false)); l.onTrackCleared(); } });
    }

    private void queueClear() {
        ui.add(() -> { Listener l = listener; if (l != null) l.onLine(new LineEvent(-1, "", "", "", false)); });
    }

    private void startLyrics(boolean force) {
        final int g = gen;
        TrackKey key = track.key();
        lyricsService.load(key, force).thenAccept(r -> onLyrics(g, r));
    }

    private void onLyrics(int g, LyricsService.Result r) {
        synchronized (lock) {
            if (g != gen || track == null) return;
            long now = System.nanoTime();
            if (r.networkError) { lyricsState = LyricsState.ERROR; retryAtNs = now + 15_000_000_000L; return; }
            if (lineIdx >= 0) queueClear();
            lyrics = r.track;
            lineIdx = -2;
            discontinuityNs = now;
            switch (lyrics.kind) {
                case SYNCED -> lyricsState = LyricsState.SYNCED;
                case PLAIN -> lyricsState = LyricsState.PLAIN_ONLY;
                case INSTRUMENTAL -> lyricsState = LyricsState.INSTRUMENTAL;
                default -> lyricsState = (!cfg.get().general.autoLyrics
                        && cfg.get().general.provider == SonoraConfig.Provider.LRCLIB) ? LyricsState.AUTO_OFF : LyricsState.NOT_FOUND;
            }
        }
    }

    // ------------------------------------------------------------------ user actions
    /** Force a fresh lookup (ignores cache). Used by "Fetch lyrics now" and when auto-lyrics is off. */
    public void reloadLyrics() {
        synchronized (lock) {
            if (track == null || !track.lyricsApplicable()) return;
            lyricsState = LyricsState.SEARCHING;
            startLyrics(true);
        }
    }

    /** @return true if the text contained timestamps and is now active for the current track. */
    public boolean importLrc(String text) {
        synchronized (lock) {
            if (track == null) return false;
            LyricsTrack t = lyricsService.importManual(track.key(), text);
            if (t == null) return false;
            if (lineIdx >= 0) queueClear();
            lyrics = t; lyricsState = LyricsState.SYNCED; lineIdx = -2; discontinuityNs = System.nanoTime();
            return true;
        }
    }

    public boolean removeImported() {
        synchronized (lock) {
            if (track == null) return false;
            boolean had = lyricsService.store().removeManual(track.key());
            if (had) { lyricsState = LyricsState.SEARCHING; startLyrics(true); }
            return had;
        }
    }

    public TrackInfo currentTrack() { synchronized (lock) { return track; } }

    // ------------------------------------------------------------------ render thread
    public void frame(long now) {
        Runnable r;
        while ((r = ui.poll()) != null) r.run();
        LineEvent ev = null;
        synchronized (lock) {
            if (track == null) return;
            if (failing && !stale && lastSuccessNs != 0 && now - lastSuccessNs > STALE_NS) { clock.freeze(now); playing = false; stale = true; }
            if (nothingSinceNs != 0 && now - nothingSinceNs > CLEAR_AFTER_IDLE_NS) { clearTrack(); nothingSinceNs = 0; }
            else {
                if (lyricsState == LyricsState.ERROR && now > retryAtNs) { lyricsState = LyricsState.SEARCHING; startLyrics(false); }
                if (lyrics.isSynced()) {
                    long pos = clock.position(now) + cfg.get().general.syncOffsetMs;
                    int idx = lyrics.indexAt(pos);
                    if (lineIdx == -2 && idx == -1) lineIdx = -1; // view is already clear; don't emit a duplicate
                    if (idx != lineIdx) {
                        if (lineIdx >= 0 && idx < lineIdx && pos > lyrics.lines.get(lineIdx).timeMs() - 350) idx = lineIdx; // jitter guard
                        if (idx != lineIdx) {
                            int diff = idx - lineIdx;
                            boolean natural = lineIdx >= -1 && (diff == 1 || diff == 2) && playing && !stale
                                    && now - discontinuityNs > NATURAL_SETTLE_NS;
                            String text = lyrics.text(idx);
                            ev = new LineEvent(idx, text, idx > 0 ? lyrics.text(idx - 1) : "",
                                    idx + 1 < lyrics.lines.size() ? lyrics.text(idx + 1) : "", natural);
                            lineIdx = idx;
                        }
                    }
                }
            }
        }
        Listener l = listener;
        if (ev != null && l != null) l.onLine(ev);
    }

    public Snapshot snapshot(long now) {
        synchronized (lock) {
            return new Snapshot(track, playing, clock.position(now), status, statusDetail, lyricsState,
                    lyrics.source, lyrics.lines.size(), stale);
        }
    }
}
