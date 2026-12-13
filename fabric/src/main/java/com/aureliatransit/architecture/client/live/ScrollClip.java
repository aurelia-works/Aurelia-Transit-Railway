package com.aureliatransit.architecture.client.live;

/**
 * Cuts the glyphs of a scrolling line to its window. A glyph that straddles an edge of the window is drawn only up to that
 * edge, so the line never spills over the board's frame or the text beside it (Jah 12-06: the "... calling at ..." line
 * looked cut off and garbled). Near each edge the glyphs fade out over {@link #FADE} units on a smooth line; an LED line
 * steps column by column and is cut hard, as a real dot-matrix board is. Pure arithmetic, shared by the renderer and its
 * test.
 */
final class ScrollClip {

	/** Width of the fade at each end of a smoothly scrolling window, in virtual units. */
	static final float FADE = 3;
	/** Floats per piece in {@link #pieces}' output: from, to, alpha at from, alpha at to. */
	static final int STRIDE = 4;
	/** The most pieces one glyph can be cut into: the left fade, the middle and the right fade. */
	static final int MAX_PIECES = 3;

	private ScrollClip() {
	}

	/** The fade of a line: none for an LED line that steps column by column. */
	static float fade(boolean stepped) {
		return stepped ? 0 : FADE;
	}

	/**
	 * The parts of the glyph spanning {@code a..b} that lie inside the window {@code x0..x1}, each with the alpha (0 to 1)
	 * at its two ends. Alpha changes linearly inside a fade band and is 1 elsewhere, so a part never crosses a band's
	 * border: a quad with its alpha at the corners then fades exactly as {@link #alpha} says.
	 *
	 * @param out at least {@link #STRIDE} * {@link #MAX_PIECES} floats
	 * @return the number of parts written (0 when the glyph is outside the window)
	 */
	static int pieces(float a, float b, float x0, float x1, float fade, float[] out) {
		final float from = Math.max(a, x0);
		final float to = Math.min(b, x1);
		if (to <= from) {
			return 0;
		}
		final float f = Math.max(0, Math.min(fade, (x1 - x0) / 2));
		int count = 0;
		count = piece(from, to, x0, x0 + f, x0, x1, f, out, count);
		count = piece(from, to, x0 + f, x1 - f, x0, x1, f, out, count);
		count = piece(from, to, x1 - f, x1, x0, x1, f, out, count);
		return count;
	}

	/**
	 * How visible a whole glyph from {@code a} to {@code b} is when it cannot be cut: 0 unless it lies wholly inside the
	 * window, else the lower of its two ends' {@link #alpha}.
	 */
	static float wholeGlyphAlpha(float a, float b, float x0, float x1, float fade) {
		if (a < x0 || b > x1 || b <= a) {
			return 0;
		}
		return Math.min(alpha(a, x0, x1, fade), alpha(b, x0, x1, fade));
	}

	/** How visible a point at {@code x} is: 0 outside the window, rising to 1 over {@code fade} units inside each edge. */
	static float alpha(float x, float x0, float x1, float fade) {
		if (x < x0 || x > x1) {
			return 0;
		}
		final float f = Math.max(0, Math.min(fade, (x1 - x0) / 2));
		if (f <= 0) {
			return 1;
		}
		return Math.min(1, Math.min(x - x0, x1 - x) / f);
	}

	private static int piece(float from, float to, float bandFrom, float bandTo, float x0, float x1, float fade, float[] out, int count) {
		final float a = Math.max(from, bandFrom);
		final float b = Math.min(to, bandTo);
		if (b <= a) {
			return count;
		}
		final int o = count * STRIDE;
		out[o] = a;
		out[o + 1] = b;
		out[o + 2] = alpha(a, x0, x1, fade);
		out[o + 3] = alpha(b, x0, x1, fade);
		return count + 1;
	}
}
