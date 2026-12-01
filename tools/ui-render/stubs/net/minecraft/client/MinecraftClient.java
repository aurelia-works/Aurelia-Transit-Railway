package net.minecraft.client;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.screen.Screen;
public class MinecraftClient {
	private static final MinecraftClient I = new MinecraftClient();
	public static MinecraftClient getInstance(){return I;}
	public Screen currentScreen; public final Mouse mouse = new Mouse(); public final TextRenderer textRenderer = new TextRenderer(); public Object world = new Object();
	public boolean keyboard;
	public net.minecraft.client.gui.navigation.GuiNavigationType getNavigationType(){ return keyboard ? net.minecraft.client.gui.navigation.GuiNavigationType.KEYBOARD_TAB : net.minecraft.client.gui.navigation.GuiNavigationType.MOUSE; }
}
