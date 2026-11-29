package dev.sonora.render;

import dev.sonora.config.SonoraConfig.FontStyle;
import dev.sonora.config.SonoraConfig.Quality;
import dev.sonora.config.SonoraConfig.Treatment;
import dev.sonora.mc.Gfx;

/** Draws one line of text with the selected treatment (shadow / glow / outline) and optional soft blur. */
public final class TextFx {
    private TextFx() {}

    public record Style(int rgb, int glowRgb, float alpha, Treatment treatment, FontStyle font, float blur, Quality quality) {}

    private static final float[][] RING8 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {.7f, .7f}, {-.7f, .7f}, {.7f, -.7f}, {-.7f, -.7f}};

    public static void draw(Gfx g, String s, float x, float y, float scale, Style st) {
        if (s.isEmpty() || st.alpha() < 0.02f) return;
        float a = st.alpha();
        Quality q = st.quality();
        float px = Math.max(1f, scale); // one "texel" of effect in screen px

        if (st.blur() > 0.25f && q != Quality.LOW) {
            float r = st.blur() * scale;
            int n = q == Quality.HIGH ? 8 : 4;
            for (int i = 0; i < n; i++) {
                float[] d = RING8[i * (8 / n)];
                g.text(s, x + d[0] * r, y + d[1] * r, scale, Colors.argb(st.rgb(), a * 0.22f), false, st.font());
            }
            g.text(s, x, y, scale, Colors.argb(st.rgb(), a * 0.55f), false, st.font());
            return;
        }

        switch (st.treatment()) {
            case GLOW -> {
                if (q != Quality.LOW) {
                    int n = q == Quality.HIGH ? 8 : 4;
                    for (int i = 0; i < n; i++) {
                        float[] d = RING8[i * (8 / n)];
                        g.text(s, x + d[0] * px * 1.4f, y + d[1] * px * 1.4f, scale, Colors.argb(st.glowRgb(), a * 0.20f), false, st.font());
                    }
                    if (q == Quality.HIGH) for (int i = 0; i < 4; i++) {
                        float[] d = RING8[i];
                        g.text(s, x + d[0] * px * 2.6f, y + d[1] * px * 2.6f, scale, Colors.argb(st.glowRgb(), a * 0.09f), false, st.font());
                    }
                    g.text(s, x, y, scale, Colors.argb(st.rgb(), a), false, st.font());
                } else g.text(s, x, y, scale, Colors.argb(st.rgb(), a), true, st.font());
            }
            case OUTLINE -> {
                int n = q == Quality.LOW ? 4 : 8;
                for (int i = 0; i < n; i++) {
                    float[] d = RING8[i * (8 / n)];
                    g.text(s, x + d[0] * px, y + d[1] * px, scale, Colors.argb(st.glowRgb(), a * 0.95f), false, st.font());
                }
                g.text(s, x, y, scale, Colors.argb(st.rgb(), a), false, st.font());
            }
            case SHADOW -> g.text(s, x, y, scale, Colors.argb(st.rgb(), a), true, st.font());
            default -> g.text(s, x, y, scale, Colors.argb(st.rgb(), a), false, st.font());
        }
    }
}
