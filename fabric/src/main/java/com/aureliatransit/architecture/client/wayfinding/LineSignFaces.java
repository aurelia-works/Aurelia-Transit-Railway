// Ported from StationSticker (github.com/rstr1nity/StationStickerMTR), MIT licence, Copyright (c) 2026 Tr1nity. See CREDITS.md.
package com.aureliatransit.architecture.client.wayfinding;

import com.aureliatransit.architecture.terminal.LineDiagramBuilder;
import com.aureliatransit.architecture.terminal.MapLine;
import com.aureliatransit.architecture.terminal.MapStop;
import com.aureliatransit.architecture.terminal.SystemMap;
import com.aureliatransit.architecture.text.PanelLayout;
import com.aureliatransit.architecture.text.Tr;
import com.aureliatransit.architecture.wayfinding.LineBadge;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * Pure layout of the four line signs: the line diagram over a platform, the network map board, the next-stations sign and the
 * next-train display. Model pixels, origin at the panel centre, x right, y up, as {@link PanelLayout}.
 *
 * <p>Ported from StationSticker (MIT licence, Copyright (c) 2026 Tr1nity, {@code stationsticker}): what each sign shows (the
 * route's stations with the ones already passed greyed and this one marked, an arrow the way trains run; the terminus and the
 * stops after this one on each side of the next-stations sign, or "no boarding" where trains terminate; the next train's line,
 * destination and minutes). Restyled to ATR's station signs: the charcoal face and white lettering of the wayfinding signs,
 * a UK line diagram's ticks and white interchange marks, and the network map drawn with the passenger terminal's map layout
 * ({@link MapLayout}), so both maps place their names the same way.
 */
public final class LineSignFaces {

	private static final int TEXT = 0xFFFFFFFF;
	private static final int DIM = 0xFF8E979F;
	private static final int PASSED = 0xFF5D646B;
	private static final int FACE = 0xFF2C2F33;
	private static final int NO_BOARDING = 0xFFE0322A;
	private static final int AMBER = 0xFFFFB327;
	private static final float PAD = 0.75F;
	/** Text never drawn smaller than this (model pixels per font unit). */
	private static final float MIN_SCALE = 0.14F;
	private static final float GLYPH = 9F;

	/** The next train a display shows, or null for none due. */
	public record NextTrain(LineBadge badge, String destination, long secondsAway, boolean terminating) {
	}

	private LineSignFaces() {
	}

	// ---- line diagram ------------------------------------------------------------------------------------------------

