package com.aureliatransit.architecture.station;

import org.mtr.libraries.it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import org.mtr.libraries.it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Measures a finished plan and compares it with what was asked for, the way a reviewer would walk the built station: boarding
 * faces and their lengths, rail nodes at the face ends, roof coverage, headroom, whether a passenger can walk from outside to
 * every platform (and how), name signs, that nothing floats, and the overall size. Runs after {@link LayoutValidator} on a
 * plan without violations; works on the blocks, never on the spec's numbers, so a planner bug shows up here.
 * <p>
 * A {@link Status#FAIL} means the plan does not deliver what was asked and must not be built; a {@link Status#WARN} is a real
 * shortcoming the player should know about (an island platform reached only by walking across a track).
 */
public final class StationAudit {

	public enum Status {
		PASS, WARN, FAIL
	}

	public enum Topic {
		TRACKS("Tracks"), FACES("Boarding edges"), RAIL_NODES("Rail nodes"), ROOF("Roof cover"), HEADROOM("Headroom"), ACCESS("Step-free access"),
		NAME_SIGNS("Name signs"), GROUNDED("Nothing floating"), FALLS("No falls"), SIZE("Size"), LIGHTING("Lighting"), FURNISHING("Furnishing"),
		RUNWAYS("Runways"), TAXIWAYS("Taxiways"), GATES("Gates"), TERMINAL("Terminal"), SKIPPED("Skipped blocks"),
		TRAIN_LENGTH("Train fit"), PLATFORM_HEIGHT("Platform height"), REAL("Real station fit"), FARE_LINE("Fare line sealed");

		private final String title;

		Topic(String title) {
			this.title = title;
		}

		/** A short human name for the topic, as the studio lists it. */
		public String title() {
			return title;
		}
	}

	/** How a passenger arriving beside the station reaches a platform. */
	public enum Access {
		/** Without crossing a track and without a full-block step (ramps). */
		STEP_FREE,
		/** Without crossing a track, but only via stairs (a warning when step-free was asked for). */
		STAIRS,
		/** Without crossing a track, but only with a one-block step up. */
		STEP,
		/** Only by walking across a track at grade. */
		AT_GRADE,
		UNREACHABLE
	}

	/**
	 * One finding. {@code fix} is a short plain-English next step for the player, empty for a pass; a check made without one gets the
	 * topic's general advice so a warning or failure never reaches the page without a next step.
	 */
	public record Check(Topic topic, Status status, String message, String fix) {

		public Check {
			if (status == Status.PASS) {
				fix = "";
			} else if (fix == null || fix.isBlank()) {
				fix = "Change the station's settings and plan again; if it stays, copy the description and report it.";
			}
		}

		public Check(Topic topic, Status status, String message) {
			this(topic, status, message, "");
		}

		/** The topic's short human name. */
		public String title() {
			return topic.title();
		}
	}

	/** One measured boarding face: the run of platform edge cells facing a track. */
	public record Face(int track, int platform, boolean leftOfTrack, int vStart, int length) {

		public int vEnd() {
			return vStart + length - 1;
		}
	}

	/**
	 * @param checks deterministic order: topic by topic as in {@link Topic}, failures and warnings in plan order
	 * @param faces  measured faces, track by track, left side first
	 * @param access per platform, index = platform number - 1
	 */
	public record Result(List<Check> checks, List<Face> faces, List<Access> access, int width, int length, int height) {

		public Result {
			checks = List.copyOf(checks);
			faces = List.copyOf(faces);
			access = List.copyOf(access);
		}

		/** False if any check failed. */
		public boolean buildable() {
			return worst() != Status.FAIL;
		}

		public Status worst() {
			Status worst = Status.PASS;
			for (final Check check : checks) {
				if (check.status().ordinal() > worst.ordinal()) {
					worst = check.status();
				}
			}
			return worst;
		}

		/** Warnings and failures, in check order. */
		public List<Check> problems() {
			final List<Check> problems = new ArrayList<>();
			for (final Check check : checks) {
				if (check.status() != Status.PASS) {
					problems.add(check);
				}
			}
			return problems;
		}

		public List<Check> checks(Topic topic) {
			final List<Check> found = new ArrayList<>();
			for (final Check check : checks) {
				if (check.topic() == topic) {
					found.add(check);
				}
			}
			return found;
		}

		public long count(Status status) {
			return checks.stream().filter(check -> check.status() == status).count();
		}
	}

	private StationAudit() {
	}

	public static Result audit(StationPlan plan) {
		return new Audit(plan).run();
	}

	/** Packs a local cell into one long (21 bits per axis, offset so negative v and y = -1 fit). */
	static long key(int u, int y, int v) {
		final long offset = 1 << 20;
		return ((u + offset) << 42) | ((y + offset) << 21) | (v + offset);
	}

	private static final class Audit {

		private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

		private final StationPlan plan;
		private final StationSpec spec;
		private final TrackLayout layout;
		/** A lower level's box ({@link SubSurface#footprint}): its platforms are checked on the box's own plan; null without one. */
		private final Box lower;
		/** First block index at each occupied cell. Overlaps are reported separately by LayoutValidator. */
		private final Long2IntOpenHashMap cells;
		private final List<Check> checks = new ArrayList<>();
		private final List<Face> faces = new ArrayList<>();
		private final List<Access> access = new ArrayList<>();
		/** Lifts as step-free links between their ground and upper landings; found by {@link #access()}. */
		private List<Flight> lifts = List.of();
		/** Set while {@link #fareLine()} walks: fare gates and check-in lanes count as shut. */
		private boolean gatesShut;

		Audit(StationPlan plan) {
			this.plan = plan;
			this.spec = plan.spec();
			this.layout = plan.layout();
			final SubSurface sub = spec.options().lowerTracks() > 0 ? SubSurface.of(spec) : null;
			this.lower = sub == null ? null : sub.footprint();
			cells = new Long2IntOpenHashMap(plan.blocks().size());
			cells.defaultReturnValue(-1);
			for (int i = 0; i < plan.blocks().size(); i++) {
				final PlannedBlock block = plan.blocks().get(i);
				cells.putIfAbsent(key(block.u(), block.y(), block.v()), i);
			}
		}

		private PlannedBlock at(int u, int y, int v) {
			final int index = cells.get(key(u, y, v));
			return index < 0 ? null : plan.blocks().get(index);
		}

		private boolean has(int u, int y, int v, Role role) {
			final PlannedBlock block = at(u, y, v);
			return block != null && block.role() == role;
		}

		private void pass(Topic topic, String message) {
			checks.add(new Check(topic, Status.PASS, message));
		}

		private void warn(Topic topic, String message, String fix) {
			checks.add(new Check(topic, Status.WARN, message, fix));
		}

		private void fail(Topic topic, String message, String fix) {
			checks.add(new Check(topic, Status.FAIL, message, fix));
		}

		Result run() {
			if (spec.isAirport()) {
				// an airport has no tracks, faces or platforms: its own checks, then the generic ones that still apply
				checks.addAll(AirportAudit.checks(plan));
				grounded();
				return size();
			}
			tracks();
			faces();
			railNodes();
			roof();
			headroom();
			flights();
			access();
			fareLine();
			nameSigns();
			grounded();
			falls();
			lighting();
			furnishing();
			skippedBlocks();
			trainFit();
			platformHeight();
			realFit();
			return size();
		}

		/** True for a block of the lower level's box. */
		private boolean inLower(PlannedBlock block) {
			return lower != null && lower.contains(block.u(), block.y(), block.v());
		}

		private void tracks() {
			final int reserved = plan.trackEnvelopes().size();
			// a deep station's sub-surface level reserves its box's corridors too
			final SubSurface sub = SubSurface.of(spec);
			final int requested = spec.trackCount() + (sub == null ? 0 : sub.spec().trackCount());
			if (reserved == requested) {
				pass(Topic.TRACKS, reserved + (reserved == 1 ? " track corridor" : " track corridors") + " reserved, as requested");
			} else {
				fail(Topic.TRACKS, reserved + " track corridors reserved; " + requested + " requested", "Change the number of tracks or the platform layout and plan again; if it stays, report the description.");
			}
		}

		private void faces() {
			drawnCells = DrawnShape.cellsOf(spec.options().shapes());
			final int before = checks.size();
			final List<Integer> through = new ArrayList<>();
			for (final TrackLayout.Track track : layout.tracks()) {
				face(track, true, track.platformLeft());
				face(track, false, track.platformRight());
				if (track.through()) {
					through.add(track.number());
				}
			}
			if (checks.size() > before) {
				return;
			}
			final StringBuilder message = new StringBuilder()
					.append(faces.size()).append(faces.size() == 1 ? " boarding face" : " boarding faces")
					.append(", each ").append(spec.listed() ? "its platform's length" : spec.platformLength() + " blocks").append(" between its rail nodes as MTR measures it, as requested");
			if (!through.isEmpty()) {
				message.append("; ").append(through.size() == 1 ? "track " : "tracks ").append(join(through))
						.append(through.size() == 1 ? " runs" : " run").append(" through without a platform");
			}
			pass(Topic.FACES, message.toString());
		}

		/** Cells inside the platforms and buildings drawn in the editor, whose edges are not the planned faces. */
		private java.util.Set<Long> drawnCells = java.util.Set.of();

		/** Measures the edge cells facing one side of a track and records the face, or fails. */
		private void face(TrackLayout.Track track, boolean left, boolean wanted) {
			final int edgeU = left ? track.u() - StationGeometry.EDGE_OFFSET : track.u() + StationGeometry.EDGE_OFFSET;
			final LocalDir toward = left ? LocalDir.PLUS_U : LocalDir.MINUS_U;
			final String side = "track " + track.number() + "'s " + (left ? "left" : "right") + " side";
			final List<int[]> runs = new ArrayList<>();
			int start = Integer.MIN_VALUE;
			for (int v = layout.vMin(); v <= layout.vMax() + 1; v++) {
				final PlannedBlock block = v <= layout.vMax() ? at(edgeU, track.level(), v) : null;
				// a platform drawn by hand (PlanFreehand) has its own edge; only the planned platforms are faces
				final boolean edge = block != null && block.role() == Role.PLATFORM_EDGE && block.front() == toward
						&& !drawnCells.contains(DrawnShape.key(edgeU, v));
				if (edge && start == Integer.MIN_VALUE) {
					start = v;
				} else if (!edge && start != Integer.MIN_VALUE) {
					runs.add(new int[]{start, v - start});
					start = Integer.MIN_VALUE;
				}
			}
			if (!wanted) {
				if (!runs.isEmpty()) {
					fail(Topic.FACES, side + " has boarding edge cells where no platform was planned", "Change the platform layout (side or island) or the platform length, then plan again.");
				}
				return;
			}
			if (runs.isEmpty()) {
				fail(Topic.FACES, side + " has no boarding face", "Give this track a platform: choose side or island platforms, or change the number of tracks.");
				return;
			}
			if (runs.size() > 1) {
				fail(Topic.FACES, side + " is broken into " + runs.size() + " pieces (first gap at v=" + (runs.get(0)[0] + runs.get(0)[1]) + ")", "Something cuts across the platform edge: make the platform longer, or switch off travelators and extra stairs, then plan again.");
				return;
			}
			final int[] run = runs.get(0);
			final TrackLayout.PlatformBand band = bandAt(edgeU);
			faces.add(new Face(track.number(), band == null ? 0 : band.number(), left, run[0], run[1]));
			final int requested = band == null ? StationGeometry.builtLength(spec.platformLength()) : band.length();
			if (run[1] != requested) {
				fail(Topic.FACES, side + " measures " + run[1] + " blocks of boarding edge; " + requested + " requested", "Make the platform longer, or ask for the length it can actually fit.");
			}
		}

		/** Each canopied platform's planned first and last canopy row. */
		private final java.util.Map<TrackLayout.PlatformBand, int[]> canopySpans = new java.util.HashMap<>();

		/** True past the stretch of this platform its canopy was planned to cover. */
		private boolean outsideCanopy(TrackLayout.PlatformBand band, int v) {
			final int[] span = canopySpans.computeIfAbsent(band, b -> PlanState.canopySpan(spec, layout, StationLayout.of(spec, layout), b));
			return v < span[0] || v > span[1];
		}

		private TrackLayout.PlatformBand bandAt(int u) {
			for (final TrackLayout.PlatformBand band : layout.platforms()) {
				if (u >= band.uMin() && u <= band.uMax()) {
					return band;
				}
			}
			return null;
		}

		private void railNodes() {
			int present = 0;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role() == Role.RAIL_NODE) {
					present++;
				}
			}
			if (!spec.railNodes()) {
				if (present == 0) {
					pass(Topic.RAIL_NODES, "No rail nodes, as requested");
				} else {
					fail(Topic.RAIL_NODES, present + " rail nodes planned although none were requested", "Turn rail nodes back on, or report the description: they should not appear unasked.");
				}
				return;
			}
			final int before = checks.size();
			for (final TrackLayout.Track track : layout.tracks()) {
				int first = 0;
				int last = layout.platformLength() - 1;
				for (final Face face : faces) {
					if (face.track() == track.number()) {
						first = face.vStart();
						last = face.vEnd();
						break;
					}
				}
				for (final int v : new int[]{first, last}) {
					if (!has(track.u(), track.level(), v, Role.RAIL_NODE)) {
						fail(Topic.RAIL_NODES, "track " + track.number() + " has no rail node at the platform end v=" + v, "Something blocks the rail node at the platform end: make the platform longer or plan again with fewer extras at its ends.");
					}
				}
			}
			if (checks.size() == before) {
				pass(Topic.RAIL_NODES, "Rail nodes at both platform ends of all " + layout.tracks().size() + (layout.tracks().size() == 1 ? " track" : " tracks"));
			}
		}

		private void roof() {
			// a roof part over an open platform's cell, or any cover over a roofed platform's cell
			final LongOpenHashSet roofed = new LongOpenHashSet();
			final LongOpenHashSet roofPart = new LongOpenHashSet();
			for (final PlannedBlock block : plan.blocks()) {
				if (block.y() > StationGeometry.WALK_Y) {
					if (block.role().covers()) {
						roofed.add(key(block.u(), 0, block.v()));
					}
					if (block.role().roofPart()) {
						roofPart.add(key(block.u(), 0, block.v()));
					}
				}
			}
			int floor = 0;
			int covered = 0;
			int openFloor = 0;
			int openCovered = 0;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role().platformFloor() && !inLower(block)) {
					final TrackLayout.PlatformBand band = bandAt(block.u());
					// the street entrance's paving is not a platform: no roof was asked for over it
					if (band == null && StationGeometry.streetEntrance(spec) && block.u() < StationGeometry.squareDepth(spec) + StationGeometry.STREET_WIDTH) {
						continue;
					}
					// paving past a platform's end (the floor beside a terminus overrun, a column's footing) is not where people wait
					if (band != null && !band.runs(block.v())) {
						continue;
					}
					final RoofType roof = band == null ? spec.roof() : StationGeometry.roof(spec, band.number());
					// past a town station's partial canopy the platform is open, as planned (PlanState#canopySpan)
					if (band != null && roof == RoofType.CANOPY && outsideCanopy(band, block.v())) {
						continue;
					}
					final long key = key(block.u(), 0, block.v());
					if (roof == RoofType.NONE) {
						openFloor++;
						if (roofPart.contains(key)) {
							openCovered++;
						}
					} else {
						floor++;
						if (roofed.contains(key)) {
							covered++;
						}
					}
				}
			}
			final String what = spec.roof() == RoofType.HALL ? "hall roof" : "canopies";
			if (openCovered > 0) {
				fail(Topic.ROOF, "A roof covers " + (openCovered * 100 / openFloor) + "% of the open platforms although none was requested", "Choose \"no roof\" or open platforms for the roof, or set each platform's roof in the platform list.");
			} else if (floor == 0) {
				pass(Topic.ROOF, "Open platforms, no roof, as requested");
			} else if (StationSite.covers(spec)) {
				pass(Topic.ROOF, "The " + what + " cover " + (covered * 100 / floor) + "% of the platforms, the part roofed at the real station");
			} else if (covered == floor) {
				pass(Topic.ROOF, "The " + what + " cover 100% of the " + (openFloor > 0 ? "roofed " : "") + "platform area"
						+ (openFloor > 0 ? "; the others are open, as requested" : ""));
			} else {
				fail(Topic.ROOF, "The " + what + " cover " + (covered * 100 / floor) + "% of the platform area; all of it requested", "Pick a roof that covers the whole platform, such as a train shed, or make the platform narrower.");
			}
		}

		/** True if a passenger can stand on top of this walking-surface cell (nothing in the cell above it). */
		private boolean standable(int u, int v) {
			return standableAt(u, StationGeometry.WALK_Y, v);
		}

		private boolean standableAt(int u, int walkY, int v) {
			final PlannedBlock block = at(u, walkY, v);
			return block == null || passes(block);
		}

		/** A passenger walks through this planned cell: an open fare gate or lane (unless {@link #gatesShut}), a rail on the ground. */
		private boolean passes(PlannedBlock block) {
			return block.role().passable() && !(gatesShut && block.role() == Role.GATE);
		}

		private void headroom() {
			int lowest = Integer.MAX_VALUE;
			int tooLow = 0;
			PlannedBlock example = null;
			final int top = plan.maxY();
			final List<Integer> levels = layout.levels();
			for (final PlannedBlock block : plan.blocks()) {
				final Role role = block.role();
				if (!levels.contains(block.y()) && block.y() != StationGeometry.UPPER_FLOOR_Y
						|| !(role.flatFloor() || role == Role.RAMP_LOWER || role == Role.RAMP_UPPER)
						|| !standableAt(block.u(), block.y() + 1, block.v())) {
					continue;
				}
				final int walkY = block.y() + 1;
				boolean underStairs = false;
				for (int y = walkY; y <= walkY + StationGeometry.STAIR_STEPS; y++) {
					final PlannedBlock above = at(block.u(), y, block.v());
					if (above != null && above.role() == Role.STAIR) {
						underStairs = true;
						break;
					}
				}
				if (underStairs) {
					continue;
				}
				for (int y = walkY + 1; y <= top; y++) {
					final PlannedBlock above = at(block.u(), y, block.v());
					if (above != null && above.role().overhead()) {
						final int clear = y - walkY;
						lowest = Math.min(lowest, clear);
						if (clear < StationGeometry.HEADROOM) {
							tooLow++;
							if (example == null) {
								example = above;
							}
						}
						break;
					}
				}
			}
			if (tooLow > 0) {
				fail(Topic.HEADROOM, tooLow + " walkable cells have less than " + StationGeometry.HEADROOM + " blocks of headroom, e.g. under "
						+ example.role() + " at u=" + example.u() + " y=" + example.y() + " v=" + example.v(), "Raise the roof: choose a bigger building size or a taller train shed, or move whatever hangs low over that spot.");
			} else if (lowest == Integer.MAX_VALUE) {
				pass(Topic.HEADROOM, "Open sky over every walkable platform cell");
			} else {
				pass(Topic.HEADROOM, "At least " + lowest + " blocks of headroom over every walkable platform cell");
			}
		}

		/** Nothing of the building stands on a step, or so low over it that a passenger cannot pass. */
		private void flights() {
			int blocked = 0;
			PlannedBlock example = null;
			for (final PlannedBlock step : plan.blocks()) {
				if (step.role() != Role.STAIR && !(step.role() == Role.ESCALATOR && step.blockId().equals(StylePalette.MTR_ESCALATOR_STEP))) {
					continue;
				}
				for (int y = step.y() + 1; y <= step.y() + 2; y++) {
					final PlannedBlock above = at(step.u(), y, step.v());
					if (above == null || above.role() == Role.ESCALATOR) {
						continue;
					}
					if (above.role() == Role.STAIR && y == step.y() + 1) {
						break; // the flight's own underside
					}
					if (above.role().overhead() || above.role() == Role.COLUMN || above.role() == Role.WINDOW || above.role() == Role.BRIDGE_PIER) {
						blocked++;
						example = example == null ? above : example;
						break;
					}
				}
			}
			if (blocked > 0) {
				fail(Topic.HEADROOM, blocked + (blocked == 1 ? " step of a stair or an escalator is" : " steps of stairs or escalators are") + " blocked, e.g. by " + example.role() + " at u=" + example.u()
						+ " y=" + example.y() + " v=" + example.v(), "Move the stair or what stands on it; if nothing was moved by hand, report the description.");
			}
		}

		// --- access -------------------------------------------------------------------------------------------------------

		private enum Ground {
			/** Beside the station (u < 0 or u >= width), where passengers arrive. */
			APPROACH,
			/** Open ground inside the footprint or past its ends that is not a track. */
			GROUND,
			/** A track corridor column; the line runs on past both ends of the footprint. */
			TRACK,
			PLATFORM,
			BUILDING,
			RAMP_LOWER,
			RAMP_UPPER,
			BLOCKED
		}

		private int uMin() {
			return -1;
		}

		private int uMax() {
			return layout.width();
		}

		private int vMin() {
			return layout.vMin() - 1;
		}

		private int vMax() {
			return layout.vMax() + 1;
		}

		private boolean inGrid(int u, int v) {
			return u >= uMin() && u <= uMax() && v >= vMin() && v <= vMax();
		}

		private int index(int u, int v) {
			return (u - uMin()) * (vMax() - vMin() + 1) + (v - vMin());
		}

		/**
		 * A track's ground: its envelope columns, which run on one cell past both footprint ends of a through station; at a
		 * terminus the tracks stop at the buffers, so nothing past them is track.
		 */
		private boolean trackColumn(int u, int v) {
			for (final Box envelope : plan.trackEnvelopes()) {
				// a lower level's tracks run under the ground: the street above them is not track
				if (envelope.yMax() < StationGeometry.PLATFORM_Y) {
					continue;
				}
				// a track running through (to the footprint end) carries on one cell past it; one ending at buffers does not
				if (u >= envelope.uMin() && u <= envelope.uMax() && v >= envelope.vMin() - 1 && v <= envelope.vMax() + (envelope.vMax() >= layout.vMax() ? 1 : 0)) {
					return true;
				}
			}
			return false;
		}

		private Ground ground(int u, int v) {
			if (u < 0 || u >= layout.width()) {
				return Ground.APPROACH;
			}
			// the street in front of a terminus head building: a hub's through tracks fence off both sides, so its passengers
			// come in through the head building's street door
			if (layout.terminus() && v > layout.vMax() && !trackColumn(u, v)) {
				return Ground.APPROACH;
			}
			for (int y = StationGeometry.WALK_Y; y <= StationGeometry.WALK_Y + 2; y++) {
				final PlannedBlock over = at(u, y, v);
				if (over != null && over.role() == Role.STAIR) {
					return Ground.BLOCKED;
				}
			}
			final PlannedBlock floor = at(u, StationGeometry.PLATFORM_Y, v);
			if (floor != null && floor.role() != Role.RAIL_NODE) {
				if (!standable(u, v)) {
					return Ground.BLOCKED;
				}
				if (floor.role().platformFloor()) {
					return Ground.PLATFORM;
				}
				if (floor.role() == Role.FLOOR || floor.role() == Role.LIGHT_PANEL) {
					return Ground.BUILDING;
				}
				if (floor.role() == Role.RAMP_LOWER) {
					return Ground.RAMP_LOWER;
				}
				if (floor.role() == Role.RAMP_UPPER) {
					return Ground.RAMP_UPPER;
				}
				return Ground.BLOCKED;
			}
			final PlannedBlock atWalk = at(u, StationGeometry.WALK_Y, v);
			if (atWalk != null && !passes(atWalk)) {
				return Ground.BLOCKED;
			}
			return trackColumn(u, v) ? Ground.TRACK : Ground.GROUND;
		}

		private static boolean flat(Ground ground) {
			return ground == Ground.APPROACH || ground == Ground.GROUND || ground == Ground.TRACK;
		}

		private static boolean walkable(Ground ground) {
			return ground == Ground.PLATFORM || ground == Ground.BUILDING;
		}

		private static boolean ramp(Ground ground) {
			return ground == Ground.RAMP_LOWER || ground == Ground.RAMP_UPPER;
		}

		private static final int NO_MOVE = 0;
		private static final int LEVEL = 1;
		private static final int STEP = 2;

		/** Whether a passenger can move from (u, v) one cell in (du, dv), and how. Ramps are only climbed along their front. */
		private int move(Ground[] grid, int u, int v, int du, int dv) {
			final Ground a = grid[index(u, v)];
			final Ground b = grid[index(u + du, v + dv)];
			if (a == Ground.BLOCKED || b == Ground.BLOCKED) {
				return NO_MOVE;
			}
			if (flat(a) && flat(b) || walkable(a) && walkable(b)) {
				return LEVEL;
			}
			if (flat(a) && walkable(b) || walkable(a) && flat(b)) {
				return STEP;
			}
			if (ramp(a)) {
				return rampMove(a, at(u, StationGeometry.PLATFORM_Y, v).front(), b, u + du, v + dv, du, dv);
			}
			if (ramp(b)) {
				return rampMove(b, at(u + du, StationGeometry.PLATFORM_Y, v + dv).front(), a, u, v, -du, -dv);
			}
			return NO_MOVE;
		}

		/**
		 * A move between a ramp cell and its neighbour {@code other} in direction (du, dv) from the ramp. A ramp's front points to
		 * its low end: the lower half meets flat ground in front and the upper half behind; the upper half meets the lower half in
		 * front and the platform behind. Sideways a ramp only continues into the same half with the same front.
		 */
		private int rampMove(Ground ramp, LocalDir front, Ground other, int ou, int ov, int du, int dv) {
			final LocalDir direction = direction(du, dv);
			if (direction == front.opposite() || direction == front) {
				final boolean forward = direction == front;
				if (ramp == Ground.RAMP_LOWER) {
					return forward ? (flat(other) ? LEVEL : NO_MOVE) : (other == Ground.RAMP_UPPER && frontAt(ou, ov) == front ? LEVEL : NO_MOVE);
				}
				return forward ? (other == Ground.RAMP_LOWER && frontAt(ou, ov) == front ? LEVEL : NO_MOVE)
						: (walkable(other) ? LEVEL : NO_MOVE);
			}
			return other == ramp && frontAt(ou, ov) == front ? LEVEL : NO_MOVE;
		}

		private LocalDir frontAt(int u, int v) {
			final PlannedBlock block = at(u, StationGeometry.PLATFORM_Y, v);
			return block == null ? null : block.front();
		}

		private static LocalDir direction(int du, int dv) {
			if (du > 0) {
				return LocalDir.PLUS_U;
			}
			if (du < 0) {
				return LocalDir.MINUS_U;
			}
			return dv > 0 ? LocalDir.PLUS_V : LocalDir.MINUS_V;
		}

		/** Upper-floor walkable cells (y=6): the slab or deck below must be a flat floor and the corridor free. */
		private Ground upperGround(int u, int v) {
			if (u < 0 || u >= layout.width()) {
				return Ground.BLOCKED;
			}
			final PlannedBlock floor = at(u, StationGeometry.UPPER_FLOOR_Y, v);
			// an underground station's ceiling slab is the street
			final boolean street = spec.options().underground() && floor != null && floor.role() == Role.BUILDING_ROOF;
			if (floor == null || !(street || floor.role() == Role.FLOOR || floor.role() == Role.LIGHT_PANEL || floor.role() == Role.BRIDGE_DECK)) {
				return Ground.BLOCKED;
			}
			if (!standableAt(u, StationGeometry.UPPER_WALK_Y, v)) {
				return Ground.BLOCKED;
			}
			return Ground.BUILDING;
		}

		/** One stair flight the audit can climb: ground foot to upper top. Both ends must be walkable. */
		private record Flight(int footU, int footV, int topU, int topV) {
		}

		/** Every intact stair flight: all steps present with the flight's front, both landings walkable. */
		private List<Flight> flights(Ground[] ground, Ground[] upper) {
			final List<Flight> flights = new ArrayList<>();
			final StationLayout site = StationLayout.of(spec, layout);
			if (site.building()) {
				final int uP = site.platformWall(layout);
				boolean intact = true;
				for (int y = 1; y <= StationGeometry.STAIR_STEPS; y++) {
					final int v = site.innerStairV(y);
					for (int u = uP - 2; u <= uP - 1; u++) {
						final PlannedBlock step = at(u, y, v);
						if (step == null || step.role() != Role.STAIR || step.front() != site.innerStairFront()) {
							intact = false;
							break;
						}
					}
					if (!intact) {
						break;
					}
				}
				if (intact) {
					final int footV = site.innerStairV(1) + site.innerStairSide();
					final int topStepV = site.innerStairV(StationGeometry.STAIR_STEPS);
					for (int u = uP - 2; u <= uP - 1; u++) {
						final int topV = nearestUpper(upper, u, topStepV, site.innerStairSide());
						if (topV >= 0 && inGrid(u, footV) && inGrid(u, topV) && ground[index(u, footV)] != Ground.BLOCKED
								&& upper[index(u, topV)] != Ground.BLOCKED) {
							flights.add(new Flight(u, footV, u, topV));
						}
					}
				}
			}
			if (site.bridge()) {
				for (final TrackLayout.PlatformBand band : site.bridgeBands(layout)) {
					if (!site.served().contains(band.number()) && !site.streets().contains(band)) {
						continue;
					}
					for (final StationLayout.Flight flight : site.flights(band)) {
						for (final int u : flight.columns()) {
							boolean intact = true;
							for (int y = 1; y <= StationGeometry.STAIR_STEPS; y++) {
								final PlannedBlock step = at(u, y, flight.stepV(y));
								if (step == null || step.role() != Role.STAIR || step.front() != flight.front()) {
									intact = false;
									break;
								}
							}
							if (intact && inGrid(u, flight.landingV()) && inGrid(u, site.bridgeV())
									&& ground[index(u, flight.landingV())] != Ground.BLOCKED && upper[index(u, site.bridgeV())] != Ground.BLOCKED) {
								flights.add(new Flight(u, flight.landingV(), u, site.bridgeV()));
							}
						}
					}
					// an escalator carries passengers up from the landing past its foot
					for (final int u : site.escalator(band)) {
						boolean intact = true;
						for (int i = 0; i <= 7; i++) {
							final PlannedBlock step = at(u, StationLayout.escalatorY(i), site.escalatorV(i));
							if (step == null || step.role() != Role.ESCALATOR || step.front() != site.stairFront()) {
								intact = false;
								break;
							}
						}
						final int foot = site.escalatorFootV();
						if (intact && inGrid(u, foot) && inGrid(u, site.bridgeV()) && ground[index(u, foot)] != Ground.BLOCKED
								&& upper[index(u, site.bridgeV())] != Ground.BLOCKED) {
							flights.add(new Flight(u, foot, u, site.bridgeV()));
						}
					}
				}
			}
			return flights;
		}

		/**
		 * Every lift with a stop at the walk level and one at the upper walk level, landing doors at both and walkable landings:
		 * one link per car column, from the ground landing in front of the doors to the upper one. A stop cell stands in the
		 * car's back row with its front at the side glass, so the doors are two cells along the glass and the landing three; the
		 * car's other column is away from the glass. A car with doors at the back too (a cell the other way) links the landing
		 * behind it to the upper landing as well.
		 */
		private List<Flight> lifts(Ground[] ground, Ground[] upper) {
			final List<Flight> found = new ArrayList<>();
			for (final PlannedBlock stop : plan.blocks()) {
				if (stop.y() != StationGeometry.WALK_Y || !stop.blockId().equals(StylePalette.MTR_LIFT_FLOOR)) {
					continue;
				}
				final PlannedBlock top = at(stop.u(), StationGeometry.UPPER_WALK_Y, stop.v());
				if (top == null || !top.blockId().equals(StylePalette.MTR_LIFT_FLOOR)) {
					continue;
				}
				final int[] away = step(stop.front().opposite());
				for (final LocalDir along : new LocalDir[]{clockwise(stop.front()), clockwise(stop.front()).opposite()}) {
					final int[] d = step(along);
					for (int k = 0; k <= 1; k++) {
						final int u = stop.u() + k * away[0];
						final int v = stop.v() + k * away[1];
						if (!isDoor(u + 2 * d[0], StationGeometry.WALK_Y, v + 2 * d[1]) || !isDoor(u + 2 * d[0], StationGeometry.UPPER_WALK_Y, v + 2 * d[1])) {
							continue;
						}
						final int lu = u + 3 * d[0];
						final int lv = v + 3 * d[1];
						if (!inGrid(lu, lv) || upper[index(lu, lv)] == Ground.BLOCKED) {
							continue;
						}
						if (ground[index(lu, lv)] != Ground.BLOCKED) {
							found.add(new Flight(lu, lv, lu, lv));
						}
						final int bu = u - 2 * d[0];
						final int bv = v - 2 * d[1];
						if (isDoor(u - d[0], StationGeometry.WALK_Y, v - d[1]) && inGrid(bu, bv) && ground[index(bu, bv)] != Ground.BLOCKED) {
							found.add(new Flight(bu, bv, lu, lv));
						}
					}
				}
			}
			return found;
		}

		private static int[] step(LocalDir dir) {
			return switch (dir) {
				case PLUS_U -> new int[]{1, 0};
				case MINUS_U -> new int[]{-1, 0};
				case PLUS_V -> new int[]{0, 1};
				case MINUS_V -> new int[]{0, -1};
			};
		}

		/** Seen from above, +u is clockwise of +v (to its right). */
		private static LocalDir clockwise(LocalDir dir) {
			return switch (dir) {
				case PLUS_V -> LocalDir.PLUS_U;
				case PLUS_U -> LocalDir.MINUS_V;
				case MINUS_V -> LocalDir.MINUS_U;
				case MINUS_U -> LocalDir.PLUS_V;
			};
		}

		private boolean isDoor(int u, int y, int v) {
			final PlannedBlock block = at(u, y, v);
			return block != null && block.blockId().equals(StylePalette.MTR_LIFT_DOOR);
		}

		private static List<Flight> join(List<Flight> a, List<Flight> b) {
			final List<Flight> all = new ArrayList<>(a);
			all.addAll(b);
			return all;
		}

		/** Nearest walkable upper cell from the top step towards the landing (at most 6 cells); -1 if none. */
		private int nearestUpper(Ground[] upper, int u, int v0, int dir) {
			for (int d = 1; d <= 6; d++) {
				final int v = v0 - dir * d;
				if (inGrid(u, v) && upper[index(u, v)] != Ground.BLOCKED) {
					return v;
				}
			}
			for (int d = 1; d <= 6; d++) {
				final int v = v0 + dir * d;
				if (inGrid(u, v) && upper[index(u, v)] != Ground.BLOCKED) {
					return v;
				}
			}
			return -1;
		}

		/** Cells reached from the approach, allowing one-block steps and walking across tracks only when asked. */
		private boolean[] reach(Ground[] grid, boolean steps, boolean tracks) {
			return reach(grid, null, List.of(), steps, tracks, false);
		}

		/** Ground and upper cells reached together, climbing intact stairs only when asked. */
		private boolean[] reach(Ground[] grid, Ground[] upper, List<Flight> flights, boolean steps, boolean tracks, boolean stairs) {
			final boolean[] seen = new boolean[grid.length];
			final boolean[] seenUp = upper == null ? null : new boolean[upper.length];
			final ArrayDeque<int[]> queue = new ArrayDeque<>();
			for (int u = uMin(); u <= uMax(); u++) {
				for (int v = vMin(); v <= vMax(); v++) {
					if (grid[index(u, v)] == Ground.APPROACH) {
						seen[index(u, v)] = true;
						queue.add(new int[]{u, 1, v});
					}
					// an underground station is come to from the street on its ceiling slab
					if (upper != null && spec.options().underground() && upper[index(u, v)] != Ground.BLOCKED) {
						seenUp[index(u, v)] = true;
						queue.add(new int[]{u, 6, v});
					}
				}
			}
			while (!queue.isEmpty()) {
				final int[] cell = queue.poll();
				final int u = cell[0];
				final int y = cell[1];
				final int v = cell[2];
				if (y == 1) {
					for (final int[] side : SIDES) {
						final int nu = u + side[0];
						final int nv = v + side[1];
						if (!inGrid(nu, nv) || seen[index(nu, nv)]) {
							continue;
						}
						final int move = move(grid, u, v, side[0], side[1]);
						if (move == NO_MOVE || move == STEP && !steps || grid[index(nu, nv)] == Ground.TRACK && !tracks) {
							continue;
						}
						seen[index(nu, nv)] = true;
						queue.add(new int[]{nu, 1, nv});
					}
					if (upper != null) {
						// lifts are always step-free; stair flights only count when stairs are allowed
						for (final Flight flight : stairs ? join(flights, lifts) : lifts) {
							if (flight.footU() == u && flight.footV() == v && upper[index(flight.topU(), flight.topV())] != Ground.BLOCKED
									&& !seenUp[index(flight.topU(), flight.topV())]) {
								seenUp[index(flight.topU(), flight.topV())] = true;
								queue.add(new int[]{flight.topU(), 6, flight.topV()});
							}
						}
					}
				} else {
					for (final int[] side : SIDES) {
						final int nu = u + side[0];
						final int nv = v + side[1];
						if (!inGrid(nu, nv) || seenUp[index(nu, nv)]) {
							continue;
						}
						if (upper[index(nu, nv)] == Ground.BLOCKED || upper[index(u, v)] == Ground.BLOCKED) {
							continue;
						}
						seenUp[index(nu, nv)] = true;
						queue.add(new int[]{nu, 6, nv});
					}
					for (final Flight flight : stairs ? join(flights, lifts) : lifts) {
						if (flight.topU() == u && flight.topV() == v && !seen[index(flight.footU(), flight.footV())]
								&& grid[index(flight.footU(), flight.footV())] != Ground.BLOCKED) {
							seen[index(flight.footU(), flight.footV())] = true;
							queue.add(new int[]{flight.footU(), 1, flight.footV()});
						}
					}
				}
			}
			return seen;
		}

		private void access() {
			if (spec.options().deepStation()) {
				deepAccess();
				return;
			}
			if (StationSite.covers(spec)) {
				measuredGrid();
				walkedAccess();
				return;
			}
			if (spec.options().raised()) {
				medianAccess();
				return;
			}
			final Ground[] grid = groundGrid();
			final StationLayout site = StationLayout.of(spec, layout);
			final boolean hasStairs = site.building() || site.bridge();
			final Ground[] upper = hasStairs ? upperGrid() : null;
			final List<Flight> flights = hasStairs ? flights(grid, upper) : List.of();
			lifts = hasStairs ? lifts(grid, upper) : List.of();
			final boolean[] stepFree = hasStairs ? reach(grid, upper, flights, false, false, false) : reach(grid, false, false);
			final boolean[] viaStairs = hasStairs ? stairFed(grid, upper, flights) : new boolean[grid.length];
			final boolean[] stepped = hasStairs ? reach(grid, upper, flights, true, false, true) : reach(grid, true, false);
			final boolean[] atGrade = hasStairs ? reach(grid, upper, flights, true, true, true) : reach(grid, true, true);
			for (final TrackLayout.PlatformBand band : layout.platforms()) {
				// a platform is only as accessible as its worst boarding cell: every place along the edge must be reachable (a dead
				// corner behind a column does not matter)
				int edges = 0;
				Access worst = Access.STEP_FREE;
				int atWorst = 0;
				String firstWorst = "";
				for (int u = band.uMin(); u <= band.uMax(); u++) {
					for (int v = band.vFrom(); v <= band.vTo(); v++) {
						if (grid[index(u, v)] != Ground.PLATFORM || !has(u, StationGeometry.PLATFORM_Y, v, Role.PLATFORM_EDGE)) {
							continue;
						}
						edges++;
						final int i = index(u, v);
						final Access cell;
						if (stepFree[i]) {
							cell = Access.STEP_FREE;
						} else if (hasStairs && viaStairs[i]) {
							cell = Access.STAIRS;
						} else if (stepped[i]) {
							cell = Access.STEP;
						} else if (atGrade[i]) {
							cell = Access.AT_GRADE;
						} else {
							cell = Access.UNREACHABLE;
						}
						if (cell.ordinal() > worst.ordinal()) {
							worst = cell;
							atWorst = 0;
							firstWorst = " (e.g. u=" + u + " v=" + v + ")";
						}
						if (cell == worst) {
							atWorst++;
						}
					}
				}
				reportAccess(band, edges, worst, atWorst, firstWorst);
			}
		}

		private Ground[] groundGrid() {
			final Ground[] grid = new Ground[(uMax() - uMin() + 1) * (vMax() - vMin() + 1)];
			for (int u = uMin(); u <= uMax(); u++) {
				for (int v = vMin(); v <= vMax(); v++) {
					grid[index(u, v)] = ground(u, v);
				}
			}
			return grid;
		}

		private Ground[] upperGrid() {
			final Ground[] upper = new Ground[(uMax() - uMin() + 1) * (vMax() - vMin() + 1)];
			for (int u = uMin(); u <= uMax(); u++) {
				for (int v = vMin(); v <= vMax(); v++) {
					upper[index(u, v)] = upperGround(u, v);
				}
			}
			return upper;
		}

		/**
		 * The paid area is sealed: with every fare gate and check-in lane shut, nobody walking in from the street (stepping up
		 * kerbs, climbing stairs, riding lifts) reaches a platform's boarding edge. Walking along the tracks is left out: the
		 * line has to stay open for the trains. Checked where the station has check-in poles with their lanes
		 * (street entrances), in every deep station, whose ticket hall's gate line is the only way down, and in every raised one, whose
		 * hall under the deck is the only way up; surface stations whose
		 * only fare line is a building's gate line are not checked yet, since closing their open platforms means fencing them with
		 * glass, which is Jah's call (11-09). A leak is a warning, not a failure.
		 */
		private void fareLine() {
			if (spec.options().openFareLine()) {
				pass(Topic.FARE_LINE, "Open fare line: anyone walks past the check-in poles, as asked");
				return;
			}
			final boolean measured = StationSite.covers(spec);
			if (measured && plan.blocks().stream().noneMatch(block -> block.role() == Role.GATE)) {
				pass(Topic.FARE_LINE, "Open station: the real one has no fare gates");
				return;
			}
			final boolean walked = measured || spec.options().deepStation() || spec.options().raised();
			if (!walked && plan.blocks().stream().noneMatch(block -> block.blockId().equals(PlanPlatforms.CHECK_IN_LANE))) {
				// no check-in poles: gate lines in station buildings are not walked round yet (fencing open platforms is Jah's call)
				return;
			}
			gatesShut = true;
			final List<Flight> openLifts = lifts;
			final List<String> leaks = new ArrayList<>();
			try {
				if (walked) {
					if (spec.options().deepStation()) {
						dyMin = -1;
						dyMax = spec.options().streetDepth() + PlanDeep.HALL_HEIGHT + 2;
						dvMin = layout.vMin();
						dvMax = layout.vMax();
						streetY = spec.options().streetDepth();
					} else if (measured) {
						measuredGrid();
					} else {
						medianGrid();
					}
					final boolean[] seen = deepReach(true, deepLifts());
					for (final TrackLayout.PlatformBand band : layout.platforms()) {
						for (int u = band.uMin(); u <= band.uMax(); u++) {
							for (int v = band.vFrom(); v <= band.vTo(); v++) {
								final int walkY = band.level() + StationGeometry.WALK_Y;
								if (has(u, band.level(), v, Role.PLATFORM_EDGE) && at(u, walkY, v) == null && seen[deepIndex(u, walkY, v)]) {
									leaks.add("platform " + band.number() + " at u=" + u + " v=" + v);
								}
							}
						}
					}
				} else {
					final Ground[] grid = groundGrid();
					final StationLayout site = StationLayout.of(spec, layout);
					final boolean hasStairs = site.building() || site.bridge();
					final Ground[] upper = hasStairs ? upperGrid() : null;
					final List<Flight> flights = hasStairs ? flights(grid, upper) : List.of();
					lifts = hasStairs ? lifts(grid, upper) : List.of();
					final boolean[] seen = hasStairs ? reach(grid, upper, flights, true, false, true) : reach(grid, true, false);
					for (final TrackLayout.PlatformBand band : layout.platforms()) {
						for (int u = band.uMin(); u <= band.uMax(); u++) {
							for (int v = band.vFrom(); v <= band.vTo(); v++) {
								if (grid[index(u, v)] == Ground.PLATFORM && has(u, StationGeometry.PLATFORM_Y, v, Role.PLATFORM_EDGE) && seen[index(u, v)]) {
									leaks.add("platform " + band.number() + " at u=" + u + " v=" + v);
								}
							}
						}
					}
				}
			} finally {
				gatesShut = false;
				lifts = openLifts;
			}
			if (leaks.isEmpty()) {
				pass(Topic.FARE_LINE, "Every way onto the platforms passes the check-in poles or a fare gate");
			} else {
				warn(Topic.FARE_LINE, "A passenger can walk onto " + leaks.get(0) + " without passing a card reader or fare gate (" + leaks.size() + " edge cells)",
						"Something stands where the glass along the street walkway should be, or a new way on was built; rebuild, and report it if this stays.");
			}
		}

		// ---- a deep station's access: a walk through the plan's own cells -----------------------------------------------

		/** Walkers' feet cell grid of a deep station: bounds of the plan, with the street's level and some air above it. */
		private int dyMin;
		private int dyMax;
		private int dvMin;
		private int dvMax;
		/** The street's walking level in that grid: over a deep station's dig, or under a median station's deck. */
		private int streetY;

		private boolean inDeepGrid(int u, int y, int v) {
			return u >= 0 && u < layout.width() && y >= dyMin && y <= dyMax && v >= dvMin && v <= dvMax;
		}

		/** A cell a walker's body fits in: air dug out, open sky over the street, or a planned cell people pass (escalator rails, open gates). */
		private boolean deepOpen(int u, int y, int v) {
			if (!inDeepGrid(u, y, v)) {
				return false;
			}
			final PlannedBlock block = at(u, y, v);
			if (block != null) {
				return passes(block) || block.role() == Role.ESCALATOR && !block.blockId().equals(StylePalette.MTR_ESCALATOR_STEP);
			}
			return y >= streetY || dug(u, y, v);
		}

		private boolean isStep(int u, int y, int v) {
			final PlannedBlock block = at(u, y, v);
			return block != null && (block.role() == Role.STAIR || block.role() == Role.ESCALATOR && block.blockId().equals(StylePalette.MTR_ESCALATOR_STEP));
		}

		/** Something to stand on: a floor, a platform, the street's slab or step, or the ground itself at the street's level. */
		private boolean deepFloor(int u, int y, int v) {
			final PlannedBlock block = at(u, y - 1, v);
			if (block == null) {
				return y == streetY && !dug(u, y - 1, v) && !(StationSite.covers(spec) && trackColumn(u, v));
			}
			return block.role().flatFloor() || block.role() == Role.BUILDING_ROOF || block.role() == Role.STAIR
					|| block.role() == Role.ESCALATOR && block.blockId().equals(StylePalette.MTR_ESCALATOR_STEP);
		}

		private boolean deepStand(int u, int y, int v) {
			return deepOpen(u, y, v) && deepOpen(u, y + 1, v) && deepFloor(u, y, v);
		}

		private int deepIndex(int u, int y, int v) {
			return ((u * (dyMax - dyMin + 1)) + (y - dyMin)) * (dvMax - dvMin + 1) + (v - dvMin);
		}

		/**
		 * Which feet cells a walker coming in from the street reaches: along the floor, up and down escalator steps and stairs
		 * (only when {@code steps}), and between the landings of a lift, which are the cells in front of its doors at every stop.
		 */
		private boolean[] deepReach(boolean steps, Map<Long, List<int[]>> lifts) {
			final boolean[] seen = new boolean[layout.width() * (dyMax - dyMin + 1) * (dvMax - dvMin + 1)];
			final ArrayDeque<int[]> queue = new ArrayDeque<>();
			final int street = streetY;
			final int front = StationSite.covers(spec) && StationSite.of(spec).flank() ? layout.width() - 1 : 0;
			for (int u = 0; u < layout.width(); u++) {
				for (int v = dvMin; v <= dvMax; v++) {
					// a measured station is entered from its street front: past its other sides the ground is the railway's
					final boolean edge = StationSite.covers(spec) ? layout.terminus() ? v == dvMax : u == front
							: u == 0 || u == layout.width() - 1 || v == dvMin || v == dvMax;
					if (edge && deepStand(u, street, v) && !seen[deepIndex(u, street, v)]) {
						seen[deepIndex(u, street, v)] = true;
						queue.add(new int[]{u, street, v});
					}
				}
			}
			while (!queue.isEmpty()) {
				final int[] cell = queue.poll();
				final int u = cell[0];
				final int y = cell[1];
				final int v = cell[2];
				for (final int[] side : SIDES) {
					final int nu = u + side[0];
					final int nv = v + side[1];
					if (!inDeepGrid(nu, y, nv)) {
						continue;
					}
					if (deepStand(nu, y, nv)) {
						enqueue(seen, queue, nu, y, nv);
					}
					if (steps) {
						if (isStep(nu, y, nv) && deepStand(nu, y + 1, nv) && deepOpen(u, y + 2, v)) {
							enqueue(seen, queue, nu, y + 1, nv);
						}
						// down onto a lower step, or off the lowest one onto the floor it stands on
						if (inDeepGrid(nu, y - 1, nv) && (isStep(nu, y - 2, nv) || isStep(u, y - 1, v)) && deepStand(nu, y - 1, nv) && deepOpen(nu, y + 1, nv)) {
							enqueue(seen, queue, nu, y - 1, nv);
						}
					}
				}
				final List<int[]> landings = lifts.get(AuditLift.key(u, v, 0));
				// a lift is got into at its own floors, not from another level over or under its landing
				if (landings != null && landings.stream().anyMatch(l -> l[1] == y)) {
					for (final int[] other : landings) {
						if (deepStand(other[0], other[1], other[2])) {
							enqueue(seen, queue, other[0], other[1], other[2]);
						}
					}
				}
			}
			return seen;
		}

		private void enqueue(boolean[] seen, ArrayDeque<int[]> queue, int u, int y, int v) {
			if (inDeepGrid(u, y, v) && !seen[deepIndex(u, y, v)]) {
				seen[deepIndex(u, y, v)] = true;
				queue.add(new int[]{u, y, v});
			}
		}

		/** Helper for lift landings keyed by their cell. */
		private static final class AuditLift {
			static Long key(int u, int v, int unused) {
				return ((long) u << 32) ^ (v & 0xFFFFFFFFL);
			}
		}

		/**
		 * Landings of every lift: the doors planned as {@link Role#LIFT} {@code mtr:lift_door_1}, in pairs per (column, row,
		 * facing). The landing is the cell in front of a door; every stop of one shaft reaches every other. Keyed by the landing's
		 * (u, v), valued with all the landings of the shaft (u, feet y, v).
		 */
		private Map<Long, List<int[]>> deepLifts() {
			final Map<String, List<int[]>> shafts = new HashMap<>();
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role() != Role.LIFT || !block.blockId().equals(StylePalette.MTR_LIFT_DOOR) || !block.state().startsWith("half=lower")) {
					continue;
				}
				final int du = block.front() == LocalDir.PLUS_U ? 1 : block.front() == LocalDir.MINUS_U ? -1 : 0;
				final int dv = block.front() == LocalDir.PLUS_V ? 1 : block.front() == LocalDir.MINUS_V ? -1 : 0;
				shafts.computeIfAbsent(block.u() + "," + block.v() + "," + block.front(), k -> new ArrayList<>())
						.add(new int[]{block.u() - du, block.y(), block.v() - dv});
			}
			final Map<Long, List<int[]>> byCell = new HashMap<>();
			for (final List<int[]> landings : shafts.values()) {
				for (final int[] landing : landings) {
					byCell.computeIfAbsent(AuditLift.key(landing[0], landing[2], 0), k -> new ArrayList<>()).addAll(landings);
				}
			}
			return byCell;
		}

		/**
		 * A deep station's platforms are reached from the street through its hall and shaft: by walking the floor, climbing the
		 * escalator steps and stairs, and (step-free) riding the lifts. A platform's grade is its worst boarding cell's.
		 */
		private void deepAccess() {
			dyMin = -1;
			dyMax = spec.options().streetDepth() + PlanDeep.HALL_HEIGHT + 2;
			dvMin = layout.vMin();
			dvMax = layout.vMax();
			streetY = spec.options().streetDepth();
			walkedAccess();
		}

		/**
		 * A median station's island is reached from the street under its deck: into the fare hall, through the gates, up the
		 * stairs or (step-free) the lift. The same walk as a deep station's, with the street below the platforms.
		 */
		private void medianAccess() {
			medianGrid();
			walkedAccess();
		}

		/** The walk's grid for a raised station: from the street under the deck up to the platforms. */
		private void medianGrid() {
			streetY = -spec.options().deckRise() + 1;
			dyMin = streetY - 2;
			dyMax = StationGeometry.WALK_Y + StationGeometry.HEADROOM + 2;
			dvMin = layout.vMin();
			dvMax = layout.vMax();
		}

		/** The walk's grid for a measured station: its street in front, its tunnels under the tracks and its bridges over them. */
		private void measuredGrid() {
			streetY = 1 - StationSite.of(spec).rise();
			dyMin = Math.min(streetY, plan.blocks().stream().mapToInt(PlannedBlock::y).min().orElse(0)) - 2;
			dyMax = StationGeometry.WALK_Y + 24;
			dvMin = Math.min(layout.vMin(), plan.footprint().vMin());
			dvMax = Math.max(layout.vMax(), plan.footprint().vMax());
		}

		/** Each platform's grade from the walk in the grid {@link #deepAccess} or {@link #medianAccess} set up. */
		private void walkedAccess() {
			final Map<Long, List<int[]>> lifts = deepLifts();
			final boolean[] flat = deepReach(false, lifts);
			final boolean[] all = deepReach(true, lifts);
			for (final TrackLayout.PlatformBand band : layout.platforms()) {
				int edges = 0;
				Access worst = Access.STEP_FREE;
				int atWorst = 0;
				String firstWorst = "";
				for (int u = band.uMin(); u <= band.uMax(); u++) {
					for (int v = band.vFrom(); v <= band.vTo(); v++) {
						final int walkY = band.level() + StationGeometry.WALK_Y;
						if (!has(u, band.level(), v, Role.PLATFORM_EDGE) || at(u, walkY, v) != null) {
							continue;
						}
						edges++;
						final int i = deepIndex(u, walkY, v);
						final Access cell = flat[i] ? Access.STEP_FREE : all[i] ? Access.STAIRS : Access.UNREACHABLE;
						if (cell.ordinal() > worst.ordinal()) {
							worst = cell;
							atWorst = 0;
							firstWorst = " (e.g. u=" + u + " v=" + v + ")";
						}
						if (cell == worst) {
							atWorst++;
						}
					}
				}
				reportAccess(band, edges, worst, atWorst, firstWorst);
			}
		}

		/** One platform's access finding: its worst boarding cell's grade, or no free boarding edge. */
		private void reportAccess(TrackLayout.PlatformBand band, int edges, Access worst, int atWorst, String firstWorst) {
			{
				access.add(edges == 0 ? Access.UNREACHABLE : worst);
				final String name = "Platform " + band.number();
				if (edges == 0) {
					fail(Topic.ACCESS, name + " has no free boarding edge to stand on", "Make the platform longer, or remove travelators and stairs from its edge.");
					return;
				}
				final String which = atWorst == edges ? name + " is"
						: atWorst + " of " + edges + " boarding cells on platform " + band.number() + firstWorst + " are";
				switch (worst) {
					case STEP_FREE -> pass(Topic.ACCESS, name + " is reached step-free from beside the station");
					case STAIRS -> {
						if (spec.options().deepStation()) {
							if (spec.stepFree()) {
								warn(Topic.ACCESS, which + " only reached by escalators, so not step-free (no lift)", "Say \"step-free\" (not \"no ramps\") so a lift is planned.");
							} else {
								pass(Topic.ACCESS, which + " reached by escalators (no lift, as requested)");
							}
						} else if (spec.stepFree()) {
							// step-free is the default, so this is not always something the description asked for
							warn(Topic.ACCESS, which + " only reached by stairs, so not step-free (no room for a lift)", "Widen the platform to 10 blocks (islands 11) so a lift fits, or turn step-free off.");
						} else {
							pass(Topic.ACCESS, which + " reached by stairs (no ramps, as requested)");
						}
					}
					case STEP -> {
						if (spec.stepFree()) {
							fail(Topic.ACCESS, which + " only reached by a one-block step although step-free access was requested", "Turn step-free ramps on (do not say \"no ramps\"), or add a footbridge with a lift.");
						} else {
							pass(Topic.ACCESS, which + " reached by a one-block step (no ramps, as requested)");
						}
					}
					case AT_GRADE -> {
						if (spec.tram() && !spec.hub()) {
							// a tram stop's platforms are reached across the street track, at a crossing, like a street's
							pass(Topic.ACCESS, which + " reached across the street track, as at a tram stop");
						} else {
							warn(Topic.ACCESS, which + " only reached by walking across a track; it needs a footbridge or underpass", "Add a footbridge or a station building so nobody has to cross a track.");
						}
					}
					case UNREACHABLE -> fail(Topic.ACCESS, which + " cut off and cannot be reached on foot", "Add a footbridge or ramps so this platform can be reached on foot.");
				}
			}
		}

		/** Ground cells reached step-free via stairs (but not without them): the STAIRS grade. */
		private boolean[] stairFed(Ground[] grid, Ground[] upper, List<Flight> flights) {
			final boolean[] plain = reach(grid, upper, flights, false, false, false);
			final boolean[] withStairs = reach(grid, upper, flights, false, false, true);
			final boolean[] fed = new boolean[grid.length];
			for (int i = 0; i < fed.length; i++) {
				fed[i] = withStairs[i] && !plain[i];
			}
			// stair-fed ground spreads along the ground without steps or tracks
			final ArrayDeque<Integer> queue = new ArrayDeque<>();
			for (int i = 0; i < fed.length; i++) {
				if (fed[i]) {
					queue.add(i);
				}
			}
			while (!queue.isEmpty()) {
				final int i = queue.poll();
				final int u = uMin() + i / (vMax() - vMin() + 1);
				final int v = vMin() + i % (vMax() - vMin() + 1);
				for (final int[] side : SIDES) {
					final int nu = u + side[0];
					final int nv = v + side[1];
					if (!inGrid(nu, nv)) {
						continue;
					}
					final int ni = index(nu, nv);
					if (fed[ni]) {
						continue;
					}
					final int move = move(grid, u, v, side[0], side[1]);
					if (move != LEVEL || grid[ni] == Ground.TRACK) {
						continue;
					}
					fed[ni] = true;
					queue.add(ni);
				}
			}
			return fed;
		}

		// --- the rest -------------------------------------------------------------------------------------------------------

		private void nameSigns() {
			final Map<Integer, Integer> perPlatform = new HashMap<>();
			int wrongText = 0;
			int total = 0;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role() != Role.NAME_SIGN) {
					continue;
				}
				total++;
				if (!block.text().equals(spec.name())) {
					wrongText++;
				}
				final TrackLayout.PlatformBand band = bandAt(block.u());
				if (band != null) {
					perPlatform.merge(band.number(), 1, Integer::sum);
				}
				// back-to-back side platforms share one double-sided row, so it signs the platform behind it too
				for (final TrackLayout.PlatformBand other : layout.platforms()) {
					if (other != band && !other.island() && band != null && !band.island() && block.v() >= other.vFrom() && block.v() <= other.vTo()
							&& block.u() >= other.uMin() - 2 && block.u() <= other.uMax() + 2) {
						perPlatform.merge(other.number(), 1, Integer::sum);
					}
				}
			}
			if (spec.name().isEmpty()) {
				if (total == 0) {
					pass(Topic.NAME_SIGNS, "No name given, so no name signs");
				} else {
					fail(Topic.NAME_SIGNS, total + " name signs planned without a name", "Give the station a name, or report the description: no signs should appear unnamed.");
				}
				return;
			}
			if (wrongText > 0) {
				fail(Topic.NAME_SIGNS, wrongText + " name signs do not carry the name \"" + spec.name() + "\"", "Plan again; if the signs still carry another name, report the description.");
				return;
			}
			final List<Integer> missing = new ArrayList<>();
			for (final TrackLayout.PlatformBand band : layout.platforms()) {
				if (!perPlatform.containsKey(band.number())) {
					missing.add(band.number());
				}
			}
			if (missing.isEmpty()) {
				pass(Topic.NAME_SIGNS, "\"" + spec.name() + "\" signed on every platform");
			} else {
				warn(Topic.NAME_SIGNS, (missing.size() == 1 ? "Platform " : "Platforms ") + join(missing) + " had no free place for a name sign", "Make the platform longer or wider so a name sign fits, or accept signs on the other platforms only.");
			}
		}

		/** Every block must be joined, through faces or edges, to a block standing on the station's support layer. */
		/** What a passenger stands on inside the station; a platform is left out, as its edge is meant to face the track. */
		private static final Set<Role> STANDING = Set.of(Role.FLOOR, Role.BRIDGE_DECK, Role.LIGHT_PANEL, Role.STAIR, Role.ESCALATOR);

		/**
		 * Nowhere a passenger stands may open onto a track (a doorway in a wall a track runs along) or, above the ground, onto a
		 * drop of three or more (a hole in a slab, an unguarded stair side).
		 */
		private void falls() {
			final List<String> found = new ArrayList<>();
			for (final PlannedBlock floor : plan.blocks()) {
				final int u = floor.u(), y = floor.y() + 1, v = floor.v();
				// paving below platform level is open ground (a forecourt), not a floor of the station
				if (!STANDING.contains(floor.role()) || floor.y() < StationGeometry.PLATFORM_Y || !open(u, y, v)) {
					continue;
				}
				// the lining under a raised track (a stacked station's upper bore) is paving below its rail level, like the one at level 0
				if (floor.role() == Role.FLOOR && layout.tracks().stream().anyMatch(t -> t.level() > StationGeometry.PLATFORM_Y && t.level() == y)) {
					continue;
				}
				// the street over an underground station is the ground: its edges drop nowhere, but for the hole its shaft makes in the hall floor
				final boolean ground = (spec.options().deepStation() || spec.options().underground() && StationSite.covers(spec)) && floor.y() == spec.options().streetDepth() - 1;
				for (final int[] side : SIDES) {
					final int nu = u + side[0], nv = v + side[1];
					if (!open(nu, y, nv)) {
						continue;
					}
					if (ground && !dug(nu, y - 1, nv)) {
						continue;
					}
					int drop = 0;
					while (drop < 3 && at(nu, y - 1 - drop, nv) == null) {
						drop++;
					}
					final boolean track = plan.trackEnvelopes().stream().anyMatch(box -> box.contains(nu, y, nv));
					if (track || floor.y() >= StationGeometry.WALK_Y && drop >= 3) {
						found.add((track ? "onto a track" : "a drop") + " at u=" + nu + " y=" + y + " v=" + nv);
					}
				}
			}
			if (found.isEmpty()) {
				pass(Topic.FALLS, "No open edge onto a track or a drop");
			} else {
				fail(Topic.FALLS, found.size() + " open edges, first " + found.get(0),
						"Plan again; if it stays, copy the description and report it: an edge needs a wall, window or barrier.");
			}
		}

		private LongOpenHashSet dugCells;

		/** True when the cell is dug out (a box of the plan's headroom): a deep station's void, where the ground is not. */
		private boolean dug(int u, int y, int v) {
			if (dugCells == null) {
				dugCells = new LongOpenHashSet();
				for (final Box box : plan.headroom()) {
					for (int bu = box.uMin(); bu <= box.uMax(); bu++) {
						for (int by = box.yMin(); by <= box.yMax(); by++) {
							for (int bv = box.vMin(); bv <= box.vMax(); bv++) {
								dugCells.add(key(bu, by, bv));
							}
						}
					}
				}
			}
			return dugCells.contains(key(u, y, v));
		}

		/** True when a passenger fits at (u, y, v): that cell and the one above are empty. */
		private boolean open(int u, int y, int v) {
			return at(u, y, v) == null && at(u, y + 1, v) == null;
		}

		private void grounded() {
			// Visit each occupied cell once, using the same sparse index as the other checks. A dense grid over a
			// real-size airport's bounds ran the unit tests out of heap (10-27).
			final boolean[] joined = new boolean[plan.blocks().size()];
			final int[] queue = new int[cells.size()];
			int head = 0;
			int tail = 0;
			int uLo = Integer.MAX_VALUE, uHi = Integer.MIN_VALUE, vLo = Integer.MAX_VALUE, vHi = Integer.MIN_VALUE;
			for (final PlannedBlock block : plan.blocks()) {
				uLo = Math.min(uLo, block.u());
				uHi = Math.max(uHi, block.u());
				vLo = Math.min(vLo, block.v());
				vHi = Math.max(vHi, block.v());
			}
			for (final Box area : plan.supportAreas()) {
				// a sub-surface box's ground is moved up with it, under the street (SubSurface); every other area carries y = 0
				final int y = area.yMin() >= 0 || lower != null && lower.contains(area.uMin(), area.yMin(), area.vMin()) ? area.yMin() + 1 : StationGeometry.PLATFORM_Y;
				for (int u = Math.max(area.uMin(), uLo); u <= Math.min(area.uMax(), uHi); u++) {
					for (int v = Math.max(area.vMin(), vLo); v <= Math.min(area.vMax(), vHi); v++) {
						final int i = cells.get(key(u, y, v));
						if (i >= 0 && !joined[i]) {
							joined[i] = true;
							queue[tail++] = i;
						}
					}
				}
			}
			// faces and edges join, corners do not: the 18 neighbours with one or two axes moved
			while (head < tail) {
				final PlannedBlock block = plan.blocks().get(queue[head++]);
				for (int du = -1; du <= 1; du++) {
					for (int dy = -1; dy <= 1; dy++) {
						for (int dv = -1; dv <= 1; dv++) {
							final int moved = Math.abs(du) + Math.abs(dy) + Math.abs(dv);
							if (moved == 0 || moved == 3) {
								continue;
							}
							final int i = cells.get(key(block.u() + du, block.y() + dy, block.v() + dv));
							if (i >= 0 && !joined[i]) {
								joined[i] = true;
								queue[tail++] = i;
							}
						}
					}
				}
			}
			int floating = 0;
			PlannedBlock example = null;
			for (final PlannedBlock block : plan.blocks()) {
				// a light with no body hangs on nothing and shows nothing
				if (!joined[cells.get(key(block.u(), block.y(), block.v()))] && !block.blockId().equals(PlanRoofs.CANOPY_LIGHT)) {
					floating++;
					if (example == null) {
						example = block;
					}
				}
			}
			if (floating == 0) {
				pass(Topic.GROUNDED, "No floating parts: all " + plan.blocks().size() + " blocks are joined to the ground");
			} else {
				fail(Topic.GROUNDED, floating + (floating == 1 ? " block is" : " blocks are") + " not joined to the ground, e.g. " + example.role()
						+ " at u=" + example.u() + " y=" + example.y() + " v=" + example.v(), "A part of the station would float: change the roof, size or look and plan again, and report the description if it keeps happening.");
			}
		}

		private void lighting() {
			if (!spec.hasBuilding()) {
				pass(Topic.LIGHTING, "No indoor areas, no lighting needed");
				return;
			}
			if (StationSite.covers(spec)) {
				roomLighting();
				return;
			}
			final List<int[]> lights = new ArrayList<>();
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role() == Role.LIGHT_PANEL || block.role() == Role.BUILDING_ROOF && block.blockId().contains("light")) {
					lights.add(new int[]{block.u(), block.y(), block.v()});
				}
				if (block.role() == Role.BRIDGE_DECK && block.blockId().contains("light")) {
					lights.add(new int[]{block.u(), block.y(), block.v()});
				}
			}
			if (lights.isEmpty()) {
				fail(Topic.LIGHTING, "The station building has no lights", "Choose another building size or look so the building gets lights, then plan again.");
				return;
			}
			int dark = 0;
			PlannedBlock example = null;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role() != Role.FLOOR || block.y() != StationGeometry.PLATFORM_Y) {
					continue;
				}
				if (!layout.indoor(block.u(), block.v())) {
					continue;
				}
				if (!standableAt(block.u(), block.y() + 1, block.v())) {
					continue;
				}
				boolean lit = false;
				for (final int[] light : lights) {
					if (Math.abs(light[0] - block.u()) + Math.abs(light[2] - block.v()) <= 4) {
						lit = true;
						break;
					}
				}
				if (!lit) {
					dark++;
					if (example == null) {
						example = block;
					}
				}
			}
			if (dark > 0) {
				fail(Topic.LIGHTING, dark + " indoor cells are too far from any light, e.g. u=" + example.u() + " v=" + example.v(), "Choose a smaller building or another look so every indoor spot is near a light.");
			} else {
				pass(Topic.LIGHTING, "Every indoor cell is near a light (" + lights.size() + " lights)");
			}
		}

		/** How far a lamp of level 15 lights: one more step and the floor is dark enough for mobs. */
		private static final int LAMP_REACH = 14;

		/** Every floor cell inside a measured station's rooms, on any storey, has a lamp near it. */
		private void roomLighting() {
			final Map<Long, List<PlannedBlock>> lamps = new HashMap<>();
			int count = 0;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role() == Role.LIGHT_PANEL || block.blockId().contains("lamp") || block.blockId().contains("light")) {
					lamps.computeIfAbsent(key(block.u() >> 4, block.y() >> 4, block.v() >> 4), k -> new ArrayList<>()).add(block);
					count++;
				}
			}
			int dark = 0;
			PlannedBlock example = null;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.role().flatFloor() && !block.role().platformFloor() && dug(block.u(), block.y() + 1, block.v()) && standableAt(block.u(), block.y() + 1, block.v()) && !lampNear(lamps, block)) {
					dark++;
					example = example == null ? block : example;
				}
			}
			if (dark > 0) {
				fail(Topic.LIGHTING, dark + " floor cells indoors are too far from any light, e.g. u=" + example.u() + " y=" + example.y() + " v=" + example.v(), "Report it with the station's name: a room of it needs another lamp.");
			} else {
				pass(Topic.LIGHTING, "Every room is lit (" + count + " lights)");
			}
		}

		private static boolean lampNear(Map<Long, List<PlannedBlock>> lamps, PlannedBlock floor) {
			for (int du = -1; du <= 1; du++) {
				for (int dy = -1; dy <= 1; dy++) {
					for (int dv = -1; dv <= 1; dv++) {
						for (final PlannedBlock lamp : lamps.getOrDefault(key((floor.u() >> 4) + du, (floor.y() >> 4) + dy, (floor.v() >> 4) + dv), List.of())) {
							if (Math.abs(lamp.u() - floor.u()) + Math.abs(lamp.y() - floor.y() - 1) + Math.abs(lamp.v() - floor.v()) <= LAMP_REACH) {
								return true;
							}
						}
					}
				}
			}
			return false;
		}

		private void furnishing() {
			if (!spec.hasBuilding()) {
				pass(Topic.FURNISHING, "No station building, no interior fitting needed");
				return;
			}
			boolean window = false;
			boolean gate = false;
			boolean board = false;
			boolean clock = false;
			boolean bench = false;
			for (final PlannedBlock block : plan.blocks()) {
				if (block.blockId().contains("booth_window")) {
					window = true;
				}
				if (block.role() == Role.GATE) {
					gate = true;
				}
				if (block.blockId().contains("concourse_board")) {
					board = true;
				}
				if (block.blockId().contains("clock")) {
					clock = true;
				}
				if (block.role() == Role.BENCH && (layout.indoor(block.u(), block.v()) || StationSite.covers(spec) && dug(block.u(), block.y() + 1, block.v()))) {
					bench = true;
				}
			}
			final List<String> missing = new ArrayList<>();
			if (!window) {
				missing.add("ticket window");
			}
			if (!gate && !StationSite.covers(spec)) { // a measured station has gates where the real one does
				missing.add("fare gates");
			}
			if (!board && spec.features().departureBoards()) {
				missing.add("departure board");
			}
			if (!clock) {
				missing.add("clock");
			}
			if (!bench && spec.furniture()) {
				missing.add("benches");
			}
			if (missing.isEmpty() && !gate) {
				pass(Topic.FURNISHING, "Ticket window, departure boards, clock and benches fitted; no fare gates, as at the real station");
			} else if (missing.isEmpty()) {
				pass(Topic.FURNISHING, spec.features().departureBoards() ? "Ticket window, fare gates, departure boards, clock and benches fitted"
						: "Ticket window, fare gates, clock and benches fitted (departure boards switched off)");
			} else {
				fail(Topic.FURNISHING, "The station building is missing " + String.join(", ", missing), "Choose a bigger building (city or grand) so the ticket office, gates, boards and benches have room.");
			}
		}

		/**
		 * The blocks planning rules asked for but an earlier rule had already taken. These used to vanish silently; the audit
		 * names the most frequent so a player (or the generator's author) can see what the plan lost and where.
		 */
		private void skippedBlocks() {
			final List<Map.Entry<String, Integer>> top = new ArrayList<>(plan.skippedByBlock().entrySet());
			if (top.isEmpty()) {
				pass(Topic.SKIPPED, "Every block a rule placed found its cell; nothing was skipped");
				return;
			}
			top.sort(Map.Entry.<String, Integer>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()));
			final StringBuilder names = new StringBuilder();
			for (int i = 0; i < Math.min(5, top.size()); i++) {
				final Map.Entry<String, Integer> entry = top.get(i);
				names.append(i == 0 ? "" : ", ").append(shortId(entry.getKey())).append(" ×").append(entry.getValue());
			}
			int total = 0;
			for (final int count : plan.skippedByBlock().values()) {
				total += count;
			}
			pass(Topic.SKIPPED, total + (total == 1 ? " block was" : " blocks were") + " skipped where an earlier rule had taken the cell: " + names
					+ " (the earlier block stays; nothing is broken)");
		}

		/** A block id without its namespace, for a compact audit line. */
		private static String shortId(String blockId) {
			final int colon = blockId.indexOf(':');
			return colon < 0 ? blockId : blockId.substring(colon + 1);
		}

		/**
		 * Whether a platform holds a whole formation of about {@link StationGeometry#CAR_LENGTH}-block cars, the way a real
		 * platform is dimensioned for its trains. A platform between formations is a warning, not a failure: MTR accepts it,
		 * but trains will not stop with every door on the platform.
		 */
		private void trainFit() {
			if (faces.isEmpty()) {
				return;
			}
			int shortest = Integer.MAX_VALUE;
			for (final Face face : faces) {
				shortest = Math.min(shortest, face.length());
			}
			final int cars = StationGeometry.cars(shortest);
			final int spare = StationGeometry.trainSpare(shortest, cars);
			if (shortest < StationGeometry.MIN_TRAIN_PLATFORM) {
				pass(Topic.TRAIN_LENGTH, "The shortest platform is " + shortest + " blocks, shorter than a 2-car train ("
						+ StationGeometry.MIN_TRAIN_PLATFORM + "): only a short train stops here");
			} else if (Math.abs(spare) > StationGeometry.CAR_LENGTH / 2) {
				pass(Topic.TRAIN_LENGTH, "The shortest platform is " + shortest + " blocks, between a " + cars + "-car formation ("
						+ cars * StationGeometry.CAR_LENGTH + " blocks) and a " + (cars + 1) + "-car one ("
						+ (cars + 1) * StationGeometry.CAR_LENGTH + "): aim for a whole number of cars so every door opens");
			} else {
				pass(Topic.TRAIN_LENGTH, "Platforms of " + shortest + " blocks hold a " + cars + "-car formation ("
						+ cars * StationGeometry.CAR_LENGTH + " blocks, " + (spare >= 0 ? spare + " to spare" : Math.abs(spare) + " short") + ")");
			}
		}

		/** The country's platform height and the layout the plan uses for it; MTR fixes the boarding level itself. */
		private void platformHeight() {
			final StationFeatures.PlatformHeight height = StationFeatures.PlatformHeight.of(spec);
			final double built = 1.0 / StationGeometry.BLOCKS_PER_METRE;
			pass(Topic.PLATFORM_HEIGHT, height.label() + " platforms (" + String.format(java.util.Locale.ROOT, "%.2f m", height.metres())
					+ " above the rail); MTR fixes the boarding level at one block (" + String.format(java.util.Locale.ROOT, "%.2f m", built)
					+ "), and " + (spec.tactile() ? "the tactile warning is part of the edge paving" : "no tactile warning was asked for"));
		}

		/**
		 * How far the plan is from the real station its name matches, in the numbers the research sheets measured: tracks, platform
		 * length and platform width. Reported as a pass with signed deviations; the source of truth is the ATA-research sheet, so
		 * a generated station scaled down or capped is shown as the deviation it is, not hidden.
		 */
		private void realFit() {
			final MeasuredStation real = MeasuredStation.of(spec.name());
			if (real == null) {
				return;
			}
			final StringBuilder message = new StringBuilder(real.label()).append(" measured: ");
			final StringBuilder built = new StringBuilder("built: ");
			boolean any = false;
			if (real.tracks() > 0) {
				message.append(any ? ", " : "").append(real.tracks()).append(" tracks");
				built.append(any ? ", " : "").append(spec.trackCount()).append(" tracks (").append(deviation(spec.trackCount(), real.tracks())).append(')');
				any = true;
			}
			if (real.lengthMetres() > 0) {
				final double metres = spec.platformLength() / StationGeometry.BLOCKS_PER_METRE;
				message.append(any ? ", " : "").append(real.lengthMetres()).append(" m platform");
				built.append(any ? ", " : "").append(Math.round(metres)).append(" m (").append(deviation(metres, real.lengthMetres())).append(')');
				any = true;
			}
			if (real.widthMetres() > 0) {
				final double metres = spec.platformWidth() / StationGeometry.BLOCKS_PER_METRE;
				message.append(any ? ", " : "").append(String.format(java.util.Locale.ROOT, "%.1f m", real.widthMetres())).append(" platform width");
				built.append(any ? ", " : "").append(String.format(java.util.Locale.ROOT, "%.1f m", metres)).append(" (")
						.append(deviation(metres, real.widthMetres())).append(')');
				any = true;
			}
			if (!any) {
				pass(Topic.REAL, real.label() + " has a research sheet, but its sources give no track or platform dimensions to compare");
				return;
			}
			pass(Topic.REAL, message.append("; ").append(built).toString());
		}

		/** A signed percentage deviation from a measured value, or "0%" when it matches. */
		private static String deviation(double built, double measured) {
			final int percent = (int) Math.round((built - measured) * 100 / measured);
			return percent > 0 ? "+" + percent + "%" : percent == 0 ? "0%" : percent + "%";
		}

		private Result size() {
			int top = 0;
			for (final PlannedBlock block : plan.blocks()) {
				top = Math.max(top, block.y());
			}
			final int width = layout.width();
			final int length = layout.vMax() - layout.vMin() + 1;
			final int height = top + 1;
			pass(Topic.SIZE, width + " wide x " + length + " long x " + height + " high");
			return new Result(checks, faces, access, width, length, height);
		}

		private static String join(List<Integer> numbers) {
			final StringBuilder text = new StringBuilder();
			for (int i = 0; i < numbers.size(); i++) {
				if (i > 0) {
					text.append(i == numbers.size() - 1 ? " and " : ", ");
				}
				text.append(numbers.get(i));
			}
			return text.toString();
		}
	}
}
