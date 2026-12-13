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
}
