package com.aureliatransit.architecture.station.studio;

import com.aureliatransit.architecture.station.Heading;
import com.aureliatransit.architecture.station.LocalFrame;
import com.aureliatransit.architecture.station.PlannedBlock;
import com.aureliatransit.architecture.station.Role;
import com.aureliatransit.architecture.station.StationDescriptionParser;
import com.aureliatransit.architecture.station.StationPlan;
import com.aureliatransit.architecture.station.StationPlanner;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Every block of a generated station holds on to the rest of it, measured on the boxes its model draws in its finished
 * state, not on the cells it fills (12-21: {@code StationAudit} passed 240 stations of which 239 had lamps, letters,
 * speakers, battens and roofs hanging in the air, because a block in the next cell counted as touching). The stations are
 * drawn at random from fixed seeds, over every style, size and roof, facing all four ways.
 */
class StationStructureTest {

	private static final String[] STYLES = {"modern", "amsterdam", "utrecht", "antwerp", "hamburg", "berlin", "munich", "frankfurt", "zurich", "london", "surbiton",
			"st pancras", "coventry", "teddington", "tokyo", "bangkok", "kuala lumpur", "paris", "milan", "mumbai"};
	private static final String[] BUILDINGS = {"no building", "small station building with footbridge", "city station building with footbridge",
			"city station building with underpass", "grand station building with footbridge", "grand station building with underpass"};
	private static final String[] ROOFS = {"flat canopies", "butterfly canopies", "gable canopies", "wave canopies", "arched hall", "glass hall", "no roof"};
	private static final int RANDOM_STATIONS = 40;

	/** A gap a pixel wide does not show; one of two does. In sixteenths of a block. */
	private static final double GAP = 1.05;
	/** Two boxes share a face when they overlap by this much both ways: a railing's panel is half a pixel thick. */
	private static final double FACE = 0.4;

	private static final BlockModels MODELS = new BlockModels((namespace, path) -> {
		try (InputStream in = StationStructureTest.class.getResourceAsStream("/assets/" + namespace + "/" + path)) {
			return in == null ? null : in.readAllBytes();
		}
	});
	private static final Map<String, List<double[]>> BOXES = new HashMap<>();

	static Stream<String> stations() {
		return IntStream.range(0, RANDOM_STATIONS).mapToObj(seed -> {
			final Random random = new Random(seed);
			// every style in turn, the rest by chance
			return (1 + random.nextInt(8)) + " track " + STYLES[seed % STYLES.length] + (random.nextInt(4) == 0 ? " terminus, " : " station, ")
					+ (random.nextBoolean() ? "side" : "island") + " platforms, " + (60 + 20 * random.nextInt(8)) + " long, "
					+ (6 + 2 * random.nextInt(5)) + " wide platforms, " + BUILDINGS[random.nextInt(BUILDINGS.length)] + ", "
					+ ROOFS[random.nextInt(ROOFS.length)] + ", seed s" + seed + (random.nextBoolean() ? ", named Ashford Vale" : "");
		});
	}

