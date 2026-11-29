package net.minecraft.client.gui.screens;
import net.minecraft.network.chat.Component; import net.minecraft.client.gui.GuiGraphicsExtractor; import net.minecraft.client.input.*;
public abstract class Screen { protected Screen(Component c){} public void extractRenderState(GuiGraphicsExtractor g,int mx,int my,float p){}
 public boolean mouseClicked(MouseButtonEvent e, boolean d){return false;} public boolean mouseReleased(MouseButtonEvent e){return false;}
 public boolean mouseDragged(MouseButtonEvent e,double dx,double dy){return false;} public boolean mouseScrolled(double x,double y,double sx,double sy){return false;}
 public boolean keyPressed(KeyEvent e){return false;} public boolean charTyped(CharacterEvent e){return false;}
 public void onFilesDrop(java.util.List<java.nio.file.Path> p){} public boolean isPauseScreen(){return true;} public void onClose(){} }