package dev.sonora.render;

import dev.sonora.config.SonoraConfig;
import dev.sonora.config.SonoraConfig.*;
import dev.sonora.engine.SonoraEngine;
import dev.sonora.mc.Gfx;
import dev.sonora.util.Text;

import java.util.ArrayList;
import java.util.List;

/** Holds the lyric animation state (current / previous / next channels) and draws it around a screen point. */
public final class LyricsView {
    private static final class Item {
        final String text; final long startNs; long leaveNs; final boolean delayed;
        List<String> lines; int wrapKey = -1; int blockW;
        Item(String t, long s, boolean delayed) { text = t; startNs = s; this.delayed = delayed; }
    }

    private static final class Channel {
        Item cur; final List<Item> leaving = new ArrayList<>();
        void set(String text, long now) {
            String old = cur == null ? "" : cur.text;
            if (old.equals(text)) return;
            boolean had = false;
            if (cur != null) { cur.leaveNs = now; leaving.add(cur); had = true; }
            while (leaving.size() > 3) leaving.remove(0);
            cur = text.isEmpty() ? null : new Item(text, now, had);
        }
        void clear(long now) { set("", now); }
    }

    private final Channel cur = new Channel(), prev = new Channel(), next = new Channel();

    public void onEvent(SonoraEngine.LineEvent e, long now) {
        cur.set(e.text(), now);
        prev.set(e.text().isEmpty() ? "" : e.prev(), now);
        next.set(e.text().isEmpty() ? "" : e.next(), now);
    }

    public void clear(long now) { cur.clear(now); prev.clear(now); next.clear(now); }
    public boolean hasContent() { return cur.cur != null || !cur.leaving.isEmpty(); }

    /** Draws centred on (cx, cy) in GUI pixels. scale is the final text scale. */
    public void draw(Gfx g, SonoraConfig c, float cx, float cy, float scale, float alphaMul, long now, float timeSec, float maxPx) {
        Lyrics l = c.lyrics;
        Performance pf = c.performance;
        TransitionStyle style = pf.motion() ? l.transition : TransitionStyle.MINIMAL;
        float durMs = Math.max(80f, l.fadeMs / l.transitionSpeed) * Transition.durationScale(style);
        if (!pf.motion()) durMs = 160f;
        boolean fl = l.floating && pf.motion() && pf.effectiveAnim() != Quality.LOW;
        float fx = fl ? (float) Math.sin(timeSec * 0.55) * 1.2f * scale : 0f;
        float fy = fl ? (float) Math.sin(timeSec * 0.9) * 1.6f * scale : 0f;
        float maxW = maxPx / scale;
        int lines = Math.max(1, l.maxLines - (l.showPrevious ? 1 : 0) - (l.showNext ? 1 : 0));
        float lh = g.lineH() * l.lineSpacing;

        float curH = blockHeight(g, cur, maxW, lines, l, lh);
        float topCur = cy - curH * scale / 2f + fy;
        drawChannel(g, c, cur, cx + fx, topCur, curH, scale, alphaMul, now, durMs, style, lh, maxW, lines, 1f);
        if (l.showPrevious) {
            float h = lh * scale;
            drawChannel(g, c, prev, cx + fx, topCur - h * 1.05f, lh, scale * 0.8f, alphaMul * 0.45f, now, durMs, style, lh * 0.8f, maxW * 1.2f, 1, 1f);
        }
        if (l.showNext) {
            drawChannel(g, c, next, cx + fx, topCur + curH * scale + lh * scale * 0.15f, lh, scale * 0.8f, alphaMul * 0.45f, now, durMs, style, lh * 0.8f, maxW * 1.2f, 1, 1f);
        }
    }

    private float blockHeight(Gfx g, Channel ch, float maxW, int maxLines, Lyrics l, float lh) {
        if (ch.cur != null) { layout(g, ch.cur, maxW, maxLines, l.font); return ch.cur.lines.size() * lh; }
        return lh;
    }

    private void layout(Gfx g, Item it, float maxW, int maxLines, FontStyle fs) {
        int key = Float.floatToIntBits(maxW) * 31 + maxLines * 7 + fs.ordinal();
        if (it.wrapKey == key && it.lines != null) return;
        it.lines = Text.wrap(it.text, maxW, s -> g.textW(s, fs), maxLines);
        int w = 0;
        for (String s : it.lines) w = Math.max(w, g.textW(s, fs));
        it.blockW = w; it.wrapKey = key;
    }

    private void drawChannel(Gfx g, SonoraConfig c, Channel ch, float cx, float topCenterAligned, float refH, float scale, float alphaMul,
                             long now, float durMs, TransitionStyle style, float lh, float maxW, int maxLines, float sizeMul) {
        Lyrics l = c.lyrics;
        for (int i = ch.leaving.size() - 1; i >= 0; i--) {
            Item it = ch.leaving.get(i);
            float t = (now - it.leaveNs) / 1e6f / (durMs * 0.7f);
            if (t >= 1f) { ch.leaving.remove(i); continue; }
            drawItem(g, c, it, cx, topCenterAligned, refH, scale, alphaMul, Transition.leave(style, t), lh, maxW, maxLines, l);
        }
        if (ch.cur != null) {
            Item it = ch.cur;
            float elapsed = (now - it.startNs) / 1e6f;
            if (it.delayed && style != TransitionStyle.TYPEWRITER) elapsed -= durMs * 0.3f;
            float t = elapsed / (it.delayed ? durMs * 0.7f : durMs);
            if (style == TransitionStyle.TYPEWRITER) t = elapsed / Math.min(1500f, Math.max(durMs, it.text.length() * 38f / l.transitionSpeed));
            if (t < 0) return;
            drawItem(g, c, it, cx, topCenterAligned, refH, scale, alphaMul, Transition.enter(style, t), lh, maxW, maxLines, l);
        }
    }

    private void drawItem(Gfx g, SonoraConfig c, Item it, float cx, float topRef, float refH, float scale, float alphaMul,
                          Transition.Frame f, float lh, float maxW, int maxLines, Lyrics l) {
        layout(g, it, maxW, maxLines, l.font);
        float alpha = l.opacity * alphaMul * f.alpha;
        if (alpha < 0.02f) return;
        TextFx.Style st = new TextFx.Style(l.color, l.glowColor, alpha, l.treatment, l.font, f.blur, c.performance.effectiveRender());
        float top = topRef + f.dy * scale;
        float blockW = it.blockW * scale;
        int total = 0; for (String s : it.lines) total += s.length();
        int shown = f.chars >= 1f ? total : (int) Math.floor(total * f.chars);
        int used = 0;
        for (int i = 0; i < it.lines.size(); i++) {
            String s = it.lines.get(i);
            int take = Math.min(s.length(), Math.max(0, shown - used));
            used += s.length();
            if (take <= 0) break;
            String part = take >= s.length() ? s : s.substring(0, take);
            float w = g.textW(s, l.font) * scale;
            float x = switch (l.align) {
                case LEFT -> cx - blockW / 2f;
                case RIGHT -> cx + blockW / 2f - w;
                default -> cx - w / 2f;
            };
            TextFx.draw(g, part, x + f.dx * scale, top + i * lh * scale, scale, st);
        }
    }
}
