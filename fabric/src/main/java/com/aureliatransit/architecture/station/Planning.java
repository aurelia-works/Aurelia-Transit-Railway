package com.aureliatransit.architecture.station;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import static com.aureliatransit.architecture.station.StationPlanner.*;

/**
 * Signs, mezzanine, forecourt, car park, and the final plan.
 * One layer of {@link Planning}: the layers extend one another in order, from {@code PlanState} down to {@code Planning}, and
 * share one set of planned cells.
 */
final class Planning extends PlanLineSigns {

	Planning(StationSpec spec) {
		super(spec);
	}

	/**
	 * Wayfinding in the footbridge corridors (both, with a far bridge): a direction sign hung from the roof over the head of each platform's stair
	 * ("Platform 2" with a down arrow, both faces readable along the corridor), and where the corridor meets the station
	 * building an exit sign facing the platforms. Hung at the top of the corridor, so the walkway keeps three blocks of
	 * headroom. A sign's text is "ARROW:destination"; the build writes it into the sign.
	 */
	void wayfinding() {
		// underground, the bridge is only its deck in the ceiling: nothing to hang a sign from
		if (!site.bridge() || spec.options().underground()) {
			return;
		}
		final int y = StationGeometry.BUILDING_ROOF_Y - 1;
		for (final StationLayout bridge : far == null ? List.of(site) : List.of(site, far)) {
			for (final TrackLayout.PlatformBand band : bridge.bridgeBands(layout)) {
				final List<StationLayout.Flight> flights = bridge.flights(band);
				if (band.number() <= 0 || flights.isEmpty() || layout.platformNumbers(band).isEmpty()) {
					continue;
				}
				final List<Integer> columns = flights.get(0).columns();
				if (putText(Role.FIXTURE, columns.get(columns.size() / 2), y, bridge.bridgeV(), LocalDir.MINUS_U, HANGING_SIGN,
						"DOWN:" + TrackLayout.platformsText(layout.platformNumbers(band)))) {
					dropRod(columns.get(columns.size() / 2), y, bridge.bridgeV());
				}
			}
		}
		if (site.building()) {
			final int from = site.platformWall(layout);
			putText(Role.FIXTURE, from + 1, y, site.bridgeV(), LocalDir.PLUS_U, EXIT_SIGN, "NONE:Way out");
			dropRod(from + 1, y, site.bridgeV());
		}
	}

	/** Boards, letters, clocks and signs that are fixed flat to the wall behind them. */
	private static final Set<String> WALL_FIXED = Set.of(PlanFitOut.LETTER, PlanFitOut.SHOP_SIGN, PlanFurniture.CONCOURSE_BOARD, Landmarks.CLOCK_FACE,
			"aurelia_transit_architecture:wall_digital_clock");

	/**
	 * Something solid behind whatever is fixed flat to a wall. Where the wall is glazed there its pane, which is thin and in
	 * the middle of its block, would leave the fixing in the air, so that pane becomes a panel of the building's trim.
	 * Planned last, on the walls as planned.
	 */
	void wallFixings() {
		for (final PlannedBlock block : List.copyOf(cells.values())) {
			if (!WALL_FIXED.contains(block.blockId()) && !block.state().contains("wall=true")) {
				continue;
			}
			final Cell behind = new Cell(block.u() - du(block.front()), block.y(), block.v() - dv(block.front()));
			if (!isPane(behind)) {
				continue;
			}
			// the panel goes the width of its window, as a transom: one cell of it looked like a pane left out
			final int alongU = Math.abs(dv(block.front()));
			final int alongV = Math.abs(du(block.front()));
			int from = 0;
			int to = 0;
			while (to - from <= WINDOW_WIDTH && isPane(new Cell(behind.u() + alongU * (from - 1), behind.y(), behind.v() + alongV * (from - 1)))) {
				from--;
			}
			while (to - from <= WINDOW_WIDTH && isPane(new Cell(behind.u() + alongU * (to + 1), behind.y(), behind.v() + alongV * (to + 1)))) {
				to++;
			}
			// a glass wall with no bars has no window to span
			final boolean window = to - from < WINDOW_WIDTH;
			for (int i = window ? from : 0; i <= (window ? to : 0); i++) {
				final PlannedBlock pane = at(behind.u() + alongU * i, behind.y(), behind.v() + alongV * i);
				cells.put(new Cell(pane.u(), pane.y(), pane.v()),
						new PlannedBlock(pane.u(), pane.y(), pane.v(), Role.WALL, palette.building().trim(), pane.front(), "", ""));
			}
		}
	}

	/** The widest window a wall fixing's panel spans. */
	private static final int WINDOW_WIDTH = 6;

	private boolean isPane(Cell cell) {
		final PlannedBlock block = cells.get(cell);
		return block != null && block.role() == Role.WINDOW;
	}

