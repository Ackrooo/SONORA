package dev.sonora.ui;

import dev.sonora.mc.Gfx;

public final class Row {
    public final String label, desc;
    public final Widget ctl;
    public final Custom custom;
    public final boolean header;
    public float h;

    /** Free-form content (cards, previews, preset grid). */
    public abstract static class Custom {
        public abstract float height(float width);
        public abstract void draw(Gfx g, float x, float y, float w, int mx, int my, float dt, Ui ui);
        public boolean click(double mx, double my, int button, Ui ui) { return false; }
    }

    private Row(String label, String desc, Widget ctl, Custom custom, boolean header, float h) {
        this.label = label; this.desc = desc; this.ctl = ctl; this.custom = custom; this.header = header; this.h = h;
    }

    public static Row header(String t) { return new Row(t, null, null, null, true, 22); }
    public static Row of(String label, String desc, Widget ctl) { return new Row(label, desc, ctl, null, false, desc == null ? 24 : 30); }
    public static Row custom(Custom c) { return new Row(null, null, null, c, false, 0); }
}
