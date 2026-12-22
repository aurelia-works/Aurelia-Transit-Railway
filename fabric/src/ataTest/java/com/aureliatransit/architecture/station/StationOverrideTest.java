package com.aureliatransit.architecture.station;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * A player's saved edits after the station is planned again. Edits are kept by cell, so when a layout changes under them (as the
 * measured stations changed theirs in 1.2.1) they used to land in the middle of other rooms.
 */
class StationOverrideTest {

	private static final String GOLD = "minecraft:gold_block";

	private static StationPlan plan(String words) {
		return StationPlanner.plan(StationDescriptionParser.parse(words).spec());
	}

	/** Every fortieth wall of a plan edited, and one cell of empty air. */
	private static Map<StationPlanner.Cell, StationOverride> edits(StationPlan plan) {
		final Map<StationPlanner.Cell, StationOverride> edits = new LinkedHashMap<>();
		int n = 0;
		for (final PlannedBlock block : plan.blocks()) {
			if (block.role() == Role.WALL && n++ % 40 == 0) {
				final StationPlanner.Cell cell = new StationPlanner.Cell(block.u(), block.y(), block.v());
				edits.put(cell, new StationOverride(GOLD, block.front()).over(plan.over(cell)));
			}
		}
		final StationPlanner.Cell air = new StationPlanner.Cell(0, 60, 0);
		edits.put(air, new StationOverride(GOLD, LocalDir.PLUS_V).over(plan.over(air)));
		assertTrue(edits.size() > 5, "too few walls to edit");
		return edits;
	}

	@Test
	void editsStayInTheirCellsWhenTheStationIsRebuiltInOtherColours() {
		final StationPlan first = plan("two track amsterdam station, side platforms, 96 long, station building, named Halte");
		final Map<StationPlanner.Cell, StationOverride> edits = edits(first);
		final StationPlan again = plan("two track amsterdam station, side platforms, 96 long, station building, dark, named Elsewhere");
		assertEquals(edits, again.fitting(edits));
		final StationPlan built = again.withOverrides(again.fitting(edits));
		for (final StationPlanner.Cell cell : edits.keySet()) {
			assertTrue(built.blocks().stream().anyMatch(b -> b.u() == cell.u() && b.y() == cell.y() && b.v() == cell.v() && b.blockId().equals(GOLD)), "lost at " + cell);
		}
	}

	@Test
	void editsOfAnotherLayoutAreSetAside() {
		final Map<StationPlanner.Cell, StationOverride> edits = edits(plan("twenty-four track frankfurt terminus, twelve island platforms, 240 long, 15 wide platforms, train shed"));
		final StationPlan measured = plan("frankfurt hauptbahnhof");
		assertEquals(Map.of(), measured.fitting(edits));
		// an edit saved by 1.2.0 does not say what it was made over: it still counts on the generator's plans, never on a measured one
		final Map<StationPlanner.Cell, StationOverride> old = new LinkedHashMap<>();
		edits.forEach((cell, edit) -> old.put(cell, edit.over("")));
		assertEquals(Map.of(), measured.fitting(old));
		assertEquals(old, plan("two track station, 64 long").fitting(old));
	}
}
