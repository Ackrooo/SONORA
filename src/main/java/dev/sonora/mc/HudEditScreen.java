package dev.sonora.mc;

import dev.sonora.ui.HudEditor;
import dev.sonora.ui.Ui;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

public final class HudEditScreen extends Screen {
    private final Ui ui;
    private final HudEditor editor;
    private final int returnPage;
    private int gw, gh;

    public HudEditScreen(Ui ui, int returnPage) {
        super(Component.literal("SONORA layout"));
        this.ui = ui; this.editor = new HudEditor(ui); this.returnPage = returnPage;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        Gfx g = new Gfx(graphics);
        gw = g.w(); gh = g.h();
        editor.render(g, mouseX, mouseY, partial);
    }

    private void back() { ui.save(); McCompat.showScreen(new SonoraScreen(ui, returnPage)); }

    @Override public boolean mouseClicked(MouseButtonEvent e, boolean dbl) { if (editor.click(e.x(), e.y(), e.button())) back(); return true; }
    @Override public boolean mouseReleased(MouseButtonEvent e) { editor.release(); return true; }
    @Override public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) { editor.drag(dx, dy, Math.max(1, gw), Math.max(1, gh)); return true; }
    @Override public boolean mouseScrolled(double x, double y, double sx, double sy) { editor.scroll(x, y, sy); return true; }
    @Override public boolean keyPressed(KeyEvent e) { if (e.key() == 256) { back(); return true; } return false; }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { back(); }
}
