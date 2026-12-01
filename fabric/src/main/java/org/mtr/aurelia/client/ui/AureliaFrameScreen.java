package org.mtr.aurelia.client.ui;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.mtr.atr.compat.ClientCompat;
import org.mtr.atr.compat.CompatBackgroundScreen;

/**
 * The shared frame of an ATR tool screen: a header bar with the title (and a search slot at its right end), the content
 * area, and a footer strip with a green Done. Two optional columns sit between the header and the footer: a left rail
 * for tabs and a right column that describes the focused setting. Both are off until a screen turns them on with
 * {@link #hasRail} or {@link #hasDescription}; {@link #contentLeft} and {@link #contentRight} say what is left between.
 * <p>
 * A screen adds its widgets as before, calls {@link #addDoneButton} where it used to add Done (so the Tab order stays),
 * and calls {@code super.render} first in its own {@code render}: that draws the background, the frame, the widgets and
 * the title.
 * <p>
 * The frame is drawn only while the screen's Look switch is on, on an opaque ground. With it off the screen looks as
 * ATR's screens always have: the game's background, the title near the top, Done at the bottom. Every colour, corner,
 * line and size comes from {@link AureliaTokens}.
 */
public abstract class AureliaFrameScreen extends CompatBackgroundScreen {

	private ButtonWidget doneButton;

	protected AureliaFrameScreen(Text title) {
		super(title);
	}

	/** Whether the screen now open is a framed screen with its Look switch on, so its controls take the frame's look. */
	public static boolean framedNow() {
		final MinecraftClient client = MinecraftClient.getInstance();
		return client != null && client.currentScreen instanceof AureliaFrameScreen screen && screen.framed();
	}

	/** Whether this screen's Look switch is on, so the frame is drawn. */
	public final boolean framed() {
		return AureliaUi.enabled(this);
	}

	/** Whether this screen has the left rail. Off unless a screen turns it on. */
	protected boolean hasRail() {
		return false;
	}

	/** Whether this screen has the right description column. Off unless a screen turns it on. */
	protected boolean hasDescription() {
		return false;
	}

	/** The content area's left edge: after the rail, if there is one. Content adds its own {@link AureliaTokens#GUTTER}. */
	protected final int contentLeft() {
		return hasRail() ? AureliaTokens.RAIL_WIDTH : 0;
	}

	/** The content area's right edge: before the description column, if there is one. */
	protected final int contentRight() {
		return hasDescription() ? width - AureliaTokens.DESCRIPTION_WIDTH : width;
	}

	/** Adds Done, centred in the footer strip; it closes the screen. */
	protected final ButtonWidget addDoneButton() {
		doneButton = addDrawableChild(ButtonWidget.builder(Text.translatable("gui.done"), button -> close()).dimensions(width / 2 - AureliaTokens.DONE_WIDTH / 2, doneY(height), AureliaTokens.DONE_WIDTH, AureliaTokens.CONTROL_HEIGHT).build());
		return doneButton;
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		ClientCompat.renderBackground(this, context, mouseX, mouseY, delta);
		super.render(context, mouseX, mouseY, delta);
		final boolean framed = framed();
		if (framed && doneButton != null && doneButton.visible) {
			// The widgets above drew Done as an ordinary button; the primary action is green
			final int x = doneButton.getX();
			final int y = doneButton.getY();
			final int w = doneButton.getWidth();
			final int h = doneButton.getHeight();
			AureliaChrome.bevelButton(context, x, y, w, h, doneButton.isHovered(), doneButton.active, doneButton.isFocused() && AureliaUi.keyboardNavigation(), true);
			context.drawCenteredTextWithShadow(textRenderer, doneButton.getMessage(), x + w / 2, y + (h - AureliaTokens.TYPE_GLYPH) / 2, doneButton.active ? AureliaTokens.GO_INK : AureliaTokens.INK_FAINT);
		}
		context.drawCenteredTextWithShadow(textRenderer, title, width / 2, titleY(framed), framed ? AureliaTokens.INK : AureliaPalette.TEXT);
	}

	@Override
	protected void renderOverBackground(DrawContext context) {
		if (!framed()) {
			return;
		}
		final int line = AureliaTokens.HAIRLINE_WIDTH;
		final int header = AureliaTokens.HEADER_HEIGHT;
		final int footerTop = footerTop(height);
		// Opaque, so the world never shows through behind scrolling text
		context.fill(0, 0, width, height, AureliaTokens.GROUND);
		context.fill(0, 0, width, header, AureliaTokens.CHROME);
		context.fill(0, header - line, width, header, AureliaTokens.HAIRLINE);
		context.fill(0, footerTop, width, height, AureliaTokens.CHROME);
		context.fill(0, footerTop, width, footerTop + line, AureliaTokens.HAIRLINE);
		if (hasRail()) {
			context.fill(0, header, AureliaTokens.RAIL_WIDTH, footerTop, AureliaTokens.CHROME);
			context.fill(AureliaTokens.RAIL_WIDTH - line, header, AureliaTokens.RAIL_WIDTH, footerTop, AureliaTokens.HAIRLINE);
		}
		if (hasDescription()) {
			final int left = width - AureliaTokens.DESCRIPTION_WIDTH;
			final int top = header + AureliaTokens.SPACE_XS;
			final int panelHeight = footerTop - AureliaTokens.SPACE_XS - top;
			AureliaChrome.rounded(context, left, top, AureliaTokens.DESCRIPTION_WIDTH - AureliaTokens.SPACE_XS, panelHeight, AureliaTokens.CORNER_PANEL, AureliaTokens.HAIRLINE);
			AureliaChrome.rounded(context, left + line, top + line, AureliaTokens.DESCRIPTION_WIDTH - AureliaTokens.SPACE_XS - 2 * line, panelHeight - 2 * line, AureliaTokens.CORNER_PANEL - line, AureliaTokens.PANEL);
		}
	}

	/** The title's top: centred in the header bar, or where it has always been with the Look switch off. */
	public static int titleY(boolean framed) {
		return framed ? (AureliaTokens.HEADER_HEIGHT - AureliaTokens.TYPE_GLYPH) / 2 : AureliaTokens.PLAIN_TITLE_Y;
	}

	/** The search slot's left edge, at the header's right end. Its top is {@link #searchY}, its size the search tokens. */
	public static int searchX(int width) {
		return width - AureliaTokens.GUTTER - AureliaTokens.SEARCH_WIDTH;
	}

	/** The search slot's top: a field centred in the header bar. */
	public static int searchY() {
		return (AureliaTokens.HEADER_HEIGHT - AureliaTokens.FIELD_HEIGHT) / 2;
	}

	/** The footer strip's top on a screen {@code height} tall. */
	public static int footerTop(int height) {
		return height - AureliaTokens.FOOTER_HEIGHT;
	}

	/** Done's top: centred in the footer strip. */
	public static int doneY(int height) {
		return footerTop(height) + (AureliaTokens.FOOTER_HEIGHT - AureliaTokens.CONTROL_HEIGHT) / 2;
	}
}
