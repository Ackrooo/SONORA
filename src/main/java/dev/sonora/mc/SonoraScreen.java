package dev.sonora.mc;

import dev.sonora.ui.Ui;
import dev.sonora.ui.UiRoot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Thin shell: converts Minecraft's input events to primitives for {@link UiRoot}. Silent by design (no UI sounds). */
public final class SonoraScreen extends Screen {
    private final Ui ui;
    private final UiRoot root;
    private long last = System.nanoTime();

    public SonoraScreen(Ui ui, int startPage) {
        super(Component.literal("SONORA"));
        this.ui = ui;
        this.root = new UiRoot(ui);
        if (startPage != 0) root.setPage(startPage);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        long now = System.nanoTime();
        float dt = Math.min(0.1f, (now - last) / 1e9f);
        last = now;
        root.draw(new Gfx(graphics), mouseX, mouseY, dt);
    }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) { return root.click(e.x(), e.y(), e.button()); }
    @Override public boolean mouseReleased(MouseButtonEvent e) { root.release(); return true; }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { return root.drag(e.x(), e.y()); }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) { return root.scroll(x, y, sy); }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (root.key(e.key(), e.modifiers())) return true;
        if (e.key() == 256) { onClose(); return true; }
        return false;
    }

    @Override public boolean charTyped(CharacterEvent e) { return root.chr(e.codepoint()); }

    /** Drop a .lrc file onto the window to import it for the current song. */
    @Override
    public void onFilesDrop(List<Path> paths) {
        for (Path p : paths) {
            if (!p.getFileName().toString().toLowerCase().endsWith(".lrc")) continue;
            try {
                String text = Files.readString(p);
                ui.toast(ui.engine.importLrc(text) ? "Imported " + p.getFileName() : "No timestamps found in " + p.getFileName());
            } catch (Exception ex) { ui.toast("Could not read " + p.getFileName()); }
            return;
        }
        ui.toast("Drop a .lrc file to import lyrics");
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { ui.save(); McCompat.closeScreen(); }
}
