package dev.sonora.ui;

import dev.sonora.config.SonoraConfig.FontStyle;
import dev.sonora.mc.Gfx;
import dev.sonora.render.Colors;

import java.util.ArrayList;
import java.util.List;

/** The SONORA control panel: sidebar, animated page transitions, scrolling content. Pure UI logic over {@link Gfx}. */
public final class UiRoot {
    private final Ui ui;
    private int page = 0;
    private List<Row> rows;
    private float pillY = -1, pageAnim = 1f, scroll, targetScroll, contentH;
    private float openAnim = 0f;
    private Widget active, focused;

    // geometry (recomputed every frame)
    private float px, py, pw, ph, sw, cx, cw, cTop, cBot;
    private boolean collapsed;

    private record Spot(Row row, float x, float y, float w, float h) {}
    private final List<Spot> spots = new ArrayList<>();

    public UiRoot(Ui ui) { this.ui = ui; setPage(0); }

    public void setPage(int p) {
        page = p; rows = Pages.build(p, ui); targetScroll = scroll = 0; pageAnim = 0f; active = focused = null;
    }
    public int page() { return page; }

    private void geometry(Gfx g) {
        pw = Math.min(g.w() - 12, 600); ph = Math.min(g.h() - 12, 372);
        px = (g.w() - pw) / 2f; py = (g.h() - ph) / 2f;
        collapsed = pw < 420;
        sw = collapsed ? 30 : 104;
        cx = px + sw + 10; cw = pw - sw - 26; cTop = py + 34; cBot = py + ph - 8;
    }

    // ------------------------------------------------------------------ drawing
    public void draw(Gfx g, int mx, int my, float dt) {
        geometry(g);
        openAnim = Math.min(1f, openAnim + dt * 6f);
        pageAnim = Math.min(1f, pageAnim + dt * 7f);
        float oe = Colors.easeOutCubic(openAnim);
        g.fill(0, 0, g.w(), g.h(), Colors.argb(0x07060B, 0.55f * oe));
        float inset = (1 - oe) * 6;
        float x = px + inset, y = py + inset, w = pw - inset * 2, h = ph - inset * 2;
        g.rrect(x, y, w, h, 10, Colors.mulA(Colors.BG, oe));
        g.rrect(x, y, sw, h, 10, Colors.mulA(Colors.SIDEBAR, oe));
        g.fill(x + sw - 8, y, x + sw, y + h, Colors.mulA(Colors.SIDEBAR, oe));
        g.rrectBorder(x, y, w, h, 10, Colors.argb(0x8B5CF6, 0.5f * oe));
        if (oe < 0.6f) return;

        drawSidebar(g, mx, my, dt);
        drawContent(g, mx, my, dt);

        String toast = ui.toastText();
        if (toast != null) {
            float f = ui.toastFade();
            float tw = g.textW(toast) + 18;
            float tx = px + pw / 2f - tw / 2f, ty = py + ph - 24;
            g.rrect(tx, ty, tw, 16, 8, Colors.argb(0x3A2A6B, 0.95f * f));
            g.rrectBorder(tx, ty, tw, 16, 8, Colors.argb(0xA78BFA, 0.8f * f));
            g.text(toast, tx + 9, ty + 4, Colors.argb(0xFFFFFF, f));
        }
        if (ui.rebinding) {
            g.fill(px, py, px + pw, py + ph, 0xAA000000);
            String s = "Press a key for \"Open SONORA\"  (Esc to cancel)";
            g.text(s, px + (pw - g.textW(s)) / 2f, py + ph / 2f - 4, 0xFFFFFFFF);
        }
    }

    private void drawSidebar(Gfx g, int mx, int my, float dt) {
        float x = px, y = py;
        if (collapsed) g.text("S", x + 11, y + 10, 1.4f, 0xFFA78BFA, true, FontStyle.BOLD);
        else {
            g.text("SONORA", x + 12, y + 9, 1.35f, 0xFFA78BFA, true, FontStyle.BOLD);
            g.text("music in your world", x + 12, y + 22, 0.7f, 0xFF6F6A82, false, FontStyle.DEFAULT);
        }
        float targetY = cTop - 2 + page * 22;
        pillY = pillY < 0 ? targetY : pillY + (targetY - pillY) * Math.min(1f, dt * 14f);
        g.rrect(x + 5, pillY, sw - 10, 20, 6, Colors.argb(0x8B5CF6, 0.85f));
        for (int i = 0; i < Pages.NAMES.length; i++) {
            float iy = cTop - 2 + i * 22;
            boolean hov = mx >= x + 5 && mx < x + sw - 5 && my >= iy && my < iy + 20;
            int col = i == page ? 0xFFFFFFFF : hov ? 0xFFECE9F5 : 0xFF9A95AD;
            if (hov && i != page) g.rrect(x + 5, iy, sw - 10, 20, 6, 0x22FFFFFF);
            Icons.draw(g, i, x + (collapsed ? 10.5f : 11), iy + 5.5f, col);
            if (!collapsed) g.text(Pages.NAMES[i], x + 26, iy + 6, col);
        }
        if (!collapsed) g.text("v" + dev.sonora.mc.McCompat.modVersion("sonora"), x + 12, py + ph - 14, 0xFF6F6A82);
    }

