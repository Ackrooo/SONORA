package dev.sonora.engine;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Downloads and normalises album artwork (128x128 PNG) off-thread; also derives an accent colour. */
public final class ArtService {
    public record ArtImage(String url, byte[] png, int size, int accentRgb) {}

    private final HttpClient http;
    private final Executor exec;
    private final Map<String, ArtImage> cache = Collections.synchronizedMap(new LinkedHashMap<>(8, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, ArtImage> e) { return size() > 8; }
    });

    public ArtService(HttpClient http, Executor exec) { this.http = http; this.exec = exec; }

    public CompletableFuture<ArtImage> load(String url) {
        if (url == null) return CompletableFuture.completedFuture(null);
        ArtImage hit = cache.get(url);
        if (hit != null) return CompletableFuture.completedFuture(hit);
        return CompletableFuture.supplyAsync(() -> {
            try {
                HttpResponse<byte[]> r = http.send(HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(10)).GET().build(),
                        HttpResponse.BodyHandlers.ofByteArray());
                if (r.statusCode() != 200 || r.body().length > 4_000_000) return null;
                ArtImage a = decode(url, r.body());
                if (a != null) cache.put(url, a);
                return a;
            } catch (Exception e) {
                return null;
            }
        }, exec);
    }

    static ArtImage decode(String url, byte[] data) throws Exception {
        BufferedImage src = ImageIO.read(new ByteArrayInputStream(data));
        if (src == null) return null;
        int side = Math.min(src.getWidth(), src.getHeight());
        BufferedImage sq = src.getSubimage((src.getWidth() - side) / 2, (src.getHeight() - side) / 2, side, side);
        int out = 128;
        BufferedImage dst = new BufferedImage(out, out, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(sq, 0, 0, out, out, null);
        g.dispose();
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ImageIO.write(dst, "png", bo);
        return new ArtImage(url, bo.toByteArray(), out, accent(dst));
    }

    /** Saturation-weighted average, brightened so it is readable on dark panels. */
    static int accent(BufferedImage im) {
        double r = 0, g = 0, b = 0, wsum = 0;
        for (int y = 0; y < im.getHeight(); y += 2) for (int x = 0; x < im.getWidth(); x += 2) {
            int p = im.getRGB(x, y);
            int rr = (p >> 16) & 255, gg = (p >> 8) & 255, bb = p & 255;
            int mx = Math.max(rr, Math.max(gg, bb)), mn = Math.min(rr, Math.min(gg, bb));
            double sat = mx == 0 ? 0 : (mx - mn) / (double) mx;
            double w = 0.05 + sat * sat * (mx / 255.0);
            r += rr * w; g += gg * w; b += bb * w; wsum += w;
        }
        if (wsum == 0) return 0xA78BFA;
        int ri = (int) (r / wsum), gi = (int) (g / wsum), bi = (int) (b / wsum);
        int mx = Math.max(ri, Math.max(gi, bi));
        if (mx < 150 && mx > 0) { double k = 150.0 / mx; ri = (int) Math.min(255, ri * k); gi = (int) Math.min(255, gi * k); bi = (int) Math.min(255, bi * k); }
        return (ri << 16) | (gi << 8) | bi;
    }
}
