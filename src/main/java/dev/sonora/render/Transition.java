package dev.sonora.render;

import dev.sonora.config.SonoraConfig.TransitionStyle;

/** Pure animation maths for the six lyric/title transition styles. Offsets are in unscaled text pixels. */
public final class Transition {
    private Transition() {}

    public static final class Frame {
        public float alpha = 1f, dx, dy, blur, chars = 1f;
    }

    public static float durationScale(TransitionStyle s) { return s == TransitionStyle.MINIMAL ? 0.3f : 1f; }

    /** @param t 0..1 progress of the entrance */
    public static Frame enter(TransitionStyle s, float t) {
        Frame f = new Frame();
        t = Colors.clamp01(t);
        float e = Colors.easeInOutSine(t), o = Colors.easeOutCubic(t);
        switch (s) {
            case SMOOTH_FADE -> f.alpha = e;
            case FLOATING_FADE -> { f.alpha = e; f.dy = (1 - o) * 9f; }
            case TYPEWRITER -> { f.alpha = Math.min(1f, t * 8f); f.chars = t; }
            case BLUR_FADE -> { f.alpha = e; f.blur = (1 - e) * 3.2f; }
            case SLIDE -> { f.alpha = e; f.dx = -(1 - o) * 26f; }
            case MINIMAL -> f.alpha = t;
        }
        return f;
    }

    /** @param t 0..1 progress of the exit */
    public static Frame leave(TransitionStyle s, float t) {
        Frame f = new Frame();
        t = Colors.clamp01(t);
        float e = Colors.easeInOutSine(t), o = Colors.easeOutCubic(t);
        switch (s) {
            case SMOOTH_FADE -> f.alpha = 1 - e;
            case FLOATING_FADE -> { f.alpha = 1 - e; f.dy = -o * 9f; }
            case TYPEWRITER -> f.alpha = 1 - e;
            case BLUR_FADE -> { f.alpha = 1 - e; f.blur = e * 3.2f; }
            case SLIDE -> { f.alpha = 1 - e; f.dx = o * 26f; }
            case MINIMAL -> f.alpha = 1 - t;
        }
        return f;
    }
}
