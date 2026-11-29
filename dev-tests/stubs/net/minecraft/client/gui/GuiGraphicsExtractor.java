package net.minecraft.client.gui;
import net.minecraft.network.chat.Component; import net.minecraft.resources.Identifier; import com.mojang.blaze3d.pipeline.RenderPipeline;
public class GuiGraphicsExtractor { public static int fills, texts, blits; public static String lastText = "";
 org.joml.Matrix3x2fStack pose = new org.joml.Matrix3x2fStack();
 public int guiWidth(){return 427;} public int guiHeight(){return 240;}
 public void fill(int a,int b,int c,int d,int col){ fills++; if (c<=a||d<=b) throw new IllegalStateException("empty fill"); if (Math.abs(a)>5000||Math.abs(b)>5000) throw new IllegalStateException("wild fill "+a+","+b); }
 public void fillGradient(int a,int b,int c,int d,int c1,int c2){ fills++; }
 public org.joml.Matrix3x2fStack pose(){return pose;}
 public void text(Font f, Component c, int x, int y, int col, boolean sh){ texts++; lastText = c.getString(); }
 public void blit(RenderPipeline p, Identifier id,int x,int y,float u,float v,int w,int h,int uw,int vh,int tw,int th,int col){ blits++; }
 public void enableScissor(int a,int b,int c,int d){ if (c<a||d<b) throw new IllegalStateException("bad scissor"); } public void disableScissor(){} }