package com.aureliatransit.architecture.station;

import java.util.ArrayList;
import java.util.List;

import static com.aureliatransit.architecture.station.StationPlanner.*;

/**
 * The line and network signs ported from StationSticker (see {@code CREDITS.md}): a line diagram strip hung over each
 * platform and a network map board on a concourse or hall wall. Both draw themselves in the game from MTR's routes, so the
 * plan only places them. Planned last before the freehand shapes, into cells the station left free, so a plan without them
 * is the plan it was before.
 * One layer of {@link Planning}: the layers extend one another in order, from {@code PlanState} down to {@code Planning}, and
 * share one set of planned cells.
 */
abstract class PlanLineSigns extends PlanAirport {

	static final String LINE_DIAGRAM_ID = PlanState.LINE_DIAGRAM;
	static final String NETWORK_MAP_ID = PlanState.NETWORK_MAP;
	/** The longest strip, in blocks: about six metres, as over a London Underground platform. */
	static final int LINE_DIAGRAM_MAX = 6;
	/** The shortest strip worth hanging: shorter, its stops can't be read. */
	static final int LINE_DIAGRAM_MIN = 4;
	/** The network map board's width in blocks. */
	static final int NETWORK_MAP_WIDTH = 3;

	PlanLineSigns(StationSpec spec) {
		super(spec);
	}