	/**
	 * The line diagram: the route's colour as a bar with a tick for each station, the stations already passed greyed, this one
	 * marked, an arrow past the terminus and the line and its terminus at the start. {@code reversed}: trains run to the
	 * viewer's left, so the whole diagram reads from the right (names stay upright).
	 */
	public static PanelLayout.Panel lineDiagram(LineDiagramBuilder.Diagram d, boolean reversed, float w, float h, ToIntFunction<String> measure) {
		final Canvas c = new Canvas(measure, w, h);
		if (d.isEmpty()) {
			c.text(Tr.t("linemap_no_route"), 0, 0, w - 2 * PAD, 0.3F, DIM);
			return c.panel(false);
		}
		final MapLine line = d.line();
		final int colour = line.badge().argb();
		final float left = -w / 2 + PAD;
		final float right = w / 2 - PAD;
		// the start: the line's badge over "towards" and the terminus (or "terminates here")
		final float headW = Math.min(20F, Math.max(10F, w * 0.26F));
		final float badgeH = Math.min(3.2F, h * 0.36F);
		c.badge(line.badge(), left, h / 2 - PAD - badgeH / 2, badgeH);
		if (d.terminating()) {
			c.textLeft(Tr.t("linemap_terminates"), left, -h / 2 + PAD + 1.4F, headW - 0.5F, 0.26F, NO_BOARDING);
		} else {
			c.textLeft(Tr.t("linemap_towards"), left, -h / 2 + PAD + 2.9F, headW - 0.5F, 0.2F, DIM);
			c.textLeft(d.terminus(), left, -h / 2 + PAD + 1.0F, headW - 0.5F, 0.28F, TEXT);
		}
		c.rects.add(new PanelLayout.Rect(left + headW + 0.2F, 0, 0.15F, h - 2 * PAD, DIM));
		// the strip: laid out with the terminal map's label placement, in its units scaled to the panel
		final float stripLeft = left + headW + 1.2F;
		final float arrow = 2.4F;
		final float stripRight = right - arrow;
		final float k = h / MapLayout.BAND_HEIGHT;
		if (stripRight - stripLeft < 4 || k <= 0) {
			return c.panel(reversed);
		}
		final List<MapLayout.Strip> strips = MapLayout.layout(new com.aureliatransit.architecture.terminal.SystemMap(List.of(line)), 0,
				(stripRight - stripLeft) / k, MapLayout.BAND_HEIGHT, measure);
		if (strips.isEmpty()) {
			return c.panel(reversed);
		}
		final MapLayout.Strip strip = strips.get(0);
		final float barY = -0.4F;
		final float barH = 1.0F;
		final List<MapLayout.Dot> dots = strip.dots();
		final float x0 = stripLeft + dots.get(0).x() * k;
		final float xHere = stripLeft + dots.get(Math.min(d.here(), dots.size() - 1)).x() * k;
		final float xEnd = stripLeft + dots.get(dots.size() - 1).x() * k;
		// passed part grey, the way on in the line's colour, then the arrow
		if (xHere > x0) {
			c.rects.add(new PanelLayout.Rect((x0 + xHere) / 2, barY, xHere - x0, barH, PASSED));
		}
		if (xEnd > xHere) {
			c.rects.add(new PanelLayout.Rect((xHere + xEnd) / 2, barY, xEnd - xHere, barH, colour));
		}
		if (!d.terminating()) {
			c.arrow(xEnd + 0.4F, barY, colour);
		}
		for (final MapLayout.Dot dot : dots) {
			final MapStop stop = line.stops().get(dot.index());
			final float x = stripLeft + dot.x() * k;
			final boolean passed = dot.index() < d.here();
			final int ink = passed ? PASSED : colour;
			if (stop.current()) {
				c.rects.add(new PanelLayout.Rect(x, barY, 2.4F, 2.4F, TEXT));
				c.rects.add(new PanelLayout.Rect(x, barY, 1.3F, 1.3F, colour));
			} else if (stop.transfer()) {
				// a white interchange mark with a dark middle, as on a UK line diagram
				c.rects.add(new PanelLayout.Rect(x, barY, 1.8F, 1.8F, passed ? PASSED : TEXT));
				c.rects.add(new PanelLayout.Rect(x, barY, 0.8F, 0.8F, FACE));
			} else {
				// a tick on the side the name is
				final boolean up = dot.label() == null || dot.labelAbove();
				c.rects.add(new PanelLayout.Rect(x, barY + (up ? 0.85F : -0.85F), 0.5F, 0.8F, ink));
			}
			if (dot.label() != null) {
				final float cx = stripLeft + (dot.labelLeft() + dot.labelWidth() / 2) * k;
				final float cy = dot.labelAbove() ? barY + 2.6F : barY - 2.75F;
				final int units = Math.max(1, measure.applyAsInt(dot.label()));
				c.labels.add(new PanelLayout.Label(dot.label(), cx, cy, k, stop.current() ? TEXT : passed ? PASSED : DIM_NAME, units));
			}
		}
		return c.panel(reversed);
	}

	private static final int DIM_NAME = 0xFFE6E9EC;

	// ---- network map -------------------------------------------------------------------------------------------------

