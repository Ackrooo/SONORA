package dev.sonora.mc;

import dev.sonora.config.SonoraConfig.FontStyle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * THE drawing bridge. Every Minecraft GUI call SONORA makes goes through this class, so when a Minecraft/Fabric
 * update renames something, this (plus McCompat, ArtTexture, SonoraSounds, SonoraScreen) is all that needs touching.
 * Everything above it works in plain floats/ints/ARGB.
 */
public final class Gfx {
    private final GuiGraphicsExtractor g;
    private final Font font;

    private static final Map<String, Component> COMP_CACHE = new LinkedHashMap<>(64, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<String, Component> e) { return size() > 96; }
    };

    public Gfx(GuiGraphicsExtractor g) { this.g = g; this.font = Minecraft.getInstance().font; }

    public int w() { return g.guiWidth(); }
    public int h() { return g.guiHeight(); }
    public int lineH() { return font.lineHeight; }

    // ------------------------------------------------------------------ shapes
    public void fill(float x1, float y1, float x2, float y2, int argb) {
        int a = Math.round(x1), b = Math.round(y1), c = Math.round(x2), d = Math.round(y2);
        if (c > a && d > b && (argb >>> 24) > 0) g.fill(a, b, c, d, argb);
    }

    public void gradV(float x, float y, float w, float h, int topArgb, int bottomArgb) {
        int a = Math.round(x), b = Math.round(y), c = Math.round(x + w), d = Math.round(y + h);
        if (c > a && d > b) g.fillGradient(a, b, c, d, topArgb, bottomArgb);
    }

    private static int inset(int r, int i) {
        double dy = r - i - 0.5;
        return (int) Math.ceil(r - Math.sqrt(Math.max(0, r * (double) r - dy * dy)));
    }

    public void rrect(float x, float y, float w, float h, float radius, int argb) {
        if ((argb >>> 24) == 0 || w <= 0 || h <= 0) return;
        int r = (int) Math.min(radius, Math.min(w, h) / 2f);
        if (r <= 0) { fill(x, y, x + w, y + h, argb); return; }
        for (int i = 0; i < r; i++) {
            int ins = inset(r, i);
            fill(x + ins, y + i, x + w - ins, y + i + 1, argb);
            fill(x + ins, y + h - 1 - i, x + w - ins, y + h - i, argb);
        }
        fill(x, y + r, x + w, y + h - r, argb);
    }

    /** 1px rounded outline. */
    public void rrectBorder(float x, float y, float w, float h, float radius, int argb) {
        if ((argb >>> 24) == 0 || w <= 2 || h <= 2) return;
        int r = (int) Math.min(radius, Math.min(w, h) / 2f);
        if (r <= 0) {
            fill(x, y, x + w, y + 1, argb); fill(x, y + h - 1, x + w, y + h, argb);
            fill(x, y + 1, x + 1, y + h - 1, argb); fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
            return;
        }
        fill(x + r, y, x + w - r, y + 1, argb);
        fill(x + r, y + h - 1, x + w - r, y + h, argb);
        fill(x, y + r, x + 1, y + h - r, argb);
        fill(x + w - 1, y + r, x + w, y + h - r, argb);
        for (int i = 0; i < r; i++) {
            int a = inset(r, i);
            int b = i == 0 ? r : inset(r, i - 1);
            if (b <= a) b = a + 1;
            fill(x + a, y + i, x + b, y + i + 1, argb);
            fill(x + w - b, y + i, x + w - a, y + i + 1, argb);
            fill(x + a, y + h - 1 - i, x + b, y + h - i, argb);
            fill(x + w - b, y + h - 1 - i, x + w - a, y + h - i, argb);
        }
    }

    // ------------------------------------------------------------------ text
    private static Component comp(String s, FontStyle fs) {
        String key = fs.ordinal() + s;
        Component c = COMP_CACHE.get(key);
        if (c == null) {
            var m = Component.literal(s);
            switch (fs) {
                case BOLD -> m = m.withStyle(ChatFormatting.BOLD);
                case ITALIC -> m = m.withStyle(ChatFormatting.ITALIC);
                case BOLD_ITALIC -> m = m.withStyle(ChatFormatting.BOLD, ChatFormatting.ITALIC);
                default -> { }
            }
            c = m;
            COMP_CACHE.put(key, c);
        }
        return c;
    }

    public int textW(String s, FontStyle fs) { return s.isEmpty() ? 0 : font.width(comp(s, fs)); }
    public int textW(String s) { return textW(s, FontStyle.DEFAULT); }

    /** Draws text with its top-left at (x,y), uniformly scaled. */
    public void text(String s, float x, float y, float scale, int argb, boolean shadow, FontStyle fs) {
        if (s.isEmpty() || (argb >>> 24) < 4) return;
        var pose = g.pose();
        pose.pushMatrix();
        pose.translate(x, y);
        pose.scale(scale, scale);
        g.text(font, comp(s, fs), 0, 0, argb, shadow);
        pose.popMatrix();
    }

    public void text(String s, float x, float y, int argb) { text(s, x, y, 1f, argb, false, FontStyle.DEFAULT); }

    public void textCentered(String s, float cx, float y, int argb) {
        text(s, cx - textW(s) / 2f, y, 1f, argb, false, FontStyle.DEFAULT);
    }

    /** Truncates with an ellipsis so the result fits in maxW unscaled pixels. */
    public String fit(String s, float maxW) {
        if (textW(s) <= maxW) return s;
        String t = s;
        while (t.length() > 1 && textW(t + "\u2026") > maxW) t = t.substring(0, t.length() - 1);
        return t + "\u2026";
    }

    // ------------------------------------------------------------------ textures / clipping
    /** Draws the whole texture (srcW x srcH) scaled into the target rectangle. */
    public void texture(Identifier id, float x, float y, float w, float h, int srcW, int srcH, int tintArgb) {
        g.blit(RenderPipelines.GUI_TEXTURED, id, Math.round(x), Math.round(y), 0f, 0f,
                Math.round(w), Math.round(h), srcW, srcH, srcW, srcH, tintArgb);
    }

    public void scissor(float x1, float y1, float x2, float y2) {
        g.enableScissor(Math.round(x1), Math.round(y1), Math.round(x2), Math.round(y2));
    }
    public void unscissor() { g.disableScissor(); }

    // ------------------------------------------------------------------ transforms
    public void push() { g.pose().pushMatrix(); }
    public void pop() { g.pose().popMatrix(); }
    public void translate(float x, float y) { g.pose().translate(x, y); }
    public void scale(float s) { g.pose().scale(s, s); }
}
