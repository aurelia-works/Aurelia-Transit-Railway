package org.mtr.aurelia.client.ui;

import net.minecraft.util.math.RotationAxis;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.text.Text;

/**
 * The shapes every ATR screen is made of: flat faces with round corners, drawn on the screen's own pixels so an edge is as
 * smooth as the window allows, whatever the GUI scale. No outlines, no bevels, no textures. Nothing is allocated per frame.
 */
public final class AureliaChrome {

	/** In how many steps the edge of a slanting line fades out. */
	private static final int EDGE = 4;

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

	/** How many screen pixels a GUI pixel is wide. */
	public static int pixels() {
		return Math.max(1, (int) MinecraftClient.getInstance().getWindow().getScaleFactor());
	}

	/** A filled shape with round corners; the pixels its edge only half covers are half drawn. */
	public static void smooth(DrawContext context, int x, int y, int w, int h, int radius, int colour) {
		if (w <= 0 || h <= 0 || colour >>> 24 == 0) {
			return;
		}
		final int scale = pixels();
		context.getMatrices().push();
		context.getMatrices().scale(1F / scale, 1F / scale, 1);
		context.draw(() -> pixelSmooth(context, x * scale, y * scale, w * scale, h * scale, Math.min(radius * scale, Math.min(w, h) * scale / 2), colour));
		context.getMatrices().pop();
	}

	/** {@link #smooth} in screen pixels, for a caller that has scaled the matrix itself and draws many. */
	public static void pixelSmooth(DrawContext context, int x, int y, int w, int h, int radius, int colour) {
		context.fill(x, y + radius, x + w, y + h - radius, colour);
		for (int row = 0; row < radius; row++) {
			final double dy = radius - row - 0.5;
			final double inset = radius - Math.sqrt(radius * radius - dy * dy);
			final int whole = (int) Math.ceil(inset);
			final int edge = fade(colour, (float) (whole - inset));
			final int bottom = y + h - row - 1;
			context.fill(x + whole, y + row, x + w - whole, y + row + 1, colour);
			context.fill(x + whole, bottom, x + w - whole, bottom + 1, colour);
			if (whole > 0) {
				context.fill(x + whole - 1, y + row, x + whole, y + row + 1, edge);
				context.fill(x + w - whole, y + row, x + w - whole + 1, y + row + 1, edge);
				context.fill(x + whole - 1, bottom, x + whole, bottom + 1, edge);
				context.fill(x + w - whole, bottom, x + w - whole + 1, bottom + 1, edge);
			}
		}
	}

	/** A window or a floating panel: its face on a soft shadow. */
	public static void panel(DrawContext context, int x, int y, int w, int h, int colour) {
		shadow(context, x, y, w, h, AureliaPalette.RADIUS);
		smooth(context, x, y, w, h, AureliaPalette.RADIUS, colour);
	}

	/** A button's face: a step lighter than what it lies on, and another under the pointer. */
	public static void button(DrawContext context, int x, int y, int w, int h, boolean hovered, boolean active, boolean focused) {
		face(context, x, y, w, h, !active ? fade(AureliaPalette.RAISED, 0.5F) : hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED, active && focused);
	}

	/** The one main thing to do on a screen, in the accent. Its label is {@link #primaryLabel}. */
	public static void primaryButton(DrawContext context, int x, int y, int w, int h, boolean hovered, boolean active, boolean focused) {
		face(context, x, y, w, h, !active ? fade(AureliaPalette.RAISED, 0.5F) : hovered ? AureliaPalette.ACCENT_HOVER : AureliaPalette.ACCENT, active && focused);
	}

	/** A control that is switched on or chosen: tinted with the accent, so a white label still reads on it. */
	public static void accentButton(DrawContext context, int x, int y, int w, int h, boolean hovered, boolean active, boolean focused) {
		face(context, x, y, w, h, !active ? fade(AureliaPalette.RAISED, 0.5F) : hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.RAISED, active && focused);
		roundedFrame(context, x, y, w, h, AureliaPalette.RADIUS_SMALL, active ? AureliaPalette.ACCENT : AureliaPalette.TEXT_DISABLED);
	}

	private static void face(DrawContext context, int x, int y, int w, int h, int colour, boolean focused) {
		smooth(context, x, y, w, h, AureliaPalette.RADIUS_SMALL, colour);
		if (focused) {
			focusRing(context, x, y, w, h);
		}
	}

	/** The text colour on a {@link #primaryButton}. */
	public static int primaryLabel(boolean active) {
		return active ? AureliaPalette.ON_ACCENT : AureliaPalette.TEXT_DISABLED;
	}

	/** The name over a group of things. */
	public static void sectionHeader(DrawContext context, TextRenderer textRenderer, int x, int y, Text title) {
		context.drawText(AureliaFont.strong(), title, x, y, AureliaPalette.TEXT_DIM, false);
	}