    private void drawContent(Gfx g, int mx, int my, float dt) {
        g.text(Pages.NAMES[page], cx, py + 9, 1.3f, 0xFFECE9F5, false, FontStyle.BOLD);
        g.text(Pages.SUBTITLES[page], cx + g.textW(Pages.NAMES[page]) * 1.3f + 8, py + 12, 0xFF6F6A82);

        float slide = (1 - Colors.easeOutCubic(pageAnim)) * 14f;
        scroll += (targetScroll - scroll) * Math.min(1f, dt * 16f);
        spots.clear();
        g.scissor(cx - 2, cTop, cx + cw + 6, cBot);
        float y = cTop - scroll;
        float cxx = cx + slide;
        for (Row r : rows) {
            float h;
            if (r.custom != null) {
                h = r.custom.height(cw);
                if (y + h >= cTop && y <= cBot) r.custom.draw(g, cxx, y, cw, mx, my, dt, ui);
                spots.add(new Spot(r, cxx, y, cw, h));
            } else if (r.header) {
                h = r.h;
                g.text(r.label.toUpperCase(), cxx + 2, y + 9, 0.8f, 0xFFA78BFA, false, FontStyle.BOLD);
                g.fill(cxx + 2 + g.textW(r.label) * 0.8f + 8, y + 13, cxx + cw, y + 14, 0x2234304A);
            } else {
                h = r.h;
                if (y + h >= cTop && y <= cBot) {
                    boolean hov = mx >= cxx && mx < cxx + cw && my >= y && my < y + h && my >= cTop && my < cBot;
                    g.rrect(cxx, y, cw, h, 6, hov ? Colors.CARD_HOVER : Colors.CARD);
                    float lw = cw - (r.ctl != null ? r.ctl.w : 0) - 24;
                    g.text(g.fit(r.label, lw), cxx + 8, y + (r.desc == null ? (h - 8) / 2f : 5), 0xFFECE9F5);
                    if (r.desc != null) g.text(g.fit(r.desc, lw / 0.78f), cxx + 8, y + 16.5f, 0.78f, 0xFF8A859C, false, FontStyle.DEFAULT);
                    if (r.ctl != null) {
                        r.ctl.x = cxx + cw - r.ctl.w - 8;
                        r.ctl.y = y + (h - r.ctl.h) / 2f;
                        boolean vis = my >= cTop && my < cBot;
                        r.ctl.draw(g, vis ? mx : -1000, vis ? my : -1000, dt, ui);
                    }
                }
            }
            y += h + 4;
        }
        contentH = y + scroll - cTop;
        g.unscissor();
        float maxScroll = Math.max(0, contentH - (cBot - cTop));
        targetScroll = Colors.clamp(targetScroll, 0, maxScroll);
        if (pageAnim < 1f) g.fill(cx - 2, cTop, cx + cw + 6, cBot, Colors.argb(0x181720, 1f - Colors.easeOutCubic(pageAnim)));
        if (maxScroll > 0) {
            float trackH = cBot - cTop, thumb = Math.max(18, trackH * trackH / contentH);
            float ty = cTop + (trackH - thumb) * (scroll / maxScroll);
            g.rrect(cx + cw + 8, cTop, 3, trackH, 1.5f, 0x2234304A);
            g.rrect(cx + cw + 8, ty, 3, thumb, 1.5f, 0xAAA78BFA);
        }
    }

    // ------------------------------------------------------------------ input
    private boolean inContent(double mx, double my) { return mx >= cx - 2 && mx < cx + cw + 6 && my >= cTop && my < cBot; }

    public boolean click(double mx, double my, int btn) {
        if (ui.rebinding) return true;
        if (mx >= px && mx < px + sw && my >= cTop - 2) {
            int i = (int) ((my - (cTop - 2)) / 22);
            if (i >= 0 && i < Pages.NAMES.length && i != page) setPage(i);
            return true;
        }
        if (!inContent(mx, my)) return mx >= px && mx < px + pw && my >= py && my < py + ph;
        Widget hit = null;
        for (Row r : rows) if (r.ctl != null && r.ctl.over(mx, my)) { hit = r.ctl; break; }
        if (focused != null && focused != hit) { focused.blur(); focused = null; }
        if (hit != null) {
            if (hit.click(mx, my, btn, ui)) { active = hit; if (hit.focused()) focused = hit; }
            return true;
        }
        for (Spot s : spots) if (my >= s.y && my < s.y + s.h && mx >= s.x && mx < s.x + s.w && s.row.custom != null) {
            if (s.row.custom.click(mx, my, btn, ui)) return true;
        }
        return true;
    }

    public boolean drag(double mx, double my) {
        if (active != null) { active.drag(mx, my, ui); return true; }
        return false;
    }

    public void release() { if (active != null) { active.release(ui); active = null; } }

    public boolean scroll(double mx, double my, double dy) {
        if (!inContent(mx, my)) return false;
        targetScroll -= (float) dy * 26f;
        return true;
    }

    /** @return true if consumed (so Esc doesn't close the screen while editing text / rebinding). */
    public boolean key(int key, int mods) {
        if (ui.rebinding) {
            if (key != 256) ui.rebind.accept(key);
            ui.rebinding = false;
            ui.toast(key == 256 ? "Keybind unchanged" : "Keybind set to " + ui.keyLabel.get());
            return true;
        }
        if (focused != null && focused.focused()) {
            boolean r = focused.key(key, mods, ui);
            if (!focused.focused()) focused = null;
            return r;
        }
        return false;
    }

    public boolean chr(int cp) { return focused != null && focused.chr(cp, ui); }
}
