package dev.sonora.mc;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sonora.engine.ArtService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

import java.io.ByteArrayInputStream;

/** Uploads the current album art (decoded off-thread by ArtService) as a GUI texture. Render thread only. */
public final class ArtTexture {
    private static final Identifier ID = Identifier.fromNamespaceAndPath("sonora", "album_art");
    private DynamicTexture texture;
    private String loadedUrl;
    private boolean ready;

    public boolean ready() { return ready; }

    /** Call once per frame with the engine's current art (may be null). */
    public void sync(ArtService.ArtImage art) {
        if (art == null) {
            if (ready) release();
            return;
        }
        if (art.url().equals(loadedUrl) && ready) return;
        release();
        try {
            NativeImage img = NativeImage.read(new ByteArrayInputStream(art.png()));
            texture = new DynamicTexture(() -> "sonora_album_art", img);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
            loadedUrl = art.url();
            ready = true;
        } catch (Exception e) {
            ready = false;
            loadedUrl = art.url(); // don't retry the same broken image every frame
        }
    }

    public void draw(Gfx g, float x, float y, float size, float alpha) {
        if (!ready) return;
        g.texture(ID, x, y, size, size, 128, 128, dev.sonora.render.Colors.argb(0xFFFFFF, alpha));
    }

    public void release() {
        if (ready) {
            try { Minecraft.getInstance().getTextureManager().release(ID); } catch (Exception ignored) { }
        }
        texture = null; ready = false; loadedUrl = null;
    }
}
