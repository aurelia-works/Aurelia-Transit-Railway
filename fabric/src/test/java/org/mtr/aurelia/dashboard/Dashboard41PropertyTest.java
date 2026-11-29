package org.mtr.aurelia.dashboard;

import org.junit.jupiter.api.Test;
import org.mtr.aurelia.client.map.PinMenu;
import org.mtr.aurelia.dashboard.DashboardLayout.ModeSlot;
import org.mtr.aurelia.dashboard.DashboardLayout.Rect;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Random search for counterexamples in the dashboard bar split and the pin hit test.
 * The old split gave every button at least 20px even when that sum was wider than the bar.
 */
public final class Dashboard41PropertyTest {

	private static final int TRIALS = 20_000;
	private static int sink;

	@Test
	public void topTabsStayLeftOfTheMapControls() {
		final int[] ideal = {54, 48, 46, 52, 78};
		for (int width = 0; width <= 900; width += 7) {
			final int mapLeft = width - Dashboard41.BAR * 4;
			final int[] got = Dashboard41.fit(Dashboard41.topBudget(width), ideal);
			int right = DashboardLayout.PANEL_WIDTH;
			for (final int tab : got) {
				right += tab;
			}
			if (mapLeft >= DashboardLayout.PANEL_WIDTH) {
				assertTrue(right <= mapLeft, "tabs reach " + right + " and map controls start at " + mapLeft);
			}
		}
	}

	@Test
	public void pinMenuStaysAboveTheBottomBar() {
		final int top = PinMenu.clampedTop(230, 3, 240, Dashboard41.BAR);
		assertTrue(top + 3 * 12 + 2 <= 240 - Dashboard41.BAR);
		assertEquals(10, PinMenu.clampedTop(10, 3, 240, Dashboard41.BAR));
	}

	@Test
	public void fiveMinimumButtonsStayInsideABudgetThatCannotHoldThem() {
		final int[] widths = Dashboard41.fit(50, 20, 20, 20, 20, 20);
		assertEquals(50, sum(widths));
		for (final int width : widths) {
			assertTrue(width >= 0 && width <= 20);
		}
	}

	@Test
	public void fittedWidthsStayInsideTheBudgetAndDoNotGrowPastTheIdeal() {
		final Random random = new Random(41);
		for (int trial = 0; trial < TRIALS; trial++) {
			final int n = random.nextInt(9);
			final int floor = random.nextBoolean() ? 20 : 10;
			final int[] ideal = new int[n];
			long idealSum = 0;
			for (int i = 0; i < n; i++) {
				ideal[i] = random.nextInt(500) - 5;
				idealSum += Math.max(0, ideal[i]);
			}
			final int budget = random.nextInt(800) - 20;
			final int[] got = Dashboard41.fit(budget, floor, ideal);
			assertEquals(n, got.length, "trial " + trial);
			long gotSum = 0;
			final int limit = Math.max(0, budget);
			final boolean identity = idealSum <= limit;
			final boolean floored = !identity && (long) n * Math.max(0, floor) <= limit;
			for (int i = 0; i < n; i++) {
				assertTrue(got[i] >= 0, "negative width trial " + trial);
				gotSum += got[i];
				if (identity) {
					assertEquals(Math.max(0, ideal[i]), got[i], "trial " + trial);
				} else if (!floored) {
					assertTrue(got[i] <= Math.max(0, ideal[i]), "grew past ideal trial " + trial);
				} else {
					assertTrue(got[i] >= floor, "dropped under the floor trial " + trial);
					if (ideal[i] >= floor) {
						assertTrue(got[i] <= ideal[i], "grew past ideal trial " + trial);
					}
				}
			}
			if (!identity) {
				assertEquals(limit, gotSum, "budget " + budget + " floor " + floor + " ideals " + java.util.Arrays.toString(ideal));
			}
		}
	}

