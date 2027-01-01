package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import org.junit.jupiter.api.Test;
import org.mtr.aurelia.linebuilder.LinePlanner.Choice;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The outline and the click look for a place a piece at a time, and both end at the place the whole search finds. */
class LineSearchTest {

	private static final long LONG = 60_000_000_000L;

	/** Steep land up to x = {@code flatFrom}, flat land from there. */
	private static LinePlanner.Request request(int flatFrom, long nanos) {
		final Ground land = new Ground() {
			@Override
			public int top(int x, int z) {
				return x >= flatFrom ? 64 : 64 + Math.floorMod(x * 7 + z * 13, 40);
			}

			@Override
			public boolean wet(int x, int z) {
				return false;
			}

			@Override
			public boolean built(int x, int z) {
				return false;
			}
		};
		return new LinePlanner.Request(0, 0, Heading.EAST, "Stop", Choice.NONE, Network.EMPTY, land, StopShape::plan, nanos);
	}

	@Test
	void aSearchInPiecesEndsWhereTheWholeSearchDoes() {
		final LinePlan whole = LinePlanner.plan(request(30, LONG)).plan();
		assertNotNull(whole, "there is flat land close by");

		final LinePlanner search = LinePlanner.start(request(30, LONG));
		int steps = 1;
		LinePlan.Answer answer = search.step(0);
		assertNull(answer, "the click's own place is too steep, so the first piece cannot know yet");
		while (answer == null) {
			answer = search.step(0);
			steps++;
		}
		assertTrue(steps > 8, "one place at a time, took " + steps);
		assertEquals(whole.stop().frame(), answer.plan().stop().frame());
		assertEquals(whole.moved(), answer.plan().moved());
		assertEquals(answer, search.step(0), "an answer stays");
	}

	@Test
	void landWithNoPlaceIsRefusedForTheSameReason() {
		final LinePlan.Answer whole = LinePlanner.plan(request(100_000, LONG));
		assertNull(whole.plan());
		final LinePlanner search = LinePlanner.start(request(100_000, LONG));
		LinePlan.Answer answer = null;
		for (int steps = 0; answer == null; steps++) {
			assertTrue(steps < 200, "the search does not end");
			answer = search.step(0);
		}
		assertNull(answer.plan());
		assertEquals(whole.refusal(), answer.refusal());
	}

	@Test
	void theTimeForAllPiecesTogetherIsLimited() {
		final LinePlanner search = LinePlanner.start(request(100_000, 1));
		assertNull(search.step(0));
		final LinePlan.Answer answer = search.step(0);
		assertNotNull(answer, "the time was up after the first piece");
		assertEquals(LinePlan.Reason.HILLY, answer.refusal().reason());
	}
}