	/**
	 * The network map board: a heading with the station you are at, then a band per line (badge and name over its stations,
	 * this station marked), as many as fit; the rest counted at the foot.
	 */
	public static PanelLayout.Panel networkMap(SystemMap map, String here, float w, float h, ToIntFunction<String> measure) {
		final Canvas c = new Canvas(measure, w, h);
		final float titleH = Math.min(2.6F, h * 0.2F);
		final float top = h / 2 - PAD;
		c.textLeft(Tr.t("linemap_network"), -w / 2 + PAD, top - titleH / 2, w * 0.45F, titleH / GLYPH, TEXT);
		if (!here.isEmpty()) {
			c.textRight(Tr.t("linemap_you_are_here", here), w / 2 - PAD, top - titleH / 2, w * 0.5F, titleH / GLYPH * 0.85F, DIM);
		}
		c.rects.add(new PanelLayout.Rect(0, top - titleH - 0.25F, w - 2 * PAD, 0.12F, DIM));
		final List<MapLine> lines = map.lines();
		if (lines.isEmpty()) {
			c.text(Tr.t("linemap_no_lines"), 0, -titleH / 2, w - 2 * PAD, 0.3F, DIM);
			return c.panel(false);
		}
		final float bodyTop = top - titleH - 0.6F;
		float bodyH = bodyTop - (-h / 2 + PAD);
		// a band needs at least this much to stay legible; more lines than fit are counted on a footer row, not squeezed
		final float minBand = 3.4F;
		final float footer = 1.3F;
		if (lines.size() * minBand > bodyH) {
			bodyH -= footer;
		}
		final int fit = Math.max(1, (int) Math.floor(bodyH / minBand));
		final int shown = Math.min(fit, lines.size());
		if (shown < lines.size()) {
			c.textRight(Tr.t("linemap_more_lines", lines.size() - shown), w / 2 - PAD, -h / 2 + PAD + footer / 2, w * 0.3F, 0.12F, DIM);
		}
		final float band = Math.min(bodyH / shown, 5.5F);
		final float k = band / MapLayout.BAND_HEIGHT;
		final float left = -w / 2 + PAD;
		final float vw = (w - 2 * PAD) / k;
		final List<MapLayout.Strip> strips = MapLayout.layout(new SystemMap(lines.subList(0, shown)), 0, vw, shown * MapLayout.BAND_HEIGHT, measure);
		for (final MapLayout.Strip strip : strips) {
			final MapLine line = lines.get(strip.lineIndex());
			final float bandTop = bodyTop - strip.bandTop() * k;
			final float headY = bandTop - MapLayout.HEADER_HEIGHT * k / 2 - 0.1F;
			final float badgeH = Math.max(0.9F, MapLayout.HEADER_HEIGHT * k * 0.9F);
			final float badgeRight = c.badge(line.badge(), left, headY, badgeH);
			c.textLeft(line.name(), badgeRight + 0.5F, headY, w * 0.5F, k * 0.9F, DIM);
			final float y = bodyTop - strip.stripY() * k;
			final float sl = left + strip.left() * k;
			final float sr = left + strip.right() * k;
			final int colour = line.badge().argb();
			c.rects.add(new PanelLayout.Rect((sl + sr) / 2, y, Math.max(0.2F, sr - sl), Math.max(0.3F, band * 0.12F), colour));
			for (final MapLayout.Dot dot : strip.dots()) {
				final float x = left + dot.x() * k;
				final float s = Math.max(0.5F, band * 0.2F);
				if (dot.current()) {
					c.rects.add(new PanelLayout.Rect(x, y, s * 1.5F, s * 1.5F, TEXT));
					c.rects.add(new PanelLayout.Rect(x, y, s * 0.8F, s * 0.8F, NO_BOARDING));
				} else if (dot.transfer()) {
					c.rects.add(new PanelLayout.Rect(x, y, s, s, TEXT));
					c.rects.add(new PanelLayout.Rect(x, y, s * 0.45F, s * 0.45F, FACE));
				} else {
					c.rects.add(new PanelLayout.Rect(x, y + band * 0.09F, Math.max(0.2F, s * 0.35F), s * 0.55F, colour));
				}
				if (dot.label() != null) {
					final float cx = left + (dot.labelLeft() + dot.labelWidth() / 2) * k;
					final float cy = dot.labelAbove() ? y + band * 0.2F : y - band * 0.22F;
					c.labels.add(new PanelLayout.Label(dot.label(), cx, cy, k, dot.current() ? TEXT : DIM_NAME, Math.max(1, measure.applyAsInt(dot.label()))));
				}
			}
		}
		return c.panel(false);
	}

