package dev.sonora.ui;

import dev.sonora.mc.Gfx;
import dev.sonora.mc.McCompat;
import dev.sonora.render.Colors;
import dev.sonora.util.Text;

import java.util.function.*;

/** The widget toolkit: Toggle, Slider, Cycle, Button, ColorPick, TextField. */
public final class W {
    private W() {}

    // ------------------------------------------------------------------ Toggle
    public static Widget toggle(BooleanSupplier get, Consumer<Boolean> set) {
        return new Widget() {
            { w = 28; h = 14; }
            float t = -1;
            @Override public void draw(Gfx g, int mx, int my, float dt, Ui ui) {
                boolean on = get.getAsBoolean();
                if (t < 0) t = on ? 1 : 0;
                t += ((on ? 1f : 0f) - t) * Math.min(1f, dt * 16f);
                animHover(over(mx, my), dt);
                int track = Colors.argb(Colors.mix(0x3A3750, 0x8B5CF6, t), 1f);
                g.rrect(x, y, w, h, 7, track);
                float kx = x + 2 + t * (w - h);
                g.rrect(kx, y + 2, h - 4, h - 4, 5, Colors.argb(Colors.mix(0xB9B4C9, 0xFFFFFF, t), 1f));
                if (hov > 0.01f) g.rrectBorder(x, y, w, h, 7, Colors.argb(0xA78BFA, 0.6f * hov));
            }
            @Override public boolean click(double mx, double my, int b, Ui ui) {
                if (b != 0) return false;
                set.accept(!get.getAsBoolean()); ui.save(); return true;
            }
        };
    }

    // ------------------------------------------------------------------ Slider
    public static Widget slider(float min, float max, float step, Supplier<Float> get, Consumer<Float> set, Function<Float, String> fmt) {
        return new Widget() {
            { w = 156; h = 14; }
            boolean drag;
            float trackX() { return x + 52; }
            void apply(double mx, Ui ui) {
                float f = Colors.clamp01((float) ((mx - trackX()) / (x + w - trackX())));
                float v = min + f * (max - min);
                if (step > 0) v = Math.round(v / step) * step;
                v = Colors.clamp(v, min, max);
                set.accept(v); ui.save();
            }
            @Override public void draw(Gfx g, int mx, int my, float dt, Ui ui) {
                animHover(over(mx, my) || drag, dt);
                float v = get.get();
                float f = Colors.clamp01((v - min) / (max - min));
                String s = fmt.apply(v);
                g.text(s, x + 46 - g.textW(s), y + 3, Colors.argb(0xD0CCE0, 1f));
                float tx = trackX(), tw = x + w - tx, cy = y + h / 2f;
                g.rrect(tx, cy - 2, tw, 4, 2, 0xFF34304A);
                g.rrect(tx, cy - 2, Math.max(3, tw * f), 4, 2, Colors.argb(Colors.mix(0x8B5CF6, 0xC4B5FD, hov), 1f));
                float kr = 4 + hov * 1.5f;
                g.rrect(tx + tw * f - kr, cy - kr, kr * 2, kr * 2, kr, 0xFFF4F0FF);
            }
            @Override public boolean click(double mx, double my, int b, Ui ui) {
                if (b != 0) return false;
                drag = true; apply(mx, ui); return true;
            }
            @Override public void drag(double mx, double my, Ui ui) { if (drag) apply(mx, ui); }
            @Override public void release(Ui ui) { drag = false; }
        };
    }

    // ------------------------------------------------------------------ Cycle (enum)
    public static <E extends Enum<E>> Widget cycle(Class<E> type, Supplier<E> get, Consumer<E> set) {
        return new Widget() {
            { w = 124; h = 16; }
            @Override public void draw(Gfx g, int mx, int my, float dt, Ui ui) {
                animHover(over(mx, my), dt);
                g.rrect(x, y, w, h, 5, Colors.argb(Colors.mix(0x2A2736, 0x3A3552, hov), 1f));
                g.rrectBorder(x, y, w, h, 5, Colors.argb(0x8B5CF6, 0.25f + 0.5f * hov));
                String s = Text.pretty(get.get());
                g.text(s, x + (w - g.textW(s)) / 2f, y + 4, Colors.argb(0xECE9F5, 1f));
                g.text("\u2039", x + 5, y + 4, Colors.argb(0xA78BFA, 1f));
                g.text("\u203A", x + w - 9, y + 4, Colors.argb(0xA78BFA, 1f));
            }
            @Override public boolean click(double mx, double my, int b, Ui ui) {
                E[] all = type.getEnumConstants();
                int i = get.get().ordinal();
                boolean back = b == 1 || mx < x + w / 3.0;
                i = (i + (back ? all.length - 1 : 1)) % all.length;
                set.accept(all[i]); ui.save(); return true;
            }
        };
    }

