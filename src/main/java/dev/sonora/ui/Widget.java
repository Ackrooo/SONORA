package dev.sonora.ui;

import dev.sonora.mc.Gfx;

public abstract class Widget {
    public float x, y, w, h;
    protected float hov;

    public abstract void draw(Gfx g, int mx, int my, float dt, Ui ui);
    public boolean click(double mx, double my, int button, Ui ui) { return false; }
    public void drag(double mx, double my, Ui ui) { }
    public void release(Ui ui) { }
    public boolean key(int key, int mods, Ui ui) { return false; }
    public boolean chr(int cp, Ui ui) { return false; }
    public boolean focused() { return false; }
    public void blur() { }

    public boolean over(double mx, double my) { return mx >= x && mx < x + w && my >= y && my < y + h; }

    protected void animHover(boolean over, float dt) {
        float target = over ? 1f : 0f;
        hov += (target - hov) * Math.min(1f, dt * 14f);
    }
}
