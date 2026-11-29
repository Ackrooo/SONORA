package net.minecraft.client;
import net.minecraft.client.gui.Font; import net.minecraft.client.gui.screens.Screen; import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.sounds.SoundManager; import net.minecraft.client.renderer.texture.TextureManager;
public class Minecraft { static Minecraft I = new Minecraft(); public static Minecraft getInstance(){return I;} public Font font = new Font(); public LocalPlayer player = new LocalPlayer(); public Object level = new Object(); public Options options = new Options(); public net.minecraft.client.gui.Gui gui = new net.minecraft.client.gui.Gui();
 public KeyboardHandler keyboardHandler = new KeyboardHandler(); public boolean isWindowActive(){return true;} public SoundManager getSoundManager(){return new SoundManager();}
 public TextureManager getTextureManager(){return new TextureManager();} public void execute(Runnable r){} }