	// ---- next-stations sign -------------------------------------------------------------------------------------------

	/**
	 * The next-stations sign over a platform: for the trains on each side, an arrow to them, the line, where they go and the
	 * stops on the way; "no boarding" where trains terminate. A null side is left blank.
	 */
	public static PanelLayout.Panel nextStations(LineDiagramBuilder.Side leftSide, LineDiagramBuilder.Side rightSide, float w, float h,
												 ToIntFunction<String> measure) {
		final Canvas c = new Canvas(measure, w, h);
		if (leftSide == null && rightSide == null) {
			c.text(Tr.t("linemap_no_route"), 0, 0, w - 2 * PAD, 0.3F, DIM);
			return c.panel(false);
		}
		c.rects.add(new PanelLayout.Rect(0, 0, 0.15F, h - 2 * PAD, DIM));
		if (leftSide != null) {
			side(c, leftSide, -w / 2 + PAD, -0.6F, false);
		}
		if (rightSide != null) {
			side(c, rightSide, 0.6F, w / 2 - PAD, true);
		}
		return c.panel(false);
	}

	private static void side(Canvas c, LineDiagramBuilder.Side side, float x0, float x1, boolean towardsRight) {
		final float top = c.h / 2 - PAD;
		final float headY = top - 1.6F;
		if (!side.boarding()) {
			c.noEntry(towardsRight ? x1 - 1.6F : x0 + 1.6F, 0);
			final float textX0 = towardsRight ? x0 : x0 + 3.6F;
			final float textX1 = towardsRight ? x1 - 3.6F : x1;
			c.text(Tr.t("linemap_no_boarding"), (textX0 + textX1) / 2, 1.1F, textX1 - textX0, 0.34F, NO_BOARDING);
			c.text(Tr.t("linemap_no_boarding_sub"), (textX0 + textX1) / 2, -1.6F, textX1 - textX0, 0.22F, NO_BOARDING);
			return;
		}
		// the arrow at the outer edge, then the badge, then where the trains go
		final float arrowX = towardsRight ? x1 - 0.2F : x0 + 0.2F;
		c.bigArrow(arrowX, headY, towardsRight, TEXT);
		final float badgeH = 2.6F;
		final float afterArrow = towardsRight ? arrowX - 3.0F : arrowX + 3.0F;
		final float badgeW = c.badgeWidth(side.badge(), badgeH);
		final float badgeLeft = towardsRight ? afterArrow - badgeW : afterArrow;
		c.badge(side.badge(), badgeLeft, headY, badgeH);
		final float nameEdge = towardsRight ? badgeLeft - 0.6F : badgeLeft + badgeW + 0.6F;
		if (towardsRight) {
			c.textRight(side.terminus(), nameEdge, headY, nameEdge - x0, 0.36F, TEXT);
		} else {
			c.textLeft(side.terminus(), nameEdge, headY, x1 - nameEdge, 0.36F, TEXT);
		}
		// the stops on the way, in columns of two rows, a white mark before an interchange
		final List<MapStop> next = side.next();
		if (next.isEmpty()) {
			return;
		}
		final float rowsTop = headY - 2.4F;
		final float rowH = 1.9F;
		final int rows = Math.max(1, Math.min(2, (int) Math.floor((rowsTop - (-c.h / 2 + PAD) + rowH / 2) / rowH)));
		final float width = x1 - x0;
		final int columns = Math.max(1, (int) (width / 11F));
		final float columnW = width / columns;
		for (int i = 0; i < next.size() && i < rows * columns; i++) {
			final MapStop stop = next.get(i);
			final float cx0 = x0 + (i / rows) * columnW;
			final float cy = rowsTop - (i % rows) * rowH;
			float textLeft = cx0;
			if (stop.transfer()) {
				c.rects.add(new PanelLayout.Rect(cx0 + 0.5F, cy, 0.9F, 0.9F, TEXT));
				c.rects.add(new PanelLayout.Rect(cx0 + 0.5F, cy, 0.4F, 0.4F, FACE));
				textLeft += 1.3F;
			}
			c.textLeft(stop.name(), textLeft, cy, columnW - (textLeft - cx0) - 1.4F, 0.2F, DIM_NAME);
		}
	}