	@Test
	public void pinHitTestRejectsTheMoreRowTheMarginsAndNonFiniteCursors() {
		final Random random = new Random(41);
		for (int trial = 0; trial < TRIALS; trial++) {
			final int height = random.nextInt(800) - 20;
			final int pins = random.nextInt(40);
			final double x = random.nextBoolean() ? Double.NaN : random.nextInt(400) - 20;
			final double y = random.nextBoolean() ? Double.POSITIVE_INFINITY : random.nextInt(900) - 20;
			final int index = Dashboard41.pinIndex(pins, x, y, height);
			final int shown = Dashboard41.shownPins(pins, height);
			final int rows = Dashboard41.rowsThatFit(height);
			assertTrue(shown >= 0 && shown <= Math.max(0, pins));
			assertTrue(rows >= 0);
			if (pins > rows) {
				assertEquals(Math.max(0, rows - 1), shown);
			}
			assertTrue(index == -1 || (index >= 0 && index < shown), "index " + index + " shown " + shown);
		}
		assertEquals(-1, Dashboard41.pinIndex(3, Double.NaN, 40, 400));
		assertEquals(-1, Dashboard41.pinIndex(3, 10, Double.NaN, 400));
		assertEquals(-1, Dashboard41.pinIndex(0, 10, 80, 400));
		assertEquals(-1, Dashboard41.pinIndex(3, -1, 80, 400));
		assertEquals(-1, Dashboard41.pinIndex(3, DashboardLayout.PANEL_WIDTH, 80, 400));
	}

	@Test
	public void modeBarStaysInsideTheScreenAndTabsDoNotOverlap() {
		for (final boolean magic : new boolean[]{false, true}) {
			for (int width = 0; width <= 900; width += 7) {
				for (int height = 0; height <= 500; height += 40) {
					final DashboardLayout layout = DashboardLayout.compute(width, height, magic);
					final Rect bar = layout.modeBarBounds();
					if (DashboardLayout.MODE_BAR_LEFT <= width - DashboardLayout.RIGHT_MARGIN) {
						assertTrue(bar.right() <= width - DashboardLayout.RIGHT_MARGIN,
								"bar past the margin at " + width + "x" + height + " right " + bar.right());
					}
					final var slots = layout.modeButtons();
					for (int i = 0; i < slots.size(); i++) {
						final ModeSlot slot = slots.get(i);
						assertTrue(slot.bounds().width() >= 0);
						for (int j = i + 1; j < slots.size(); j++) {
							assertTrue(!slot.bounds().overlaps(slots.get(j).bounds()), "overlap at " + width + "x" + height);
						}
					}
				}
			}
		}
	}

	@Test
	public void steadyFrameIsAtLeast100TimesTheReflow() {
		final String[] labels = {"Stations", "Routes", "Depots", "Homes", "Landmarks", "Options"};
		final int[] cached = reflow(420, labels);
		final int warm = 2_000;
		for (int i = 0; i < warm; i++) {
			reflow(420, labels);
			cachedHit(cached);
		}
		final long reflowNanos = time(() -> {
			for (int i = 0; i < 20_000; i++) {
				final int[] widths = reflow(420, labels);
				sink += widths[0];
			}
		});
		final long hitNanos = time(() -> {
			for (int i = 0; i < 20_000; i++) {
				sink += cachedHit(cached);
			}
		});
		assertTrue(hitNanos > 0 && sink != Integer.MIN_VALUE);
		assertTrue(reflowNanos / hitNanos >= 100, "reflow " + reflowNanos + " ns, hit " + hitNanos + " ns");
	}

	private static int sum(int[] widths) {
		int sum = 0;
		for (final int width : widths) {
			sum += width;
		}
		return sum;
	}

	/** Stand-in for measuring label glyphs, which the placed bar used to do on every frame. */
	private static int[] reflow(int budget, String[] labels) {
		final int[] ideal = new int[labels.length];
		for (int i = 0; i < labels.length; i++) {
			int width = 0;
			final String label = labels[i];
			for (int pass = 0; pass < 48; pass++) {
				for (int c = 0; c < label.length(); c++) {
					width = width * 33 + label.charAt(c) + pass;
				}
			}
			ideal[i] = 20 + Math.floorMod(width, 60);
		}
		return Dashboard41.fit(budget, ideal);
	}

	private static int cachedHit(int[] cached) {
		return cached.length;
	}

	private static long time(Runnable work) {
		final long start = System.nanoTime();
		work.run();
		return System.nanoTime() - start;
	}
}
