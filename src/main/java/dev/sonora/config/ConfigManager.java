package dev.sonora.config;

import dev.sonora.util.Json;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Loads, saves (debounced, atomic), resets, exports and imports {@link SonoraConfig}. */
public final class ConfigManager {
    private final Path dir;
    private final Path file;
    private final ScheduledExecutorService io;
    private final Consumer<String> log;
    private volatile ScheduledFuture<?> pending;
    public SonoraConfig cfg = new SonoraConfig();

    public ConfigManager(Path dir, ScheduledExecutorService io, Consumer<String> log) {
        this.dir = dir; this.file = dir.resolve("config.json"); this.io = io; this.log = log;
    }

    public Path dir() { return dir; }

    public void load() {
        SonoraConfig fresh = new SonoraConfig();
        if (Files.isRegularFile(file)) {
            try {
                Map<String, Object> m = Json.obj(Json.parse(Files.readString(file, StandardCharsets.UTF_8)));
                Json.fromMap(fresh, m);
            } catch (Exception e) {
                log.accept("config.json unreadable (" + e.getMessage() + "); backing up and using defaults");
                try { Files.move(file, dir.resolve("config.json.bak"), StandardCopyOption.REPLACE_EXISTING); } catch (IOException ignored) { }
                fresh = new SonoraConfig();
            }
        }
        fresh.sanitize();
        cfg = fresh;
        saveNow();
    }

    /** Debounced save; safe to call every frame a slider moves. */
    public synchronized void save() {
        if (pending != null) pending.cancel(false);
        pending = io.schedule(this::saveNow, 400, TimeUnit.MILLISECONDS);
    }

    public synchronized void saveNow() {
        try {
            Files.createDirectories(dir);
            Path tmp = dir.resolve("config.json.tmp");
            cfg.sanitize();
            Files.writeString(tmp, Json.write(Json.toMap(cfg), true), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.accept("Could not save config: " + e.getMessage());
        }
    }

    // ------------------------------------------------------------- reset
    public enum Section { LYRICS, SKY, HUD, SOUNDS, PERFORMANCE, GENERAL, ALL }

    public void reset(Section s) {
        SonoraConfig d = new SonoraConfig();
        switch (s) {
            case LYRICS: cfg.lyrics = d.lyrics; break;
            case SKY: cfg.sky = d.sky; break;
            case HUD: cfg.hud = d.hud; break;
            case SOUNDS: cfg.sounds = d.sounds; break;
            case PERFORMANCE: cfg.performance = d.performance; break;
            case GENERAL: { String id = cfg.general.clientId; cfg.general = d.general; cfg.general.clientId = id; break; }
            case ALL: { String id = cfg.general.clientId; cfg = d; cfg.general.clientId = id; break; }
        }
        if (s == Section.LYRICS || s == Section.SKY || s == Section.ALL) StylePresets.apply(cfg, "Lavender");
        cfg.sanitize();
        save();
    }

    // ------------------------------------------------------------- import / export
    /** Export excludes the Spotify client id (and never contains tokens, which live in a separate encrypted file). */
    public String export() {
        Map<String, Object> m = Json.toMap(cfg);
        Map<String, Object> g = Json.obj(m.get("general"));
        if (g != null) g.remove("clientId");
        return Json.write(m, true);
    }

    public void exportToFile() throws IOException {
        Path out = dir.resolve("export");
        Files.createDirectories(out);
        Files.writeString(out.resolve("sonora-config.json"), export(), StandardCharsets.UTF_8);
    }

    /** Returns null on success or a human-readable error. Existing client id is preserved if the import lacks one. */
    public String importJson(String json) {
        try {
            Map<String, Object> m = Json.obj(Json.parse(json.trim()));
            if (m == null || !m.containsKey("lyrics")) return "That doesn't look like a SONORA config.";
            SonoraConfig fresh = new SonoraConfig();
            Json.fromMap(fresh, m);
            if (fresh.general.clientId.isEmpty()) fresh.general.clientId = cfg.general.clientId;
            fresh.sanitize();
            cfg = fresh;
            save();
            return null;
        } catch (Exception e) {
            return "Invalid JSON: " + e.getMessage();
        }
    }

    public String importFromFile() {
        Path p = dir.resolve("import.json");
        if (!Files.isRegularFile(p)) return "Put a config at " + p + " first.";
        try { return importJson(Files.readString(p, StandardCharsets.UTF_8)); }
        catch (IOException e) { return "Could not read import.json: " + e.getMessage(); }
    }
}
