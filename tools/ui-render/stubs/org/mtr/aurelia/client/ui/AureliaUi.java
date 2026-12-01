package org.mtr.aurelia.client.ui;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
/** Stand-in: every screen here is an ATR screen with its Look switch on (the default), with the world loaded behind it. */
public final class AureliaUi {
	public static boolean active(){return true;}
	public static boolean enabled(Screen s){return true;}
	public static boolean keepsWorldBehind(Screen s){return true;}
	public static boolean keyboardNavigation(){return MinecraftClient.getInstance().keyboard;}
}
