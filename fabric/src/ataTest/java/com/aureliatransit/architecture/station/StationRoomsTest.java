package com.aureliatransit.architecture.station;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A side building has no room a passenger cannot walk into (12-21: in Surbiton, Coventry and every generated city station the
 * wings or the floors over the hall were walled off, with windows, lights and benches inside).
 */
class StationRoomsTest {

	private static final String SIZE = ", two island platforms, 160 long, 12 wide platforms, city station building with footbridge, named Ashford Vale";

	@ParameterizedTest
	@ValueSource(strings = {"four track station" + SIZE, "four track surbiton station" + SIZE, "four track coventry station" + SIZE,
			"four track amsterdam station" + SIZE, "two track amsterdam station, side platforms, 160 long, city station building with footbridge"})
	void everyFloorOfTheBuildingIsReached(String words) {
		final StationPlan plan = StationPlanner.plan(StationDescriptionParser.parse(words).spec());
		final Map<StationPlanner.Cell, PlannedBlock> cells = new HashMap<>();
		plan.blocks().forEach(block -> cells.put(new StationPlanner.Cell(block.u(), block.y(), block.v()), block));
		final int street = plan.blocks().stream().filter(b -> b.role() == Role.WALL && b.y() == 2).mapToInt(PlannedBlock::u).min().orElseThrow();
		final int back = plan.layout().buildingWidth() - 1;
		// walk in from the street, a step up or down at a time
		final Set<StationPlanner.Cell> reached = new HashSet<>();
		final Deque<StationPlanner.Cell> queue = new ArrayDeque<>();
		final Box foot = plan.footprint();
		for (int v = foot.vMin() - 1; v <= foot.vMax() + 1; v++) {
			queue.add(new StationPlanner.Cell(foot.uMin() - 1, 0, v));
		}
		reached.addAll(queue);
		while (!queue.isEmpty()) {
			final StationPlanner.Cell at = queue.poll();
			for (final LocalDir dir : LocalDir.values()) {
				for (int step = 1; step >= -1; step--) {
					final StationPlanner.Cell next = new StationPlanner.Cell(at.u() + ConcourseFit.du(dir), at.y() + step, at.v() + ConcourseFit.dv(dir));
					if (next.u() >= foot.uMin() - 1 && next.u() <= foot.uMax() + 1 && next.v() >= foot.vMin() - 1 && next.v() <= foot.vMax() + 1
							&& stands(cells, next) && reached.add(next)) {
						queue.add(next);
					}
				}
			}
		}
		assertTrue(reached.stream().anyMatch(c -> c.y() == StationGeometry.UPPER_WALK_Y), "the walk never got upstairs: " + words);
		final Set<StationPlanner.Cell> shut = new HashSet<>();
		plan.blocks().stream().filter(b -> b.role().flatFloor() && b.u() > street && b.u() < back)
				.map(b -> new StationPlanner.Cell(b.u(), b.y() + 1, b.v())).filter(c -> stands(cells, c) && !reached.contains(c)).forEach(shut::add);
		// a cell or two behind a lift or a counter is no room
		assertTrue(largestGroup(shut) <= 5, "a room nobody can walk into, " + shut.size() + " shut cells: " + words);
	}

	/** 12-22: the viaduct's piers stood on the stairs that come up from a second line crossing under it, on Berlin's too. */
	@ParameterizedTest
	@ValueSource(strings = {"2 track gothic brick elevated station, island platform, 200 long, lower level of 3 tracks",
			"4 track modern elevated station, two side platforms and an island, 160 long, lower level of 4 tracks"})
	void noPierStandsOnTheStairsFromALowerLevel(String words) {
		final StationSpec spec = StationDescriptionParser.parse(words).spec();
		final StationPlan plan = StationPlanner.plan(spec);
		final Map<StationPlanner.Cell, PlannedBlock> cells = new HashMap<>();
		plan.blocks().forEach(block -> cells.put(new StationPlanner.Cell(block.u(), block.y(), block.v()), block));
		final Box box = SubSurface.of(spec).footprint();
		final int street = -spec.options().deckRise() - 1;
		int steps = 0;
		for (final PlannedBlock step : plan.blocks()) {
			if (step.role() == Role.STAIR && step.y() <= street && box.contains(step.u(), step.y(), step.v())) {
				steps++;
				for (int y = step.y() + 1; y <= step.y() + 3; y++) {
					final PlannedBlock over = cells.get(new StationPlanner.Cell(step.u(), y, step.v()));
					assertTrue(over == null || over.role() != Role.WALL, "a pier on the stairs at " + step + ": " + words);
				}
			}
		}
		assertTrue(steps > 0, "no stairs from the lower level: " + words);
	}

	private static int largestGroup(Set<StationPlanner.Cell> from) {
		final Set<StationPlanner.Cell> left = new HashSet<>(from);
		int largest = 0;
		while (!left.isEmpty()) {
			final Deque<StationPlanner.Cell> queue = new ArrayDeque<>(Set.of(left.iterator().next()));
			left.removeAll(queue);
			int size = 0;
			while (!queue.isEmpty()) {
				final StationPlanner.Cell at = queue.poll();
				size++;
				for (final LocalDir dir : LocalDir.values()) {
					final StationPlanner.Cell next = new StationPlanner.Cell(at.u() + ConcourseFit.du(dir), at.y(), at.v() + ConcourseFit.dv(dir));
					if (left.remove(next)) {
						queue.add(next);
					}
				}
			}
			largest = Math.max(largest, size);
		}
		return largest;
	}

	private static boolean stands(Map<StationPlanner.Cell, PlannedBlock> cells, StationPlanner.Cell at) {
		if (!open(cells.get(at)) || !open(cells.get(new StationPlanner.Cell(at.u(), at.y() + 1, at.v())))) {
			return false;
		}
		final PlannedBlock floor = cells.get(new StationPlanner.Cell(at.u(), at.y() - 1, at.v()));
		return floor == null ? at.y() == 0 : !open(floor) && floor.role() != Role.RAILING && floor.role() != Role.BARRIER;
	}

	private static boolean open(PlannedBlock block) {
		return block == null || block.role().passable() || block.role() == Role.LIFT || block.role() == Role.ESCALATOR;
	}
}
