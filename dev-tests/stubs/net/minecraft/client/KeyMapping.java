package net.minecraft.client; import com.mojang.blaze3d.platform.InputConstants; import net.minecraft.network.chat.Component; import net.minecraft.resources.Identifier;
public class KeyMapping { public record Category(Identifier id){ public static Category register(Identifier i){return null;} }
 public KeyMapping(String n, InputConstants.Type t, int k, Category c){} public boolean consumeClick(){return false;} public Component getTranslatedKeyMessage(){return null;}
 public void setKey(InputConstants.Key k){} public static void resetMapping(){} }