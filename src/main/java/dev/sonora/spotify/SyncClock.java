package dev.sonora.spotify;

/**
 * Interpolates the playback position between Spotify polls.
 * Small drifts are slewed gently (no visible jumps); large discontinuities snap and are reported as SEEK.
 */
public final class SyncClock {
    public enum Result { INITIAL, NORMAL, SEEK, PAUSED, RESUMED }

    static final long DEADBAND_MS = 120;
    static final long SEEK_MS = 1500;
    static final double SLEW = 0.35;

    private boolean init;
    private boolean playing;
    private long basePosMs;
    private long baseNanos;
    private long durationMs;

    public synchronized void reset() { init = false; playing = false; basePosMs = 0; }

    public synchronized boolean isInitialised() { return init; }
    public synchronized boolean isPlaying() { return playing; }

    public synchronized long position(long nowNanos) {
        if (!init) return 0;
        long p = playing ? basePosMs + (nowNanos - baseNanos) / 1_000_000L : basePosMs;
        if (durationMs > 0 && p > durationMs) p = durationMs;
        return Math.max(0, p);
    }

    /** Freeze at the current estimate (used when the connection has been down for a long time). */
    public synchronized void freeze(long nowNanos) {
        if (!init) return;
        basePosMs = position(nowNanos);
        baseNanos = nowNanos;
        playing = false;
    }

    public synchronized Result update(long reportedMs, boolean nowPlaying, long rttNanos, long nowNanos, long durationMs) {
        this.durationMs = durationMs;
        long reported = reportedMs + (nowPlaying ? rttNanos / 2_000_000L : 0);
        if (!init) {
            init = true; playing = nowPlaying; basePosMs = reported; baseNanos = nowNanos;
            return Result.INITIAL;
        }
        long est = position(nowNanos);
        Result r = Result.NORMAL;
        if (playing && !nowPlaying) {
            playing = false; basePosMs = reportedMs; baseNanos = nowNanos;
            return Result.PAUSED;
        }
        if (!playing && nowPlaying) {
            playing = true; basePosMs = reported; baseNanos = nowNanos;
            return Result.RESUMED;
        }
        if (!nowPlaying) {
            // paused: follow seeks made while paused
            boolean moved = Math.abs(reportedMs - basePosMs) > 400;
            basePosMs = reportedMs; baseNanos = nowNanos;
            return moved ? Result.SEEK : Result.NORMAL;
        }
        long drift = reported - est;
        if (Math.abs(drift) > SEEK_MS) {
            basePosMs = reported; baseNanos = nowNanos;
            r = Result.SEEK;
        } else if (Math.abs(drift) > DEADBAND_MS) {
            basePosMs = est + Math.round(drift * SLEW); baseNanos = nowNanos;
        }
        return r;
    }
}
