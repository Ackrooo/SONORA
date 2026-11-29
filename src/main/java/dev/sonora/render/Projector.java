package dev.sonora.render;

import dev.sonora.mc.McCompat;

/** Maps a direction in the world (yaw/pitch degrees) to GUI pixels using the player's camera and FOV. */
public final class Projector {
    private Projector() {}

    public record Point(float x, float y, float edgeFade, boolean visible) {}

    public static float wrap(float deg) {
        deg %= 360f;
        if (deg > 180f) deg -= 360f;
        if (deg < -180f) deg += 360f;
        return deg;
    }

    public static float focal(int guiH, float fovDeg) {
        return (guiH / 2f) / (float) Math.tan(Math.toRadians(Colors.clamp(fovDeg, 30f, 140f)) / 2.0);
    }

    public static Point project(int w, int h, McCompat.Cam cam, float yaw, float pitchUp) {
        float dyaw = wrap(yaw - cam.yaw());
        float dpitch = pitchUp - cam.pitchUp();
        float ay = Math.abs(dyaw);
        if (ay > 85f || Math.abs(dpitch) > 85f) return new Point(0, 0, 0, false);
        float f = focal(h, cam.fovDeg());
        float x = w / 2f + (float) Math.tan(Math.toRadians(dyaw)) * f;
        float y = h / 2f - (float) Math.tan(Math.toRadians(dpitch)) * f;
        float fade = Colors.clamp01((85f - ay) / 30f);
        return new Point(x, y, fade, true);
    }

    /** Inverse for the layout editor: pixel offset from screen centre -> degrees. */
    public static float pxToDeg(float px, int guiH, float fovDeg) {
        return (float) Math.toDegrees(Math.atan(px / focal(guiH, fovDeg)));
    }
    public static float degToPx(float deg, int guiH, float fovDeg) {
        return (float) Math.tan(Math.toRadians(deg)) * focal(guiH, fovDeg);
    }
}
