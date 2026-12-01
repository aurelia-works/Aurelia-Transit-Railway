package net.minecraft.client.gui.screen;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
public abstract class Screen {
	public int width, height; protected final Text title; protected final MinecraftClient client = MinecraftClient.getInstance(); protected TextRenderer textRenderer = client.textRenderer;
	public final List<Object> children = new ArrayList<>();
	/** Draws the harness's widgets in order; set by the harness. */
	public Consumer<DrawContext> widgetPainter = c -> {};
	/** The background Screen.renderBackground draws for an ATR screen: AureliaBackgroundMixin's fill (or the world stand-in first). */
	public Consumer<DrawContext> backgroundPainter = c -> {};
	protected Screen(Text t){title=t;}
	protected <T> T addDrawableChild(T t){children.add(t);return t;}
	public void renderBackground(DrawContext c){ backgroundPainter.accept(c); }
	public void render(DrawContext c,int mx,int my,float d){ widgetPainter.accept(c); }
	public void close(){}
	protected void init(){}
	public void init(int w,int h){width=w;height=h;init();}
}
