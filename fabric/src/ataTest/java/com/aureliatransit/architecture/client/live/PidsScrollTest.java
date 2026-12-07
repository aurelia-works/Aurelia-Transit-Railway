package com.aureliatransit.architecture.client.live;

import com.aureliatransit.architecture.live.BoardAlignment;
import com.aureliatransit.architecture.live.DisplayConfig;
import com.aureliatransit.architecture.live.DisplayKind;
import com.aureliatransit.architecture.live.DisplayStyle;
import com.aureliatransit.architecture.transit.PlatformReference;
import com.aureliatransit.architecture.transit.ServiceSnapshot;
import com.aureliatransit.architecture.transit.StationAssociation;
import com.aureliatransit.architecture.transit.StationReference;
import com.aureliatransit.architecture.transit.StationSnapshot;
import net.minecraft.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Style;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * The scrolling line of a platform display (Jah 12-06: the "... calling at ..." line was cut off and looked garbled).
 * Builds a 3-wide board with a long calling-at line and a long message and plays every scrolling line through two
 * cycles: what is drawn must stay inside the line's window, the window must not run into other text on its row, and the
 * characters' edges must be the font's exact advances, or the line jumps each time its first character changes.
 */
class PidsScrollTest {

	private static final List<String> STOPS = List.of("Watford Junction", "Milton Keynes Central", "Rugby", "Coventry", "Birmingham International",
			"Wolverhampton", "Stafford", "Crewe", "Warrington Bank Quay", "Wigan North Western", "Preston", "Lancaster", "Oxenholme Lake District",
			"Penrith North Lakes", "Carlisle", "Lockerbie", "Glasgow Central");
	private static final String MESSAGE = "Engineering works this weekend: rail replacement buses run between Rugby and Coventry, allow an extra 30 minutes";
	private static final float EPSILON = 1e-3F;

	@BeforeAll
	static void bootstrap() {
		SharedConstants.createGameVersion();
		Bootstrap.initialize();
	}

	@Test
	void ukPlatformBoardDrawsItsScrollingLinesOnlyInsideTheirWindows() {
		check(DisplayStyle.UK_DOT_MATRIX, 2);
	}

	@Test
	void dbBoardDrawsItsNoticeBandOnlyInsideItsWindow() {
		check(DisplayStyle.GERMAN_DB, 1);
	}

	private static void check(DisplayStyle style, int scrollingLines) {
		final long now = 1_700_000_000_000L;
		final BoardModel m = new BoardModel();
		final FixedMetrics metrics = new FixedMetrics();
		final DisplayConfig config = new DisplayConfig(StationAssociation.AUTO, style, 3, true, true, DisplayConfig.DEFAULT_PAGE_SECONDS, BoardAlignment.TOP,
				MESSAGE);
		BoardBuilder.build(m, metrics, new WidthCache(BoardModel.Font.values().length), DisplayKind.PIDS, config, snapshot(now), List.of(), 3, 1, 0, now);
		assertTrue(m.scrollCount >= scrollingLines, m.scrollCount + " scrolling lines on a 3-wide " + style + " board, wanted " + scrollingLines);

		final int[] span = new int[2];
		final float[] pieces = new float[ScrollClip.STRIDE * ScrollClip.MAX_PIECES];
		for (int i = 0; i < m.scrollCount; i++) {
			final float x0 = m.sx0[i];
			final float x1 = m.sx1[i];
			final float k = m.sk[i];
			assertTrue(x0 >= 0 && x1 <= m.width + EPSILON && x1 > x0, "window " + x0 + ".." + x1 + " lies on the board (width " + m.width + ")");
			assertNoTextBesideTheWindow(m, metrics, i);
			assertExactAdvances(m, metrics, i);

			// two full cycles at 60 frames a second
			final float[] at = m.sa[i];
			final float lineWidth = at[at.length - 1] * k;
			final long cycleMillis = (long) ((lineWidth + (x1 - x0)) / m.sv[i] * 1000);
			int drawnFrames = 0;
			for (long t = now; t < now + 2 * cycleMillis; t += 16) {
				final float start = m.scrollStart(i, t);
				m.scrollSpan(i, start, span);
				for (int c = span[0]; c < span[1]; c++) {
					final float left = start + at[c] * k;
					final float right = start + at[c + 1] * k;
					final int n = ScrollClip.pieces(left, right, x0, x1, ScrollClip.fade(m.sq[i]), pieces);
					for (int p = 0; p < n; p++) {
						final float from = pieces[p * ScrollClip.STRIDE];
						final float to = pieces[p * ScrollClip.STRIDE + 1];
						if (from < x0 - EPSILON || to > x1 + EPSILON) {
							fail("'" + m.ss[i].charAt(c) + "' of line " + i + " drawn at " + from + ".." + to + ", outside its window " + x0 + ".." + x1);
						}
						drawnFrames++;
					}
				}
			}
			assertTrue(drawnFrames > 0, "line " + i + " was drawn");
		}
	}

