package dev.sonora.spotify;

import dev.sonora.lyrics.TrackKey;

public record TrackInfo(String id, String title, String artist, String album, long durationMs,
                        String artUrl, boolean isLocal, Kind kind) {
    public enum Kind { TRACK, EPISODE, AD }

    public boolean sameAs(TrackInfo o) {
        if (o == null) return false;
        if (id != null && o.id != null) return id.equals(o.id);
        return title.equals(o.title) && artist.equals(o.artist) && durationMs == o.durationMs;
    }
    public boolean lyricsApplicable() { return kind == Kind.TRACK; }
    public TrackKey key() { return new TrackKey(id, title, artist, album, durationMs); }
}