    // ------------------------------------------------------------------ Button
    public static Widget button(Supplier<String> label, Runnable action, boolean primary, float width) {
        return new Widget() {
            { w = width; h = 16; }
            @Override public void draw(Gfx g, int mx, int my, float dt, Ui ui) {
                animHover(over(mx, my), dt);
                int base = primary ? 0x6D4AD8 : 0x2A2736, hi = primary ? 0x8B5CF6 : 0x3A3552;
                g.rrect(x, y, w, h, 5, Colors.argb(Colors.mix(base, hi, hov), 1f));
                g.rrectBorder(x, y, w, h, 5, Colors.argb(0xA78BFA, primary ? 0.7f : 0.25f + 0.4f * hov));
                String s = g.fit(label.get(), w - 8);
                g.text(s, x + (w - g.textW(s)) / 2f, y + 4, Colors.argb(0xFFFFFF, 1f));
            }
            @Override public boolean click(double mx, double my, int b, Ui ui) {
                if (b != 0) return false;
                action.run(); return true;
            }
        };
    }
    public static Widget dyn(Supplier<String> label, Runnable action) { return button(label, action, false, 124); }
    public static Widget button(String label, Runnable action) { return button(() -> label, action, false, 124); }
    public static Widget primary(Supplier<String> label, Runnable action) { return button(label, action, true, 124); }

    // ------------------------------------------------------------------ Colour picker (RGB)
    public static Widget color(IntSupplier get, IntConsumer set) {
        return new Widget() {
            { w = 156; h = 14; }
            int dragCh = -1;
            float bx(int ch) { return x + 20 + ch * 45; }
            void apply(double mx, int ch, Ui ui) {
                int v = Math.round(Colors.clamp01((float) ((mx - bx(ch)) / 40f)) * 255f);
                int c = get.getAsInt();
                int[] rgb = {(c >> 16) & 255, (c >> 8) & 255, c & 255};
                rgb[ch] = v;
                set.accept((rgb[0] << 16) | (rgb[1] << 8) | rgb[2]); ui.save();
            }
            @Override public void draw(Gfx g, int mx, int my, float dt, Ui ui) {
                int c = get.getAsInt();
                g.rrect(x, y, 14, 14, 4, 0xFF000000 | c);
                g.rrectBorder(x, y, 14, 14, 4, 0x66FFFFFF);
                int[] rgb = {(c >> 16) & 255, (c >> 8) & 255, c & 255};
                int[] cols = {0xF87171, 0x4ADE80, 0x60A5FA};
                for (int i = 0; i < 3; i++) {
                    float bxx = bx(i);
                    g.rrect(bxx, y + 5, 40, 4, 2, 0xFF34304A);
                    g.rrect(bxx, y + 5, Math.max(2, 40 * rgb[i] / 255f), 4, 2, 0xFF000000 | cols[i]);
                    g.rrect(bxx + 40 * rgb[i] / 255f - 3, y + 3, 6, 8, 3, 0xFFF4F0FF);
                }
            }
            @Override public boolean click(double mx, double my, int b, Ui ui) {
                if (b != 0) return false;
                for (int i = 0; i < 3; i++) if (mx >= bx(i) - 3 && mx <= bx(i) + 43) { dragCh = i; apply(mx, i, ui); return true; }
                return false;
            }
            @Override public void drag(double mx, double my, Ui ui) { if (dragCh >= 0) apply(mx, dragCh, ui); }
            @Override public void release(Ui ui) { dragCh = -1; }
        };
    }

    // ------------------------------------------------------------------ Text field
    public static Widget textField(Supplier<String> get, Consumer<String> set, String hint, int maxLen) {
        return new Widget() {
            { w = 156; h = 16; }
            boolean focus;
            @Override public void draw(Gfx g, int mx, int my, float dt, Ui ui) {
                animHover(over(mx, my) || focus, dt);
                g.rrect(x, y, w, h, 5, 0xFF14131A);
                g.rrectBorder(x, y, w, h, 5, Colors.argb(focus ? 0xA78BFA : 0x34304A, 1f));
                String v = get.get();
                String shown = v.isEmpty() && !focus ? hint : v;
                int col = v.isEmpty() && !focus ? 0xFF6F6A82 : 0xFFECE9F5;
                String fit = shown;
                while (fit.length() > 1 && g.textW(fit) > w - 10) fit = fit.substring(1);
                g.text(fit, x + 5, y + 4, col);
                if (focus && (System.currentTimeMillis() / 500) % 2 == 0) g.fill(x + 6 + g.textW(fit), y + 3, x + 7 + g.textW(fit), y + h - 3, 0xFFECE9F5);
            }
            @Override public boolean click(double mx, double my, int b, Ui ui) { focus = true; return true; }
            @Override public boolean focused() { return focus; }
            @Override public void blur() { focus = false; }
            @Override public boolean key(int key, int mods, Ui ui) {
                if (!focus) return false;
                String v = get.get();
                if (key == 259) { if (!v.isEmpty()) { set.accept(v.substring(0, v.length() - 1)); ui.save(); } return true; }
                if (key == 257 || key == 335 || key == 256) { focus = false; return true; }
                if (key == 86 && (mods & 2) != 0) {   // Ctrl+V
                    String clip = McCompat.clipboard().strip().replaceAll("\\s+", "");
                    if (clip.length() > maxLen) clip = clip.substring(0, maxLen);
                    set.accept(clip); ui.save(); return true;
                }
                return true;
            }
            @Override public boolean chr(int cp, Ui ui) {
                if (!focus || cp < 32 || cp == 127) return false;
                String v = get.get();
                if (v.length() >= maxLen) return true;
                set.accept(v + new String(Character.toChars(cp))); ui.save(); return true;
            }
        };
    }
}