	@ParameterizedTest
	@MethodSource("stations")
	void nothingHangsInTheAir(String words) {
		final StationPlan plan = StationPlanner.plan(StationDescriptionParser.parse(words).spec());
		final LocalFrame frame = new LocalFrame(0, 0, 0, Heading.values()[Math.floorMod(words.hashCode(), 4)]);
		// light has nothing to see, and a rail node is no block
		final List<PlannedBlock> blocks = plan.blocks().stream().filter(b -> !b.blockId().equals("minecraft:light") && b.role() != Role.RAIL_NODE).toList();
		final Map<Long, PlannedBlock> at = new HashMap<>();
		final Map<Long, Integer> index = new HashMap<>();
		for (final PlannedBlock block : blocks) {
			final long cell = StudioApi.cell(frame.x(block.u(), block.v()), block.y(), frame.z(block.u(), block.v()));
			at.put(cell, block);
			index.put(cell, index.size());
		}
		final Connections.FullFace full = Connections.withMtrShapes((block, heading, side) -> MODELS.fullFace(block.blockId(), heading, block.state(), side), at, frame);
		final List<List<double[]>> boxes = blocks.stream()
				.map(b -> boxes(b.blockId(), frame.heading(b.front()), Connections.finishedState(b, at, full, frame))).toList();
		// out from everything on the ground, through every face shared
		final boolean[] held = new boolean[blocks.size()];
		final Deque<Integer> queue = new ArrayDeque<>();
		for (int i = 0; i < held.length; i++) {
			if (blocks.get(i).y() <= 0) {
				held[i] = true;
				queue.add(i);
			}
		}
		while (!queue.isEmpty()) {
			final int i = queue.poll();
			final PlannedBlock block = blocks.get(i);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dz = -1; dz <= 1; dz++) {
						final Integer next = index.get(StudioApi.cell(frame.x(block.u(), block.v()) + dx, block.y() + dy, frame.z(block.u(), block.v()) + dz));
						if (next != null && !held[next] && touching(boxes.get(i), boxes.get(next), dx * 16, dy * 16, dz * 16,
								flight(block) && flight(blocks.get(next)) ? 1 : 2)) {
							held[next] = true;
							queue.add(next);
						}
					}
				}
			}
		}
		final Map<String, String> loose = new TreeMap<>();
		for (int i = 0; i < held.length; i++) {
			if (!held[i]) {
				final PlannedBlock b = blocks.get(i);
				loose.putIfAbsent(b.role() + " " + b.blockId(), "u" + b.u() + " y" + b.y() + " v" + b.v());
			}
		}
		assertEquals(Map.of(), loose, "in the air: " + words);
	}

	/** The steps of a flight carry each other along the edge they share, as every Minecraft stair does. */
	private static boolean flight(PlannedBlock block) {
		return block.role() == Role.STAIR || block.role() == Role.ESCALATOR;
	}

	/** Whether two sets of boxes meet, sharing at least {@code faces} dimensions: 2 a face, 1 an edge. */
	private static boolean touching(List<double[]> from, List<double[]> to, int dx, int dy, int dz, int faces) {
		final int[] step = {dx, dy, dz};
		for (final double[] a : from) {
			for (final double[] b : to) {
				int wide = 0;
				boolean apart = false;
				for (int i = 0; i < 3 && !apart; i++) {
					final double overlap = Math.min(a[i + 3], b[i + 3] + step[i]) - Math.max(a[i], b[i] + step[i]);
					apart = overlap < -GAP;
					wide += overlap >= FACE ? 1 : 0;
				}
				if (!apart && wide >= faces) {
					return true;
				}
			}
		}
		return false;
	}

	/** The boxes [x0, y0, z0, x1, y1, z1] a block's model draws, in sixteenths; the whole block when its model is not here. */
	private static List<double[]> boxes(String id, Heading facing, String state) {
		return BOXES.computeIfAbsent(BlockModels.key(id, facing, state), key -> {
			final List<double[]> out = new ArrayList<>();
			for (final Object entry : Json.list(Json.object(Json.parse(MODELS.describe(id, facing, state))).get("parts"))) {
				final Map<String, Object> part = Json.object(entry);
				for (final Object element : Json.list(part.get("elements"))) {
					out.add(box(Json.object(element), (int) Json.number(part.get("x"), 0), (int) Json.number(part.get("y"), 0)));
				}
			}
			// a nudged screen is drawn half a block over ({@code FreePlacement}): left and right as a viewer in front of it sees
			final int side = state.contains("offset=left") ? 8 : state.contains("offset=right") ? -8 : 0;
			for (final double[] box : out) {
				final int axis = facing.dx() == 0 ? 0 : 2;
				final int along = facing == Heading.NORTH || facing == Heading.EAST ? side : -side;
				box[axis] += along;
				box[axis + 3] += along;
			}
			return out.isEmpty() ? List.of(new double[]{0, 0, 0, 16, 16, 16}) : out;
		});
	}

	/** The upright box round one element after its own turn and its variant's x then y turn about the block's middle. */
	private static double[] box(Map<String, Object> element, int x, int y) {
		final List<Object> from = Json.list(element.get("from"));
		final List<Object> to = Json.list(element.get("to"));
		final Map<String, Object> turn = Json.object(element.get("rot"));
		final double[] box = {99, 99, 99, -99, -99, -99};
		for (int corner = 0; corner < 8; corner++) {
			final double[] p = new double[3];
			for (int i = 0; i < 3; i++) {
				p[i] = Json.number(((corner >> i & 1) == 0 ? from : to).get(i), 0);
			}
			if (!turn.isEmpty()) {
				final List<Object> origin = Json.list(turn.get("origin"));
				final double angle = Math.toRadians(Json.number(turn.get("angle"), 0));
				final int axis = "xyz".indexOf(Json.string(turn.get("axis"), "y"));
				final int i = (axis + 1) % 3;
				final int j = (axis + 2) % 3;
				final double di = p[i] - Json.number(origin.get(i), 8);
				final double dj = p[j] - Json.number(origin.get(j), 8);
				p[i] += di * Math.cos(angle) - dj * Math.sin(angle) - di;
				p[j] += di * Math.sin(angle) + dj * Math.cos(angle) - dj;
			}
			for (int n = 0; n < Math.floorMod(x, 360) / 90; n++) {
				final double height = p[1];
				p[1] = p[2];
				p[2] = 16 - height;
			}
			for (int n = 0; n < Math.floorMod(y, 360) / 90; n++) {
				final double across = p[0];
				p[0] = 16 - p[2];
				p[2] = across;
			}
			for (int i = 0; i < 3; i++) {
				box[i] = Math.min(box[i], p[i]);
				box[i + 3] = Math.max(box[i + 3], p[i]);
			}
		}
		return box;
	}
}