	/** A small word on a face of its own, such as a clock or a count. Returns the width drawn. */
	public static int pill(DrawContext context, TextRenderer textRenderer, int x, int y, Text label, int bg, int border, int textColor) {
		final int w = textRenderer.getWidth(label) + 12;
		smooth(context, x, y, w, 13, 6, bg);
		context.drawText(textRenderer, label, x + 6, y + 3, textColor, false);
		return w;
	}

	/** One line just inside a control's edge, for the keyboard. */
	public static void focusRing(DrawContext context, int x, int y, int w, int h) {
		roundedFrame(context, x, y, w, h, AureliaPalette.RADIUS_SMALL, AureliaPalette.FOCUS);
	}

	/** What text is typed on. */
	public static void field(DrawContext context, int x, int y, int w, int h, boolean focused) {
		smooth(context, x, y, w, h, AureliaPalette.RADIUS_SMALL, AureliaPalette.FIELD);
		if (focused) {
			roundedFrame(context, x, y, w, h, AureliaPalette.RADIUS_SMALL, fade(AureliaPalette.ACCENT, 0.7F));
		}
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

	/** A box that fills with the accent when checked. */
	public static void checkbox(DrawContext context, int x, int y, int h, boolean checked, boolean hovered, boolean focused) {
		final int box = 12;
		final int left = x + 3;
		final int top = y + Math.max(0, (h - box) / 2);
		smooth(context, left, top, box, box, AureliaPalette.RADIUS_SMALL, checked ? hovered ? AureliaPalette.ACCENT_HOVER : AureliaPalette.ACCENT : hovered ? AureliaPalette.RAISED_HOVER : AureliaPalette.FIELD);
		if (checked) {
			for (int i = 0; i < 3; i++) {
				context.fill(left + 3 + i, top + 5 + i, left + 5 + i, top + 7 + i, AureliaPalette.ON_ACCENT);
			}
			for (int i = 0; i < 4; i++) {
				context.fill(left + 6 + i, top + 6 - i, left + 8 + i, top + 8 - i, AureliaPalette.ON_ACCENT);
			}
		}
		if (focused) {
			roundedFrame(context, left - 2, top - 2, box + 4, box + 4, AureliaPalette.RADIUS_SMALL, AureliaPalette.FOCUS);
		}
	}

	/** A slider whose name stands in its upper half ({@code AureliaSliderMixin}): a thin track along its foot. */
	public static void slider(DrawContext context, int x, int y, int w, int h, double value, boolean hovered, boolean focused) {
		button(context, x, y, w, h, hovered, true, focused);
		track(context, x + 5, y + h - 6, w - 10, clamp01(value), hovered || focused, true);
	}

	/** A slider's track, filled up to a round knob; 6 high, the knob included. */
	public static void track(DrawContext context, int x, int y, int w, double value, boolean hot, boolean active) {
		final int scale = pixels();
		final int knob = (hot ? 7 : 6) * scale;
		final int at = (int) Math.round((w * scale - knob) * clamp01(value));
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(1F / scale, 1F / scale, 1);
		context.draw(() -> {
			pixelSmooth(context, 0, 2 * scale, w * scale, 2 * scale, scale, AureliaPalette.CONTROL_BORDER);
			pixelSmooth(context, 0, 2 * scale, at + knob / 2, 2 * scale, Math.min(scale, (at + knob / 2) / 2), active ? AureliaPalette.ACCENT : AureliaPalette.TEXT_DISABLED);
			pixelSmooth(context, at, 3 * scale - knob / 2, knob, knob, knob / 2, active ? AureliaPalette.TEXT : AureliaPalette.TEXT_DISABLED);
		});
		context.getMatrices().pop();
	}

	/**
	 * Depot and siding slider. MTR draws the value to the right of the track, and tick marks under the dwell slider.
	 * {@code message} is the widget's existing text.
	 */
	public static void shortSlider(DrawContext context, TextRenderer textRenderer, int x, int y, int w, int h, int value, int max, int markerFrequency, int markerDisplayedRatio, boolean hovered, boolean active, boolean focused, Text message) {
		final int maxSafe = Math.max(1, max);
		final int span = Math.max(1, w - HANDLE);
		final int mid = y + h / 2;
		track(context, x, mid - 3, w, value / (double) maxSafe, hovered || focused, active);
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

	/** {@link #smooth}, under the name the older screens use. */
	public static void rounded(DrawContext context, int x, int y, int w, int h, int radius, int color) {
		smooth(context, x, y, w, h, radius, color);
	}

	/** A round-cornered outline one GUI pixel wide. */
	public static void roundedFrame(DrawContext context, int x, int y, int w, int h, int radius, int color) {
		if (w <= 0 || h <= 0) {
			return;
		}
		final int scale = pixels();
		final int width = w * scale;
		final int height = h * scale;
		final int r = Math.min(radius * scale, Math.min(width, height) / 2);
		context.getMatrices().push();
		context.getMatrices().translate(x, y, 0);
		context.getMatrices().scale(1F / scale, 1F / scale, 1);
		context.draw(() -> {
			context.fill(r, 0, width - r, scale, color);
			context.fill(r, height - scale, width - r, height, color);
			context.fill(0, r, scale, height - r, color);
			context.fill(width - scale, r, width, height - r, color);
			for (int row = 0; row < r; row++) {
				final double dy = r - row - 0.5;
				final int outer = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
				final double inside = r - scale;
				final int inner = dy < inside ? (int) Math.round(r - Math.sqrt(inside * inside - dy * dy)) : r;
				context.fill(outer, row, inner, row + 1, color);
				context.fill(width - inner, row, width - outer, row + 1, color);
				context.fill(outer, height - row - 1, inner, height - row, color);
				context.fill(width - inner, height - row - 1, width - outer, height - row, color);
			}
		});
		context.getMatrices().pop();
	}

	/** A soft shadow under a panel. */
	public static void shadow(DrawContext context, int x, int y, int w, int h, int radius) {
		for (int i = 6; i >= 1; i--) {
			smooth(context, x - i, y - i + 2, w + 2 * i, h + 2 * i, radius + i, 0x07000000);
		}
	}

	/** One line of even width through points in screen pixels (x, y, x, y...), {@code aside} pixels to the side of them, with round corners. */
	public static void stroke(DrawContext context, double[] way, double aside, int width, int colour) {
		final int points = way.length / 2;
		final double[] at = new double[way.length];
		for (int i = 0; i < points; i++) {
			double nx = 0;
			double ny = 0;
			double keep = 1;
			if (i > 0) {
				final double length = Math.max(1E-6, Math.hypot(way[i * 2] - way[i * 2 - 2], way[i * 2 + 1] - way[i * 2 - 1]));
				nx -= (way[i * 2 + 1] - way[i * 2 - 1]) / length;
				ny += (way[i * 2] - way[i * 2 - 2]) / length;
			}
			if (i < points - 1) {
				final double length = Math.max(1E-6, Math.hypot(way[i * 2 + 2] - way[i * 2], way[i * 2 + 3] - way[i * 2 + 1]));
				nx -= (way[i * 2 + 3] - way[i * 2 + 1]) / length;
				ny += (way[i * 2 + 2] - way[i * 2]) / length;
			}
			if (i > 0 && i < points - 1) {
				// the corner of a line beside another lies on the line between both directions
				keep = 2 / Math.max(0.5, nx * nx + ny * ny);
			}
			at[i * 2] = way[i * 2] + nx * aside * keep;
			at[i * 2 + 1] = way[i * 2 + 1] + ny * aside * keep;
		}
		for (int i = 0; i + 1 < points; i++) {
			final double dx = at[i * 2 + 2] - at[i * 2];
			final double dy = at[i * 2 + 3] - at[i * 2 + 1];
			final int length = (int) Math.ceil(Math.hypot(dx, dy));
			if (length == 0) {
				continue;
			}
			context.getMatrices().push();
			context.getMatrices().translate(at[i * 2], at[i * 2 + 1], 0);
			context.getMatrices().multiply(RotationAxis.POSITIVE_Z.rotation((float) Math.atan2(dy, dx)));
			if (Math.abs(dx) > 1 && Math.abs(dy) > 1) {
				// its edges fade out over one pixel: each layer is a little narrower and covers its share of what is left
				for (int layer = 0; layer < EDGE; layer++) {
					context.getMatrices().push();
					context.getMatrices().scale(1, width + 1 - 2F * (layer + 0.5F) / EDGE, 1);
					context.getMatrices().translate(0, -0.5F, 0);
					context.fill(0, 0, length, 1, fade(colour, 1F / (EDGE - layer)));
					context.getMatrices().pop();
				}
			} else {
				context.getMatrices().translate(0, -width / 2F, 0);
				context.fill(0, 0, length, width, colour);
			}
			context.getMatrices().pop();
			if (i > 0) {
				pixelSmooth(context, (int) Math.round(at[i * 2] - width / 2.0), (int) Math.round(at[i * 2 + 1] - width / 2.0), width, width, width / 2, colour);
			}
		}
	}

	/** A thin line through points in GUI pixels (x, y, x, y...), drawn to the screen pixel: the signs on buttons are made of these. */
	public static void line(DrawContext context, int colour, double... points) {
		final int pixels = pixels();
		final double[] way = new double[points.length];
		for (int i = 0; i < way.length; i++) {
			way[i] = points[i] * pixels;
		}
		context.getMatrices().push();
		context.getMatrices().scale(1F / pixels, 1F / pixels, 1);
		stroke(context, way, 0, Math.max(1, (int) Math.round(1.2 * pixels)), colour);
		context.getMatrices().pop();
	}

	/** An arrow head round a point: down when {@code down}, up when not. */
	public static void arrowDown(DrawContext context, double x, double y, boolean down, int colour) {
		final double tip = down ? 1.5 : -1.5;
		line(context, colour, x - 3, y - tip, x, y + tip, x + 3, y - tip);
	}

	/** An arrow head round a point: right when {@code right}, left when not. */
	public static void arrowRight(DrawContext context, double x, double y, boolean right, int colour) {
		final double tip = right ? 1.5 : -1.5;
		line(context, colour, x - tip, y - 3, x + tip, y, x - tip, y + 3);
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
