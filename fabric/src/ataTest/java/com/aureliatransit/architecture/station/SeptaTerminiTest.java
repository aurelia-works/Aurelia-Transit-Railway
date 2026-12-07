package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** SEPTA's two termini (#277): their fronts, and a grand head that keeps room for its ticket office. */
class SeptaTerminiTest {

	static StationSpec spec(String words) {
		return StationDescriptionParser.parse(words).spec();
	}

	@Test
	void septaTerminiTakeTheirFrontsAndAGrandHeadKeepsItsTicketOffice() {
		// a town terminus's front on a grand head left its galleries' columns where the ticket office goes (12-07)
		for (final String[] station : new String[][]{{"brick", "69th Street"}, {"concrete", "Frankford"}}) {
			for (final int tracks : new int[]{1, 2, 3}) {
				for (final int length : new int[]{96, 200}) {
					for (final String extra : new String[]{"", ", city station building", ", grand station building"}) {
						final String words = tracks + " track " + station[0] + " terminus, " + length + " long" + extra + ", named " + station[1];
						final StationPlan plan = StationPlanner.plan(spec(words));
						assertEquals(java.util.List.of(), LayoutValidator.validate(plan), words);
						assertTrue(StationAudit.audit(plan).buildable(), words + " " + StationAudit.audit(plan).problems());
					}
				}
			}
		}
		assertEquals(Landmarks.SIXTY_NINTH_STREET, Landmarks.of(spec("three track brick terminus, 110 long, named 69th Street")));
		assertEquals(Landmarks.FRANKFORD, Landmarks.of(spec("two track concrete terminus, 130 long, named Frankford")));
	}
}
