import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaUi;

/** master: PlatformDwellScreen as a plain Screen; buttons through master's AureliaButtonMixin body. */
public final class Render {
	static final class Dwell extends Screen {
		Dwell() { super(Text.translatable("gui.aurelia.dwell.title")); }
		@Override protected void init() {
			Layout.add(width, height, children::add);
			addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), b -> {}).dimensions(width / 2 - 75, height - 26, 150, 20).build());
		}
		// master's PlatformDwellScreen.render
		@Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
			renderBackground(context);
			super.render(context, mouseX, mouseY, delta);
			context.drawCenteredTextWithShadow(textRenderer, title, width / 2, 12, AureliaPalette.TEXT);
			final int leftWidth = Math.min(180, (width - 8 * 3) / 3);
			context.drawTextWithShadow(textRenderer, Text.literal(Layout.ticked()), 8 * 2 + leftWidth, 32 + 2, AureliaPalette.TEXT_DIM);
			context.drawCenteredTextWithShadow(textRenderer, Text.literal(Layout.status()), width / 2, height - 40, AureliaPalette.SUCCESS);
		}
	}

	// master AureliaButtonMixin body
	static void button(DrawContext context, ButtonWidget widget) {
		final int x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
		AureliaChrome.button(context, x, y, w, h, widget.isHovered(), widget.active, widget.isFocused() && AureliaUi.keyboardNavigation());
		Common.label(context, widget.getMessage(), x + 2, y, x + w - 2, y + h, AureliaChrome.labelColor(widget.active));
	}

	public static void main(String[] a) throws Exception {
		Common.setup();
		final Dwell screen = new Dwell();
		MinecraftClient.getInstance().currentScreen = screen;
		screen.init(Common.W, Common.H);
		// AureliaBackgroundMixin: world behind a flat scrim for a screen without its own switch
		screen.backgroundPainter = c -> { Common.world(c); c.fill(0, 0, screen.width, screen.height, AureliaPalette.SCRIM); };
		screen.widgetPainter = c -> Common.paintChildren(c, screen.children, Render::button);
		final DrawContext c = new DrawContext(Common.W, Common.H);
		screen.render(c, 0, 0, 0);
		Common.save(c, a[0] + "/screen.png");
		Sheet.draw(a[0] + "/sheet.png", c2 -> { Common.world(c2); c2.fill(0, 0, 400, 400, AureliaPalette.SCRIM); }, Render::button, (b, primary) -> b);
	}
}