	void nameSigns() {
		if (spec.name().isEmpty()) {
			return;
		}
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			if (hasSideLanes(band) && stretchSigns(band)) {
				continue;
			}
			// a row of three where one fits in any column; on a short platform full of stairs and a lift, two, else one
			rows:
			for (int n = 3; n >= 1; n--) {
				if (band.island()) {
					// one row down the middle: the signs are double-sided, so it reads from both tracks; where stairs, a lift
					// or a walkway fill the middle column, the one beside it
					final int middle = (band.uMin() + band.uMax()) / 2;
					for (final int u : new int[]{middle, middle + 1, middle - 1}) {
						if (!inEdgeZone(band, u) && u >= band.uMin() && u <= band.uMax() && signRow(band, u, LocalDir.MINUS_U, n)) {
							break rows;
						}
					}
				} else if (!signBeside(band)) {
					// against the back, else a column further in where the back is walled (an underpass stair, a building)
					final int step = towardTrack(band) == LocalDir.PLUS_U ? 1 : -1;
					for (int u = backColumn(band), k = 0; k < 3 && !inEdgeZone(band, u) && u >= band.uMin() && u <= band.uMax(); u += step, k++) {
						if (signRow(band, u, towardTrack(band), n)) {
							break rows;
						}
					}
				} else {
					break;
				}
			}
		}
	}

	/** Platforms at least this long get their track numbers again over each quarter. */
	static final int SECTION_MIN = 40;

	/**
	 * A Dutch platform (NS, ProRail) carries its track numbers over each section, so a passenger reads them from any door of a
	 * long train: past the pair by the footbridge ({@link #numberSigns}), a pair hung under the roof at each quarter point.
	 * Only where the footbridge numbers the platforms at all; the name stays one row per platform ({@link #nameSigns}).
	 */
	void sectionSigns() {
		if (spec.style() != StationStyle.DUTCH || !site.bridge()) {
			return;
		}
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			if (band.length() < SECTION_MIN || !site.served().contains(band.number())) {
				continue;
			}
			final List<Integer> numbers = layout.platformNumbers(band);
			final int mid = (band.uMin() + band.uMax()) / 2;
			for (final int quarter : new int[]{1, 3}) {
				final int v = band.vFrom() + band.length() * quarter / 4;
				if (numbers.size() == 2) {
					numberSignIn(band, mid, band.uMin(), v, numbers.get(0));
					numberSignIn(band, mid + 1, band.uMax(), v, numbers.get(1));
				} else if (numbers.size() == 1) {
					numberSignIn(band, band.uMin(), band.uMax(), v, numbers.get(0));
				}
			}
		}
	}

	/**
	 * A long Dutch island repeats its name board at each quarter, as NS does, so the name reads from any door of a train. Fixtures
	 * carrying the name, beside the platform's one {@link Role#NAME_SIGN} row; moved along up to six rows to find free cells.
	 */
	void sectionNameBoards() {
		if (spec.name().isEmpty() || spec.style() != StationStyle.DUTCH || !site.bridge()) {
			return;
		}
		final String sign = palette.blockId(Role.NAME_SIGN);
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			if (!band.island() || band.length() < SECTION_MIN || hasSideLanes(band)) {
				continue;
			}
			final int middle = (band.uMin() + band.uMax()) / 2;
			for (final int quarter : new int[]{1, 3}) {
				final int at = band.vFrom() + band.length() * quarter / 4 - 1;
				shifts:
				for (final int d : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4, 5, -5, 6, -6}) {
					final int v = at + d;
					if (v < band.vFrom() || v + 2 > band.vTo()) {
						continue;
					}
					for (int i = 0; i < 3; i++) {
						if (taken(middle, StationGeometry.WALK_Y, v + i) || atStairFoot(band, middle, v + i) || nameSignNear(middle, v + i)) {
							continue shifts;
						}
					}
					for (int i = 0; i < 3; i++) {
						putText(Role.FIXTURE, middle, StationGeometry.WALK_Y, v + i, LocalDir.MINUS_U, sign, spec.name());
					}
					break;
				}
			}
		}
	}

	/** True within four rows of a name sign row already planned at that column. */
	private boolean nameSignNear(int u, int v) {
		for (int d = -4; d <= 4; d++) {
			final PlannedBlock block = cells.get(new Cell(u, StationGeometry.WALK_Y, v + d));
			if (block != null && block.text().equals(spec.name())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A Dutch footbridge carries the station name on its outer face over each track, so it reads from the platform ends and
	 * from a train running in. The board hangs flat on a solid panel in the top glass row of both long walls ({@code wall=true}: no legs). A
	 * fixture, not a {@link Role#NAME_SIGN}: the platform rows stay one per platform.
	 */
	void bridgeNameBoards() {
		if (spec.name().isEmpty() || spec.style() != StationStyle.DUTCH || !site.bridge()
				|| spec.options().underground()) {
			return;
		}
		final int y = StationGeometry.BUILDING_ROOF_Y - 1;
		final String sign = palette.blockId(Role.NAME_SIGN);
		for (final LocalDir out : new LocalDir[]{LocalDir.MINUS_V, LocalDir.PLUS_V}) {
			final int wall = site.bridgeV() + (out == LocalDir.MINUS_V ? -bridgeWall() : bridgeWall());
			final int face = wall + (out == LocalDir.MINUS_V ? -1 : 1);
			for (final TrackLayout.Track track : layout.tracks()) {
				boolean fits = true;
				for (int u = track.u() - 1; u <= track.u() + 1; u++) {
					final PlannedBlock block = cells.get(new Cell(u, y, wall));
					fits &= block != null && block.role() == Role.WINDOW && !taken(u, y, face);
				}
				if (!fits) {
					continue;
				}
				for (int u = track.u() - 1; u <= track.u() + 1; u++) {
					putText(Role.FIXTURE, u, y, face, out, sign, spec.name(), "wall=true");
				}
			}
		}
	}

	/**
	 * An island with side lanes: a row of three down the middle strip of every other travelator stretch, beside the walkways
	 * rather than at the foot of the stairs where people come down (Jah, 10-20). Moved along up to four where a bench is
	 * there already; true if any row was placed.
	 */
	boolean stretchSigns(TrackLayout.PlatformBand band) {
		final int middle = (band.uMin() + band.uMax()) / 2;
		final List<int[]> stretches = travelatorStretches.getOrDefault(band, List.of());
		boolean placed = false;
		for (int i = 0; i < stretches.size(); i += 2) {
			final int[] s = stretches.get(i);
			final int start = (s[0] + s[1]) / 2 - 1;
			for (final int d : new int[]{0, 1, -1, 2, -2, 3, -3, 4, -4}) {
				final int v = start + d;
				if (v >= s[0] && v + 2 <= s[1] && placeRow(band, middle, v, LocalDir.MINUS_U, 3)) {
					placed = true;
					break;
				}
			}
		}
		return placed;
	}

	/**
	 * True when a side platform backs onto one that already has its name signs: the two backs touch with nothing between,
	 * and the signs are double-sided, so the row already there reads from this track too. A second row beside it read as
	 * two signs stacked.
	 */
	boolean signBeside(TrackLayout.PlatformBand band) {
		final int u = backColumn(band);
		for (final Map.Entry<Cell, PlannedBlock> entry : cells.entrySet()) {
			final Cell cell = entry.getKey();
			if (entry.getValue().role() == Role.NAME_SIGN && cell.u() != u && Math.abs(cell.u() - u) <= 2
					&& cell.v() >= band.vFrom() && cell.v() <= band.vTo()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Three signs side by side along v, centred on the platform's middle; shifted along v until the cells are free. Shifts
	 * run towards the platform end first and, if the end is reached, back towards its start. False if there is no room.
	 */
	boolean signRow(TrackLayout.PlatformBand band, int u, LocalDir front, int n) {
		final int start = band.vFrom() + band.length() / 2 - n / 2;
		for (int v = start; v + n - 1 <= band.vTo(); v++) {
			if (placeRow(band, u, v, front, n)) {
				return true;
			}
		}
		for (int v = start - 1; v >= band.vFrom(); v--) {
			if (placeRow(band, u, v, front, n)) {
				return true;
			}
		}
		return false;
	}

	boolean placeRow(TrackLayout.PlatformBand band, int u, int v, LocalDir front, int n) {
		for (int i = 0; i < n; i++) {
			// never across the foot of a stair: a sign there walled in whoever came down it
			if (taken(u, StationGeometry.WALK_Y, v + i) || atStairFoot(band, u, v + i)) {
				return false;
			}
		}
		for (int i = 0; i < n; i++) {
			put(Role.NAME_SIGN, u, StationGeometry.WALK_Y, v + i, front);
		}
		return true;
	}

	/** A car park: a kerb, a run of bays, a lane, a central planter, a lane and a second run of bays, across PARKING_DEPTH cells. */
	static final int LOT_HALF = 14;

	static final int LOT_BAY = 4;

	static final int LOT_PITCH = 3;

	static final String LOT_PAVING = "aurelia_transit_architecture:platform_paving_light";

	static final String LOT_MARK = "aurelia_transit_architecture:platform_paving_dark";

	static final String LOT_KERB = "aurelia_transit_architecture:bus_curb";

	static final String LOT_HEDGE = "minecraft:oak_leaves";

	/** The way from a hub's door across its forecourt is this far either side of the door, in cells. */
	static final int FORECOURT_WAY = 2;

	/** Half the width of the paved way from the head building's door across the forecourt: never narrower than the door. */
	private int forecourtWay() {
		return Math.max(FORECOURT_WAY, headEntranceHalf());
	}

	/** The width of a hub's bus island. */
	static final int FORECOURT_ISLAND = 3;

	/** Taxi bays: how many, how wide and how long. */
	static final int FORECOURT_BAYS = 3;

	static final String EXIT_SIGN = "aurelia_transit_architecture:exit_sign";

	/** Rows of a terminus forecourt's drop-off lay-by, between its kerb and the street. */
	static final int TERMINUS_LAY_BY = 4;

	static final int FORECOURT_BAY = 3;

	static final int FORECOURT_BAY_LENGTH = 5;

	static final String FORECOURT_STOP_SIGN = "aurelia_transit_architecture:bus_stop_sign";

	static final String TRAM_TRACK = "aurelia_transit_architecture:tram_track";

	static final String TRAM_STOP_SIGN = "aurelia_transit_architecture:tram_stop_sign";

	/** A hub's tram stop: rows from the forecourt's start of the track's centre line and of the platform's kerb. */
	static final int TRAM_CENTRE = 8;

	static final int TRAM_EDGE = TRAM_CENTRE - StationGeometry.EDGE_OFFSET;

	static final String FORECOURT_TIMETABLE = "aurelia_transit_architecture:bus_timetable_case";

	static final String LOT_TRUNK = "minecraft:oak_log";

	static final String LOT_BOLLARD = "aurelia_transit_architecture:bollard";

	/** A cycle stand: a post and a rail beside it, from the station fence and bollard blocks. */
	static final String LOT_STAND_POST = "aurelia_transit_architecture:bollard";

	static final String LOT_STAND_RAIL = "aurelia_transit_architecture:station_fence";

	/** The drop-off reaches this far either side of the door, in cells. */
	static final int LOT_DROP_OFF = 4;

	/** Pairs of cycle stands in the row by the kerb. */
	static final int LOT_CYCLE_ROWS = 5;

	/** A tree every this many cells along the planter. */
	static final int LOT_TREE_PITCH = 8;

	/** u of the building's entrance apron (its two ramp cells on the street side): past a car park band when there is one. */
	int apronU() {
		return StationGeometry.lotDepth(spec);
	}

	/** u of the building's street wall: a car park stands in front of it (see {@link StationGeometry#PARKING_DEPTH}). */
	int streetWall() {
		return apronU() + StationGeometry.APRON;
	}

	/**
	 * A surface car park in front of the street wall (the "parking" / "car park" word): a kerb along the street edge, two runs
	 * of bays with their heads and separators marked out, a lane either side of a central planter, and a driveway onto the
	 * street at the entrance. Built from the platform paving and bus kerb blocks already in the mod (and vanilla leaves for
	 * the planter). It fills the band the layout leaves in front of the building ({@link StationGeometry#PARKING_DEPTH}
	 * cells, u = 0..depth-1), so nothing stands outside the footprint.
	 */
	/**
	 * A hub's forecourt, past the head building's entrance ramps: paving to the street kerb, a pedestrian way from the door, a taxi
	 * rank on one side (three marked bays with a bollard at the head of each) and a bus interchange on the other (a kerbed island
	 * with a walk-in waiting shelter, stop signs and a timetable case, and a marked carriageway beside it). Built from the paving,
	 * bus kerb, bus kit and bollard blocks already in the mod; there is no taxi sign block. With the "tram" word a tram stop takes
	 * the taxi rank's side (see {@link #tramStop}).
	 */
	/** Rows either side of a mezzanine's centre line where its benches stand, facing out over the tracks. */
	static final int MEZZANINE_BENCH_ROW = 2;

	/** A pair of benches and a bin every this many cells along a mezzanine. */
	static final int MEZZANINE_BENCH_PITCH = 8;

	/**
	 * A mezzanine's furnishing (the "mezzanine" / "upper concourse" word; the footbridge pass builds its wide deck, walls, roof
	 * and edge piers): benches with a bin in two rows either side of the centre line, facing out through the glass over the
	 * tracks, kept clear of every stair and lift opening, and a hanging departure screen over the centre line at each end.
	 * There is no lower concourse: the ticket hall stays in the building.
	 */
	void mezzanine() {
		if (!spec.mezzanine() || !site.bridge()) {
			return;
		}
		final int vB = site.bridgeV();
		final int from = site.building() ? site.platformWall(layout) + 1 : site.deckFrom();
		final int to = site.deckTo();
		final Set<Integer> openings = new HashSet<>();
		for (final TrackLayout.PlatformBand band : site.bridgeBands(layout)) {
			for (final StationLayout.Flight flight : site.flights(band)) {
				openings.addAll(opening(band, flight));
			}
		}
		for (final PlannedBlock block : cells.values()) {
			// lift doors on the deck
			if (block.y() == StationGeometry.UPPER_WALK_Y && Math.abs(block.v() - vB) == bridgeWall() && block.role() != Role.WINDOW) {
				openings.add(block.u());
			}
		}
		final int y = StationGeometry.UPPER_WALK_Y;
		// the first clear spot from each pitch mark on: a pair and its bin with a cell free of openings either side
		for (int u = from + 2; u + 2 <= to - 2; u++) {
			boolean clear = true;
			for (int du = -1; du <= 3; du++) {
				clear &= !openings.contains(u + du);
			}
			if (!clear) {
				continue;
			}
			final int at = u;
			u += MEZZANINE_BENCH_PITCH - 1;
			for (final int side : new int[]{-1, 1}) {
				final int v = vB + side * MEZZANINE_BENCH_ROW;
				if (taken(at, y, v) || taken(at + 1, y, v) || taken(at + 2, y, v)) {
					continue;
				}
				final LocalDir front = side < 0 ? LocalDir.MINUS_V : LocalDir.PLUS_V;
				put(Role.BENCH, at, y, v, front);
				put(Role.BENCH, at + 1, y, v, front);
				put(Role.BIN, at + 2, y, v, front);
			}
		}
		final int screenY = StationGeometry.BUILDING_ROOF_Y - 1;
		for (final int u : new int[]{from + 1, to - 1}) {
			if (!taken(u, screenY, vB)) {
				put(Role.FIXTURE, u, screenY, vB, u == to - 1 ? LocalDir.MINUS_U : LocalDir.PLUS_U, HANGING_PIDS);
			}
		}
	}

	void forecourt() {
		if (!layout.terminus() || layout.forecourtDepth() <= 0) {
			return;
		}
		if (!spec.hub()) {
			if (spec.parking()) {
				terminusForecourt();
			}
			return;
		}
		final int u0 = layout.headFrom();
		final int u1 = layout.headTo();
		final int door = headDoor();
		final int f0 = layout.forecourtFrom();
		final int f1 = layout.vMax();
		final int busKerb = door + forecourtWay() + FORECOURT_ISLAND + 1;
		final int taxiTo = door - forecourtWay() - 1;
		for (int u = u0; u <= u1; u++) {
			for (int v = f0; v <= f1; v++) {
				final int c = u - door;
				final int d = v - f0;
				final boolean way = Math.abs(c) <= forecourtWay() || d < 3;
				final boolean street = v == f1;
				String block = LOT_PAVING;
				LocalDir front = LocalDir.PLUS_V;
				if (street && !way) {
					// the kerb along the street, open where the pedestrian way meets it
					block = LOT_KERB;
				} else if (!way && c > 0 && u == busKerb && d >= 3 && d < f1 - f0) {
					block = LOT_KERB;
					front = LocalDir.PLUS_U;
				} else if (!way && c > 0 && u > busKerb) {
					// the bus carriageway
					block = LOT_MARK;
				} else if (!way && c < 0 && u <= taxiTo && spec.tram()) {
					// the tram stop: a platform to a kerb, the track's envelope in dark paving with the street track at its centre
					if (d == TRAM_EDGE) {
						block = LOT_KERB;
					} else if (d == TRAM_CENTRE && u < taxiTo) {
						block = TRAM_TRACK;
						front = LocalDir.PLUS_U;
					} else if (Math.abs(d - TRAM_CENTRE) <= StationGeometry.ENVELOPE_HALF_WIDTH) {
						block = LOT_MARK;
					}
				} else if (!way && c < 0 && u <= taxiTo) {
					// the taxi rank: bays of paving three wide, five long, between dark lines
					final int bay = (taxiTo - u) / (FORECOURT_BAY + 1);
					final boolean line = (taxiTo - u) % (FORECOURT_BAY + 1) == FORECOURT_BAY || d < 3 || d >= 3 + FORECOURT_BAY_LENGTH;
					block = bay < FORECOURT_BAYS && !line ? LOT_PAVING : LOT_MARK;
				}
				put(Role.FLOOR, u, StationGeometry.PLATFORM_Y - 1, v, front, block);
			}
		}
		if (spec.tram()) {
			tramStop(u0, taxiTo, f0);
		}
		// taxi rank: a bollard at the head of each bay
		for (int bay = 0; bay < FORECOURT_BAYS && !spec.tram(); bay++) {
			final int u = taxiTo - bay * (FORECOURT_BAY + 1) - FORECOURT_BAY / 2;
			if (u > u0) {
				put(Role.FIXTURE, u, StationGeometry.PLATFORM_Y, f0 + 2, LocalDir.PLUS_V, LOT_BOLLARD);
			}
		}
		// bus interchange: the island between the way and the kerb, a shelter on its way side facing the buses, signs at both ends
		if (busKerb < u1) {
			final int wall = door + forecourtWay() + 1;
			shelter(StationGeometry.PLATFORM_Y, wall, wall + 1, LocalDir.MINUS_U, f0 + 5, null, 0);
			put(Role.FIXTURE, wall + 2, StationGeometry.PLATFORM_Y, f0 + 3, LocalDir.MINUS_V, FORECOURT_STOP_SIGN);
			put(Role.FIXTURE, wall + 2, StationGeometry.PLATFORM_Y, f1 - 3, LocalDir.MINUS_V, FORECOURT_STOP_SIGN);
			put(Role.FIXTURE, wall, StationGeometry.PLATFORM_Y, f0 + 9, LocalDir.PLUS_U, FORECOURT_TIMETABLE);
		}
	}

	/**
	 * The tram stop on a hub's forecourt (the "tram" word), on the taxi rank's side: the track runs along the forecourt from its
	 * side edge, where the player carries the MTR rail on to the street, to a bollard by the pedestrian way. The floor pass lays
	 * the street track blocks and the kerb; this adds the shelter against the way's rows (glass, seats facing the track, roof),
	 * a stop sign at each end of the platform and a bollard at the track's end. The rail, its nodes and the stop's MTR platform
	 * are the player's to lay, as on the main tracks.
	 */
	void tramStop(int u0, int taxiTo, int f0) {
		final int y = StationGeometry.PLATFORM_Y;
		final int mid = (u0 + taxiTo) / 2 - SHELTER_LENGTH / 2;
		for (int i = 0; i < SHELTER_LENGTH; i++) {
			final int u = mid + i;
			put(Role.FIXTURE, u, y, f0 + 3, LocalDir.MINUS_V, SHELTER_GLASS);
			put(Role.FIXTURE, u, y + 1, f0 + 3, LocalDir.MINUS_V, SHELTER_GLASS);
			put(Role.FIXTURE, u, y, f0 + 4, LocalDir.MINUS_V, SHELTER_SEAT);
			put(Role.FIXTURE, u, y + 2, f0 + 3, LocalDir.MINUS_V, SHELTER_ROOF);
			put(Role.FIXTURE, u, y + 2, f0 + 4, LocalDir.MINUS_V, SHELTER_ROOF);
		}
		put(Role.FIXTURE, u0 + 1, y, f0 + TRAM_EDGE - 1, LocalDir.PLUS_U, TRAM_STOP_SIGN);
		put(Role.FIXTURE, taxiTo - 1, y, f0 + TRAM_EDGE - 1, LocalDir.MINUS_U, TRAM_STOP_SIGN);
		put(Role.FIXTURE, taxiTo, y, f0 + TRAM_CENTRE, LocalDir.MINUS_U, LOT_BOLLARD);
	}

	/**
	 * A terminus's forecourt ("parking"), past its head building: a paved way from the door to the street, a drop-off lay-by
	 * open to the street on one side behind a kerb with bollards, cycle stands on the other side, and a tree on each side.
	 */
	void terminusForecourt() {
		final int u0 = layout.headFrom();
		final int u1 = layout.headTo();
		final int door = headDoor();
		// past a bus station's band when there is one
		final int f0 = layout.forecourtFrom() + StationGeometry.busStationDepth(spec);
		final int f1 = layout.vMax();
		final int layBy = f1 - TERMINUS_LAY_BY;
		for (int u = u0; u <= u1; u++) {
			for (int v = f0; v <= f1; v++) {
				final int c = u - door;
				final boolean way = Math.abs(c) <= forecourtWay() || v - f0 < 2;
				String block = LOT_PAVING;
				LocalDir front = LocalDir.PLUS_V;
				if (!way && c < 0 && v == layBy) {
					// the kerb between the footway and the lay-by
					block = LOT_KERB;
				} else if (!way && c < 0 && v > layBy) {
					// the lay-by itself, open to the street
					block = LOT_MARK;
				} else if (v == f1 && !way) {
					block = LOT_KERB;
				}
				put(Role.FLOOR, u, StationGeometry.PLATFORM_Y - 1, v, front, block);
			}
		}
		// bollards along the lay-by kerb keep cars off the footway
		for (int u = door - forecourtWay() - 2; u > u0; u -= 3) {
			put(Role.FIXTURE, u, StationGeometry.PLATFORM_Y, layBy - 1, LocalDir.PLUS_V, LOT_BOLLARD);
		}
		// cycle stands: a post and a rail each, in two rows beside the way
		for (int u = door + forecourtWay() + 2; u < u1 - 1; u += 2) {
			put(Role.FIXTURE, u, StationGeometry.PLATFORM_Y, f0 + 3, LocalDir.PLUS_V, LOT_STAND_POST);
			put(Role.RAILING, u, StationGeometry.PLATFORM_Y, f0 + 4, LocalDir.PLUS_V, LOT_STAND_RAIL);
		}
		// a tree each side, clear of the lay-by and the stands
		for (final int[] at : new int[][]{{u0 + 2, f0 + 3}, {u1 - 2, f0 + 8}}) {
			if (at[0] > u0 && at[0] < u1 && Math.abs(at[0] - door) > forecourtWay() + 1 && at[1] < (at[0] < door ? layBy - 2 : f1 - 1)) {
				put(Role.FLOOR, at[0], StationGeometry.PLATFORM_Y - 1, at[1], LocalDir.PLUS_V, LOT_TRUNK, "axis=y");
				tree(at[0], at[1]);
			}
		}
	}

	void parking() {
		if (!spec.parking() || !spec.sideBuilding()) {
			return;
		}
		final int front = site.entranceV();
		final int vFrom = Math.max(layout.vMin(), front - LOT_HALF);
		final int vTo = Math.min(layout.vMax(), front + LOT_HALF);
		final int first = vFrom + 2;
		for (int a = 0; a < StationGeometry.PARKING_DEPTH; a++) {
			final boolean kerb = a == 0;
			final boolean bays = a >= 1 && a <= LOT_BAY || a >= LOT_BAY + 6;
			final boolean head = a == LOT_BAY + 1 || a == LOT_BAY + 5;
			final boolean lane = a == LOT_BAY + 2 || a == LOT_BAY + 4;
			final boolean planter = a == LOT_BAY + 3;
			for (int v = vFrom; v <= vTo; v++) {
				final boolean entrance = Math.abs(v - front) <= entranceHalf();
				final boolean end = v == vFrom || v == vTo;
				// the drop-off: the bays by the building's door are one plain forecourt, with no bay markings to park in
				final boolean dropOff = a >= LOT_BAY + 6 && Math.abs(v - front) <= LOT_DROP_OFF;
				// cycle parking: the bays at the street end of the lot, by the kerb
				final boolean cycles = a >= 1 && a <= 3 && v >= first && v < first + LOT_CYCLE_ROWS * 2;
				final boolean separator = bays && !dropOff && !cycles && Math.floorMod(v - vFrom, LOT_PITCH) == 0;
				final String block;
				String state = "";
				boolean tree = false;
				if (kerb && !entrance) {
					block = LOT_KERB;
				} else if (planter && !end && !entrance) {
					tree = Math.abs(v - front) > LOT_DROP_OFF && Math.floorMod(v - vFrom, LOT_TREE_PITCH) == LOT_TREE_PITCH / 2 && v > vFrom + 1 && v < vTo - 1;
					// a tree stands in its own cell of the planter; the hedge round it is leaves that stay (persistent, so they never decay)
					block = tree ? LOT_TRUNK : LOT_HEDGE;
					state = tree ? "axis=y" : "persistent=true";
				} else if (dropOff && !lane && !head) {
					block = LOT_PAVING;
				} else if (cycles) {
					block = LOT_PAVING;
				} else if (lane || head || end || separator) {
					block = LOT_MARK;
				} else {
					block = LOT_PAVING;
				}
				put(Role.FLOOR, a, StationGeometry.PLATFORM_Y - 1, v, LocalDir.MINUS_U, block, state);
				if (tree) {
					tree(a, v);
				}
				if (cycles && (a == 2 || a == 3) && Math.floorMod(v - first, 2) == 0) {
					// a stand: a post and a rail beside it, two cells long
					put(Role.FIXTURE, a, StationGeometry.PLATFORM_Y, v, LocalDir.PLUS_V, LOT_STAND_POST);
					put(Role.RAILING, a, StationGeometry.PLATFORM_Y, v + 1, LocalDir.PLUS_V, LOT_STAND_RAIL);
				}
			}
		}
		// bollards close the ends of the drop-off so nothing parks across the way to the door
		for (final int v : new int[]{front - LOT_DROP_OFF - 1, front + LOT_DROP_OFF + 1}) {
			if (v > vFrom && v < vTo) {
				put(Role.FIXTURE, StationGeometry.PARKING_DEPTH - 1, StationGeometry.PLATFORM_Y, v, LocalDir.PLUS_U, LOT_BOLLARD);
				put(Role.FIXTURE, LOT_BAY + 6, StationGeometry.PLATFORM_Y, v, LocalDir.PLUS_U, LOT_BOLLARD);
			}
		}
	}

	/** Cells along the kerb per bus bay: a 12 m bus and a cell to the next one. */
	static final int BUS_BAY = 13;
	/** Bus station columns out from the building's apron (see {@link StationGeometry#BUS_STATION_DEPTH}). */
	private static final int BUS_PLATFORM = 3;
	private static final int BUS_KERB = BUS_PLATFORM;
	private static final int BUS_LANE = BUS_KERB + 1;
	/** The dashed line between the bay lane and the running lane. */
	private static final int BUS_CENTRE = BUS_LANE + 3;
	/** A bus station shelter's length: longer than a stop's on the street. */
	private static final int BUS_SHELTER = 5;
	/** Half the width of a zebra away from the doorway. */
	private static final int BUS_ZEBRA_HALF = 2;

	/** The bays of a bus station: more for a bigger station building. */
	private int busBays() {
		return switch (spec.buildingScale()) {
			case COMPACT -> 2;
			case CITY -> 4;
			case GRAND -> 6;
		};
	}

	/**
	 * A bus station in front of the entrance (the "bus station" words), in the band the layout leaves past the apron: from the
	 * building out, a paved passenger platform, the bus kerb, the bay lane with each bay marked off, a dashed centre line and the
	 * through lane. Each bay, lettered from A, has a shelter (glass back to the building, seat facing the buses) and at its head
	 * a stop pole with the e-paper departure board at eye height and the lettered stop flag on top. In front of the doorway the
	 * kerb drops and a zebra crosses the carriageway, so the way in from the street stays straight.
	 */
	void busStation() {
		final int depth = StationGeometry.busStationDepth(spec);
		if (depth == 0) {
			return;
		}
		final boolean head = layout.terminus();
		final Front f = head ? headFront() : sideFront();
		final int apron = head ? StationGeometry.HEAD_APRON : StationGeometry.APRON;
		final int doorHalf = head ? headEntranceHalf() : entranceHalf();
		// x along the street wall, over the station's whole front
		final int xLo = head ? f.cu() - layout.headTo() : f.cv() - layout.vMax();
		final int xHi = head ? f.cu() - layout.headFrom() : f.cv() - layout.vMin();
		final int door = head ? f.cu() - headDoor() : 0;
		// the zebra crosses in front of the doorway, or at a terminus head's end when that leaves room for more bays
		final int besideDoor = (xHi - (door + doorHalf + 2) + 1) / BUS_BAY + (door - doorHalf - 2 - xLo + 1) / BUS_BAY;
		final int atEnd = (xHi - (xLo + 2 * BUS_ZEBRA_HALF + 2) + 1) / BUS_BAY;
		final boolean endZebra = head && atEnd > besideDoor;
		// the zebra at the doorway is as wide as it, so the way in stays straight; one at the end is a plain 5-wide crossing
		final int half = endZebra ? BUS_ZEBRA_HALF : doorHalf;
		final int x0 = endZebra ? xLo + half : door;
		final LocalDir out = f.dir(PlanLandmark.Dir.OUT);
		final LocalDir in = f.dir(PlanLandmark.Dir.IN);
		final int floorY = StationGeometry.PLATFORM_Y - 1;
		final int y = StationGeometry.PLATFORM_Y;
		// the bays, alternately past each side of the crossing, as many as fit
		final List<Integer> bays = new ArrayList<>();
		int right = x0 + half + 2;
		int left = x0 - half - 2 - BUS_BAY + 1;
		for (int i = 0; bays.size() < busBays() && i < 2 * busBays(); i++) {
			if (i % 2 == 0 && right + BUS_BAY - 1 <= xHi) {
				bays.add(right);
				right += BUS_BAY;
			} else if (i % 2 == 1 && left >= xLo) {
				bays.add(left);
				left -= BUS_BAY;
			}
		}
		java.util.Collections.sort(bays);
		for (int x = xLo; x <= xHi; x++) {
			final boolean crossing = Math.abs(x - x0) <= half;
			for (int k = 0; k < depth; k++) {
				final int z = -apron - 1 - k;
				final int u = f.u(x, z);
				final int v = f.v(x, z);
				if (taken(u, floorY, v)) {
					continue;
				}
				String block;
				LocalDir front = out;
				String state = "";
				if (k < BUS_KERB) {
					block = LOT_PAVING;
				} else if (k == BUS_KERB) {
					block = crossing ? LOT_PAVING : LOT_KERB;
				} else if (crossing) {
					// the zebra: white bars along the way across, a road's width apart
					block = Math.floorMod(x - x0, 2) == 0 ? SQUARE_ROAD_MARK : SQUARE_ROAD;
				} else if (k < BUS_CENTRE) {
					// the bay lane: a white line painted across it at each end of a bay, one line where two bays meet
					boolean end = false;
					for (final int bay : bays) {
						end |= x == bay || x == bay + BUS_BAY - 1 && !bays.contains(bay + BUS_BAY);
					}
					block = SQUARE_ROAD;
					state = end ? SQUARE_ROAD_LINE : "";
				} else if (k == BUS_CENTRE) {
					// the dashed centre line, painted along the street
					block = SQUARE_ROAD;
					front = f.dir(PlanLandmark.Dir.RIGHT);
					state = Math.floorMod(x - xLo, 6) < 2 ? SQUARE_ROAD_LINE : "";
				} else {
					block = SQUARE_ROAD;
				}
				put(Role.FLOOR, u, floorY, v, front, block, state);
			}
		}
		for (int i = 0; i < bays.size(); i++) {
			final int bay = bays.get(i);
			final String letter = String.valueOf((char) ('A' + i));
			// the shelter in the middle of the bay, or at its end away from the doorway so the way out stays clear
			int s0 = bay + (BUS_BAY - BUS_SHELTER) / 2;
			if (s0 <= door + doorHalf + 1 && s0 + BUS_SHELTER - 1 >= door - doorHalf - 1) {
				s0 = bay < door ? bay + 1 : bay + BUS_BAY - 1 - BUS_SHELTER;
			}
			for (int x = s0; x < s0 + BUS_SHELTER; x++) {
				final int z = -apron - 1;
				put(Role.FIXTURE, f.u(x, z), y, f.v(x, z), in, StationPlanner.SHELTER_GLASS);
				put(Role.FIXTURE, f.u(x, z), y + 1, f.v(x, z), in, StationPlanner.SHELTER_GLASS);
				put(Role.FIXTURE, f.u(x, z - 1), y, f.v(x, z - 1), in, StationPlanner.SHELTER_SEAT);
				put(Role.FIXTURE, f.u(x, z), y + 2, f.v(x, z), in, StationPlanner.SHELTER_ROOF);
				put(Role.FIXTURE, f.u(x, z - 1), y + 2, f.v(x, z - 1), in, StationPlanner.SHELTER_ROOF);
			}
			// the stop pole at the head of the bay, on the platform's edge row
			final int px = bay + BUS_BAY - 2;
			final int pz = -apron - BUS_PLATFORM;
			final int u = f.u(px, pz);
			final int v = f.v(px, pz);
			if (!taken(u, y, v) && !taken(u, y + 1, v) && !taken(u, y + 2, v)) {
				put(Role.FIXTURE, u, y, v, out, StationPlanner.LAMP_POLE);
				put(Role.FIXTURE, u, y + 1, v, in, BUS_DEPARTURES);
				putText(Role.FIXTURE, u, y + 2, v, out, FORECOURT_STOP_SIGN, "NONE:" + letter);
			}
		}
	}

	/** The e-paper departure board on a bus stop's pole. */
	static final String BUS_DEPARTURES = "aurelia_transit_architecture:bus_epaper_board";

	/**
	 * The street past a station square or along a bus station: the road editor's asphalt, its lines painted on it as the road
	 * editor paints them ({@link #SQUARE_ROAD_LINE}) and its zebra crossings' bars in white blocks.
	 */
	static final String SQUARE_ROAD = "stratos:asphalt";

	static final String SQUARE_ROAD_MARK = "minecraft:white_concrete";

	/**
	 * The state of an asphalt cell with a white line painted through its middle, along the way the cell faces. Asphalt has no
	 * such property, so the game's own state leaves it out; the build reads it and paints the line
	 * ({@code world.StreetPaint}).
	 */
	static final String SQUARE_ROAD_LINE = "stratos_paint=white_line";

	/** A Dutch cycle path: red asphalt between the kerb and the verge. */
	static final String SQUARE_CYCLE_PATH = "minecraft:red_terracotta";

	static final String SQUARE_VERGE = "minecraft:grass_block";

	/** A double-sided bike rack with a bike in it, front wheels clamped in the middle of the pair. */
	static final String BICYCLE_RACK = "aurelia_transit_architecture:bicycle_rack";

	/** Columns of the square, from its outer edge: the street, its kerb, the cycle path, the verge, the footway, the racks, the walk. */
	private static final int SQ_ROAD = 7;
	private static final int SQ_KERB = SQ_ROAD;
	private static final int SQ_CYCLE = SQ_KERB + 1;
	private static final int SQ_VERGE = SQ_CYCLE + 2;
	private static final int SQ_FOOTWAY = SQ_VERGE + 1;
	private static final int SQ_RACKS = SQ_FOOTWAY + 2;

	/** Rows between street trees, and the lamps halfway between them. */
	static final int SQUARE_TREE_PITCH = 10;

	/** Rows between the posts of the bike parking's roof. */
	static final int SQUARE_POST_PITCH = 8;

	/**
	 * A Dutch street entrance's station square ({@link StationGeometry#squareDepth}), in the columns before the street entrance,
	 * along the whole station: from the outer edge the street (two lanes and a dashed centre line), its kerb, a red cycle path,
	 * a grass verge with street trees and lamps, a footway, a double row of bikes in racks under a roof, and a walk along the
	 * entrance. Where each way up the entrance comes down, a crossing joins it all: a zebra over the street, a dropped kerb and
	 * paving through the verge and the racks to the ramp's foot.
	 */
	void stationSquare() {
		final int depth = StationGeometry.squareDepth(spec);
		final TrackLayout.PlatformBand street = site.street();
		if (depth == 0 || street == null) {
			return;
		}
		final java.util.Set<Integer> crossing = new java.util.HashSet<>();
		for (final int dir : layout.terminus() ? new int[]{-1} : new int[]{-1, 1}) {
			final int top = dir < 0 ? street.vFrom() : street.vTo();
			final PlannedBlock step = at(street.uMin() + 1, StationGeometry.PLATFORM_Y, top + dir);
			if (step != null && (step.role() == Role.RAMP_UPPER || step.role() == Role.RAMP_LOWER)) {
				final int foot = top + 3 * dir;
				for (int v = foot - 1; v <= foot + 1; v++) {
					crossing.add(v);
				}
			}
		}
		final int floorY = StationGeometry.PLATFORM_Y - 1;
		final int y = StationGeometry.PLATFORM_Y;
		final int vFrom = layout.vMin();
		final int vTo = layout.vMax();
		final int stop = busStopRow(crossing, vFrom, vTo);
		for (int v = vFrom; v <= vTo; v++) {
			final boolean across = crossing.contains(v);
			final int along = v - vFrom;
			for (int a = 0; a < depth; a++) {
				if (!free(a, floorY, v)) {
					continue;
				}
				String block = LOT_PAVING;
				LocalDir front = LocalDir.PLUS_V;
				String state = "";
				if (a < SQ_ROAD) {
					// the zebra's bars are white blocks; the dashed centre line is paint on the asphalt, along the street
					block = across && a % 2 == 0 ? SQUARE_ROAD_MARK : SQUARE_ROAD;
					state = !across && a == SQ_ROAD / 2 && along % 6 < 3 ? SQUARE_ROAD_LINE : "";
				} else if (a == SQ_KERB) {
					block = across ? LOT_PAVING : LOT_KERB;
					front = LocalDir.MINUS_U;
				} else if (a < SQ_VERGE) {
					block = SQUARE_CYCLE_PATH;
				} else if (a == SQ_VERGE && stop >= 0 && v >= stop - 1 && v < stop + SHELTER_LENGTH) {
					block = LOT_PAVING;
				} else if (a == SQ_VERGE && !across) {
					final boolean tree = along % SQUARE_TREE_PITCH == SQUARE_TREE_PITCH / 2 && clearOf(crossing, v, 2) && v > vFrom && v < vTo;
					block = tree ? LOT_TRUNK : SQUARE_VERGE;
					state = tree ? "axis=y" : "";
				} else if (a >= SQ_RACKS && a < SQ_RACKS + 2 && !across) {
					block = LOT_MARK;
				}
				put(Role.FLOOR, a, floorY, v, front, block, state);
				if (block.equals(LOT_TRUNK)) {
					tree(a, v);
				}
			}
			if (across) {
				continue;
			}
			// a lamp on the verge halfway between the trees
			if (along % SQUARE_TREE_PITCH == 0 && free(SQ_VERGE, y, v) && free(SQ_VERGE, y + 1, v) && free(SQ_VERGE, y + 2, v) && free(SQ_VERGE, y + 3, v)) {
				for (int h = y; h < y + 3; h++) {
					put(Role.FIXTURE, SQ_VERGE, h, v, LocalDir.PLUS_U, StationPlanner.LAMP_POLE);
				}
				put(Role.LAMP, SQ_VERGE, y + 3, v, LocalDir.PLUS_U);
			}
			// the bikes, back to back with their front wheels in the rack between them, under a roof on posts
			if (v > vFrom && v < vTo) {
				final boolean post = along % SQUARE_POST_PITCH == 0;
				for (int a = SQ_RACKS; a < SQ_RACKS + 2; a++) {
					if (free(a, y + 2, v)) {
						// the station canopy's own roof and lights, so the shelter reads as part of the station and the racks are lit at night
						final boolean light = a == SQ_RACKS && along % SQUARE_POST_PITCH == SQUARE_POST_PITCH / 2;
						put(Role.FIXTURE, a, y + 2, v, LocalDir.PLUS_U, palette.blockId(light ? Role.ROOF_LIGHT : Role.ROOF));
					}
					if (post && a == SQ_RACKS + 1) {
						if (free(a, y, v) && free(a, y + 1, v)) {
							put(Role.FIXTURE, a, y, v, LocalDir.PLUS_U, StationPlanner.LAMP_POLE);
							put(Role.FIXTURE, a, y + 1, v, LocalDir.PLUS_U, StationPlanner.LAMP_POLE);
						}
					} else if (free(a, y, v)) {
						put(Role.FIXTURE, a, y, v, a == SQ_RACKS ? LocalDir.PLUS_U : LocalDir.MINUS_U, BICYCLE_RACK);
					}
				}
			}
		}
		busStop(stop);
	}

	/**
	 * The square's bus stop, nearest the middle of the station: a shelter on the verge with its glass back to the footway and its
	 * seat facing the street, and the stop's sign on a post on the verge just before it. Placed after the rest of the square,
	 * between a lamp and a tree and clear of the crossings.
	 */
	private void busStop(int stop) {
		if (stop < 0) {
			return;
		}
		final int y = StationGeometry.PLATFORM_Y;
		if (shelter(y, SQ_FOOTWAY, SQ_VERGE, LocalDir.PLUS_U, stop, null, 0)) {
			// the stop's plate at the top of a post, so it reads over the shelter roof from up the street
			put(Role.FIXTURE, SQ_VERGE, y, stop - 1, LocalDir.MINUS_U, StationPlanner.LAMP_POLE);
			put(Role.FIXTURE, SQ_VERGE, y + 1, stop - 1, LocalDir.MINUS_U, StationPlanner.LAMP_POLE);
			put(Role.FIXTURE, SQ_VERGE, y + 2, stop - 1, LocalDir.MINUS_U, FORECOURT_STOP_SIGN);
		}
	}

	/** The first row of the bus stop's shelter: rows 2 to 4 after a lamp, so it stands between a lamp and a tree; -1 if none fits. */
	private int busStopRow(java.util.Set<Integer> crossing, int vFrom, int vTo) {
		final int mid = (vFrom + vTo) / 2;
		for (int d = 0; d <= (vTo - vFrom) / 2; d++) {
			for (final int v : new int[]{mid - d, mid + d}) {
				final int along = v - vFrom;
				if (along % SQUARE_TREE_PITCH == 2 && v - 1 > vFrom && v + SHELTER_LENGTH < vTo && clearOf(crossing, v + 1, 3)) {
					return v;
				}
			}
		}
		return -1;
	}

	private static boolean clearOf(java.util.Set<Integer> rows, int v, int gap) {
		for (int d = -gap; d <= gap; d++) {
			if (rows.contains(v + d)) {
				return false;
			}
		}
		return true;
	}

	/** A tree in the planter: a trunk four high (the first block is the planter cell itself) and a crown of leaves round its top. */
	void tree(int a, int v) {
		for (int y = StationGeometry.PLATFORM_Y; y <= StationGeometry.PLATFORM_Y + 3; y++) {
			put(Role.FIXTURE, a, y, v, LocalDir.PLUS_V, LOT_TRUNK, "axis=y");
		}
		final int top = StationGeometry.PLATFORM_Y + 3;
		for (int da = -1; da <= 1; da++) {
			for (int dv = -1; dv <= 1; dv++) {
				if (da != 0 || dv != 0) {
					put(Role.FIXTURE, a + da, top, v + dv, LocalDir.PLUS_V, LOT_HEDGE, "persistent=true");
				}
				put(Role.FIXTURE, a + da, top + 1, v + dv, LocalDir.PLUS_V, LOT_HEDGE, "persistent=true");
			}
		}
	}

	/**
	 * Where two walls meet (a corner, or a wall butting into another), a window becomes a solid post in the building's
	 * trim. Most window blocks are thin (a panel in the middle of the cell, or a pane), so at a corner their edge showed
	 * as a sliver and the corner looked open; a full glass block at a corner had no frame. Decided on the walls as
	 * planned, so one post never turns its neighbour into another.
	 */
	void cornerPosts() {
		final String post = palette.building().trim();
		final List<PlannedBlock> corners = new ArrayList<>();
		for (final PlannedBlock block : cells.values()) {
			if (block.role() != Role.WINDOW) {
				continue;
			}
			final boolean alongU = wallAt(block.u() - 1, block.y(), block.v()) || wallAt(block.u() + 1, block.y(), block.v());
			final boolean alongV = wallAt(block.u(), block.y(), block.v() - 1) || wallAt(block.u(), block.y(), block.v() + 1);
			if (alongU && alongV) {
				corners.add(block);
			}
		}
		for (final PlannedBlock block : corners) {
			cells.put(new Cell(block.u(), block.y(), block.v()), new PlannedBlock(block.u(), block.y(), block.v(), Role.WALL, post, block.front(), "", ""));
		}
	}

	/** The handrails a stair's rail is laid in, and the sloped rail each becomes there (see {@link #stairRails}). */
	static final Map<String, String> STAIR_RAILS = Map.of("aurelia_transit_architecture:handrail", "aurelia_transit_architecture:stair_handrail",
			"aurelia_transit_architecture:ns_handrail", "aurelia_transit_architecture:ns_stair_handrail");
	/** The fewest handrails, landing included, that make a climb: a stair, not a rail that only steps up once. */
	private static final int CLIMB = 3;

	/**
	 * Turns the handrails that climb a stair, one block up for each block along, into one sloped rail (the stepped rail read
	 * as a saw). A climb is a run of handrails, none with another stacked on it, each one up and one along from the last;
	 * every one but the top slopes, facing up the stair: the foot with a newel post, the last running on level into the top
	 * one, which stays the landing's level rail. Planned before {@link #edgeRailings}, on the rails as the stairs laid them.
	 */
	void stairRails() {
		final List<PlannedBlock> sloped = new ArrayList<>();
		for (final PlannedBlock block : cells.values()) {
			if (climbRail(block.u(), block.y(), block.v()) == null) {
				continue;
			}
			for (final LocalDir up : LocalDir.values()) {
				final int below = climbLength(block, up, -1);
				final int above = climbLength(block, up, 1);
				// a flight that ends against a wall has no landing rail to run into: its rail slopes to its last step
				final boolean landing = !onStair(block.u() + above * du(up), block.y() + above, block.v() + above * dv(up));
				if (above == 0 && (landing || below == 0) || below + above + 1 < CLIMB) {
					continue;
				}
				final String part = above == 1 && landing ? "top" : below == 0 ? "bottom" : "middle";
				sloped.add(new PlannedBlock(block.u(), block.y(), block.v(), block.role(), STAIR_RAILS.get(block.blockId()), up, block.text(),
						"kind=" + part + ",edge=" + stairRailEdge(block, up)));
				break;
			}
		}
		for (final PlannedBlock block : sloped) {
			cells.put(new Cell(block.u(), block.y(), block.v()), block);
		}
	}

	/**
	 * The side of its block a climb rail stands on, as {@link #edgeRailings} will stand the landing's rail: over the drop to
	 * one side of the stair (left or right, looking up it), or in the middle for a railing that never moves to an edge.
	 */
	private String stairRailEdge(PlannedBlock block, LocalDir up) {
		final LocalDir right = RailEdges.clockwise(up);
		if (EDGE_RAILINGS.contains(block.blockId()) && drop(block, right) != drop(block, right.opposite())) {
			return drop(block, right) ? "right" : "left";
		}
		// beside its foot, or a wall, there is no drop: the outer side is the one the flight does not go on to
		final boolean stairRight = onStair(block.u() + du(right), block.y(), block.v() + dv(right));
		if (EDGE_RAILINGS.contains(block.blockId()) && onStair(block.u(), block.y(), block.v()) && stairRight != onStair(block.u() - du(right), block.y(), block.v() - dv(right))) {
			return stairRight ? "left" : "right";
		}
		return "none";
	}

	/** Whether a cell's floor is a step of a stair. */
	private boolean onStair(int u, int y, int v) {
		final PlannedBlock below = cells.get(new Cell(u, y - 1, v));
		return below != null && below.role() == Role.STAIR;
	}

	/** How many climb rails follow {@code block} up the stair rising toward {@code up} ({@code rise} 1), or down it ({@code rise} -1). */
	private int climbLength(PlannedBlock block, LocalDir up, int rise) {
		int n = 0;
		while (climbRail(block.u() + rise * (n + 1) * du(up), block.y() + rise * (n + 1), block.v() + rise * (n + 1) * dv(up)) != null) {
			n++;
		}
		return n;
	}

	/** The handrail at a cell when it can be part of a climb: a stair-rail handrail with no handrail stacked on it. */
	private PlannedBlock climbRail(int u, int y, int v) {
		final PlannedBlock block = cells.get(new Cell(u, y, v));
		if (block == null || !STAIR_RAILS.containsKey(block.blockId())) {
			return null;
		}
		final PlannedBlock over = cells.get(new Cell(u, y + 1, v));
		return over != null && STAIR_RAILS.containsKey(over.blockId()) ? null : block;
	}

	/** The railings that stand on the side of their block over a drop (see {@link #edgeRailings}). */
	static final Set<String> EDGE_RAILINGS = Set.of("aurelia_transit_architecture:handrail", "aurelia_transit_architecture:station_fence");
	static final String GLASS_BARRIER = "aurelia_transit_architecture:glass_barrier";

	/**
	 * Moves every handrail, station fence and glass barrier to the side of its block over the drop it guards (Jah, 10-21:
	 * "it should be on the end of the block ... there should be a corner piece"), so the block itself stays walkable and
	 * the rail lines up with the edge. A side is a drop when nothing stands beside it at that height and there is nothing
	 * to stand on below. A railing over two drops that meet at a corner stands on both: the corner piece. One with no
	 * drop beside it, or drops on opposite sides, stays in the middle. A glass barrier, one panel, takes the drop its run
	 * goes along. Planned last, on the railings as planned.
	 */
	void edgeRailings() {
		final List<PlannedBlock> moved = new ArrayList<>();
		for (final PlannedBlock rail : cells.values().stream().filter(block -> block.role() == Role.RAILING).toList()) {
			solidRoof(rail.u(), rail.y() - 1, rail.v());
			// a flight's parapet leaves the canopy's row to the canopy; where that is cut back for the stair it goes on up to its rail
			final PlannedBlock parapet = at(rail.u(), rail.y() - 2, rail.v());
			if (rail.y() - 1 == StationGeometry.CANOPY_Y && parapet != null && parapet.role() == Role.WALL && at(rail.u(), rail.y() - 1, rail.v()) == null) {
				put(Role.WALL, rail.u(), rail.y() - 1, rail.v(), parapet.front(), parapet.blockId());
			}
		}
		for (final PlannedBlock block : cells.values()) {
			final boolean railing = EDGE_RAILINGS.contains(block.blockId());
			if (!railing && !block.blockId().equals(GLASS_BARRIER)) {
				continue;
			}
			final List<LocalDir> drops = new ArrayList<>();
			if (!railing) {
				// beside an escalator the panel stands against its balustrade, not on the far side of its block over nothing
				for (final LocalDir side : new LocalDir[]{block.front(), block.front().opposite()}) {
					final PlannedBlock flight = at(block.u() + du(side), block.y(), block.v() + dv(side));
					if (drops.isEmpty() && flight != null && flight.role() == Role.ESCALATOR) {
						drops.add(side);
					}
				}
				if (!drops.isEmpty()) {
					moved.add(new PlannedBlock(block.u(), block.y(), block.v(), block.role(), block.blockId(), drops.get(0), block.text(),
							(block.state().isEmpty() ? "" : block.state() + ",") + "edge=true"));
					continue;
				}
			}
			for (final LocalDir side : LocalDir.values()) {
				if (drop(block, side)) {
					drops.add(side);
				}
			}
			if (drops.isEmpty() || drops.size() > 2 || drops.size() == 2 && drops.get(0).alongTrack() == drops.get(1).alongTrack()) {
				continue;
			}
			final String state = block.state().isEmpty() ? "" : block.state() + ",";
			if (railing) {
				moved.add(new PlannedBlock(block.u(), block.y(), block.v(), block.role(), block.blockId(), drops.get(0), block.text(),
						state + RailEdges.planState(drops.get(0), drops)));
				continue;
			}
			// the panel faces the drop its neighbours carry on along
			LocalDir front = drops.get(0);
			for (final LocalDir side : drops) {
				final LocalDir along = side.alongTrack() ? LocalDir.PLUS_U : LocalDir.PLUS_V;
				if (barrierAt(block, along) || barrierAt(block, along.opposite())) {
					front = side;
				}
			}
			moved.add(new PlannedBlock(block.u(), block.y(), block.v(), block.role(), block.blockId(), front, block.text(), state + "edge=true"));
		}
		for (final PlannedBlock block : moved) {
			cells.put(new Cell(block.u(), block.y(), block.v()), block);
			// a glass run goes straight on past the end of the drop, on the same side of its blocks
			for (final int step : block.blockId().equals(GLASS_BARRIER) ? new int[]{-1, 1} : new int[0]) {
				final boolean alongV = !block.front().alongTrack();
				for (int d = step; ; d += step) {
					final Cell cell = new Cell(block.u() + (alongV ? 0 : d), block.y(), block.v() + (alongV ? d : 0));
					final PlannedBlock next = cells.get(cell);
					if (next == null || !next.blockId().equals(GLASS_BARRIER) || !next.state().isEmpty()
							|| next.front().alongTrack() != block.front().alongTrack()) {
						break;
					}
					cells.put(cell, new PlannedBlock(next.u(), next.y(), next.v(), next.role(), next.blockId(), block.front(), next.text(), "edge=true"));
				}
			}
		}
		cornerPosts(moved);
	}

	/**
	 * A post on each outside corner where two edge runs meet (see {@link RailEdges}): railing A on its drop side d, and B one
	 * step past A's end and one over the drop, on the side facing back along A, with nothing in the cell beyond A's end; the
	 * first of the two in (u, v) order carries it, so it stands once.
	 */
	private void cornerPosts(List<PlannedBlock> edged) {
		final Map<Cell, List<LocalDir>> sides = new HashMap<>();
		for (final PlannedBlock block : edged) {
			if (EDGE_RAILINGS.contains(block.blockId())) {
				final List<LocalDir> on = new ArrayList<>();
				for (final LocalDir side : LocalDir.values()) {
					if (drop(block, side) || block.front() == side) {
						on.add(side);
					}
				}
				sides.put(new Cell(block.u(), block.y(), block.v()), on);
			}
		}
		final List<PlannedBlock> posted = new ArrayList<>();
		for (final PlannedBlock a : edged) {
			final List<LocalDir> on = sides.get(new Cell(a.u(), a.y(), a.v()));
			if (on == null || a.state().contains("corner=")) {
				continue;
			}
			search:
			for (final LocalDir d : on) {
				for (final boolean cw : new boolean[]{true, false}) {
					final LocalDir end = cw ? RailEdges.clockwise(d) : RailEdges.clockwise(d).opposite();
					final Cell beyond = new Cell(a.u() + du(end), a.y(), a.v() + dv(end));
					final Cell b = new Cell(beyond.u() + du(d), a.y(), beyond.v() + dv(d));
					final List<LocalDir> bSides = sides.get(b);
					if (bSides != null && bSides.contains(end.opposite()) && !cells.containsKey(beyond)
							&& (a.u() < b.u() || a.u() == b.u() && a.v() < b.v())) {
						posted.add(new PlannedBlock(a.u(), a.y(), a.v(), a.role(), a.blockId(), a.front(), a.text(),
								a.state() + "," + RailEdges.planCorner(a.front(), d, cw)));
						break search;
					}
				}
			}
		}
		for (final PlannedBlock block : posted) {
			cells.put(new Cell(block.u(), block.y(), block.v()), block);
		}
	}

	/** Nothing stands beside {@code block} on {@code side} at its height, and there is nothing to stand on below. */
	private boolean drop(PlannedBlock block, LocalDir side) {
		final int u = block.u() + du(side);
		final int v = block.v() + dv(side);
		if (cells.containsKey(new Cell(u, block.y(), v))) {
			return false;
		}
		final PlannedBlock below = cells.get(new Cell(u, block.y() - 1, v));
		// a stair's sloped rail below runs up into this side: it is the guard there, not a drop
		return below == null || !(below.role().flatFloor() || below.role() == Role.STAIR || below.role() == Role.ESCALATOR
				|| STAIR_RAILS.containsValue(below.blockId())
				|| below.role() == Role.RAMP_LOWER || below.role() == Role.RAMP_UPPER || below.role() == Role.WALL || below.role() == Role.BUILDING_ROOF);
	}

	private boolean barrierAt(PlannedBlock block, LocalDir side) {
		final PlannedBlock next = cells.get(new Cell(block.u() + du(side), block.y(), block.v() + dv(side)));
		return next != null && next.blockId().equals(block.blockId());
	}

	private static int du(LocalDir side) {
		return side == LocalDir.PLUS_U ? 1 : side == LocalDir.MINUS_U ? -1 : 0;
	}

	private static int dv(LocalDir side) {
		return side == LocalDir.PLUS_V ? 1 : side == LocalDir.MINUS_V ? -1 : 0;
	}

	/** A real station from its measurements: its rooms first, then the railway's own passes round them. */
	void site() {
		final StationSite site = StationSite.of(spec);
		site.build(this);
		for (final StationSite.Line line : site.lines()) {
			new LineFrame(this, line).plan(() -> railway(site));
		}
		if (site.lines().isEmpty()) {
			railway(site);
		}
		networkMap();
	}

	private void railway(StationSite site) {
		floors();
		railNodes();
		trackBed();
		bayEnds();
		platformEquipment();
		doorMarkers();
		benchesAndBins();
		nameSigns();
		speakers();
		cameras();
		endFences();
		if (site.wires()) {
			overheadLine();
		}
		stairRails();
		overrunFences();
		edgeRailings();
		wallFixings();
		lineDiagrams();
		openTrackBed();
		lowerLevel();
	}

	/**
	 * The ground a station's street lies level with is higher than its track bed. The trains' envelopes clear it over the tracks;
	 * this clears it over the ballast and the cess beside them, which would otherwise stay under turf.
	 */
	private void openTrackBed() {
		if (spec.options().underground()) {
			return; // its trenches are rooms, dug already
		}
		final int ground = StationPlacement.depth(spec) - 1;
		final Map<Integer, java.util.TreeSet<Integer>> bed = new java.util.TreeMap<>();
		cells.forEach((cell, block) -> {
			if (block.role() == Role.TRACK_BED && cell.y() == -1 && ground > cell.y() && !cells.containsKey(new Cell(cell.u(), 0, cell.v()))) {
				bed.computeIfAbsent(cell.u(), u -> new java.util.TreeSet<>()).add(cell.v());
			}
		});
		bed.forEach((u, rows) -> {
			int from = rows.first();
			int to = from;
			for (final int v : rows.tailSet(from, false)) {
				if (v != to + 1) {
					extraHeadroom.add(new Box(u, 0, from, u, ground, to));
					from = v;
				}
				to = v;
			}
			extraHeadroom.add(new Box(u, 0, from, u, ground, to));
		});
	}

	StationPlan finish() {
		if (air != null) {
			return airportPlan();
		}
		final List<PlannedBlock> blocks = new ArrayList<>(cells.values());
		blocks.sort(BUILD_ORDER);
		final List<Box> envelopes = new ArrayList<>();
		final List<Box> supports = new ArrayList<>();
		for (final TrackLayout.Track track : layout.tracks()) {
			envelopes.add(new Box(track.u() - StationGeometry.ENVELOPE_HALF_WIDTH, track.level(), layout.vMin(),
					track.u() + StationGeometry.ENVELOPE_HALF_WIDTH, track.level() + StationGeometry.ENVELOPE_HEIGHT - 1, layout.trackEnd(track)));
		}
		final List<Box> headroom = new ArrayList<>();
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			headroom.add(new Box(band.uMin(), StationGeometry.WALK_Y, band.vFrom(), band.uMax(), StationGeometry.WALK_Y + StationGeometry.HEADROOM - 1,
					band.vTo()));
			supports.add(new Box(band.uMin(), -1, layout.vMin(), band.uMax(), -1, layout.trackEnd()));
		}
		for (final TrackLayout.Track track : layout.tracks()) {
			supports.add(new Box(track.u(), -1, layout.vMin(), track.u(), -1, layout.trackEnd(track)));
			if (spec.trackBed().falls()) {
				// gravel needs a block under it (here and between tracks)
				supports.add(new Box(track.u() - StationGeometry.ENVELOPE_HALF_WIDTH, -2, layout.vMin(), track.u() + StationGeometry.ENVELOPE_HALF_WIDTH, -2,
						layout.trackEnd(track)));
				for (final int side : new int[]{-1, 1}) {
					if (cessSide(track, side)) {
						// and under its shoulder
						final int shoulder = track.u() + side * (StationGeometry.ENVELOPE_HALF_WIDTH + 1);
						supports.add(new Box(shoulder, -2, layout.vMin(), shoulder, -2, layout.trackEnd(track)));
					}
				}
			}
			if (layout.deadEnd(track)) {
				// the ground under a bay track's buffer stop
				final int v = layout.trackEnd(track) + 1;
				supports.add(new Box(track.u() - StationGeometry.ENVELOPE_HALF_WIDTH, -1, v, track.u() + StationGeometry.ENVELOPE_HALF_WIDTH, -1, v));
			}
		}
		if (spec.trackBed().falls()) {
			for (final Box gap : bedGaps()) {
				supports.add(new Box(gap.uMin(), -2, gap.vMin(), gap.uMax(), -2, gap.vMax()));
			}
		}
		if (layout.terminus()) {
			supports.add(new Box(layout.headFrom(), -1, length, layout.headTo(), -1, layout.headEnd()));
			supports.add(new Box(headDoor() - headEntranceHalf(), -1, layout.headEnd() + 1, headDoor() + headEntranceHalf(), -1, layout.vMax()));
			if (layout.forecourtDepth() > 0) {
				supports.add(new Box(layout.headFrom(), -1, layout.forecourtFrom(), layout.headTo(), -1, layout.vMax()));
			}
		}
		if (site.building()) {
			supports.add(new Box(0, -1, buildingFrom(), layout.buildingWidth() - 1, -1, buildingTo()));
		}
		supports.addAll(extraSupport);
		headroom.addAll(extraHeadroom);
		envelopes.addAll(extraEnvelopes);
		return new StationPlan(spec, layout, mounted(swapped(blocks)), envelopes, headroom, holes.isEmpty() ? supports : without(supports, holes),
				spec.options().swapped(palette.blockId(Role.FOUNDATION)), skipped, skippedByBlock);
	}

	/**
	 * An airport's plan: no track corridors and no platforms, the support layer and clearance under each area, all in
	 * {@link #BAND}-row bands along the runway, and the blocks in the same bands so the build and the survey move along it once.
	 */
	private StationPlan airportPlan() {
		final List<PlannedBlock> blocks = new ArrayList<>(cells.values());
		blocks.sort(java.util.Comparator.comparingInt((PlannedBlock b) -> Math.floorDiv(b.v(), BAND)).thenComparing(BUILD_ORDER));
		final List<Box> headroom = new ArrayList<>(airportHeadroom());
		headroom.addAll(railHeadroom);
		final List<Box> supports = new ArrayList<>();
		for (final Box box : airportSupports()) {
			// only a box over the dug station can hold one of its holes
			supports.addAll(railHoles.isEmpty() || !overRail(box) ? List.of(box) : without(List.of(box), railHoles));
		}
		supports.addAll(railSupports);
		// under and over the shapes drawn in the editor
		supports.addAll(extraSupport);
		headroom.addAll(extraHeadroom);
		return new StationPlan(spec, layout, mounted(swapped(blocks)), railEnvelopes, headroom, supports, spec.options().swapped("minecraft:stone_bricks"),
				skipped, skippedByBlock);
	}

	/** True when a box reaches over the railway station's footprint at its support row. */
	private boolean overRail(Box box) {
		final int u0 = rail.du();
		final int v0 = rail.dv() - AirportStation.END;
		final int v1 = rail.dv() + rail.layout().platformLength() - 1 + AirportStation.END;
		return box.yMin() <= -1 && box.yMax() >= -1 && box.uMax() >= u0 && box.uMin() < u0 + AirportStation.WIDTH && box.vMax() >= v0 && box.vMin() <= v1;
	}

	/** Blocks that leave a gap behind a screen: posts, columns and fences, not whole blocks. */
	private static final Pattern SLIM = Pattern.compile("_(column|pole|fence|wall|bars|girder|truss)(_|$)|lamp");

	/** Screens, speakers and help points keep the bracket that reaches a slim post only where one is behind them: the game folds it away against a whole block. */
	private static List<PlannedBlock> mounted(List<PlannedBlock> planned) {
		final Map<Cell, String> behind = new HashMap<>();
		planned.forEach(block -> behind.put(new Cell(block.u(), block.y(), block.v()), block.blockId()));
		return planned.stream().map(block -> {
			final String state = block.state().replace(PlanFurniture.ON_ARM, "").replace("post=true", "");
			final LocalDir back = block.front().opposite();
			final String post = behind.getOrDefault(new Cell(block.u() + ConcourseFit.du(back), block.y(), block.v() + ConcourseFit.dv(back)), "");
			return state.equals(block.state()) || SLIM.matcher(post).find() ? block
					: new PlannedBlock(block.u(), block.y(), block.v(), block.role(), block.blockId(), block.front(), block.text(), state);
		}).toList();
	}

	/** The plan's blocks with the player's block swaps made (Enviro, 10-20: "a way to replace blocks he doesn't like"). */
	private List<PlannedBlock> swapped(List<PlannedBlock> planned) {
		if (spec.options().swaps().isEmpty()) {
			return planned;
		}
		final List<PlannedBlock> out = new ArrayList<>(planned.size());
		for (final PlannedBlock b : planned) {
			final String id = spec.options().swapped(b.blockId());
			out.add(id.equals(b.blockId()) ? b : new PlannedBlock(b.u(), b.y(), b.v(), b.role(), id, b.front(), b.text(), b.state()));
		}
		return out;
	}

	/**
	 * Security cameras under the platform canopies and the concourse ceiling, every {@link #CAMERA_PITCH} rows, hung from the
	 * structure above so they never float. Plain blocks: a prop, like the real housing. Their kind is a pendant under a canopy
	 * and a dome in the building. Planned after the roofs, so they hang under a girder or slab rather than replace it.
	 */
	void cameras() {
		// cameras are station equipment: a bare station (furniture off) keeps its platform clear
		if (!spec.features().cctv() || !spec.furniture() || spec.isAirport()) {
			return;
		}
		for (final TrackLayout.PlatformBand band : layout.platforms()) {
			final int middle = (band.uMin() + band.uMax()) / 2;
			final int back = band.trackRight() ? band.uMin() : band.uMax();
			final LocalDir towardTrack = towardTrack(band);
			for (int v = band.vFrom() + CAMERA_PITCH / 2; v <= band.vTo() - 2; v += CAMERA_PITCH) {
				boolean placed = false;
				// under the canopy or hall frame, trying a few columns and rows around the pitch mark
				for (int dv : new int[]{0, 2, -2, 4, -4}) {
					final int row = v + dv;
					if (row < band.vFrom() + 1 || row > band.vTo() - 1) {
						continue;
					}
					for (int d = 0; d <= 4 && !placed; d++) {
						final int u = middle + (d % 2 == 0 ? d / 2 : -(d + 1) / 2);
						if (u <= band.uMin() || u >= band.uMax() || taken(u, StationGeometry.WALK_Y, row)) {
							continue;
						}
						final int top = attachmentAbove(u, StationGeometry.WALK_Y + StationGeometry.HEADROOM, row);
						final int y = top - 1;
						if (top < 0 || y < StationGeometry.WALK_Y + StationGeometry.HEADROOM || taken(u, y, row) || at(u, top, row).blockId().contains("canopy_slope")) {
							continue;
						}
						placed = put(Role.FIXTURE, u, y, row, towardTrack, CCTV, "kind=pendant");
					}
				}
				// a bored tube or a platform with no low roof: a wall camera fixed to the back wall, facing the trains
				for (int dv : new int[]{0, 2, -2, 4, -4}) {
					final int row = v + dv;
					final int inner = back + (band.trackRight() ? 1 : -1);
					if (placed || row < band.vFrom() + 1 || row > band.vTo() - 1 || isEdge(band, inner)) {
						continue;
					}
					final int y = StationGeometry.WALK_Y + StationGeometry.HEADROOM;
					final PlannedBlock wall = at(back, y, row);
					if (wall != null && wall.role() == Role.WALL
							&& !taken(inner, y, row)) {
						placed = put(Role.FIXTURE, inner, y, row, towardTrack.opposite(), CCTV, "kind=wall");
					}
				}
				// a bored tube or an open platform: a camera on top of its own three-block post at the back, clear of the edge (an
				// island's back is its other edge, so there the post stands in the middle)
				for (int dv : new int[]{0, 2, -2, 4, -4}) {
					final int row = v + dv;
					if (placed || row < band.vFrom() + 1 || row > band.vTo() - 1 || nearStairs(band, row)) {
						continue;
					}
					final int u = band.island() ? middle : back + (band.trackRight() ? 1 : -1);
					if (inEdgeZone(band, u)) {
						continue;
					}
					if (standing(u, row) && freeColumn(u, StationGeometry.WALK_Y, StationGeometry.WALK_Y + 2, row) && !taken(u, StationGeometry.WALK_Y + 3, row)) {
						put(Role.FIXTURE, u, StationGeometry.WALK_Y, row, towardTrack, LAMP_POLE);
						put(Role.FIXTURE, u, StationGeometry.WALK_Y + 1, row, towardTrack, LAMP_POLE);
						put(Role.FIXTURE, u, StationGeometry.WALK_Y + 2, row, towardTrack, LAMP_POLE);
						placed = put(Role.FIXTURE, u, StationGeometry.WALK_Y + 3, row, towardTrack, CCTV, "kind=post");
					}
				}
			}
		}
		// the ticket hall: domes under the first-floor slab, along the back of the hall
		if (site.building()) {
			final int y = StationGeometry.UPPER_FLOOR_Y - 1;
			for (int v = site.vStart() + 3; v <= site.vEnd() - 3; v += CAMERA_PITCH) {
				for (final int u : new int[]{2, Math.max(3, layout.buildingWidth() - 3)}) {
					final PlannedBlock above = at(u, y + 1, v);
					if (above == null || !above.role().covers() || taken(u, y, v) || taken(u, y - 1, v)) {
						continue;
					}
					if (put(Role.FIXTURE, u, y, v, u < layout.buildingWidth() / 2 ? LocalDir.PLUS_U : LocalDir.MINUS_U, CCTV, "kind=dome")) {
						break;
					}
				}
			}
		}
	}

	/**
	 * The first cell at or above {@code y} in column (u, v) that a camera can hang from: any roof, beam, rib, wall or column
	 * within a train shed's height. A deep tube's lining is a wall, so its cameras take the wall kind.
	 */
	int attachmentAbove(int u, int y, int v) {
		for (int h = y; h <= y + 32; h++) {
			final PlannedBlock block = at(u, h, v);
			if (block != null && (block.role().covers() || block.role() == Role.BEAM || block.role() == Role.RIB
					|| block.role() == Role.WALL || block.role() == Role.COLUMN || block.role() == Role.COLUMN_CAP)) {
				return h;
			}
		}
		return -1;
	}

	/** Rows between security cameras along a platform or hall. */
	static final int CAMERA_PITCH = 20;

	/** {@code boxes} with the {@code holes} taken out: a box holding a hole is cut into runs along u that miss it. */
	static List<Box> without(List<Box> boxes, Set<Cell> holes) {
		final List<Box> out = new ArrayList<>();
		for (final Box box : boxes) {
			boolean hit = false;
			for (final Cell hole : holes) {
				hit |= box.contains(hole.u(), hole.y(), hole.v());
			}
			if (!hit) {
				out.add(box);
				continue;
			}
			for (int y = box.yMin(); y <= box.yMax(); y++) {
				for (int v = box.vMin(); v <= box.vMax(); v++) {
					int start = box.uMin();
					for (int u = box.uMin(); u <= box.uMax() + 1; u++) {
						if (u > box.uMax() || holes.contains(new Cell(u, y, v))) {
							if (u > start) {
								out.add(new Box(start, y, v, u - 1, y, v));
							}
							start = u + 1;
						}
					}
				}
			}
		}
		return out;
	}
}
