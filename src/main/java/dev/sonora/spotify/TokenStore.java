package dev.sonora.spotify;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * Persists Spotify tokens encrypted with AES-GCM. The key lives in a separate owner-only file.
 * This keeps tokens out of plain-text config, screenshots and shared config exports; it is not a defence
 * against malware already running as the same OS user.
 */
public final class TokenStore {
    public record Tokens(String access, String refresh, long expiresAtMs) {}

    private final Path dir;
    private final SecureRandom rnd = new SecureRandom();

    public TokenStore(Path dir) { this.dir = dir; }

    private Path keyFile() { return dir.resolve("secret.key"); }
    private Path dataFile() { return dir.resolve("spotify.dat"); }

    private byte[] key() throws IOException {
        Path kf = keyFile();
        if (Files.isRegularFile(kf)) {
            byte[] k = Files.readAllBytes(kf);
            if (k.length == 32) return k;
        }
        Files.createDirectories(dir);
        byte[] k = new byte[32];
        rnd.nextBytes(k);
        Files.write(kf, k);
        try { Files.setPosixFilePermissions(kf, PosixFilePermissions.fromString("rw-------")); } catch (Exception ignored) { }
        return k;
    }

    public synchronized Tokens load() {
        try {
            if (!Files.isRegularFile(dataFile())) return null;
            byte[] all = Files.readAllBytes(dataFile());
            if (all.length < 13) return null;
            ByteBuffer bb = ByteBuffer.wrap(all);
            byte[] iv = new byte[12];
            bb.get(iv);
            byte[] ct = new byte[bb.remaining()];
            bb.get(ct);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, new SecretKeySpec(key(), "AES"), new GCMParameterSpec(128, iv));
            String s = new String(c.doFinal(ct), java.nio.charset.StandardCharsets.UTF_8);
            String[] p = s.split("\n", 3);
            if (p.length != 3) return null;
            return new Tokens(p[0], p[1], Long.parseLong(p[2]));
        } catch (Exception e) {
            return null;
        }
    }

    public synchronized void save(Tokens t) throws IOException {
        try {
            byte[] iv = new byte[12];
            rnd.nextBytes(iv);
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key(), "AES"), new GCMParameterSpec(128, iv));
            byte[] ct = c.doFinal((t.access() + "\n" + t.refresh() + "\n" + t.expiresAtMs()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
            ByteBuffer bb = ByteBuffer.allocate(iv.length + ct.length);
            bb.put(iv).put(ct);
            Files.createDirectories(dir);
            Path tmp = dir.resolve("spotify.dat.tmp");
            Files.write(tmp, bb.array());
            try { Files.setPosixFilePermissions(tmp, PosixFilePermissions.fromString("rw-------")); } catch (Exception ignored) { }
            Files.move(tmp, dataFile(), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Could not encrypt tokens", e);
        }
    }

    public synchronized void clear() {
        try { Files.deleteIfExists(dataFile()); } catch (IOException ignored) { }
    }

    public synchronized boolean hasTokens() { return Files.isRegularFile(dataFile()); }
}
