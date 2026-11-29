package dev.sonora.lyrics;

import dev.sonora.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.stream.Stream;

/** Disk + memory cache, plus user-imported / local LRC files. Thread-safe. */
public final class LyricsStore {
    private static final long NEGATIVE_TTL_MS = 24L * 3600 * 1000;
    private static final long PLAIN_TTL_MS = 7L * 24 * 3600 * 1000;
    private static final int MAX_DISK_ENTRIES = 600;

    private final Path cacheDir;
    private final Path lrcDir;
    private final Path importedDir;
    private final Map<String, LyricsTrack> mem = Collections.synchronizedMap(new LinkedHashMap<>(32, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, LyricsTrack> e) { return size() > 40; }
    });

    public LyricsStore(Path root) {
        this.cacheDir = root.resolve("cache").resolve("lyrics");
        this.lrcDir = root.resolve("lrc");
        this.importedDir = lrcDir.resolve("imported");
        try { Files.createDirectories(cacheDir); Files.createDirectories(importedDir); } catch (IOException ignored) { }
    }

    public Path lrcFolder() { return lrcDir; }

    // ------------------------------------------------------------ manual / local
    public LyricsTrack findManual(TrackKey k) {
        Path imp = importedDir.resolve(k.cacheId() + ".lrc");
        LyricsTrack t = readLrc(imp, "Imported LRC");
        if (t != null) return t;
        String wantA = dev.sonora.util.Text.normalize(k.artist());
        String wantT = dev.sonora.util.Text.normalize(k.title());
        try (Stream<Path> s = Files.list(lrcDir)) {
            for (Path p : (Iterable<Path>) s::iterator) {
                String n = p.getFileName().toString();
                if (!n.toLowerCase(Locale.ROOT).endsWith(".lrc") || !Files.isRegularFile(p)) continue;
                String base = dev.sonora.util.Text.normalize(n.substring(0, n.length() - 4));
                if (base.equals(wantA + " " + wantT) || base.equals(wantT) || (base.contains(wantT) && base.contains(wantA))) {
                    LyricsTrack lt = readLrc(p, "Local file");
                    if (lt != null) return lt;
                }
            }
        } catch (IOException ignored) { }
        return null;
    }

    /** @return the parsed track, or null if the text has no timestamps. */
    public LyricsTrack importManual(TrackKey k, String lrcText) {
        LyricsTrack t = LrcParser.parse("Imported LRC", lrcText);
        if (t == null) return null;
        try {
            Files.createDirectories(importedDir);
            Files.writeString(importedDir.resolve(k.cacheId() + ".lrc"), lrcText, StandardCharsets.UTF_8);
        } catch (IOException ignored) { }
        mem.remove(k.cacheId());
        return t;
    }

    public boolean removeManual(TrackKey k) {
        try { return Files.deleteIfExists(importedDir.resolve(k.cacheId() + ".lrc")); } catch (IOException e) { return false; }
    }

    private LyricsTrack readLrc(Path p, String source) {
        try {
            if (!Files.isRegularFile(p)) return null;
            return LrcParser.parse(source, Files.readString(p, StandardCharsets.UTF_8));
        } catch (IOException e) { return null; }
    }

    // ------------------------------------------------------------ cache
    public LyricsTrack getCached(TrackKey k) {
        String id = k.cacheId();
        LyricsTrack m = mem.get(id);
        if (m != null) return m;
        Path p = cacheDir.resolve(id + ".json");
        try {
            if (!Files.isRegularFile(p)) return null;
            Map<String, Object> o = Json.obj(Json.parse(Files.readString(p, StandardCharsets.UTF_8)));
            long age = System.currentTimeMillis() - Json.num(o, "fetchedAt", 0);
            String kind = Json.str(o, "kind");
            LyricsTrack t;
            if ("SYNCED".equals(kind)) t = LrcParser.parse(Json.str(o, "source"), Json.str(o, "lrc"));
            else if ("INSTRUMENTAL".equals(kind)) t = LyricsTrack.instrumental(Json.str(o, "source"));
            else if ("PLAIN".equals(kind)) t = age > PLAIN_TTL_MS ? null : LyricsTrack.plain(Json.str(o, "source"), Json.str(o, "plain"));
            else t = age > NEGATIVE_TTL_MS ? null : LyricsTrack.none();
            if (t != null) mem.put(id, t);
            return t;
        } catch (Exception e) { return null; }
    }

    public void put(TrackKey k, LyricsTrack t) {
        String id = k.cacheId();
        mem.put(id, t);
        Map<String, Object> o = new LinkedHashMap<>();
        o.put("fetchedAt", System.currentTimeMillis());
        o.put("kind", t.kind.name());
        o.put("source", t.source);
        if (t.rawLrc != null) o.put("lrc", t.rawLrc);
        if (t.plain != null) o.put("plain", t.plain);
        try {
            Files.createDirectories(cacheDir);
            Files.writeString(cacheDir.resolve(id + ".json"), Json.write(o, false), StandardCharsets.UTF_8);
        } catch (IOException ignored) { }
        trim();
    }

    public void invalidate(TrackKey k) {
        mem.remove(k.cacheId());
        try { Files.deleteIfExists(cacheDir.resolve(k.cacheId() + ".json")); } catch (IOException ignored) { }
    }

    public int diskEntries() {
        try (Stream<Path> s = Files.list(cacheDir)) { return (int) s.count(); } catch (IOException e) { return 0; }
    }

    public void clear() {
        mem.clear();
        try (Stream<Path> s = Files.list(cacheDir)) { s.forEach(p -> { try { Files.deleteIfExists(p); } catch (IOException ignored) { } }); }
        catch (IOException ignored) { }
    }

    private void trim() {
        try (Stream<Path> s = Files.list(cacheDir)) {
            List<Path> all = new ArrayList<>(s.toList());
            if (all.size() <= MAX_DISK_ENTRIES) return;
            all.sort(Comparator.comparingLong(p -> p.toFile().lastModified()));
            for (int i = 0; i < all.size() - MAX_DISK_ENTRIES; i++) Files.deleteIfExists(all.get(i));
        } catch (IOException ignored) { }
    }
}
