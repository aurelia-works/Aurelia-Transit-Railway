package org.mtr.aurelia.client.ui;

import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * Flat and bevelled rectangles for the Aurelia look, aligned with Station Studio's Minecraft finish: crisp 1px borders,
 * a 2px dark bottom bevel on enabled buttons, square slider thumbs, and zero textures. Nothing is allocated per frame.
 */
public final class AureliaChrome {

	private static final int HANDLE = 6;
	private static final int TICK = 10;
	/** Dwell-slider tick labels fit in this table. A larger number is not drawn. */
	private static final String[] NUMBERS = new String[121];

	static {
		for (int i = 0; i < NUMBERS.length; i++) {
			NUMBERS[i] = Integer.toString(i);
		}
	}

	private AureliaChrome() {
	}

	/**
	 * A standard bevelled button face. Hover lifts the face and lights the border; enabled buttons sit on a 2px dark
	 * bottom bevel; keyboard focus draws a two-pixel focus ring inside; disabled buttons sit flat and dim.
	 */
	public static void button(DrawContext context, int x, int y, int w, int h, boolean hovered, boolean active, boolean focused) {
		final boolean hot = hovered && active;
		final int edge = !active ? AureliaPalette.LINE : hot ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.OUTLINE;
		final int face = !active ? AureliaPalette.SURFACE : hot ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED;
		bevelButton(context, x, y, w, h, face, edge, AureliaPalette.BEVEL, active, focused);
	}

	/** The single primary green action per screen (Minecraft menu green with dark bottom bevel). */
	public static void primaryButton(DrawContext context, int x, int y, int w, int h, boolean hovered, boolean active, boolean focused) {
		if (!active) {
			button(context, x, y, w, h, false, false, false);
			return;
		}
		final int face = hovered ? AureliaPalette.GO_HOVER : AureliaPalette.GO;
		final int edge = hovered ? AureliaPalette.TEXT : AureliaPalette.GO_BORDER;
		bevelButton(context, x, y, w, h, face, edge, AureliaPalette.GO_EDGE, true, focused);
	}

	/** An active tab or selected blue segment button. */
	public static void accentButton(DrawContext context, int x, int y, int w, int h, boolean hovered, boolean active, boolean focused) {
		if (!active) {
			button(context, x, y, w, h, false, false, false);
			return;
		}
		final int face = hovered ? AureliaPalette.ACCENT_HOVER : AureliaPalette.ACCENT;
		final int edge = hovered ? AureliaPalette.TEXT : AureliaPalette.ACCENT_LIGHT;
		bevelButton(context, x, y, w, h, face, edge, AureliaPalette.ACCENT_EDGE, true, focused);
	}

