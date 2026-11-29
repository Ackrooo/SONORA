package dev.sonora.lyrics;

import dev.sonora.util.Text;

public record TrackKey(String id, String title, String artist, String album, long durationMs) {
    /** Album is excluded so re-releases share cache entries. */
    public String cacheId() {
        return Text.sha1(Text.normalize(artist) + "|" + Text.normalize(title) + "|" + Math.round(durationMs / 1000.0));
    }
}
