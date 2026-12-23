package com.aureliatransit.architecture.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/** "lower level": a second line's box crossing under an elevated station (Berlin Hbf's two levels; 12-13). */
class LowerLevelTest {

	@Test
	void anElevatedStationCarriesASecondLineCrossingUnderIt() {
		for (final String words : new String[]{"six track elevated station, three island platforms, 300 m long, 15 wide platforms, train shed, lower level of eight tracks",
				"4 track elevated station, island platforms, lower level of 3 tracks", "2 track elevated station, island platform, step-free, lower level"}) {
			final StationSpec spec = StationDescriptionParser.parse(words).spec();
			final SubSurface lower = SubSurface.of(spec);
			assertNotNull(lower, words);
			final StationPlan plan = StationPlanner.plan(spec);
			assertEquals(List.of(), LayoutValidator.validate(plan), words);
			final StationAudit.Result report = StationAudit.audit(plan);
			assertTrue(report.buildable(), words + " " + report.problems());
			// both lines' corridors are reserved
			assertEquals(spec.trackCount() + lower.spec().trackCount(), plan.trackEnvelopes().size(), words);
			// the box's stairs come up to the street under the deck: their last step is level with its paving, and leads on to it under the sky or a high ceiling
			final int street = (int) StationSite.of(spec).street()[2];
			assertTrue(street < -3, words + ": the street lies well under the deck");
			final java.util.Map<StationPlanner.Cell, PlannedBlock> cells = new java.util.HashMap<>();
			plan.blocks().forEach(b -> cells.put(new StationPlanner.Cell(b.u(), b.y(), b.v()), b));
			assertTrue(plan.blocks().stream().anyMatch(b -> b.role() == Role.STAIR && b.y() == street && lower.footprint().contains(b.u(), b.y(), b.v())
					&& java.util.stream.IntStream.rangeClosed(1, 3).allMatch(y -> !cells.containsKey(new StationPlanner.Cell(b.u(), street + y, b.v())))
					&& java.util.stream.IntStream.of(-1, 1).anyMatch(on -> java.util.stream.Stream.of(new StationPlanner.Cell(b.u() + on, street, b.v()), new StationPlanner.Cell(b.u(), street, b.v() + on))
							.anyMatch(c -> cells.containsKey(c) && cells.get(c).role() != Role.STAIR && !cells.containsKey(new StationPlanner.Cell(c.u(), street + 1, c.v()))))), words);
		}
	}

	@Test
	void aGroundLevelStationCarriesALowerLevelClearOfItsFootbridge() {
		// beside a station at ground level the box crosses a quarter of the way along, its stairs past the platforms' sides
		for (final String words : new String[]{"4 track station, island platforms, 200 long, lower level", "2 track station, side platforms, 100 long, lower level of 2 tracks",
				"8 track terminus, four island platforms, 200 long, lower level"}) {
			final StationSpec spec = StationDescriptionParser.parse(words).spec();
			final SubSurface lower = SubSurface.of(spec);
			assertNotNull(lower, words);
			final StationPlan plan = StationPlanner.plan(spec);
			assertEquals(List.of(), LayoutValidator.validate(plan), words);
			final StationAudit.Result report = StationAudit.audit(plan);
			assertTrue(report.buildable(), words + " " + report.problems());
			assertEquals(spec.trackCount() + lower.spec().trackCount(), plan.trackEnvelopes().size(), words);
		}
	}

	@Test
	void theStreetOverALowerLevelsTracksIsNotTrack() {
		// the box's tracks cross deep under the hall; its envelopes once made the ground beside a short station look like rails,
		// so its platforms lost their step-free route (12-13)
		final String words = "4 track station, island platforms, 120 long, lower level";
		final List<StationAudit.Check> access = StationAudit.audit(StationPlanner.plan(StationDescriptionParser.parse(words).spec())).checks().stream()
				.filter(c -> c.topic() == StationAudit.Topic.ACCESS).toList();
		assertTrue(access.stream().allMatch(c -> c.status() == StationAudit.Status.PASS), words + " " + access);
	}
}
