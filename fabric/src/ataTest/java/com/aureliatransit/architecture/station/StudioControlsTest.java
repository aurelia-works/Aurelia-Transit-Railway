package com.aureliatransit.architecture.station;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * What a player switches in Station Studio changes the station, and its gates let people out as well as in (12-22: the rebuilt
 * ground stations ignored nine of the controls, and every exit gate faced the way of an entrance, which MTR never opens).
 */
class StudioControlsTest {

	private static final StationSpec GROUND = StationDescriptionParser.parse("four track modern station, two island platforms, 96 long, glass canopy, station building with footbridge, escalators, named Riverside").spec();

	@Test
	void everyControlChangesAGroundStation() {
		final Map<String, UnaryOperator<StationSpec>> controls = new LinkedHashMap<>();
		controls.put("escalators", s -> s.toBuilder().escalators(false).build());
		controls.put("stairs both ways", s -> s.toBuilder().stairsBothWays(!s.stairsBothWays()).build());
		controls.put("travelators", s -> s.toBuilder().travelators(true).build());
		controls.put("mezzanine", s -> s.toBuilder().mezzanine(true).build());
		controls.put("underpass", s -> s.toBuilder().underpass(true).build());
		controls.put("fence", s -> features(s, s.features().withFence(false)));
		controls.put("square", s -> features(s, s.features().withSquare(false)));
		controls.put("door markers", s -> features(s, s.features().withDoorMarkers(false)));
		controls.put("network map", s -> features(s, s.features().withNetworkMap(false)));
		controls.put("name letters", s -> features(s, s.features().withNameLetters(false)));
		controls.put("departure boards", s -> features(s, s.features().withDepartureBoards(false)));
		final Map<StationPlanner.Cell, PlannedBlock> before = cells(GROUND);
		controls.forEach((name, change) -> assertNotEquals(before, cells(change.apply(GROUND)), name + " changes nothing"));
	}

	@Test
	void gatesOpenBothWays() {
		for (final String words : List.of("two track terminus, 120 long, station building", "four track elevated station, two island platforms, 160 long")) {
			gates(StationDescriptionParser.parse(words).spec());
		}
		// the trains lie on the far side of a ground station's gates
		assertEquals(Set.of(LocalDir.PLUS_U), gates(GROUND));
	}

	/** A barrier opens only for those who walk the way it faces, so ways in and ways out face opposite ways; gives those of the ways in. */
	private static Set<LocalDir> gates(StationSpec spec) {
		final Map<LocalDir, Integer> in = new HashMap<>();
		final Map<LocalDir, Integer> out = new HashMap<>();
		for (final PlannedBlock block : StationPlanner.plan(spec).blocks()) {
			if (block.blockId().equals(StylePalette.MTR_BARRIER_ENTRANCE)) {
				in.merge(block.front(), 1, Integer::sum);
			} else if (block.blockId().equals(StylePalette.MTR_BARRIER_EXIT)) {
				out.merge(block.front(), 1, Integer::sum);
			}
		}
		assertFalse(in.isEmpty() || out.isEmpty(), "gates in and out: " + spec.name());
		in.forEach((front, n) -> assertTrue(out.containsKey(front.opposite()), "no way out against the gates that face " + front + ": " + spec.name()));
		out.forEach((front, n) -> assertTrue(in.containsKey(front.opposite()), "no way in against the gates that face " + front + ": " + spec.name()));
		return in.keySet();
	}

	private static StationSpec features(StationSpec spec, StationFeatures features) {
		return spec.toBuilder().features(features).build();
	}

	private static Map<StationPlanner.Cell, PlannedBlock> cells(StationSpec spec) {
		final Map<StationPlanner.Cell, PlannedBlock> cells = new HashMap<>();
		StationPlanner.plan(spec).blocks().forEach(block -> cells.put(new StationPlanner.Cell(block.u(), block.y(), block.v()), block));
		return cells;
	}
}
