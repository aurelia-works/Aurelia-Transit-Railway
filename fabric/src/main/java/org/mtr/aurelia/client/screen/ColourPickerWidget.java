package org.mtr.aurelia.client.screen;

import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.narration.NarrationMessageBuilder;
import net.minecraft.client.gui.screen.narration.NarrationPart;
import net.minecraft.client.gui.widget.ClickableWidget;
import net.minecraft.text.Text;
import net.minecraft.util.math.MathHelper;

import java.util.function.IntConsumer;

/**
 * A colour picker: twelve line colours to press, and beside them a saturation (across) by brightness (down) square for
 * the current hue with a hue strip.
 * Dragging shows the colour through {@code preview}; letting go hands it to {@code commit} once, so a drag sends one
 * change, not one per pixel.
 */
public final class ColourPickerWidget extends ClickableWidget {

	private static final int HUE_WIDTH = 12;
	private static final int GAP = 4;
	/** Colours real networks use, told apart at a glance, in two rows. */
	private static final int[] SWATCHES = {0xE1251B, 0xF28C1D, 0xF7D117, 0x5FB233, 0x00843D, 0x00A3A1, 0x1BA1E2, 0x0A3CA8, 0x7B2D8B, 0xE84C9B, 0x8B5A2B, 0x76808C};
	private static final int SWATCH = 13;
	private static final int COLUMNS = SWATCHES.length / 2;
	/** The part a press started on. */
	private enum Part {SWATCHES, SQUARE, HUE}

	private final IntConsumer preview;
	private final IntConsumer commit;
	private float hue;
	private float saturation;
	private float brightness;
	/** So a drag that wanders across a gap keeps moving the same thing. */
	private Part held = Part.SQUARE;

	public ColourPickerWidget(int x, int y, int width, int height, int colour, IntConsumer preview, IntConsumer commit) {
		super(x, y, width, height, Text.empty());
		this.preview = preview;
		this.commit = commit;
		setColour(colour);
	}

	/** Shows another colour, without telling the listeners. */
	public void setColour(int colour) {
		final float red = (colour >> 16 & 0xFF) / 255F;
		final float green = (colour >> 8 & 0xFF) / 255F;
		final float blue = (colour & 0xFF) / 255F;
		final float max = Math.max(red, Math.max(green, blue));
		final float range = max - Math.min(red, Math.min(green, blue));
		brightness = max;
		saturation = max == 0 ? 0 : range / max;
		if (range == 0) {
			hue = 0;
		} else if (max == red) {
			hue = ((green - blue) / range / 6 + 1) % 1;
		} else if (max == green) {
			hue = ((blue - red) / range + 2) / 6;
		} else {
			hue = ((red - green) / range + 4) / 6;
		}
	}

	public int colour() {
		return MathHelper.hsvToRgb(hue, saturation, brightness) & 0xFFFFFF;
	}

	private int squareLeft() {
		return getX() + COLUMNS * SWATCH + GAP;
	}

	private int squareWidth() {
		return Math.max(8, getX() + width - 1 - HUE_WIDTH - GAP - squareLeft());
	}

	private int swatchAt(double mouseX, double mouseY) {
		final int column = (int) Math.floor((mouseX - getX()) / SWATCH);
		final int row = (int) Math.floor((mouseY - getY()) * 2 / height);
		return column < 0 || column >= COLUMNS || row < 0 || row > 1 ? -1 : row * COLUMNS + column;
	}

	/** Minecraft 1.20.4's name for {@link #renderButton}; nothing calls it on 1.20.1. */
	protected void renderWidget(DrawContext context, int mouseX, int mouseY, float delta) {
		renderButton(context, mouseX, mouseY, delta);
	}

	protected void renderButton(DrawContext context, int mouseX, int mouseY, float delta) {
		final int y = getY();
		final int over = active && isHovered() ? swatchAt(mouseX, mouseY) : -1;
		for (int i = 0; i < SWATCHES.length; i++) {
			final int left = getX() + i % COLUMNS * SWATCH;
			final int top = y + i / COLUMNS * (height / 2);
			final boolean chosen = SWATCHES[i] == colour();
			context.fill(left, top, left + SWATCH - 2, top + height / 2 - 2, 0xFF000000 | SWATCHES[i]);
			if (chosen || i == over) {
				context.drawBorder(left - 1, top - 1, SWATCH, height / 2, chosen ? 0xFFFFFFFF : 0xFF9AA5B8);
			}
		}
		final int x = squareLeft();
		final int square = squareWidth();
		context.fill(x - 1, y - 1, x + square + 1, y + height + 1, active ? 0xFFFFFFFF : 0xFF555555);
		for (int column = 0; column < square; column++) {
			final int topColour = MathHelper.hsvToRgb(hue, column / (float) (square - 1), 1);
			context.fillGradient(x + column, y, x + column + 1, y + height, 0xFF000000 | topColour, 0xFF000000);
		}
		final int hueX = x + square + GAP;
		context.fill(hueX - 1, y - 1, hueX + HUE_WIDTH + 1, y + height + 1, active ? 0xFFFFFFFF : 0xFF555555);
		for (int row = 0; row < height; row++) {
			context.fill(hueX, y + row, hueX + HUE_WIDTH, y + row + 1, 0xFF000000 | MathHelper.hsvToRgb(row / (float) height, 1, 1));
		}
		final int markX = x + Math.round(saturation * (square - 1));
		final int markY = y + Math.round((1 - brightness) * (height - 1));
		final int ring = brightness > 0.5F ? 0xFF000000 : 0xFFFFFFFF;
		context.drawBorder(markX - 2, markY - 2, 5, 5, ring);
		final int hueY = y + Math.round(hue * (height - 1));
		context.fill(hueX - 2, hueY - 1, hueX + HUE_WIDTH + 2, hueY + 2, 0xFF000000);
		context.fill(hueX - 1, hueY, hueX + HUE_WIDTH + 1, hueY + 1, 0xFFFFFFFF);
		if (!active) {
			context.fill(x, y, hueX + HUE_WIDTH, y + height, 0x99000000);
		}
	}

	@Override
	public void onClick(double mouseX, double mouseY) {
		held = mouseX < squareLeft() - 2 ? Part.SWATCHES : mouseX >= squareLeft() + squareWidth() ? Part.HUE : Part.SQUARE;
		pick(mouseX, mouseY);
	}

	@Override
	protected void onDrag(double mouseX, double mouseY, double deltaX, double deltaY) {
		pick(mouseX, mouseY);
	}

	@Override
	public void onRelease(double mouseX, double mouseY) {
		commit.accept(colour());
	}

	private void pick(double mouseX, double mouseY) {
		final float down = MathHelper.clamp((float) (mouseY - getY()) / (height - 1), 0, 1);
		if (held == Part.SWATCHES) {
			final int swatch = swatchAt(mouseX, mouseY);
			if (swatch < 0) {
				return;
			}
			setColour(SWATCHES[swatch]);
		} else if (held == Part.HUE) {
			hue = Math.min(down, 0.999F);
		} else {
			saturation = MathHelper.clamp((float) (mouseX - squareLeft()) / (squareWidth() - 1), 0, 1);
			brightness = 1 - down;
		}
		preview.accept(colour());
	}

	@Override
	protected void appendClickableNarrations(NarrationMessageBuilder builder) {
		builder.put(NarrationPart.TITLE, Text.literal(String.format("#%06X", colour())));
	}
}