	/**
	 * A line diagram over each platform, along it in the platform's middle column, hung under the canopy or hall roof at the
	 * height the departure screens hang, as near the platform's middle as it fits (the screens and name signs there keep their
	 * cells), four to six blocks long. Under open sky there is nothing to hang it from, so an open platform gets none. An island's two faces each show
	 * the line of the track on their side; a side platform's both show its own.
	 */
	void lineDiagrams() {
		if (!spec.features().lineDiagrams()) {
			return;
		}
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			int u = (band.uMin() + band.uMax()) / 2;
			if (isEdge(band, u)) {
				u = backColumn(band);
			}
			if (isEdge(band, u) || !inScreenReach(u)) {
				continue;
			}
			final LocalDir front = band.island() ? LocalDir.MINUS_U : towardTrack(band);
			hangLineDiagram(band, u, front);
		}
	}

	private boolean hangLineDiagram(TrackLayout.PlatformBand band, int u, LocalDir front) {
		final int middle = (band.vFrom() + band.vTo()) / 2;
		for (int length = LINE_DIAGRAM_MAX; length >= LINE_DIAGRAM_MIN; length--) {
			for (int d = 0; d <= band.length(); d++) {
				for (final int start : d == 0 ? new int[]{middle - length / 2} : new int[]{middle - length / 2 + d, middle - length / 2 - d}) {
					final int y = stripHeight(band, u, start, length);
					if (y < 0) {
						continue;
					}
					// joined as the blocks join in the world, so the rods over the ends are shaped from the strip they hang over
					final int right = ConcourseFit.dv(clockwise(front));
					for (int v = start; v < start + length; v++) {
						final boolean joinsRight = v + right >= start && v + right < start + length;
						final boolean joinsLeft = v - right >= start && v - right < start + length;
						put(Role.FIXTURE, u, y, v, front, LINE_DIAGRAM_ID, "left=" + joinsLeft + ",right=" + joinsRight);
					}
					// a rod down to each end where the roof is a cell above, landing on the stub on the strip's outer side
					dropRod(u, y, start);
					dropRod(u, y, start + length - 1);
					return true;
				}
			}
		}
		return false;
	}

	/**
	 * The height a strip over {@code v0 .. v0 + length - 1} in column {@code u} hangs at, or -1 where it doesn't fit: past the
	 * platform's ends, by a stair or over a taken cell. Under a canopy or a low hall it hangs a cell under the lowest ceiling
	 * over it, two to four cells over the platform, where the ceiling is never more than a cell higher along it; under a roof
	 * too high for that (a grand hall's) it hangs four cells up on rods from each end. Under open sky it doesn't fit.
	 */
	private int stripHeight(TrackLayout.PlatformBand band, int u, int v0, int length) {
		if (v0 < band.vFrom() + 1 || v0 + length - 1 > band.vTo() - 1) {
			return -1;
		}
		for (int v = v0; v < v0 + length; v++) {
			if (nearStairs(band, v) || !band.runs(v)) {
				return -1;
			}
		}
		final int low = underLowCeiling(u, v0, length);
		return low >= 0 ? low : underHighRoof(u, v0, length);
	}

	private int underLowCeiling(int u, int v0, int length) {
		int lowest = Integer.MAX_VALUE;
		for (int v = v0; v < v0 + length; v++) {
			final int ceiling = ceiling(u, v);
			if (ceiling < 0) {
				return -1;
			}
			lowest = Math.min(lowest, ceiling);
		}
		final int y = lowest - 1;
		if (y < StationGeometry.WALK_Y + 2 || y > StationGeometry.WALK_Y + 4) {
			return -1;
		}
		for (int v = v0; v < v0 + length; v++) {
			if (ceiling(u, v) > lowest + 1 || taken(u, y, v) || cleared(u, y, v)) {
				return -1;
			}
		}
		for (final int end : new int[]{v0, v0 + length - 1}) {
			if (ceiling(u, end) == y + 2 && taken(u, y + 1, end)) {
				return -1;
			}
		}
		return y;
	}

	/** Four cells up, where every cell of the strip has a roof, beam or rib a rod can reach above it with nothing between. */
	private int underHighRoof(int u, int v0, int length) {
		final int y = StationGeometry.WALK_Y + 4;
		for (int v = v0; v < v0 + length; v++) {
			if (taken(u, y, v) || cleared(u, y, v) || ceilingAbove(u, y, v) < y + 2) {
				return -1;
			}
		}
		return y;
	}

	/**
	 * One network map board, three blocks wide, at eye height on a solid wall of the station's hall, concourse or ticket hall
	 * (never a platform's or an underpass corridor's), the one nearest the fare gates where there are gates. A wall is solid
	 * where it stands three cells high from the walking level, as the poster cases want it; the cells in front of it must be
	 * free and under a roof.
	 */
	void networkMap() {
		if (!spec.features().networkMap()) {
			return;
		}
		final List<Cell> gates = new ArrayList<>();
		for (final PlannedBlock block : cells.values()) {
			if (block.role() == Role.GATE) {
				gates.add(new Cell(block.u(), block.y(), block.v()));
			}
		}
		Spot best = null;
		for (final PlannedBlock wall : cells.values()) {
			if (wall.role() != Role.WALL) {
				continue;
			}
			for (final LocalDir out : LocalDir.values()) {
				final Spot spot = mapSpot(wall, out, gates);
				if (spot != null && (best == null || spot.compareTo(best) < 0)) {
					best = spot;
				}
			}
		}
		if (best == null) {
			return;
		}
		final LocalDir along = clockwise(best.out());
		for (int i = 0; i < NETWORK_MAP_WIDTH; i++) {
			put(Role.FIXTURE, best.u() + ConcourseFit.du(along) * i, best.y(), best.v() + ConcourseFit.dv(along) * i, best.out(), NETWORK_MAP_ID);
		}
	}

	/** Where a board would start, the board's first cell in front of {@code wall} at its walking level's eye height, or null. */
	private Spot mapSpot(PlannedBlock wall, LocalDir out, List<Cell> gates) {
		// the wall cell is the one at the walking level; the board hangs one above it
		final int walk = wall.y();
		final int y = walk + 1;
		final LocalDir along = clockwise(out);
		for (int i = 0; i < NETWORK_MAP_WIDTH; i++) {
			final int wu = wall.u() + ConcourseFit.du(along) * i;
			final int wv = wall.v() + ConcourseFit.dv(along) * i;
			final int u = wu + ConcourseFit.du(out);
			final int v = wv + ConcourseFit.dv(out);
			for (int h = walk; h <= walk + 2; h++) {
				final PlannedBlock solid = at(wu, h, wv);
				if (solid == null || solid.role() != Role.WALL) {
					return null;
				}
			}
			final PlannedBlock floor = at(u, walk - 1, v);
			if (floor == null || !floor.role().flatFloor() || floor.role().platformFloor() || taken(u, walk, v) || taken(u, y, v)
					|| cleared(u, walk, v) || cleared(u, y, v) || !covered(u, y, v) || inPassage(u, y, v)
					|| taken(u + ConcourseFit.du(out), walk, v + ConcourseFit.dv(out))) { // room to stand and read it
				return null;
			}
		}
		final int middleU = wall.u() + ConcourseFit.du(along) + ConcourseFit.du(out);
		final int middleV = wall.v() + ConcourseFit.dv(along) + ConcourseFit.dv(out);
		int distance = 0;
		if (!gates.isEmpty()) {
			distance = Integer.MAX_VALUE;
			for (final Cell gate : gates) {
				distance = Math.min(distance, Math.abs(gate.u() - middleU) + Math.abs(gate.v() - middleV) + 4 * Math.abs(gate.y() - walk));
			}
		}
		return new Spot(distance, wall.u() + ConcourseFit.du(out), y, wall.v() + ConcourseFit.dv(out), out);
	}

	/** True inside an underpass corridor, which stays a clear walkway. */
	private boolean inPassage(int u, int y, int v) {
		for (final Box passage : passages) {
			if (passage.contains(u, y, v)) {
				return true;
			}
		}
		return false;
	}

		/** True when a roof, deck or slab is over (u, y, v) within a storey. */
	private boolean covered(int u, int y, int v) {
		for (int h = y + 1; h <= y + StationGeometry.UPPER_FLOOR_Y; h++) {
			final PlannedBlock block = at(u, h, v);
			if (block != null && block.role().covers()) {
				return true;
			}
		}
		return false;
	}

	/** A board's first cell and the way it faces, ordered nearest the gates first, then by place, so the choice is stable. */
	private record Spot(int distance, int u, int y, int v, LocalDir out) implements Comparable<Spot> {
		@Override
		public int compareTo(Spot other) {
			if (distance != other.distance) {
				return Integer.compare(distance, other.distance);
			}
			if (y != other.y) {
				return Integer.compare(y, other.y);
			}
			if (u != other.u) {
				return Integer.compare(u, other.u);
			}
			if (v != other.v) {
				return Integer.compare(v, other.v);
			}
			return out.compareTo(other.out);
		}
	}
}
