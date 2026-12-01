import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.aurelia.client.ui.AureliaChrome;
import org.mtr.aurelia.client.ui.AureliaFrameScreen;
import org.mtr.aurelia.client.ui.AureliaPalette;
import org.mtr.aurelia.client.ui.AureliaTokens;
import org.mtr.aurelia.client.ui.AureliaUi;

/** PR #240 first version (1a7087fa7): PlatformDwellScreen on AureliaFrameScreen; buttons through the PR's AureliaButtonMixin body. */
public final class Render {
	static final class Dwell extends AureliaFrameScreen {
		Dwell() { super(Text.translatable("gui.aurelia.dwell.title")); }
		@Override protected void init() { Layout.add(width, height, children::add); addDoneButton(); }
		// the PR's PlatformDwellScreen.render
		@Override public void render(DrawContext context, int mouseX, int mouseY, float delta) {
			super.render(context, mouseX, mouseY, delta);
			final int leftWidth = Math.min(180, (width - AureliaTokens.GUTTER * 3) / 3);
			context.drawTextWithShadow(textRenderer, Text.literal(Layout.ticked()), AureliaTokens.GUTTER * 2 + leftWidth, AureliaTokens.CONTENT_TOP + 2, AureliaPalette.TEXT_DIM);
			context.drawCenteredTextWithShadow(textRenderer, Text.literal(Layout.status()), width / 2, height - 40, AureliaPalette.SUCCESS);
		}
	}

	// the PR's AureliaButtonMixin body
	static void button(DrawContext context, ButtonWidget widget) {
		final int x = widget.getX(), y = widget.getY(), w = widget.getWidth(), h = widget.getHeight();
		AureliaChrome.button(context, x, y, w, h, widget.isHovered(), widget.active, widget.isFocused() && AureliaUi.keyboardNavigation());
		final int drop = 0;
		Common.label(context, widget.getMessage(), x + 2, y + drop, x + w - 2, y + h + drop, AureliaChrome.labelColor(widget.active));
	}

	public static void main(String[] a) throws Exception {
		Common.setup();
		final Dwell screen = new Dwell();
		MinecraftClient.getInstance().currentScreen = screen;
		screen.init(Common.W, Common.H);
		screen.backgroundPainter = c -> { Common.world(c); c.fill(0, 0, screen.width, screen.height, AureliaPalette.SCRIM); };
		screen.widgetPainter = c -> Common.paintChildren(c, screen.children, Render::button);
		final DrawContext c = new DrawContext(Common.W, Common.H);
		screen.render(c, 0, 0, 0);
		Common.save(c, a[0] + "/screen.png");
		Sheet.draw(a[0] + "/sheet.png", c2 -> c2.fill(0, 0, 400, 400, AureliaTokens.GROUND), Render::button, (c2, b) -> {
					// the first version drew Done as a plain button, then AureliaFrameScreen.render drew it again in green
					button(c2, b);
					AureliaChrome.bevelButton(c2, b.x, b.y, b.width, b.height, b.isHovered(), b.active, b.isFocused() && AureliaUi.keyboardNavigation(), true);
					c2.drawCenteredTextWithShadow(MinecraftClient.getInstance().textRenderer, b.getMessage(), b.x + b.width / 2, b.y + (b.height - AureliaTokens.TYPE_GLYPH) / 2, b.active ? AureliaTokens.GO_INK : AureliaTokens.INK_FAINT);
				}, (b, primary) -> b);
	}
}
