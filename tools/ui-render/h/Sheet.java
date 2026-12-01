import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import java.util.function.BiFunction;
import java.util.function.Consumer;

/** One column of ordinary buttons and one of Done, in each state, painted by a version's own button code. */
public final class Sheet {
	public static final String[] STATES = {"Rest", "Hover", "Pressed", "Keyboard focus", "Disabled"};
	public static final int SW = 260, SH = 26 + STATES.length * 28;
	/** make turns a plain button into the version's Done (master and the first PR version: the same plain button). */
	public static void draw(String path, Consumer<DrawContext> background, Common.ButtonPainter painter, BiFunction<ButtonWidget, Boolean, ButtonWidget> make) throws Exception {
		draw(path, background, painter, painter, make);
	}

	public static void draw(String path, Consumer<DrawContext> background, Common.ButtonPainter painter, Common.ButtonPainter donePainter, BiFunction<ButtonWidget, Boolean, ButtonWidget> make) throws Exception {
		final DrawContext c = new DrawContext(SW, SH);
		background.accept(c);
		final MinecraftClient client = MinecraftClient.getInstance();
		c.drawTextWithShadow(client.textRenderer, "Button", 10, 8, 0xFFB0B8C4);
		c.drawTextWithShadow(client.textRenderer, "Done", 140, 8, 0xFFB0B8C4);
		for (int i = 0; i < STATES.length; i++) {
			for (int col = 0; col < 2; col++) {
				final ButtonWidget b = make.apply(ButtonWidget.plain(10 + col * 130, 24 + i * 28, 110, 20, Text.literal(col == 0 ? STATES[i] : "Done")), col == 1);
				b.hovered = i == 1 || i == 2; b.active = i != 4; b.focused = i == 3;
				client.mouse.down = i == 2; client.keyboard = i == 3;
				(col == 1 ? donePainter : painter).paint(c, b);
				client.mouse.down = false; client.keyboard = false;
			}
		}
		Common.save(c, path);
	}
}
