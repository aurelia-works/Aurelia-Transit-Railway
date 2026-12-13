package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Whoever steps out of a lift stands on a planned floor. Westminster's street-level lift door opened onto cells the plan left
 * to the terrain, so on a slope or over water it opened onto a drop.
 */
class LiftLandingTest {

	@Test
	void everyPresetLiftOpensOntoAFloor() {
		final List<String> missing = new ArrayList<>();
		for (final StationPresets.Preset preset : StationPresets.ALL) {
			final StationPlan plan = StationPlanner.plan(StationDescriptionParser.parse(preset.description()).spec());
			final Map<StationPlanner.Cell, PlannedBlock> cells = new HashMap<>();
			for (final PlannedBlock block : plan.blocks()) {
				cells.put(new StationPlanner.Cell(block.u(), block.y(), block.v()), block);
			}
			for (final PlannedBlock door : plan.blocks()) {
				if (!door.blockId().equals(StylePalette.MTR_LIFT_DOOR) || !door.state().contains("half=lower")) {
					continue;
				}
				final int du = door.front() == LocalDir.PLUS_U ? 1 : door.front() == LocalDir.MINUS_U ? -1 : 0;
				final int dv = door.front() == LocalDir.PLUS_V ? 1 : door.front() == LocalDir.MINUS_V ? -1 : 0;
				final StationPlanner.Cell under = new StationPlanner.Cell(door.u() - du, door.y() - 1, door.v() - dv);
				if (!cells.containsKey(under)) {
					missing.add(preset.key() + " " + under);
				}
			}
		}
		assertEquals(List.of(), missing);
	}
}
