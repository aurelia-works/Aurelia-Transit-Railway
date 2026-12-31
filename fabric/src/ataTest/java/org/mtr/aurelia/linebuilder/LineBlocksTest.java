package org.mtr.aurelia.linebuilder;

import com.aureliatransit.architecture.bridge.BridgeStampPlan;
import com.aureliatransit.architecture.station.CellKind;
import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.SiteProbe;
import com.aureliatransit.architecture.station.WorldOp;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mtr.aurelia.depot.LineStarter;
import org.mtr.aurelia.linebuilder.LinePlanner.Choice;
import org.mtr.core.data.VehicleCar;
import org.mtr.core.simulation.Simulator;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Trains of a line built over a river, through a hill and through a wood have ground under them and nothing in their way. */
class LineBlocksTest {

	private static final VehicleCar CAR = new VehicleCar("test_car", 20, 2, -6, 6, 0, 0);
	private static final int GRASS = 63;
	private static final int SEA = 62;

	@TempDir
	Path folder;

	/** Land whose top block depends on x alone, water up to the sea's level, and trees on every fifth column when {@code wood}. */
	private record Land(IntUnaryOperator top, boolean wood) implements SiteProbe, Ground {

		private boolean tree(int x, int z) {
			return wood && Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0;
		}

		@Override
		public CellKind kind(int x, int y, int z) {
			final int land = top.applyAsInt(x);
			return y <= land || tree(x, z) && y <= land + 6 ? CellKind.SOLID : y <= SEA ? CellKind.FLUID : CellKind.AIR;
		}

		@Override
		public boolean sturdyTop(int x, int y, int z) {
			return y <= top.applyAsInt(x);
		}

		@Override
		public String describe(int x, int y, int z) {
			return y > top.applyAsInt(x) ? "minecraft:oak_log" : "minecraft:stone";
		}

		@Override
		public int top(int x, int z) {
			return top.applyAsInt(x);
		}

		@Override
		public boolean wet(int x, int z) {
			return top.applyAsInt(x) < SEA;
		}

		@Override
		public boolean built(int x, int z) {
			return false;
		}
	}

	/** Two stops, one either side of what is at x 100 to 160, and the blocks of the track between them. */
	private LineBlocks.Result build(Land land) {
		final Simulator simulator = new Simulator("minecraft/overworld", new String[]{"minecraft/overworld"}, folder, false);
		final Network empty = Network.read(simulator, 0, 0);
		final LinePlan first = plan(land, empty, Choice.NONE, 0);
		final long station = LineData.apply(simulator, first, List.of(), -64, 320).station();
		final Network network = Network.read(simulator, 270, 0);
		final LinePlan plan = plan(land, network, new Choice(0, station, false), 270);
		assertEquals(LinePlan.Action.LINE, plan.action());
		final LineBlocks.Result result = LineBlocks.plan(plan, network, land, List.of());
		assertTrains(land, plan, result.ops());
		return result;
	}

	private static LinePlan plan(Land land, Network network, Choice choice, int x) {
		return LinePlanner.plan(new LinePlanner.Request(x, 0, Heading.EAST, "Stop " + x, choice, network, land, StopShape::plan, 1_000_000_000L)).plan();
	}

	private static void assertTrains(Land land, LinePlan plan, List<WorldOp> ops) {
		final Map<List<Integer>, WorldOp> changed = new HashMap<>();
		ops.forEach(op -> changed.put(List.of(op.x(), op.y(), op.z()), op));
		final Area stop = plan.stop().area();
		ops.forEach(op -> assertFalse(op.role() != com.aureliatransit.architecture.station.Role.RAIL_NODE && op.x() >= stop.minX() && op.x() <= stop.maxX() && op.z() >= stop.minZ() && op.z() <= stop.maxZ(), "the track's blocks reach into the station: " + op));
		for (final Track track : plan.tracks()) {
			if (track.kind() == Track.Kind.PLATFORM) {
				continue;
			}
			final Course course = new Course(List.of(track), 0, 0);
			for (double at = 4; at < course.length() - 4; at++) {
				final BridgeStampPlan.Sample sample = course.at(at);
				final int x = (int) Math.floor(sample.x());
				final int y = (int) Math.floor(sample.y() + 1E-3);
				final int z = (int) Math.floor(sample.z());
				assertTrue(solid(land, changed, x, y - 1, z), () -> "nothing under the train at " + x + " " + y + " " + z);
				for (int up = 0; up < 4; up++) {
					final int level = y + up;
					assertFalse(solid(land, changed, x, level, z), () -> "in the train's way at " + x + " " + level + " " + z);
				}
			}
		}
	}

	private static boolean solid(Land land, Map<List<Integer>, WorldOp> changed, int x, int y, int z) {
		final WorldOp op = changed.get(List.of(x, y, z));
		return op == null ? land.kind(x, y, z) == CellKind.SOLID : op.kind() != WorldOp.Kind.CLEAR && op.role() != com.aureliatransit.architecture.station.Role.RAIL_NODE;
	}

	@Test
	void flatLand() {
		final LineBlocks.Result result = build(new Land(x -> GRASS, false));
		assertEquals(0, result.bridges() + result.tunnels());
	}

	@Test
	void aRiverGetsABridge() {
		assertTrue(build(new Land(x -> x > 110 && x < 160 ? GRASS - 12 : GRASS, false)).bridges() > 0);
	}

	@Test
	void aHillGetsATunnel() {
		assertTrue(build(new Land(x -> x > 110 && x < 160 ? GRASS + 25 : GRASS, false)).tunnels() > 0);
	}

	@Test
	void aSlopeUpToHigherLand() {
		build(new Land(x -> x > 150 ? GRASS + 9 : GRASS, false));
	}

	@Test
	void aWoodIsClearedAlongTheTrack() {
		build(new Land(x -> GRASS, true));
	}
}
