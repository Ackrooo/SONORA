package dev.sonora.render;

import dev.sonora.config.SonoraConfig;
import dev.sonora.config.SonoraConfig.*;
import dev.sonora.mc.ArtTexture;
import dev.sonora.mc.Gfx;
import dev.sonora.mc.McCompat;
import dev.sonora.spotify.TrackInfo;

/** Song title/artist that fades into the sky (or in front of the player). Independent of lyrics. */
public final class TitleView {
    private static final class Item {
        String title, artist; long startNs; long leaveNs; float fixedYaw; boolean yawSet; long holdNs;
    }

    private Item cur, prev;

    public void onTrack(TrackInfo t, TitleLayout lay, long now) {
        if (cur != null) { cur.leaveNs = now; prev = cur; }
        Item it = new Item();
        it.title = t.title(); it.artist = t.artist(); it.startNs = now;
        it.holdNs = lay.holdSeconds * 1_000_000_000L;
        cur = it;
    }

    public void clear(long now) {
        if (cur != null) { cur.leaveNs = now; prev = cur; cur = null; }
    }

    public boolean active() { return cur != null || prev != null; }

    /**
     * @param cam camera; yaw anchor for the sky mode is latched the first time an item is drawn.
     * @param anchorYaw smoothed follow anchor (FRONT mode); anchorPitch likewise
     */
    public void draw(Gfx g, SonoraConfig c, TitleLayout lay, boolean sky, McCompat.Cam cam, float anchorYaw, float anchorPitch,
                     ArtTexture art, long now, float timeSec, boolean editSample) {
        if (prev != null) {
            float t = (now - prev.leaveNs) / 1e6f / dur(lay, c);
            if (t >= 1f) prev = null; else drawItem(g, c, lay, sky, cam, anchorYaw, anchorPitch, prev, Transition.leave(lay.animation, t), art, timeSec);
        }
        if (cur == null) return;
        long age = now - cur.startNs;
        float dur = dur(lay, c);
        if (!lay.persistent && !editSample && cur.leaveNs == 0 && age > (long) (dur * 1e6f) + cur.holdNs) cur.leaveNs = now; // start exit
        Transition.Frame f;
        if (cur.leaveNs != 0) {
            float t = (now - cur.leaveNs) / 1e6f / dur;
            if (t >= 1f) { cur = null; return; }
            f = Transition.leave(lay.animation, t);
        } else {
            float t = age / 1e6f / (lay.animation == TransitionStyle.TYPEWRITER ? Math.max(dur, 1400f) : dur);
            f = Transition.enter(lay.animation, t);
        }
        drawItem(g, c, lay, sky, cam, anchorYaw, anchorPitch, cur, f, art, timeSec);
    }

    private static float dur(TitleLayout lay, SonoraConfig c) {
        float d = 900f / lay.fadeSpeed * Transition.durationScale(lay.animation);
        return c.performance.motion() ? d : 200f;
    }

    private void drawItem(Gfx g, SonoraConfig c, TitleLayout lay, boolean sky, McCompat.Cam cam, float anchorYaw, float anchorPitch,
                          Item it, Transition.Frame f, ArtTexture art, float timeSec) {
        float yaw, pitch;
        if (sky) {
            if (!it.yawSet) { it.fixedYaw = cam.yaw() + lay.horizontal; it.yawSet = true; }
            float drift = c.performance.motion() ? (float) Math.sin(timeSec * 0.12) * 0.8f : 0f;
            yaw = it.fixedYaw + drift; pitch = lay.vertical;
        } else {
            yaw = anchorYaw + lay.horizontal; pitch = anchorPitch + lay.vertical;
        }
        Projector.Point p = Projector.project(g.w(), g.h(), cam, yaw, pitch);
        if (!p.visible()) return;
        float scale = 1.25f * lay.size * Colors.clamp(10f / lay.distance, 0.25f, 3f);
        float alpha = lay.opacity * f.alpha * p.edgeFade();
        if (alpha < 0.02f) return;
        float bob = c.performance.motion() && c.performance.effectiveAnim() != Quality.LOW ? (float) Math.sin(timeSec * 0.7) * 1.5f * scale : 0f;
        drawBlock(g, c, lay, it, f, p.x(), p.y() + bob, scale, alpha, art);
    }

    private void drawBlock(Gfx g, SonoraConfig c, TitleLayout lay, Item it, Transition.Frame f, float cx, float cy, float scale, float alpha, ArtTexture art) {
        TextFx.Style big = new TextFx.Style(lay.color, lay.glowColor, alpha, lay.treatment, lay.font == FontStyle.DEFAULT ? FontStyle.BOLD : lay.font, f.blur, c.performance.effectiveRender());
        TextFx.Style small = new TextFx.Style(lay.color, lay.glowColor, alpha * 0.7f, lay.treatment == Treatment.GLOW ? Treatment.SHADOW : lay.treatment, FontStyle.DEFAULT, f.blur, c.performance.effectiveRender());
        float lh = g.lineH();
        boolean showT = lay.showTitle && !it.title.isEmpty();
        boolean showA = lay.showArtist && !it.artist.isEmpty();
        float artSize = lay.showArt && art != null && art.ready() ? 26f * scale : 0f;
        float tw = showT ? g.textW(it.title, big.font()) * scale : 0, aw = showA ? g.textW(it.artist) * scale * 0.7f : 0;
        float h = (showT ? lh * scale : 0) + (showA ? lh * scale * 0.7f + 2 * scale : 0);
        float top = cy - h / 2f + f.dy * scale - (artSize > 0 ? artSize / 2f + 3 * scale : 0);
        float x0 = cx + f.dx * scale;
        if (artSize > 0) { art.draw(g, x0 - artSize / 2f, top - 0f, artSize, alpha); top += artSize + 6 * scale; }
        int total = (showT ? it.title.length() : 0) + (showA ? it.artist.length() : 0);
        int shown = f.chars >= 1f ? total : (int) Math.floor(total * f.chars);
        if (showT) {
            int take = Math.min(it.title.length(), shown);
            if (take > 0) TextFx.draw(g, it.title.substring(0, take), alignX(lay.align, x0, tw, tw), top, scale, big);
            shown -= take; top += lh * scale;
        }
        if (showA && shown > 0) {
            int take = Math.min(it.artist.length(), shown);
            top += 2 * scale;
            TextFx.draw(g, it.artist.substring(0, take), alignX(lay.align, x0, aw, Math.max(tw, aw)), top, scale * 0.7f, small);
        }
    }

    private static float alignX(Align a, float cx, float w, float blockW) {
        return switch (a) { case LEFT -> cx - blockW / 2f; case RIGHT -> cx + blockW / 2f - w; default -> cx - w / 2f; };
    }

    /** Editor/preview helper: draws a title block with explicit text, no timing. */
    public void drawSample(Gfx g, SonoraConfig c, TitleLayout lay, String title, String artist, float cx, float cy, float scale, float alpha, ArtTexture art) {
        Item it = new Item(); it.title = title; it.artist = artist;
        drawBlock(g, c, lay, it, new Transition.Frame(), cx, cy, scale, alpha, art);
    }
}