	// ---- next-train display -------------------------------------------------------------------------------------------

	/**
	 * The next-train display: a caption, then the line badge and destination with the minutes to go, or "no boarding" for a
	 * train that terminates here; "no trains due" when none is.
	 */
	public static PanelLayout.Panel nextTrain(NextTrain train, String platform, float w, float h, ToIntFunction<String> measure) {
		final Canvas c = new Canvas(measure, w, h);
		final float top = h / 2 - PAD * 0.6F;
		final float left = -w / 2 + PAD;
		final float right = w / 2 - PAD;
		c.textLeft(Tr.t("linemap_next_train"), left, top - 0.9F, w * 0.5F, 0.17F, DIM);
		if (!platform.isEmpty()) {
			c.textRight(platform, right, top - 0.9F, w * 0.4F, 0.17F, DIM);
		}
		final float rowY = -0.9F;
		if (train == null) {
			c.textLeft(Tr.t("linemap_no_trains"), left, rowY, right - left, 0.3F, DIM);
			return c.panel(false);
		}
		final String when = train.secondsAway() <= 30 ? Tr.t("linemap_due") : Tr.t("linemap_minutes", (train.secondsAway() + 30) / 60);
		final float whenW = c.textRight(when, right, rowY, w * 0.3F, 0.36F, AMBER);
		if (train.terminating()) {
			c.noEntry(left + 1.4F, rowY);
			c.textLeft(Tr.t("linemap_no_boarding") + "  " + Tr.t("linemap_no_boarding_sub"), left + 3.2F, rowY, right - whenW - left - 4.2F, 0.3F, NO_BOARDING);
			return c.panel(false);
		}
		final float badgeRight = c.badge(train.badge(), left, rowY, 2.8F);
		c.textLeft(train.destination(), badgeRight + 0.8F, rowY, right - whenW - badgeRight - 1.8F, 0.36F, TEXT);
		return c.panel(false);
	}

	// ---- drawing helpers ----------------------------------------------------------------------------------------------

	static int contrast(int rgb) {
		final float luminance = (0.2126F * ((rgb >> 16) & 0xFF) + 0.7152F * ((rgb >> 8) & 0xFF) + 0.0722F * (rgb & 0xFF)) / 255F;
		return luminance > 0.6F ? 0xFF111111 : 0xFFFFFFFF;
	}

	private static final class Canvas {
		final ToIntFunction<String> measure;
		final float w;
		final float h;
		final List<PanelLayout.Rect> rects = new ArrayList<>();
		final List<PanelLayout.Label> labels = new ArrayList<>();

		Canvas(ToIntFunction<String> measure, float w, float h) {
			this.measure = measure;
			this.w = w;
			this.h = h;
		}

		/** The panel; mirrored left to right with the text kept upright when {@code mirror}. */
		PanelLayout.Panel panel(boolean mirror) {
			if (!mirror) {
				return new PanelLayout.Panel(List.copyOf(rects), List.copyOf(labels));
			}
			final List<PanelLayout.Rect> r = new ArrayList<>(rects.size());
			rects.forEach(rect -> r.add(new PanelLayout.Rect(-rect.cx(), rect.cy(), rect.w(), rect.h(), rect.argb())));
			final List<PanelLayout.Label> l = new ArrayList<>(labels.size());
			labels.forEach(label -> l.add(new PanelLayout.Label(label.text(), -label.cx(), label.cy(), label.scale(), label.argb(), label.widthUnits())));
			return new PanelLayout.Panel(List.copyOf(r), List.copyOf(l));
		}

