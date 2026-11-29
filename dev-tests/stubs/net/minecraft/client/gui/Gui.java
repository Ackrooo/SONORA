package net.minecraft.client.gui;
import net.minecraft.client.gui.screens.Screen;
public class Gui { private Screen current; public void setScreen(Screen s){ current = s; } public Screen screen(){ return current; } }
