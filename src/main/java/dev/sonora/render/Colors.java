package dev.sonora.render;

public final class Colors {
    private Colors() {}

    public static int argb(int rgb, float alpha) {
        int a = Math.max(0, Math.min(255, Math.round(alpha * 255f)));
        return (a << 24) | (rgb & 0xFFFFFF);
    }

    /** Multiplies the alpha channel of an ARGB colour. */
    public static int mulA(int argb, float m) {
        int a = Math.max(0, Math.min(255, Math.round(((argb >>> 24) & 255) * m)));
        return (a << 24) | (argb & 0xFFFFFF);
    }

    public static int mix(int rgbA, int rgbB, float t) {
        t = Math.max(0f, Math.min(1f, t));
        int r = Math.round(((rgbA >> 16) & 255) * (1 - t) + ((rgbB >> 16) & 255) * t);
        int g = Math.round(((rgbA >> 8) & 255) * (1 - t) + ((rgbB >> 8) & 255) * t);
        int b = Math.round((rgbA & 255) * (1 - t) + (rgbB & 255) * t);
        return (r << 16) | (g << 8) | b;
    }

    public static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    public static float clamp01(float v) { return v < 0 ? 0 : (v > 1 ? 1 : v); }
    public static float clamp(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

    // ---- easing
    public static float easeOutCubic(float t) { t = clamp01(t); float u = 1 - t; return 1 - u * u * u; }
    public static float easeInOutSine(float t) { t = clamp01(t); return (float) (0.5 - 0.5 * Math.cos(Math.PI * t)); }
    public static float easeOutBack(float t) { t = clamp01(t); float c1 = 1.4f, c3 = c1 + 1; float u = t - 1; return 1 + c3 * u * u * u + c1 * u * u; }

    // ---- Sonora palette (ARGB)
    public static final int BG = 0xF2181720;
    public static final int SIDEBAR = 0xFF121118;
    public static final int CARD = 0xFF211F2A;
    public static final int CARD_HOVER = 0xFF2A2736;
    public static final int STROKE = 0xFF34304A;
    public static final int ACCENT = 0xFF8B5CF6;
    public static final int ACCENT_SOFT = 0xFFA78BFA;
    public static final int TEXT = 0xFFECE9F5;
    public static final int DIM = 0xFF9A95AD;
    public static final int GOOD = 0xFF4ADE80;
    public static final int WARN = 0xFFFBBF24;
    public static final int BAD = 0xFFF87171;
}
