package dev.sonora.mc;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.lang.reflect.Field;
import java.nio.file.Path;

/** Everything else that touches Minecraft but isn't drawing. */
public final class McCompat {
    private McCompat() {}

    public static Minecraft mc() { return Minecraft.getInstance(); }

    public static boolean inWorld() { return mc().player != null && mc().level != null; }
    public static boolean windowFocused() { return mc().isWindowActive(); }

    public static boolean gameHidden() {
        try {
            Object value = readField(mc().options, "hideGui");
            return value instanceof Boolean hidden && hidden;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void showScreen(Screen s) { mc().setScreenAndShow(s); }

    public static Screen currentScreen() {
        try {
            Object value = readField(mc(), "screen");
            return value instanceof Screen screen ? screen : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static Object readField(Object target, String name) throws ReflectiveOperationException {
        if (target == null) return null;
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                Field field = type.getDeclaredField(name);
                if (!field.trySetAccessible()) return null;
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        return null;
    }

    public static void closeScreen() { mc().setScreenAndShow(null); }

    public static String clipboard() {
        try { return mc().keyboardHandler.getClipboard(); } catch (Throwable t) { return ""; }
    }
    public static void setClipboard(String s) { mc().keyboardHandler.setClipboard(s); }

    /**
     * Best-effort browser launch. Desktop integration is unavailable in some
     * Minecraft launch environments; never let that exception escape onto the
     * client thread. The Spotify login URL remains available through Copy link.
     */
    public static void openUri(String uri) {
        try {
            URI target = URI.create(uri);
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(target);
                return;
            }
            String os = System.getProperty("os.name", "").toLowerCase();
            ProcessBuilder pb = os.contains("win")
                    ? new ProcessBuilder("rundll32", "url.dll,FileProtocolHandler", target.toString())
                    : os.contains("mac") ? new ProcessBuilder("open", target.toString())
                    : new ProcessBuilder("xdg-open", target.toString());
            pb.start();
        } catch (Throwable ignored) {
            // Browser launch is optional; Connect must not crash Minecraft.
        }
    }

    public static void openFolder(Path p) {
        try {
            if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN))
                throw new IOException("This system does not expose a file opener.");
            Desktop.getDesktop().open(p.toFile());
        } catch (Exception e) {
            throw new IllegalStateException("Could not open folder: " + e.getMessage(), e);
        }
    }

    public static boolean skyVisible() {
        try { Minecraft m = mc(); return m.player != null && m.level != null && m.level.canSeeSky(m.player.blockPosition()); }
        catch (Throwable t) { return true; }
    }

    public record Cam(float yaw, float pitchUp, float fovDeg) {}

    public static Cam camera(float partial) {
        Minecraft m = mc();
        float yaw = 0, pitch = 0;
        if (m.player != null) {
            yaw = m.player.getViewYRot(partial);
            pitch = -m.player.getViewXRot(partial);
            if (m.options.getCameraType() == CameraType.THIRD_PERSON_FRONT) { yaw += 180f; pitch = -pitch; }
        }
        float fov = 70f;
        try { fov = m.options.fov().get(); } catch (Throwable ignored) { }
        return new Cam(yaw, pitch, fov);
    }

    public static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
                .map(ModContainer::getMetadata).map(md -> md.getVersion().getFriendlyString()).orElse("not installed");
    }
    public static Path configDir() { return FabricLoader.getInstance().getConfigDir(); }
}