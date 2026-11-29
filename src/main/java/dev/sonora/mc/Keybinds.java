package dev.sonora.mc;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;

/** The "open SONORA" key (default UP arrow). Minecraft persists it in options.txt; it also appears in Controls. */
public final class Keybinds {
    private Keybinds() {}

    public static KeyMapping OPEN;

    public static void register() {
        KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("sonora", "main"));
        OPEN = KeyMappingHelper.registerKeyMapping(new KeyMapping("key.sonora.open", InputConstants.Type.KEYSYM, 265, category));
    }

    public static String label() { return OPEN.getTranslatedKeyMessage().getString(); }

    public static void rebind(int keyCode) {
        OPEN.setKey(InputConstants.Type.KEYSYM.getOrCreate(keyCode));
        KeyMapping.resetMapping();
        McCompat.mc().options.save();
    }
}
