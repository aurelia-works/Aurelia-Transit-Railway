package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A deep station's street lifts go round its ticket hall's gate line, so their street doors have their own gates (12-13). */
class DeepFareLineTest {

	@Test
	void everyWayDownADeepStationPassesAFareGate() {
		// Westminster, Canary Wharf and Vijzelgracht: the street lift ran from the pavement straight to the platforms (12-13)
		int deep = 0;
		for (final StationPresets.Preset preset : StationPresets.ALL) {
			final StationSpec spec = StationDescriptionParser.parse(preset.description()).spec();
			if (!spec.options().deepStation()) {
				continue;
			}
			deep++;
			final StationAudit.Check fare = StationAudit.audit(StationPlanner.plan(spec)).checks().stream()
					.filter(check -> check.topic() == StationAudit.Topic.FARE_LINE).findFirst().orElse(null);
			assertTrue(fare != null, preset.key() + ": the fare line was not walked");
			assertEquals(StationAudit.Status.PASS, fare.status(), preset.key() + ": " + fare.message());
		}
		assertTrue(deep >= 4, "deep presets: " + deep);
	}
}
