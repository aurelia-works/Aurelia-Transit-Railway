package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.station.Heading;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LinePlan.Action;
import org.mtr.aurelia.linebuilder.LinePlan.Reason;
import org.mtr.aurelia.linebuilder.LinePlanner.Choice;
import org.mtr.core.data.Depot;
import org.mtr.core.data.Platform;
import org.mtr.core.data.Position;
import org.mtr.core.data.Rail;
import org.mtr.core.data.Siding;
import org.mtr.core.data.Station;
import org.mtr.core.data.TransportMode;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.operation.UpdateDataRequest;
import org.mtr.core.simulation.Simulator;
import org.mtr.core.tool.Angle;
import org.mtr.libraries.it.unimi.dsi.fastutil.objects.ObjectArrayList;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.IntBinaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Clicks of the line builder on made-up land, with MTR's own engine taking the lines: a line that MTR finds no way over, or
 * that an undo does not take back whole, is a railway a beginner can't mend.
 */
class LinePlannerTest {

	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);
	private static final List<LineStarter.Train> TRAINS = List.of(new LineStarter.Train(CAR, CAR, CAR));
	private static final Map<String, StopShape> SHAPES = new HashMap<>();
	private static final int GRASS = 63;

	@TempDir
	Path folder;

	private Simulator simulator;
	private Choice choice = Choice.NONE;
	private Ground ground = land((x, z) -> GRASS);

	private static Ground land(IntBinaryOperator top) {
		return land(top, (x, z) -> 0, (x, z) -> 0);
	}

	private static Ground land(IntBinaryOperator top, IntBinaryOperator wet, IntBinaryOperator built) {
		return new Ground() {
			@Override
			public int top(int x, int z) {
				return top.applyAsInt(x, z);
			}

			@Override
			public boolean wet(int x, int z) {
				return wet.applyAsInt(x, z) != 0;
			}

			@Override
			public boolean built(int x, int z) {
				return built.applyAsInt(x, z) != 0;
			}
		};
	}

	private Simulator simulator() {
		if (simulator == null) {
			simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		}
		return simulator;
	}

	private LinePlan.Answer look(int x, int z) {
		final Network network = Network.read(simulator(), x, z);
		return LinePlanner.plan(new LinePlanner.Request(x, z, Heading.EAST, StopNames.next(network.places().stream().map(Network.Place::name).toList()), choice, network, ground,
				(size, name) -> SHAPES.computeIfAbsent(size + name, key -> StopShape.plan(size, name)), 5_000_000_000L));
	}

	private LineData.Changed click(int x, int z) {
		final LinePlan.Answer answer = look(x, z);
		assertNotNull(answer.plan(), () -> "refused: " + answer.refusal());
		return build(answer.plan());
	}

	private LineData.Changed build(LinePlan plan) {
		final LineData.Changed changed = LineData.apply(simulator(), plan, TRAINS, -64, 320);
		choice = new Choice(changed.depot(), changed.station(), false);
		if (LineData.runsTrains(plan.action())) {
			assertTrue(changed.depot() != 0, "no line was made");
			assertWay(changed);
		}
		return changed;
	}

	/** MTR finds the way from stop to stop and out of the siding. */
	private void assertWay(LineData.Changed changed) {
		final Depot depot = simulator.depotIdMap.get(changed.depot());
		for (int i = 0; i < 2000 && depot.getLastGeneratedMillis() == changed.before(); i++) {
			// not the whole simulation: its tick asks the game client whether it is paused
			simulator.pathFindingBudget.startTick();
			depot.tick();
			depot.savedRails.forEach(Siding::tick);
		}
		assertEquals(Depot.GeneratedStatus.SUCCESSFUL, depot.getLastGeneratedStatus(), "MTR found no way over the line");
	}

	private List<String> stops(long depot, int route) {
		return simulator.depotIdMap.get(depot).routes.get(route).getRoutePlatforms().stream().map(stop -> stop.platform.area.getName()).toList();
	}

	private static List<String> reversed(List<String> stops) {
		final List<String> reversed = new ArrayList<>(stops);
		Collections.reverse(reversed);
		return reversed;
	}

	/** All of MTR's data that a line is made of. */
	private String everything() {
		final TreeSet<String> all = new TreeSet<>();
		simulator.rails.forEach(rail -> all.add("rail " + rail.getHexId() + rail.getSignalColors()));
		simulator.stations.forEach(station -> all.add("station " + station.getName() + station.getMinX() + "," + station.getMaxX() + "," + station.getMinZ() + "," + station.getMaxZ()));
		simulator.platforms.forEach(platform -> all.add("platform " + platform.getHexId()));
		simulator.sidings.forEach(siding -> all.add("siding " + siding.getHexId() + siding.getMaxVehicles()));
		simulator.depots.forEach(depot -> all.add("depot " + depot.getHexId() + depot.getFrequency(0)));
		simulator.routes.forEach(route -> all.add("route " + route.getName() + route.getRoutePlatforms().stream().map(stop -> stop.platform.getHexId()).toList()));
		return String.join("\n", all);
	}

	@Test
	void threeClicksOnFlatLandMakeALineThatGrows() {
		assertEquals(0, click(0, 0).depot(), "one station is no line yet");
		final LineData.Changed line = click(220, 30);
		assertEquals("Line 1", line.line());
		assertEquals(1, simulator.sidings.size());
		assertEquals(2, simulator.sidings.iterator().next().getVehicleCars().size(), "a train that fits the platforms");
		final LineData.Changed longer = click(330, 260);
		assertEquals(line.depot(), longer.depot());
		assertEquals(3, longer.stops());
		final List<String> there = stops(line.depot(), 0);
		assertEquals(3, new TreeSet<>(there).size(), there::toString);
		assertEquals(reversed(there), stops(line.depot(), 1));
		assertEquals("Line 1||" + there.get(2), simulator.depotIdMap.get(line.depot()).routes.get(0).getName());
		assertEquals(2, simulator.sidings.iterator().next().getMaxVehicles(), "a longer line has more trains");
	}

	@Test
	void theLineAlsoGrowsAtItsFirstStop() {
		click(0, 0);
		final long depot = click(220, 0).depot();
		click(-220, 40);
		final List<String> there = stops(depot, 0);
		assertEquals(3, there.size());
		assertEquals(simulator.platforms.stream().map(platform -> platform.area).filter(station -> station.getMinX() < -100).findFirst().orElseThrow().getName(), there.get(0));
	}

	@Test
	void everyDirectionFromTheFirstStopWorks() {
		for (int turn = 0; turn < 16; turn++) {
			simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder.resolve("turn" + turn), false);
			choice = Choice.NONE;
			click(0, 0);
			final int x = (int) Math.round(230 * Math.cos(turn * Math.PI / 8));
			final int z = (int) Math.round(230 * Math.sin(turn * Math.PI / 8));
			final LinePlan plan = look(x, z).plan();
			final int now = turn;
			assertNotNull(plan, () -> "nothing towards " + now + "/16");
			assertTrue(Math.hypot(plan.stop().area().centerX() - x, plan.stop().area().centerZ() - z) <= 60, () -> "far off towards " + now + "/16: " + plan.moved());
			build(plan);
		}
	}

	@Test
	void hillsAreCrossedAndASlopeTooSteepIsNot() {
		ground = land((x, z) -> x > 60 && x < 160 ? GRASS + 30 : x >= 160 ? GRASS + 8 : GRASS);
		click(0, 0);
		final LinePlan through = look(260, 0).plan();
		assertEquals(Action.LINE, through.action());
		assertNull(through.moved(), "a hill between two stops is no reason to move one");
		ground = land((x, z) -> x > 60 ? GRASS + 60 : GRASS);
		final LinePlan.Answer steep = look(200, 0);
		assertEquals(Reason.TOO_STEEP, steep.plan() == null ? steep.refusal().reason() : steep.plan().moved().reason());
	}

	@Test
	void aRiverIsCrossedButNoStationStandsInIt() {
		ground = land((x, z) -> x > 100 && x < 150 ? GRASS - 8 : GRASS, (x, z) -> x > 100 && x < 150 ? 1 : 0, (x, z) -> 0);
		click(0, 0);
		final LinePlan inWater = look(125, 0).plan();
		assertEquals(Reason.WATER, inWater.moved().reason());
		assertFalse(inWater.stop().area().overlaps(new Area(104, -500, 146, 500)), "the outline stands in the water");
		final LinePlan across = look(260, 0).plan();
		assertNull(across.moved());
		build(across);
	}

	@Test
	void tooNearAndTooFarSayWhereItDoesWork() {
		click(0, 0);
		final LinePlan near = look(50, 40).plan();
		assertEquals(Reason.TOO_NEAR, near.moved().reason());
		final LinePlan far = look(900, 0).plan();
		assertEquals(Reason.TOO_FAR, far.moved().reason());
		assertTrue(far.stop().area().centerX() > 400, "as far as one step goes");
	}

	@Test
	void aTurnThatIsTooTightSaysSo() {
		click(0, 0);
		click(220, 0);
		// behind the last stop, close to the track that leads to it
		final LinePlan.Answer answer = look(200, 28);
		final LinePlan.Refusal why = answer.plan() == null ? answer.refusal() : answer.plan().moved();
		assertNotNull(why, "a stop right beside the last one can't be joined to it");
		assertTrue(why.reason() == Reason.TOO_TIGHT || why.reason() == Reason.TOO_NEAR || why.reason() == Reason.IN_THE_WAY, why::toString);
	}

	@Test
	void aHouseIsLeftStanding() {
		ground = land((x, z) -> GRASS, (x, z) -> 0, (x, z) -> x >= 210 && x < 230 && z >= -10 && z < 10 ? 1 : 0);
		click(0, 0);
		final LinePlan plan = look(220, 0).plan();
		assertEquals(Reason.BUILT, plan.moved().reason());
		assertFalse(plan.stop().area().overlaps(new Area(212, -8, 228, 8)));
	}

	@Test
	void aStationBuiltByHandIsJoinedAtItsOwnPlatforms() {
		final Station station = new Station(simulator());
		station.setName("By Hand");
		station.setCorners(new Position(200, -64, -30), new Position(300, 320, 30));
		new UpdateDataRequest(simulator).addStation(station).addRail(platform(220, 0)).addRail(platform(220, 8)).update();
		choice = new Choice(0, 0, true);
		click(0, 0);
		final LinePlan plan = look(240, 5).plan();
		assertEquals(Action.LINE, plan.action());
		assertNull(plan.stop(), "the station has platforms of its own");
		final long depot = build(plan).depot();
		assertTrue(stops(depot, 0).contains("By Hand"));
		assertEquals(4, simulator.platforms.size());
	}

	private static Rail platform(long x, long z) {
		return Rail.newPlatformRail(new Position(x, GRASS + 1, z), Angle.E, new Position(x + 48, GRASS + 1, z), Angle.W, Rail.Shape.QUADRATIC, 0, new ObjectArrayList<>(), TransportMode.TRAIN);
	}

	@Test
	void aSecondLineMeetsTheFirstWherePeopleCanChange() {
		click(0, 0);
		click(230, 0);
		final long first = click(460, 0).depot();
		final String middle = stops(first, 0).get(1);
		choice = new Choice(0, 0, true);
		click(230, -260);
		final LinePlan joining = look(230, 0).plan();
		assertEquals(Action.LINE, joining.action());
		assertEquals(middle, joining.name());
		final long second = build(joining).depot();
		assertTrue(second != first);
		assertTrue(stops(second, 0).contains(middle), "the second line stops at the same station");
		assertEquals(5 - 1, simulator.stations.size());
		assertEquals(4, simulator.stations.stream().filter(station -> station.getName().equals(middle)).findFirst().orElseThrow().savedRails.size());
		// and goes on to the other side, over or round the first line
		final LineData.Changed on = click(230, 300);
		assertEquals(second, on.depot());
		assertEquals(3, on.stops());
	}

	/** Seen in the game: open land straight across the first line was refused, with no other place offered. */
	@Test
	void theSecondLineCrossesTheFirstToEitherSide() {
		for (final int z : new int[]{-220, 220}) {
			simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder.resolve("side" + z), false);
			choice = Choice.NONE;
			click(0, 0);
			click(180, 0);
			click(450, 0);
			click(180, 0);
			final LinePlan.Answer answer = look(180, z);
			assertNotNull(answer.plan(), () -> "towards " + z + ": " + answer.refusal());
			assertTrue(Math.hypot(answer.plan().stop().area().centerX() - 180, answer.plan().stop().area().centerZ() - z) <= 60, () -> "far off towards " + z + ": " + answer.plan().moved());
			build(answer.plan());
		}
	}

	@Test
	void aClickOnTheTrackAddsAStop() {
		click(0, 0);
		final long depot = click(400, 0).depot();
		final List<String> before = stops(depot, 0);
		final LinePlan plan = look(210, 3).plan();
		assertEquals(Action.INSERT, plan.action());
		build(plan);
		final List<String> after = stops(depot, 0);
		assertEquals(List.of(before.get(0), plan.name(), before.get(1)), after);
		assertEquals(reversed(after), stops(depot, 1));
	}

	@Test
	void everyClickIsTakenBackWhole() {
		final Map<Integer, String> states = new HashMap<>();
		final Map<Integer, String> undo = new HashMap<>();
		final int[][] clicks = {{0, 0}, {400, 0}, {480, 240}, {200, 0}, {-230, 0}};
		for (int i = 0; i < clicks.length; i++) {
			simulator();
			states.put(i, everything());
			undo.put(i, click(clicks[i][0], clicks[i][1]).undo());
		}
		for (int i = clicks.length - 1; i >= 0; i--) {
			final LineData.Changed changed = LineData.restore(simulator, undo.get(i));
			assertEquals(states.get(i), everything(), "after taking back click " + (i + 1));
			if (changed.depot() != 0) {
				assertWay(changed);
			}
		}
		assertTrue(simulator.rails.isEmpty() && simulator.stations.isEmpty() && simulator.routes.isEmpty() && simulator.depots.isEmpty());
	}

	@Test
	void everyPlatformIsServedOneWay() {
		click(0, 0);
		click(230, 0);
		final long depot = click(460, 0).depot();
		final List<Long> there = simulator.depotIdMap.get(depot).routes.get(0).getRoutePlatforms().stream().map(stop -> stop.platform.getId()).toList();
		final List<Long> back = simulator.depotIdMap.get(depot).routes.get(1).getRoutePlatforms().stream().map(stop -> stop.platform.getId()).toList();
		assertEquals(there.get(2), back.get(0), "trains turn back at the last platform");
		assertFalse(there.get(1).equals(back.get(1)), "trains of both ways meet at the middle stop without waiting for one another");
		assertEquals(6, simulator.platforms.stream().map(Platform::getId).distinct().count());
	}
}
