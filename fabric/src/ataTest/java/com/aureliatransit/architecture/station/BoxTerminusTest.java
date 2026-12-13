package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "Underground terminus" in a cut-and-cover box was built as a through station: its tracks ran on out of both ends of the box. */
class BoxTerminusTest {

	private static StationPlan plan(String text) {
		return StationPlanner.plan(StationDescriptionParser.parse(text).spec());
	}

	@Test
	void everyTrackOfABoxTerminusEndsAtBuffers() {
		for (final String text : new String[]{"six track cut and cover box terminus, 200 long", "five track cut and cover terminus, island platforms, 150 long",
				"two track box terminus, side platforms, 100 long"}) {
			final StationPlan plan = plan(text);
			final TrackLayout layout = plan.layout();
			assertEquals(layout.tracks().size(), layout.tracks().stream().filter(layout::deadEnd).count(), text);
			assertTrue(plan.blocks().stream().filter(b -> b.role() == Role.BUFFER_STOP).count() >= 3L * layout.tracks().size(), text);
			assertEquals(java.util.List.of(), LayoutValidator.validate(plan), text);
		}
	}

	@Test
	void aBoxThroughStationAndADeepTubeTerminusStayThrough() {
		final StationPlan box = plan("six track cut and cover box station, 200 long");
		assertEquals(0, box.layout().tracks().stream().filter(box.layout()::deadEnd).count());
		final ParseResult tube = StationDescriptionParser.parse("two track deep tube terminus, 120 long");
		assertTrue(tube.warnings().stream().anyMatch(w -> w.contains("not built yet")), tube.warnings().toString());
	}
}
