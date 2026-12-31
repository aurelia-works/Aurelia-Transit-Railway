package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LinePlanner.Choice;
import org.mtr.core.data.*;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class LineOwnershipTest {
	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);
	@TempDir Path folder;
	private Simulator simulator;
	private Choice choice = Choice.NONE;
	private final Ground ground = new Ground() {
		public int top(int x, int z) { return 63; }
		public boolean wet(int x, int z) { return false; }
		public boolean built(int x, int z) { return false; }
	};

	private LinePlan.Answer look(int x, int z) {
		final Network network = Network.read(simulator, x, z);
		return LinePlanner.plan(new LinePlanner.Request(x, z, Heading.EAST, StopNames.next(network.places().stream().map(Network.Place::name).toList()), choice, network, ground, StopShape::plan, 40_000_000L));
	}

	private LineData.Changed click(int x, int z) {
		final LineData.Changed changed = LineData.apply(simulator, look(x, z).plan(), List.of(new LineStarter.Train(CAR, CAR, CAR)), -64, 320);
		choice = new Choice(changed.depot(), changed.station(), false);
		return changed;
	}

	@Test
	void undoKeepsTrackThePlayerAddedByHand() {
		simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		click(0, 0);
		final LineData.Changed line = click(220, 0);
		// the dead end past the last station
		final Position end = simulator.positionsToRail.keySet().stream().filter(p -> simulator.positionsToRail.get(p).size() == 1)
				.max(Comparator.comparingLong(Position::getX)).orElseThrow();
		final Position far = new Position(end.getX() + 60, end.getY(), end.getZ());
		final Rail mine = Rail.newRail(end, Angle.E, far, Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), 80, 80, false, false, true, false, false, TransportMode.TRAIN);
		new UpdateDataRequest(simulator).addRail(mine).update();
		assertTrue(simulator.railIdMap.containsKey(mine.getHexId()));
		LineData.restore(simulator, line.undo());
		assertTrue(simulator.railIdMap.containsKey(mine.getHexId()), "the player's own rail went with the undo");
	}

	@Test
	void stationJoinedSinceClickStays() {
		simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		final LineData.Changed first = click(0, 0);
		final LineData.Changed other = click(220, 0);
		final LineData.Changed restored = LineData.restore(simulator, first.undo());
		assertTrue(restored.refused(), "undo should refuse when a line uses the station");
		assertTrue(simulator.stationIdMap.containsKey(first.station()));
		assertEquals(2, simulator.depotIdMap.get(other.depot()).routes.get(0).getRoutePlatforms().size());
	}

	@Test
	void secondLineJoiningStationPreventsUndo() {
		simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		click(0, 0);
		final LineData.Changed middle = click(230, 0);
		click(460, 0);
		choice = new Choice(0, 0, true);
		click(230, -260);
		final LineData.Changed second = click(230, 0);
		final LineData.Changed restored = LineData.restore(simulator, middle.undo());
		assertTrue(restored.refused(), "undo should refuse when another line joined the station");
		assertTrue(simulator.stationIdMap.containsKey(middle.station()));
		assertEquals(2, simulator.depotIdMap.get(second.depot()).routes.get(0).getRoutePlatforms().size());
	}

	@Test
	void changedStationAreaStays() {
		simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		final LineData.Changed first = click(0, 0);
		final Station station = simulator.stationIdMap.get(first.station());
		station.setName("Museum");
		station.setCorners(new Position(-99, -64, -99), new Position(99, 320, 99));
		LineData.restore(simulator, first.undo());
		assertEquals("Museum", simulator.stationIdMap.get(first.station()).getName());
		assertEquals(99, simulator.stationIdMap.get(first.station()).getMaxX());
	}

	@Test
	void undoKeepsDashboardEdits() {
		simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		click(0, 0);
		click(220, 0);
		final LineData.Changed extension = click(440, 0);
		final Depot depot = simulator.depotIdMap.get(extension.depot());
		final long route = depot.routes.get(0).getId();
		final long siding = depot.savedRails.iterator().next().getId();
		depot.routes.get(0).setName("My route");
		depot.routes.get(0).setColor(12345);
		depot.setFrequency(8, 37);
		depot.savedRails.iterator().next().setMaxVehicles(7);
		LineData.restore(simulator, extension.undo());
		assertAll(
				() -> assertEquals("My route", simulator.routeIdMap.get(route).getName()),
				() -> assertEquals(12345, simulator.routeIdMap.get(route).getColor()),
				() -> assertEquals(37, simulator.depotIdMap.get(extension.depot()).getFrequency(8)),
				() -> assertEquals(7, simulator.sidingIdMap.get(siding).getMaxVehicles()),
				() -> assertEquals(2, simulator.routeIdMap.get(route).getRoutePlatforms().size()));
	}
}
