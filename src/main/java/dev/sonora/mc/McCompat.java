package dev.sonora.mc;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.Util;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

import java.nio.file.Path;

/** Everything else that touches Minecraft but isn't drawing. */
public final class McCompat {
    private McCompat() {}

    public static Minecraft mc() { return Minecraft.getInstance(); }

    public static boolean inWorld() { return mc().player != null && mc().level != null; }
    public static boolean windowFocused() { return mc().isWindowActive(); }
    public static boolean gameHidden() { return mc().options.hideGui; }

    // Minecraft 26.2 moved screen handling from Minecraft to Gui (Gui#setScreen / Gui#screen()), while 26.1 and the
    // earlier 26.2 snapshots used Minecraft#setScreenAndShow / the Minecraft#screen field. The game is unobfuscated, so
    // these are looked up reflectively by name once; whichever exists is used and nothing here can break compilation.
    private static volatile boolean screenApiResolved;
    private static java.lang.reflect.Method setScreenOnGui, setScreenOnMc;
    private static java.lang.reflect.Method screenOnGui;
    private static java.lang.reflect.Field guiField, screenField;

    private static synchronized void resolveScreenApi() {
        if (screenApiResolved) return;
        Class<?> mcClass = Minecraft.class;
        try {
            guiField = mcClass.getField("gui");
            Class<?> guiClass = guiField.getType();
            for (java.lang.reflect.Method m : guiClass.getMethods()) {
                if (m.getName().equals("setScreen") && m.getParameterCount() == 1) setScreenOnGui = m;
                if (m.getName().equals("screen") && m.getParameterCount() == 0) screenOnGui = m;
            }
        } catch (ReflectiveOperationException | RuntimeException ignored) { guiField = null; }
        for (java.lang.reflect.Method m : mcClass.getMethods()) {
            if (m.getParameterCount() == 1 && m.getParameterTypes()[0] == Screen.class
                    && (m.getName().equals("setScreenAndShow") || (setScreenOnMc == null && m.getName().equals("setScreen")))) setScreenOnMc = m;
        }
        try { screenField = mcClass.getField("screen"); } catch (ReflectiveOperationException ignored) { }
        screenApiResolved = true;
    }

    public static void showScreen(Screen s) {
        resolveScreenApi();
        try {
            if (guiField != null && setScreenOnGui != null) { setScreenOnGui.invoke(guiField.get(mc()), s); return; }
            if (setScreenOnMc != null) { setScreenOnMc.invoke(mc(), s); return; }
        } catch (ReflectiveOperationException e) { throw new IllegalStateException("Could not open screen", e); }
        throw new IllegalStateException("No usable screen API found on Minecraft/Gui");
    }

    public static Screen currentScreen() {
        resolveScreenApi();
        try {
            if (guiField != null && screenOnGui != null) return (Screen) screenOnGui.invoke(guiField.get(mc()));
            if (screenField != null) return (Screen) screenField.get(mc());
        } catch (ReflectiveOperationException ignored) { }
        return null;
    }

    public static void closeScreen() { showScreen(null); }

    public static String clipboard() {
        try { return mc().keyboardHandler.getClipboard(); } catch (Throwable t) { return ""; }
    }
    public static void setClipboard(String s) { mc().keyboardHandler.setClipboard(s); }

    public static void openUri(String uri) { Util.getPlatform().openUri(uri); }
    public static void openFolder(Path p) { Util.getPlatform().openPath(p); }

    // ---- camera, in degrees. yaw: increases clockwise (turning right). pitchUp: positive = looking up.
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

    // ---- versions for the Information page
    public static String modVersion(String id) {
        return FabricLoader.getInstance().getModContainer(id)
                .map(ModContainer::getMetadata).map(md -> md.getVersion().getFriendlyString()).orElse("not installed");
    }
    public static Path configDir() { return FabricLoader.getInstance().getConfigDir(); }
}
