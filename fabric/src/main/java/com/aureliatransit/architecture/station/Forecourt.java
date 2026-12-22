package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.RoomModel.Side;

import java.util.ArrayList;
import java.util.List;

/**
 * What lies between a station's square and the street when the words ask for it: a bus station ("bus station") next to the square and a
 * car park ("parking") past it. A way as wide as the doors runs straight through both. Measured at the station's own scale: a bay for a
 * twelve metre bus, a lane of three and a half metres, a parking place of two and a half by five.
 */
final class Forecourt {

	/** Rows of a bus station from the square out: the platform with its shelters, the kerb, the lane with the bays, a line, the lane past them. */
	private static final int PLATFORM = 5;
	private static final int LANE = 5;
	private static final int BUSES = PLATFORM + 1 + LANE + 1 + LANE;
	/** Cells of a bay along the kerb, and of the shelter in it. */
	private static final int BAY = 20;
	private static final int SHELTER = 7;
	/** Rows of a car park: a row of places, the lane between and another row, with a footway to either side. */
	private static final int PLACE = 7;
	private static final int AISLE = 8;
	private static final int CARS = 1 + PLACE + AISLE + PLACE + 1;
	/** Cells of a parking place with its line, and how many places come between two trees. */
	private static final int PITCH = 4;
	private static final int TREES = 5;
	/** How far a tree's crown reaches from its stem. */
	private static final int CROWN = 3;
	/** Half the way to the doors. */
	private static final int WAY = 3;

	private final RoomModel m;
	private final int y;
	private final int k0;
	private final int k1;
	private final int axis;

	private Forecourt(RoomModel m, int y, int k0, int k1, int axis) {
		this.m = m;
		this.y = y;
		this.k0 = k0;
		this.k1 = k1;
		this.axis = axis;
	}

	/** Rows it takes before a station's square. */
	static int depth(StationSpec spec) {
		return (spec.options().busStation() ? BUSES : 0) + (spec.parking() ? CARS : 0);
	}

	/** Lays it on ground paved already, from row {@code i} towards the street, between two columns and round the way to the doors in {@code axis}. */
	static void build(RoomModel m, StationSpec spec, int i, int k0, int k1, int axis, int y) {
		final Forecourt f = new Forecourt(m, y, k0, k1, axis);
		if (spec.options().busStation()) {
			f.buses(i);
		}
		if (spec.parking()) {
			f.cars(i - (spec.options().busStation() ? BUSES : 0));
		}
	}

	private void buses(int i) {
		final int kerb = i - PLATFORM;
		final int line = kerb - LANE - 1;
		final List<Integer> bays = new ArrayList<>();
		for (final int s : new int[]{-1, 1}) {
			for (int n = 0; n < 3; n++) {
				final int from = s < 0 ? axis - WAY - 2 - (n + 1) * BAY : axis + WAY + 3 + n * BAY;
				if (from >= k0 && from + BAY - 1 <= k1) {
					bays.add(from);
				}
			}
		}
		bays.sort(null);
		for (int k = k0; k <= k1; k++) {
			final boolean way = Math.abs(k - axis) <= WAY;
			final int column = k;
			final boolean end = bays.stream().anyMatch(b -> column == b || column == b + BAY);
			if (!way) {
				m.resurface(kerb, y, k, Planning.LOT_KERB, Side.STREET);
			}
			for (int r = kerb - 1; r > i - BUSES; r--) {
				final boolean mark = way ? Math.floorMod(k - axis, 2) == 0 : r == line ? Math.floorMod(k - k0, 6) < 3 : r > line && end;
				m.resurface(r, y, k, mark ? Planning.SQUARE_ROAD_MARK : Planning.SQUARE_ROAD, Side.STREET);
			}
			m.resurface(i - BUSES, y, k, way ? Planning.SQUARE_ROAD_MARK : Planning.SQUARE_ROAD, Side.STREET);
		}
		for (int n = 0; n < bays.size(); n++) {
			final int from = bays.get(n) + (BAY - SHELTER) / 2;
			for (int k = from; k < from + SHELTER; k++) {
				final int back = i - 1;
				for (int h = 1; h <= 2; h++) {
					m.fix(back, y + h, k, Role.FIXTURE, StationPlanner.SHELTER_GLASS, Side.TRACKS, "");
				}
				if (k > from && k < from + SHELTER - 1) {
					m.fix(back - 1, y + 1, k, Role.FIXTURE, StationPlanner.SHELTER_SEAT, Side.TRACKS, "");
				}
				for (int out = 0; out <= 1; out++) {
					m.fix(back - out, y + 3, k, Role.FIXTURE, StationPlanner.SHELTER_ROOF, Side.TRACKS, "");
				}
			}
			// the stop at the head of the bay
			final int pole = bays.get(n) + BAY - 3;
			if (m.fix(kerb + 1, y + 1, pole, Role.FIXTURE, StationPlanner.LAMP_POLE, Side.STREET, "") && m.fix(kerb + 1, y + 2, pole, Role.FIXTURE, Planning.BUS_DEPARTURES, Side.TRACKS, "")) {
				m.fix(kerb + 1, y + 3, pole, Role.FIXTURE, Planning.FORECOURT_STOP_SIGN, Side.STREET, "");
				m.written(kerb + 1, y + 3, pole, "NONE:" + (char) ('A' + n));
			}
		}
	}

	private void cars(int i) {
		for (int k = k0; k <= k1; k++) {
			final int n = Math.abs(k - axis) - WAY - 1;
			if (n < 0) {
				continue; // the way to the doors
			}
			final int place = n / PITCH;
			final boolean line = n % PITCH == 0;
			final boolean green = place % (TREES + 1) == TREES || Math.min(k - k0, k1 - k) < PITCH - (line ? 1 : 0);
			for (int r = 1; r < CARS - 1; r++) {
				final boolean aisle = r > PLACE && r <= PLACE + AISLE;
				final int row = i - r;
				m.resurface(row, y, k, aisle || !green && !line ? Planning.SQUARE_ROAD : green && !line ? Planning.SQUARE_VERGE : green ? Planning.LOT_KERB : Planning.SQUARE_ROAD_MARK, Side.STREET);
				if (green && !line && n % PITCH == 2 && k - k0 >= CROWN && k1 - k >= CROWN && (r == PLACE / 2 + 1 || r == PLACE + AISLE + PLACE / 2 + 1)) {
					m.tree(row, y, k);
				}
			}
		}
	}
}
