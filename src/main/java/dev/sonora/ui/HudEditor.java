package dev.sonora.ui;

import dev.sonora.config.SonoraConfig;
import dev.sonora.config.SonoraConfig.*;
import dev.sonora.mc.Gfx;
import dev.sonora.mc.McCompat;
import dev.sonora.render.Colors;
import dev.sonora.render.Projector;

import java.util.LinkedHashMap;
import java.util.Map;

/** Drag-to-move / scroll-to-resize editor for every on-screen element. */
public final class HudEditor {
    private final Ui ui;
    private final Map<String, float[]> rects = new LinkedHashMap<>();
    private String drag;
    private String selected;
    private float[] doneBtn = new float[4];

    public HudEditor(Ui ui) { this.ui = ui; }

    private static final Map<String, String> LABELS = Map.of("lyrics", "Lyrics", "title", "Song title", "connection", "Connection",
            "art", "Artwork card", "progress", "Progress", "notification", "Notification");

    public void render(Gfx g, int mx, int my, float partial) {
        g.fill(0, 0, g.w(), g.h(), 0x44000000);
        rects.clear();
        ui.hud.renderEdit(g, partial, rects);
        String hover = hit(mx, my);
        for (Map.Entry<String, float[]> e : rects.entrySet()) {
            float[] r = e.getValue();
            boolean on = e.getKey().equals(drag) || (drag == null && e.getKey().equals(hover));
            int col = on ? 0xFFA78BFA : 0x88A78BFA;
            g.rrectBorder(r[0] - 3, r[1] - 3, r[2] + 6, r[3] + 6, 4, col);
            if (on || e.getKey().equals(selected)) {
                String l = LABELS.get(e.getKey());
                g.rrect(r[0] - 3, r[1] - 14, g.textW(l) + 8, 11, 3, 0xFF6D4AD8);
                g.text(l, r[0] + 1, r[1] - 12, 0xFFFFFFFF);
            }
        }
        float bw = 60, bh = 18, bx = g.w() / 2f - bw / 2f, by = g.h() - 40;
        String hint = "Drag to move  \u2022  Scroll to resize  \u2022  Right-click to reset an element";
        g.rrect(g.w() / 2f - g.textW(hint) / 2f - 8, by - 20, g.textW(hint) + 16, 14, 7, 0xCC14121C);
        g.text(hint, g.w() / 2f - g.textW(hint) / 2f, by - 17, 0xFFD0CCE0);
        boolean hb = mx >= bx && mx < bx + bw && my >= by && my < by + bh;
        g.rrect(bx, by, bw, bh, 6, hb ? 0xFF8B5CF6 : 0xFF6D4AD8);
        g.text("Done", bx + (bw - g.textW("Done")) / 2f, by + 5, 0xFFFFFFFF);
        doneBtn = new float[]{bx, by, bw, bh};
    }

    private String hit(double mx, double my) {
        String best = null;
        for (Map.Entry<String, float[]> e : rects.entrySet()) {
            float[] r = e.getValue();
            if (mx >= r[0] - 3 && mx <= r[0] + r[2] + 3 && my >= r[1] - 3 && my <= r[1] + r[3] + 3) best = e.getKey(); // later = on top
        }
        return best;
    }

    /** @return true if "Done" was pressed. */
    public boolean click(double mx, double my, int btn) {
        if (mx >= doneBtn[0] && mx < doneBtn[0] + doneBtn[2] && my >= doneBtn[1] && my < doneBtn[1] + doneBtn[3]) return true;
        String h = hit(mx, my);
        if (h == null) return false;
        if (btn == 1) { resetElement(h); ui.save(); return false; }
        drag = h; selected = h;
        return false;
    }

    public void release() { drag = null; }

    public void drag(double dx, double dy, int guiW, int guiH) {
        if (drag == null) return;
        SonoraConfig c = ui.c();
        float fov = McCompat.camera(0).fovDeg();
        switch (drag) {
            case "lyrics" -> {
                c.lyrics.horizontal = Colors.clamp(c.lyrics.horizontal + Projector.pxToDeg((float) dx, guiH, fov), -60, 60);
                c.lyrics.vertical = Colors.clamp(c.lyrics.vertical - Projector.pxToDeg((float) dy, guiH, fov), -50, 70);
            }
            case "title" -> {
                TitleLayout t = lay(c);
                t.horizontal = Colors.clamp(t.horizontal + Projector.pxToDeg((float) dx, guiH, fov), -90, 90);
                t.vertical = Colors.clamp(t.vertical - Projector.pxToDeg((float) dy, guiH, fov), -40, 80);
            }
            default -> {
                Element e = element(c, drag);
                if (e != null) { e.x = Colors.clamp(e.x + (float) dx / guiW, 0, 1); e.y = Colors.clamp(e.y + (float) dy / guiH, 0, 1); }
            }
        }
        ui.save();
    }

    public void scroll(double mx, double my, double dy) {
        String h = drag != null ? drag : hit(mx, my);
        if (h == null) return;
        SonoraConfig c = ui.c();
        float d = (float) dy * 0.06f;
        switch (h) {
            case "lyrics" -> c.lyrics.size = Colors.clamp(c.lyrics.size + d, 0.5f, 3f);
            case "title" -> { TitleLayout t = lay(c); t.size = Colors.clamp(t.size + d, 0.5f, 4f); }
            default -> { Element e = element(c, h); if (e != null) e.scale = Colors.clamp(e.scale + d, 0.5f, 2.5f); }
        }
        ui.save();
    }

    private void resetElement(String name) {
        SonoraConfig def = new SonoraConfig();
        SonoraConfig c = ui.c();
        switch (name) {
            case "lyrics" -> { c.lyrics.horizontal = def.lyrics.horizontal; c.lyrics.vertical = def.lyrics.vertical; c.lyrics.size = def.lyrics.size; }
            case "title" -> { TitleLayout t = lay(c), d = c.sky.mode == TitleMode.FRONT ? def.sky.front : def.sky.sky; t.horizontal = d.horizontal; t.vertical = d.vertical; t.size = d.size; }
            default -> {
                Element e = element(c, name), d = element(def, name);
                if (e != null) { e.x = d.x; e.y = d.y; e.scale = d.scale; }
            }
        }
    }

    private static TitleLayout lay(SonoraConfig c) { return c.sky.mode == TitleMode.FRONT ? c.sky.front : c.sky.sky; }

    private static Element element(SonoraConfig c, String n) {
        return switch (n) {
            case "connection" -> c.hud.connection; case "art" -> c.hud.art;
            case "progress" -> c.hud.progress; case "notification" -> c.hud.notification; default -> null;
        };
    }
}