		/** Centred text, shrunk to fit {@code avail} down to the smallest legible size, then cut. */
		void text(String text, float cx, float cy, float avail, float maxScale, int argb) {
			final String shown = fit(text, avail, maxScale);
			if (shown.isEmpty()) {
				return;
			}
			final int units = Math.max(1, measure.applyAsInt(shown));
			labels.add(new PanelLayout.Label(shown, cx, cy, Math.min(maxScale, avail / units), argb, units));
		}

		/** Text from {@code left}; returns its width. */
		float textLeft(String text, float left, float cy, float avail, float maxScale, int argb) {
			final String shown = fit(text, avail, maxScale);
			if (shown.isEmpty()) {
				return 0;
			}
			final int units = Math.max(1, measure.applyAsInt(shown));
			final float scale = Math.min(maxScale, avail / units);
			labels.add(new PanelLayout.Label(shown, left + units * scale / 2, cy, scale, argb, units));
			return units * scale;
		}

		/** Text ending at {@code right}; returns its width. */
		float textRight(String text, float right, float cy, float avail, float maxScale, int argb) {
			final String shown = fit(text, avail, maxScale);
			if (shown.isEmpty()) {
				return 0;
			}
			final int units = Math.max(1, measure.applyAsInt(shown));
			final float scale = Math.min(maxScale, avail / units);
			labels.add(new PanelLayout.Label(shown, right - units * scale / 2, cy, scale, argb, units));
			return units * scale;
		}

		private String fit(String text, float avail, float maxScale) {
			if (text == null || text.isEmpty() || avail <= 0) {
				return "";
			}
			final float scale = Math.min(maxScale, MIN_SCALE);
			return EPaperLayout.fit(text, avail / scale, measure);
		}

		float badgeWidth(LineBadge badge, float height) {
			final float scale = height * 0.62F / GLYPH;
			return Math.max(height, measure.applyAsInt(badge.label()) * scale + height * 0.5F);
		}

		/** The line's badge from {@code left}, centred on {@code cy}; returns its right edge. */
		float badge(LineBadge badge, float left, float cy, float height) {
			if (badge == null) {
				return left;
			}
			final float bw = badge.isEmpty() ? height * 1.6F : badgeWidth(badge, height);
			rects.add(new PanelLayout.Rect(left + bw / 2, cy, bw, height, badge.argb()));
			if (!badge.isEmpty()) {
				final int units = Math.max(1, measure.applyAsInt(badge.label()));
				labels.add(new PanelLayout.Label(badge.label(), left + bw / 2, cy, height * 0.62F / GLYPH, contrast(badge.rgb()), units));
			}
			return left + bw;
		}

		/** A small arrow pointing right from {@code x} on a line diagram's bar. */
		void arrow(float x, float cy, int argb) {
			final float[] heights = {2.2F, 1.5F, 0.8F};
			for (int i = 0; i < heights.length; i++) {
				rects.add(new PanelLayout.Rect(x + 0.35F + i * 0.6F, cy, 0.6F, heights[i], argb));
			}
		}

		/** A heading arrow (shaft and head) with its tip at {@code tip}, pointing right or left. */
		void bigArrow(float tip, float cy, boolean right, int argb) {
			final float s = right ? -1 : 1;
			rects.add(new PanelLayout.Rect(tip + s * 1.6F, cy, 2.0F, 0.6F, argb));
			final float[] heights = {0.5F, 1.2F, 1.9F, 2.6F};
			for (int i = 0; i < heights.length; i++) {
				rects.add(new PanelLayout.Rect(tip + s * (0.2F + i * 0.4F), cy, 0.42F, heights[i], argb));
			}
		}

		/** The "no entry" mark: a red square with a white bar. */
		void noEntry(float cx, float cy) {
			rects.add(new PanelLayout.Rect(cx, cy, 2.6F, 2.6F, NO_BOARDING));
			rects.add(new PanelLayout.Rect(cx, cy, 1.8F, 0.5F, TEXT));
		}
	}
}