	private static void bevelButton(DrawContext context, int x, int y, int w, int h, int face, int edge, int bevel, boolean active, boolean focused) {
		if (w <= 0 || h <= 0) {
			return;
		}
		context.fill(x, y, x + w, y + h, edge);
		if (w > 2 && h > 2) {
			final int bottomEdge = active && h >= 8 ? 2 : 1;
			context.fill(x + 1, y + 1, x + w - 1, y + h - bottomEdge, face);
			if (bottomEdge == 2) {
				context.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, bevel);
			}
		}
		if (focused && active) {
			focusRing(context, x, y, w, h);
		}
	}

	/** A small blue square bullet followed by a quiet section heading, matching Station Studio. */
	public static void sectionHeader(DrawContext context, TextRenderer textRenderer, int x, int y, Text title) {
		context.fill(x, y + 2, x + 4, y + 6, AureliaPalette.ACCENT);
		context.drawText(textRenderer, title, x + 8, y, AureliaPalette.ACCENT_LIGHT, false);
	}

	/** A compact status badge (clock, warning count, or state). Returns the width drawn. */
	public static int pill(DrawContext context, TextRenderer textRenderer, int x, int y, Text label, int bg, int border, int textColor) {
		final int w = textRenderer.getWidth(label) + 10;
		final int h = 13;
		context.fill(x, y, x + w, y + h, border);
		context.fill(x + 1, y + 1, x + w - 1, y + h - 1, bg);
		context.drawText(textRenderer, label, x + 5, y + 3, textColor, false);
		return w;
	}

	/** Two pixels of {@link AureliaPalette#FOCUS} just inside a control's edge. */
	public static void focusRing(DrawContext context, int x, int y, int w, int h) {
		frame(context, x, y, w, h, AureliaPalette.FOCUS);
		frame(context, x + 1, y + 1, w - 2, h - 2, fade(AureliaPalette.FOCUS, 0.45F));
	}

	/** The text colour of a control's label. */
	public static int labelColor(boolean active) {
		return active ? AureliaPalette.TEXT : AureliaPalette.TEXT_DISABLED;
	}

	public static void frame(DrawContext context, int x, int y, int w, int h, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		context.fill(x, y, x + w, y + 1, color);
		context.fill(x, y + h - 1, x + w, y + h, color);
		context.fill(x, y, x + 1, y + h, color);
		context.fill(x + w - 1, y, x + w, y + h, color);
	}

	/** A box with a white tick on the accent fill when checked. The outline alone shows where an empty box is. */
	public static void checkbox(DrawContext context, int x, int y, int h, boolean checked, boolean hovered, boolean focused) {
		final int box = 12;
		final int left = x + 3;
		final int top = y + Math.max(0, (h - box) / 2);
		final int edge = checked || hovered ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.CONTROL_BORDER;
		context.fill(left, top, left + box, top + box, edge);
		context.fill(left + 1, top + 1, left + box - 1, top + box - 1, checked ? AureliaPalette.ACCENT : AureliaPalette.FIELD);
		if (checked) {
			for (int i = 0; i < 3; i++) {
				context.fill(left + 3 + i, top + 5 + i, left + 5 + i, top + 7 + i, AureliaPalette.TEXT);
			}
			for (int i = 0; i < 4; i++) {
				context.fill(left + 6 + i, top + 6 - i, left + 8 + i, top + 8 - i, AureliaPalette.TEXT);
			}
		}
		if (focused) {
			frame(context, left - 2, top - 2, box + 4, box + 4, AureliaPalette.FOCUS);
		}
	}

	/**
	 * Panel slider: the label is drawn in the upper half by {@code AureliaSliderMixin} so nothing collides with the track
	 * and square thumb drawn cleanly along the bottom edge.
	 */
	public static void slider(DrawContext context, int x, int y, int w, int h, double value, boolean hovered, boolean focused) {
		context.fill(x, y, x + w, y + h, AureliaPalette.FIELD);
		frame(context, x, y, w, h, hovered ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.CONTROL_BORDER);
		final int barLeft = x + 4;
		final int barRight = x + w - 4;
		final int barY = y + h - 4;
		final int knob = barLeft + (int) Math.round(clamp01(value) * Math.max(0, barRight - barLeft));
		context.fill(barLeft, barY, barRight, barY + 2, AureliaPalette.LINE);
		context.fill(barLeft, barY, knob, barY + 2, AureliaPalette.ACCENT);
		final int thumbX = Math.max(barLeft, Math.min(barRight - 4, knob - 2));
		context.fill(thumbX, barY - 1, thumbX + 4, barY + 3, hovered || focused ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.TEXT);
		if (focused) {
			frame(context, x, y, w, h, AureliaPalette.FOCUS);
		}
	}

	/**
	 * Depot and siding slider. MTR draws the value to the right of the track, and tick marks under the dwell slider.
	 * {@code message} is the widget's existing text.
	 */
	public static void shortSlider(DrawContext context, TextRenderer textRenderer, int x, int y, int w, int h, int value, int max, int markerFrequency, int markerDisplayedRatio, boolean hovered, boolean active, boolean focused, Text message) {
		final int maxSafe = Math.max(1, max);
		final int span = Math.max(1, w - HANDLE);
		final int handleX = x + (int) ((long) span * value / maxSafe);
		final int mid = y + h / 2;
		context.fill(x, mid - 1, x + w, mid + 1, AureliaPalette.CONTROL_BORDER);
		context.fill(x, mid - 1, handleX, mid + 1, active ? AureliaPalette.ACCENT : AureliaPalette.TEXT_DISABLED);
		final int half = Math.min(h / 2, hovered || focused ? 6 : 4);
		context.fill(handleX, mid - half, handleX + HANDLE, mid + half, !active ? AureliaPalette.TEXT_DISABLED : hovered || focused ? AureliaPalette.ACCENT_LIGHT : AureliaPalette.TEXT);
		if (focused) {
			frame(context, x, y, w, h, AureliaPalette.FOCUS);
		}
		if (message != null) {
			context.drawText(textRenderer, message, x + w + 6, y + (h - 8) / 2, labelColor(active), false);
		}
		if (markerFrequency <= 0 || markerDisplayedRatio <= 0) {
			return;
		}
		final int ticks = maxSafe / markerFrequency;
		for (int i = 1; i <= ticks; i++) {
			final int xOffset = (int) ((long) span * i * markerFrequency / maxSafe);
			final int tickX = x + xOffset + HANDLE / 3;
			context.fill(tickX, y + h, tickX + 2, y + h + TICK, AureliaPalette.OUTLINE);
			final int shown = i * markerFrequency / markerDisplayedRatio;
			if (shown < 0 || shown >= NUMBERS.length) {
				continue;
			}
			final String label = NUMBERS[shown];
			final int labelX = x + xOffset + HANDLE / 2 - textRenderer.getWidth(label) / 2;
			context.drawText(textRenderer, label, labelX, y + h + TICK + 2, AureliaPalette.TEXT_DIM, false);
		}
	}

	private static double clamp01(double value) {
		if (value < 0) {
			return 0;
		}
		if (value > 1) {
			return 1;
		}
		return value;
	}

	/** A filled rectangle with rounded corners of {@code radius} GUI pixels, drawn row by row so it needs no texture. */
	public static void rounded(DrawContext context, int x, int y, int w, int h, int radius, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		final int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
		context.fill(x, y + r, x + w, y + h - r, color);
		for (int row = 0; row < r; row++) {
			final double dy = r - row - 0.5;
			final int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			context.fill(x + inset, y + row, x + w - inset, y + row + 1, color);
			context.fill(x + inset, y + h - row - 1, x + w - inset, y + h - row, color);
		}
	}

	/** A rounded outline one pixel wide. */
	public static void roundedFrame(DrawContext context, int x, int y, int w, int h, int radius, int color) {
		final int r = Math.max(0, Math.min(radius, Math.min(w, h) / 2));
		context.fill(x + r, y, x + w - r, y + 1, color);
		context.fill(x + r, y + h - 1, x + w - r, y + h, color);
		context.fill(x, y + r, x + 1, y + h - r, color);
		context.fill(x + w - 1, y + r, x + w, y + h - r, color);
		for (int row = 0; row < r; row++) {
			final double dy = r - row - 0.5;
			final int inset = (int) Math.round(r - Math.sqrt(Math.max(0, r * r - dy * dy)));
			final int next = row + 1 < r ? (int) Math.round(r - Math.sqrt(Math.max(0, r * r - (dy - 1) * (dy - 1)))) : inset;
			final int span = Math.max(1, inset - next);
			context.fill(x + inset - span + 1, y + row, x + inset + 1, y + row + 1, color);
			context.fill(x + w - inset - 1, y + row, x + w - inset + span - 1, y + row + 1, color);
			context.fill(x + inset - span + 1, y + h - row - 1, x + inset + 1, y + h - row, color);
			context.fill(x + w - inset - 1, y + h - row - 1, x + w - inset + span - 1, y + h - row, color);
		}
	}

	/** A crisp shadow under a panel: a few widening dark bands, darkest nearest the panel. */
	public static void shadow(DrawContext context, int x, int y, int w, int h, int radius) {
		for (int i = 3; i >= 1; i--) {
			rounded(context, x - i, y - i + 2, w + 2 * i, h + 2 * i, radius + i, (0x18 + (3 - i) * 0x10) << 24);
		}
	}

	/** {@code color} with its alpha multiplied by {@code alpha} (0 to 1). */
	public static int fade(int color, float alpha) {
		final int a = Math.round(((color >>> 24) & 0xFF) * Math.max(0, Math.min(1, alpha)));
		return (a << 24) | (color & 0xFFFFFF);
	}

	/** A colour part way from {@code from} to {@code to}, alpha included. */
	public static int mix(int from, int to, float t) {
		final float u = Math.max(0, Math.min(1, t));
		int out = 0;
		for (int shift = 0; shift < 32; shift += 8) {
			final int a = (from >>> shift) & 0xFF;
			final int b = (to >>> shift) & 0xFF;
			out |= Math.round(a + (b - a) * u) << shift;
		}
		return out;
	}

	/** A wrapped line that had more after it, with "…" at its end so it reads as cut, within {@code maxWidth}. */
	public static net.minecraft.text.OrderedText ellipsis(net.minecraft.client.font.TextRenderer textRenderer, net.minecraft.text.OrderedText line, int maxWidth) {
		final StringBuilder text = new StringBuilder();
		line.accept((index, style, codePoint) -> {
			text.appendCodePoint(codePoint);
			return true;
		});
		final String trimmed = textRenderer.trimToWidth(text.toString().stripTrailing(), maxWidth - textRenderer.getWidth("…")).stripTrailing();
		return net.minecraft.text.Text.literal(trimmed + "…").asOrderedText();
	}

	/**
	 * {@code text} wrapped to {@code maxWidth}, one line every 10 pixels from {@code y}, centred on {@code x} or starting
	 * there. Returns the y under the last line. For messages that would otherwise run past their box or the screen.
	 */
	public static int wrapped(net.minecraft.client.gui.DrawContext context, net.minecraft.client.font.TextRenderer textRenderer, net.minecraft.text.Text text, int x, int y, int maxWidth, boolean centred, int color) {
		for (final net.minecraft.text.OrderedText line : textRenderer.wrapLines(text, Math.max(20, maxWidth))) {
			context.drawTextWithShadow(textRenderer, line, centred ? x - textRenderer.getWidth(line) / 2 : x, y, color);
			y += 10;
		}
		return y;
	}
}
