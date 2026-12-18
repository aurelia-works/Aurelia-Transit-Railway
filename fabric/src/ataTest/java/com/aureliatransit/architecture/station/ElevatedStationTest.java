package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** "elevated" built at ground level with a "not built yet" warning (Frankford, Berlin's Stadtbahn level; 12-13). */
class ElevatedStationTest {

	@Test
	void anElevatedStationStandsOnItsDeckAndEveryPlatformIsReachedStepFree() {
		for (final String words : new String[]{"2 track elevated station, island platform", "6 track elevated station, three island platforms, 300 long",
				"4 track elevated station, side platforms, island platform",
				"six track elevated berlin station, three island platforms, 300 m long, 15 wide platforms, escalators, train shed"}) {
			final var result = StationDescriptionParser.parse(words);
			final StationSpec spec = result.spec();
			assertTrue(spec.options().elevated(), words);
			assertTrue(result.warnings().stream().noneMatch(w -> w.contains("not built yet")), words + " " + result.warnings());
			assertEquals(-spec.options().deckRise(), StationPlacement.depth(spec), words);
			final StationPlan plan = StationPlanner.plan(spec);
			assertEquals(List.of(), LayoutValidator.validate(plan), words);
			final List<StationAudit.Check> access = StationAudit.audit(plan).checks().stream().filter(c -> c.topic() == StationAudit.Topic.ACCESS).toList();
			assertTrue(!access.isEmpty(), words);
			assertTrue(access.stream().allMatch(c -> c.status() == StationAudit.Status.PASS), words + " " + access);
		}
	}

	@Test
	void anElevatedTerminusEndsEveryTrackAtBuffersOnItsDeck() {
		// "elevated terminus" warned "not built yet" and built a through station; a column stood in its stair's opening (12-13)
		for (final String words : new String[]{"2 track elevated terminus, island platform, step-free", "3 track elevated terminus, island and side platforms",
				"two track elevated terminus, island platform, 130 long"}) {
			final var result = StationDescriptionParser.parse(words);
			assertTrue(result.warnings().stream().noneMatch(w -> w.contains("not built yet") || w.contains("no station building")), words + " " + result.warnings());
			final StationPlan plan = StationPlanner.plan(result.spec());
			assertTrue(plan.layout().tracks().stream().allMatch(t -> plan.layout().deadEnd(t)), words);
			for (final TrackLayout.PlatformBand band : plan.layout().platforms()) {
				assertEquals(plan.spec().platformLength(), band.vTo() - band.vFrom(), words);
			}
			assertEquals(List.of(), LayoutValidator.validate(plan), words);
			assertTrue(StationAudit.audit(plan).buildable(), words + " " + StationAudit.audit(plan).problems());
		}
	}
}
