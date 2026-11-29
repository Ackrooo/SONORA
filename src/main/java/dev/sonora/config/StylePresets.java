package dev.sonora.config;

import dev.sonora.config.SonoraConfig.*;
import java.util.List;

/** Visual presets. Applying one overwrites lyric + title typography; individual settings stay editable afterwards. */
public final class StylePresets {
    private StylePresets() {}

    public static final class Preset {
        public final String name;
        public final int color, glow;
        public final Treatment treatment;
        public final FontStyle font;
        public final TransitionStyle transition;
        public final float opacity, size;
        public final boolean floating;
        public final String blurb;
        Preset(String name, int color, int glow, Treatment t, FontStyle f, TransitionStyle tr, float opacity, float size, boolean floating, String blurb) {
            this.name = name; this.color = color; this.glow = glow; this.treatment = t; this.font = f;
            this.transition = tr; this.opacity = opacity; this.size = size; this.floating = floating; this.blurb = blurb;
        }
    }

    public static final List<Preset> ALL = List.of(
        new Preset("Lavender", 0xF1E9FF, 0xB794F6, Treatment.GLOW, FontStyle.DEFAULT, TransitionStyle.FLOATING_FADE, 0.92f, 1.0f, true, "Soft violet glow"),
        new Preset("Dreamy", 0xFFE4F1, 0x9AD7FF, Treatment.GLOW, FontStyle.ITALIC, TransitionStyle.BLUR_FADE, 0.88f, 1.05f, true, "Hazy pastel drift"),
        new Preset("Comic", 0xFFE14D, 0x1A1A1A, Treatment.OUTLINE, FontStyle.BOLD, TransitionStyle.SLIDE, 1.0f, 1.1f, false, "Bold and punchy"),
        new Preset("Script", 0xFFF6E0, 0x000000, Treatment.SHADOW, FontStyle.ITALIC, TransitionStyle.TYPEWRITER, 0.95f, 1.1f, false, "Written as it plays"),
        new Preset("Ice", 0xDFF6FF, 0x6FD3FF, Treatment.GLOW, FontStyle.DEFAULT, TransitionStyle.SMOOTH_FADE, 0.9f, 1.0f, true, "Cold and crisp"),
        new Preset("Royal", 0xFFD76A, 0x7A3CFF, Treatment.SHADOW, FontStyle.BOLD, TransitionStyle.FLOATING_FADE, 0.95f, 1.05f, true, "Gold on violet"),
        new Preset("Classic", 0xFFFFFF, 0x000000, Treatment.SHADOW, FontStyle.DEFAULT, TransitionStyle.SMOOTH_FADE, 1.0f, 1.0f, false, "Clean white"),
        new Preset("Minimal", 0xFFFFFF, 0x000000, Treatment.NONE, FontStyle.DEFAULT, TransitionStyle.MINIMAL, 0.8f, 0.95f, false, "Nothing extra"),
        new Preset("Neon", 0xFF6AD5, 0x38F0FF, Treatment.GLOW, FontStyle.BOLD, TransitionStyle.BLUR_FADE, 1.0f, 1.05f, true, "Electric glow"),
        new Preset("Sunset", 0xFFC38A, 0xFF5E62, Treatment.GLOW, FontStyle.DEFAULT, TransitionStyle.FLOATING_FADE, 0.92f, 1.0f, true, "Warm horizon"),
        new Preset("Monochrome", 0xD8D8D8, 0x000000, Treatment.NONE, FontStyle.DEFAULT, TransitionStyle.SMOOTH_FADE, 0.85f, 1.0f, false, "Quiet greyscale")
    );

    public static Preset find(String name) {
        for (Preset p : ALL) if (p.name.equalsIgnoreCase(name)) return p;
        return null;
    }

    public static void apply(SonoraConfig c, String name) {
        Preset p = find(name);
        if (p == null) return;
        c.stylePreset = p.name;
        Lyrics l = c.lyrics;
        l.color = p.color; l.glowColor = p.glow; l.treatment = p.treatment; l.font = p.font;
        l.transition = p.transition; l.opacity = p.opacity; l.size = p.size; l.floating = p.floating;
        for (TitleLayout t : new TitleLayout[]{c.sky.sky, c.sky.front}) {
            t.color = p.color; t.glowColor = p.glow; t.treatment = p.treatment; t.font = p.font;
            t.animation = p.transition == TransitionStyle.TYPEWRITER ? TransitionStyle.SMOOTH_FADE : p.transition;
        }
        c.sanitize();
    }
}
