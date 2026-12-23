package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.StationPlanner.*;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * A median station (SEPTA's Spring Garden on the Market-Frankford Line, Jah 11-30): one island between two tracks in a highway's
 * rail median, the highway carried on a deck over the cross street. Under the deck beside the street, at street level, is the
 * fare hall: a glazed front with the door onto the footway, ticket machines, the gate line, and past it a lift and two flights of
 * stairs with a landing up through the deck into the island. The deck spans the opening across the whole highway (the
 * carriageways either side of the median included), on girders, between two abutment walls. The station is the median exactly
 * ({@link StationGeometry#MEDIAN_SIDE}): its outer columns are the road's barriers, which the road built, so it plans nothing
 * on them above the deck. Everything under the deck is dug, so the site survey asks for terrain approval.
 * <p>
 * The street runs across the station (along u) from {@link #STREET_FROM} for {@link #STREET_WIDTH} rows; the hall follows it.
 * The deck is {@link StationOptions#deckRise()} blocks over the street: the street's surface is at {@code y = -deckRise}.
 * <p>
 * One layer of {@link Planning}: the layers extend one another in order, from {@code PlanState} down to {@code Planning}, and
 * share one set of planned cells.
 */
abstract class PlanMedian extends PlanSubSurface {

	/** First row of the cross street's opening under the deck. */
	static final int STREET_FROM = 6;
	/** Rows of the cross street under the deck: two lanes each way and a footway either side. */
	static final int STREET_WIDTH = 20;
	/** Rows of the fare hall from its glazed front to its back wall. */
	static final int HALL_LENGTH = 20;
	/** Every this many columns a girder runs under the deck across the street. */
	static final int GIRDER_PITCH = 3;
	/** Rows of the stair's middle landing. */
	static final int LANDING = 2;

	static final String DECK_SLAB = "aurelia_transit_architecture:metro_pale_concrete";
	static final String ABUTMENT = "aurelia_transit_architecture:munich_board_formed_concrete";

	PlanMedian(StationSpec spec) {
		super(spec);
	}

	/** The street's surface under the deck, local y. */
	int streetFloor() {
		return -spec.options().deckRise();
	}

	/** The cross street's last row; the hall's glazed front stands on the next. */
	static int streetTo() {
		return STREET_FROM + STREET_WIDTH - 1;
	}

	/** The hall's glazed front row. */
	static int hallFront() {
		return streetTo() + 1;
	}

	/** The hall's back wall row. */
	static int hallBack() {
		return hallFront() + HALL_LENGTH;
	}

	/** The gate line's row: a third of the way into the hall, the ticket machines in front of it. */
	static int gateRow() {
		return hallFront() + 7;
	}

	/** The lift's door row, just past the gates. */
	static int liftDoor() {
		return gateRow() + 3;
	}

	/** The stair's first step, past the lift and its landing. */
	static int stairFoot() {
		return liftDoor() + 6;
	}

	/** The median's first column (the road's barrier): the carriageway before it is the road's. An elevated deck's first column. */
	int medianFrom() {
		return elevated() ? 0 : StationGeometry.MEDIAN_CARRIAGEWAY;
	}

	/** The median's last column (the road's other barrier). An elevated deck's last column. */
	int medianTo() {
		return layout.width() - 1 - (elevated() ? 0 : StationGeometry.MEDIAN_CARRIAGEWAY);
	}

	/** True for an elevated station: the whole station on the deck, piers under it, a stair and a lift up to every platform. */
	boolean elevated() {
		return spec.options().elevated();
	}

	/** The platforms the hall's stairs and lifts come up to: the median's one island, or every platform of an elevated deck. */
	List<TrackLayout.PlatformBand> stairBands() {
		return elevated() ? layout.platforms() : List.of(island());
	}

	/** True when this station's deck and hall are planned here: a median station's one island, or any elevated station. */
	boolean deckStation() {
		return elevated() || spec.options().median() && layout.platforms().size() == 1;
	}

	/** The island the stairs and the lift come up into. */
	TrackLayout.PlatformBand island() {
		return layout.platforms().get(0);
	}

	/** The stair's two columns: the island's middle, one in from its centre so a column line and the lift share the rest. */
	int stairColumn() {
		return stairColumn(island());
	}

	/** A platform's stair columns: an island's as {@link #stairColumn()}, a side platform's against its back. */
	static int stairColumn(TrackLayout.PlatformBand band) {
		return band.island() || !band.trackLeft() ? band.uMin() + 2 : band.uMax() - 3;
	}

	/**
	 * Planned first, like an underpass: the lift and the stairs, so the deck, the track bed and the platform floor leave their
	 * shafts open.
	 */
	void median() {
		if (!deckStation()) {
			return;
		}
		final StylePalette.Building b = palette.building();
		final int floor = streetFloor();
		final Carve carve = new Carve(new Box(medianFrom(), floor, layout.vMin(), medianTo(), StationGeometry.WALK_Y + 4, layout.vMax()));
		for (final TrackLayout.PlatformBand band : stairBands()) {
			stairAndLift(carve, stairColumn(band), b, floor);
		}
		extraHeadroom.addAll(carve.runs());
	}

	/** One platform's way up from the hall: the lift (step-free), then the stair behind it. */
	private void stairAndLift(Carve carve, int c0, StylePalette.Building b, int floor) {
		// the lift: doors at the hall's floor and the island's, the car rising through the deck
		if (spec.stepFree()) {
			deepLift(carve, c0, liftDoor(), 1, new int[]{floor + 1, StationGeometry.WALK_Y}, b.wall());
			// the car's pit under the hall's doors is the lift's, not the hall floor's
			for (int c = c0; c <= c0 + 1; c++) {
				for (int v = liftDoor() + 1; v <= liftDoor() + 2; v++) {
					air.add(new Cell(c, floor, v));
				}
				// and the two rows in front of its doors, on the island and in the hall, stay free to wait and step out on
				for (final int stop : new int[]{floor + 1, StationGeometry.WALK_Y}) {
					for (int v = liftDoor() - 2; v <= liftDoor() - 1; v++) {
						for (int h = stop; h <= stop + 2; h++) {
							keepClear(c, h, v);
						}
					}
				}
			}
		}
		stairs(c0, b);
	}

	/**
	 * Two flights with a landing from the hall's floor up through the deck into the island, climbing +v: the steps, a solid
	 * stringer under each, walls either side, and a rail round the opening in the island. Dug clear above every step.
	 */
	void stairs(int c, StylePalette.Building b) {
		final int floor = streetFloor();
		// up to the island's floor: the top step stands in it, so the last stride onto the platform is a step, not a ledge
		final int steps = StationGeometry.PLATFORM_Y - floor;
		final int first = (steps + 1) / 2;
		final LocalDir up = LocalDir.PLUS_V;
		// the walking surface's y and row of every row of the stair, foot to top: a step, or a landing at its flight's height
		int y = floor;
		int v = stairFoot();
		int done = 0;
		while (done < steps) {
			final boolean landing = done == first && v < stairFoot() + first + LANDING;
			if (!landing) {
				y++;
				done++;
			}
			for (int u = c; u <= c + 1; u++) {
				for (int h = y + 1; h <= y + 3; h++) {
					keepClear(u, h, v);
					if (h == -1 || h == -2) {
						holes.add(new Cell(u, h, v));
					}
				}
				// dug out up to the island's floor, which the opening replaces over the last steps
				if (y < StationGeometry.PLATFORM_Y) {
					extraHeadroom.add(new Box(u, y + 1, v, u, Math.min(y + 3, StationGeometry.PLATFORM_Y), v));
				}
				put(landing ? Role.FLOOR : Role.STAIR, u, y, v, up, landing ? b.deck() : b.stair());
				for (int h = floor; h < y; h++) {
					put(Role.WALL, u, h, v, up, b.trim());
				}
			}
			for (final int u : new int[]{c - 1, c + 2}) {
				for (int h = floor + 1; h < StationGeometry.PLATFORM_Y; h++) {
					put(Role.WALL, u, h, v, up, b.interiorWall());
				}
				// the rail along the opening, where the island's floor is cut away beside it
				if (y + 3 >= StationGeometry.PLATFORM_Y) {
					put(Role.RAILING, u, StationGeometry.WALK_Y, v, u < c ? LocalDir.MINUS_U : LocalDir.PLUS_U);
				}
			}
			// across the opening's low end, where the island's floor still stands over the steps
			if (y + 3 == StationGeometry.PLATFORM_Y - 1) {
				for (int u = c; u <= c + 1; u++) {
					put(Role.RAILING, u, StationGeometry.WALK_Y, v, LocalDir.MINUS_V);
				}
			}
			v++;
		}
		// the foot: kept clear in front of the first step
		for (int u = c; u <= c + 1; u++) {
			for (int h = floor + 1; h <= floor + 3; h++) {
				keepClear(u, h, stairFoot() - 1);
			}
			// and the top: two rows on the island to step off onto, which no column, bench or bin may take
			for (int off = stairTop(); off <= stairTop() + 1; off++) {
				for (int h = StationGeometry.WALK_Y; h <= StationGeometry.WALK_Y + 2; h++) {
					keepClear(u, h, off);
				}
			}
		}
	}

	/** The row past the stair's top step, where it comes out on the island. */
	int stairTop() {
		return stairFoot() + (StationGeometry.PLATFORM_Y - streetFloor()) + LANDING;
	}

	/**
	 * Planned after the platforms and the track bed: the deck under them over the street and the hall, the girders and the
	 * abutments, the opening dug under it, and the hall's shell and fit-out.
	 */
	void medianDeck() {
		if (!deckStation()) {
			return;
		}
		final StylePalette.Building b = palette.building();
		final int floor = streetFloor();
		final int w = layout.width();
		final int from = STREET_FROM - 1;
		final int to = hallBack();
		// the deck: the median's own two layers (the track bed's and the slab) and, under the carriageways, the slab under the
		// road's surface, which the road built
		for (int u = 0; u < w; u++) {
			final boolean median = u >= medianFrom() && u <= medianTo();
			for (int v = from; v <= to; v++) {
				if (median && !taken(u, -1, v)) {
					put(Role.TRACK_BED, u, -1, v, LocalDir.PLUS_V, DECK_SLAB);
				}
				if (!taken(u, -2, v) && (median || v <= streetTo() + 1)) {
					put(Role.BUILDING_ROOF, u, -2, v, LocalDir.PLUS_V, DECK_SLAB);
				}
			}
		}
		// the girders under the deck across the street, and the abutment walls either side of it, the hall's front between
		for (int u = 0; u < w; u++) {
			if (Math.floorMod(u - medianFrom() - 1, GIRDER_PITCH) == 0) {
				for (int v = STREET_FROM; v <= streetTo(); v++) {
					put(Role.BUILDING_ROOF, u, -3, v, LocalDir.PLUS_V, GIRDER);
				}
			}
			final boolean median = u >= medianFrom() && u <= medianTo();
			for (int h = floor; h <= -3; h++) {
				put(Role.WALL, u, h, STREET_FROM - 1, LocalDir.PLUS_V, ABUTMENT);
				if (!median) {
					put(Role.WALL, u, h, streetTo() + 1, LocalDir.MINUS_V, ABUTMENT);
				}
			}
		}
		// the street's opening, dug
		extraHeadroom.add(new Box(0, floor + 1, STREET_FROM, w - 1, -3, streetTo()));
		hall(b, floor);
		if (elevated()) {
			viaduct(floor);
		}
	}

	/** Rows between an elevated deck's bents. */
	static final int BENT_EVERY = 12;
	/** Columns between the piers of one bent. */
	static final int PIER_EVERY = 8;

	/**
	 * An elevated station's deck over the whole of its length, past the street and the hall: the track bed's layer and the
	 * slab, carried every {@link #BENT_EVERY} rows by a bent (piers from the ground to a girder across under the slab).
	 */
	private void viaduct(int floor) {
		final int w = layout.width();
		// a hall roof's vault springs from the deck's edges: a column up each parapet to it at every hall row
		final Set<Integer> rows = spec.roof() == RoofType.HALL ? new HashSet<>(hallRows()) : Set.of();
		for (final int v : rows) {
			for (final int u : new int[]{0, w - 1}) {
				int low = StationGeometry.WALK_Y;
				while (low <= StationGeometry.CANOPY_Y + 40 && !taken(u, low, v)) {
					low++;
				}
				if (low > StationGeometry.CANOPY_Y + 40 || low == StationGeometry.WALK_Y || taken(u, StationGeometry.PLATFORM_Y, v)) {
					continue;
				}
				// the column's foot is the parapet's own floor
				put(Role.FLOOR, u, StationGeometry.PLATFORM_Y, v, LocalDir.PLUS_V, DECK_SLAB);
				for (int y = StationGeometry.WALK_Y; y < low - 1; y++) {
					put(Role.COLUMN, u, y, v, LocalDir.PLUS_V);
				}
				put(Role.COLUMN_CAP, u, low - 1, v, LocalDir.PLUS_V);
			}
		}
		for (int v = layout.vMin(); v <= layout.vMax(); v++) {
			for (int u = 0; u < w; u++) {
				if (!taken(u, -1, v)) {
					put(Role.TRACK_BED, u, -1, v, LocalDir.PLUS_V, DECK_SLAB);
				}
				if (!taken(u, -2, v)) {
					put(Role.BUILDING_ROOF, u, -2, v, LocalDir.PLUS_V, DECK_SLAB);
				}
			}
			// the parapets: a concrete wall chest high along both edges, past the outer tracks' room
			for (final int u : new int[]{0, w - 1}) {
				for (int y = 0; y <= 1; y++) {
					if (!taken(u, y, v)) {
						put(Role.WALL, u, y, v, LocalDir.PLUS_V, DECK_SLAB);
					}
				}
			}
			// no bent where the abutment, the street and the hall already carry the deck
			if (Math.floorMod(v - layout.vMin(), BENT_EVERY) != 0 || v >= STREET_FROM - 1 && v <= hallBack()) {
				continue;
			}
			for (int u = 0; u < w; u++) {
				if (!taken(u, -3, v)) {
					put(Role.BUILDING_ROOF, u, -3, v, LocalDir.PLUS_V, GIRDER);
				}
				if (u == 0 || u == w - 1 || u % PIER_EVERY == 0) {
					for (int h = floor; h < -3; h++) {
						if (!taken(u, h, v)) {
							put(Role.WALL, u, h, v, LocalDir.PLUS_V, ABUTMENT);
						}
					}
				}
			}
		}
	}

	/**
	 * The fare hall under the deck: its floor, side and back walls, the glazed front onto the street's footway with a door in
	 * its middle, lights under the deck, the gate line, ticket machines, the name over the door and the pylon beside it.
	 */
	void hall(StylePalette.Building b, int floor) {
		final int u0 = medianFrom();
		final int u1 = medianTo();
		final int front = hallFront();
		final int back = hallBack();
		final int top = -3;
		// the door, the gates and the name: in line with the median's stair, or in the middle of an elevated deck's hall
		final int uc = elevated() ? (u0 + u1) / 2 : stairColumn() + 1;
		final int doorHalf = 2;
		final String tile = undergroundTile();
		extraHeadroom.add(new Box(u0 + 1, floor + 1, front + 1, u1 - 1, top, back - 1));
		for (int u = u0; u <= u1; u++) {
			for (int v = front; v <= back; v++) {
				if (!taken(u, floor, v)) {
					put(Role.FLOOR, u, floor, v, LocalDir.PLUS_V, b.floor());
				}
				final boolean side = u == u0 || u == u1;
				for (int h = floor + 1; h <= top; h++) {
					if (v == front) {
						final boolean door = Math.abs(u - uc) <= doorHalf && h <= floor + 3;
						if (door) {
							keepClear(u, h, v);
						} else if (!taken(u, h, v)) {
							put(side || h == top ? Role.WALL : Role.WINDOW, u, h, v, LocalDir.MINUS_V, side || h == top ? b.trim() : ARCH_GLASS);
						}
					} else if ((side || v == back) && !taken(u, h, v)) {
						put(Role.WALL, u, h, v, side ? (u == u0 ? LocalDir.PLUS_U : LocalDir.MINUS_U) : LocalDir.MINUS_V, tile);
					}
				}
			}
		}
		// lights under the deck, clear of the stair and the lift
		for (int u = u0 + 1; u < u1; u++) {
			for (int v = front + 1; v < back; v++) {
				if (Math.floorMod(u + v, LIGHT_EVERY) == 0 && !taken(u, top, v) && freeColumn(u, floor + 1, top, v)) {
					put(Role.LIGHT_PANEL, u, top, v, LocalDir.PLUS_V, b.light());
				}
			}
		}
		// the gate line across the hall, the wide gate in front of the stair and the lift; fenced to both side walls
		final int gateV = gateRow();
		final int half = 3;
		for (int u = u0 + 1; u < u1; u++) {
			final int dx = u - uc;
			if (Math.abs(dx) <= half) {
				final String kind = Math.abs(dx) == half ? "kind=end" : dx == 0 ? "kind=wide" : "kind=gate";
				gate(u, floor + 1, gateV, LocalDir.MINUS_V, kind, dx > 0, LocalDir.MINUS_V);
			} else {
				fence(u, floor + 1, gateV, LocalDir.MINUS_V);
			}
		}
		// ticket machines against the side walls in front of the gates
		for (int i = 0; i < 2; i++) {
			ticketMachine(u0 + 1, floor + 1, gateV - 2 - 2 * i, LocalDir.PLUS_U);
			ticketMachine(u1 - 1, floor + 1, gateV - 2 - 2 * i, LocalDir.MINUS_U);
		}
		// the name over the door and the entrance pylon beside it, on the street's side
		final String name = spec.name().isEmpty() ? "Station" : spec.name();
		for (int u = uc - doorHalf; u <= uc + doorHalf; u++) {
			if (at(u, floor + 4, front) != null && at(u, floor + 4, front - 1) == null) {
				putText(Role.FIXTURE, u, floor + 4, front - 1, LocalDir.MINUS_V, PlanFitOut.LETTERING, name);
			}
		}
		putText(Role.FIXTURE, uc + doorHalf + 2, floor + 1, front - 1, LocalDir.MINUS_V, PYLON, "NONE:" + name);
		put(Role.FIXTURE, uc + doorHalf + 2, floor + 2, front - 1, LocalDir.MINUS_V, PYLON, "half=upper");
	}
}