	/** Nothing else on the scrolling line's row may stand inside its window: the line would run over it. */
	private static void assertNoTextBesideTheWindow(BoardModel m, FixedMetrics metrics, int i) {
		final float top = m.sy[i];
		final float bottom = top + 8 * m.sk[i];
		for (int j = 0; j < m.textCount; j++) {
			final float textTop = m.ty[j];
			final float textBottom = textTop + 8 * m.tk[j];
			if (textBottom <= top + EPSILON || textTop >= bottom - EPSILON) {
				continue;
			}
			final float left = m.tx[j];
			final float right = left + metrics.width(m.ts[j]) * m.tk[j] * m.tsx[j];
			if (right > m.sx0[i] + EPSILON && left < m.sx1[i] - EPSILON) {
				fail("'" + FixedMetrics.string(m.ts[j]) + "' at " + left + ".." + right + " overlaps the window " + m.sx0[i] + ".." + m.sx1[i] + " of line " + i);
			}
		}
	}

	/** Each character's edge is where the font puts it, so the cut text is drawn exactly where the whole line would be. */
	private static void assertExactAdvances(BoardModel m, FixedMetrics metrics, int i) {
		final String text = m.ss[i];
		final float[] at = m.sa[i];
		for (int c = 0; c <= text.length(); c += Math.max(1, text.length() / 12)) {
			final float exact = metrics.advance(m.sf[i].ordered(text.substring(0, c)));
			assertEquals(exact, at[c], 0.01F, "edge of character " + c + " of line " + i);
		}
	}

	private static StationSnapshot snapshot(long now) {
		final StationReference station = new StationReference(1, "Kingsbridge", 0x2050A0);
		final List<PlatformReference> platforms = List.of(new PlatformReference(11, "3", 1));
		final ServiceSnapshot west = new ServiceSnapshot(1, "West Coast", "WCML", 0x00A0E2, "Glasgow Central", 11, "3", now + 60_000, now + 120_000,
				0, true, false, STOPS);
		final ServiceSnapshot next = new ServiceSnapshot(2, "West Coast", "WCML", 0x00A0E2, "Crewe", 11, "3", now + 600_000, now + 660_000, 0, true,
				false, List.of("Rugby", "Crewe"));
		return new StationSnapshot(station, platforms, List.of(west, next), now / 1000);
	}

	/**
	 * Character widths without the game's fonts: the LED font is 6 units a character (4 for a space), as its bitmaps are;
	 * the sans fonts have fractional advances, as a TrueType font does, so rounding shows up.
	 */
	private static final class FixedMetrics implements BoardBuilder.Metrics {

		@Override
		public int width(OrderedText text) {
			return (int) Math.ceil(advance(text));
		}

		@Override
		public float advance(OrderedText text) {
			final float[] sum = {0};
			text.accept((index, style, codePoint) -> {
				sum[0] += advance(codePoint, style);
				return true;
			});
			return sum[0];
		}

		@Override
		public String trim(String text, int width, Style style) {
			float sum = 0;
			for (int i = 0; i < text.length(); i++) {
				sum += advance(text.charAt(i), style);
				if (sum > width) {
					return text.substring(0, i);
				}
			}
			return text;
		}

		private static float advance(int codePoint, Style style) {
			final boolean space = codePoint == ' ';
			if (style.getFont().equals(BoardModel.Font.LED.style.getFont())) {
				return space ? 4 : 6;
			}
			if (style.getFont().equals(BoardModel.Font.SANS.style.getFont())) {
				return space ? 2.5F : 5.4F;
			}
			if (style.getFont().equals(BoardModel.Font.SANS_BOLD.style.getFont())) {
				return space ? 2.5F : 5.8F;
			}
			return space ? 4 : 6;
		}

		static String string(OrderedText text) {
			final StringBuilder out = new StringBuilder();
			text.accept((index, style, codePoint) -> {
				out.appendCodePoint(codePoint);
				return true;
			});
			return out.toString();
		}
	}
}
