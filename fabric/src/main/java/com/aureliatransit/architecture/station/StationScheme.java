package com.aureliatransit.architecture.station;

import com.aureliatransit.architecture.station.RoomModel.Use;
import java.util.ArrayList;
import java.util.List;

/**
 * The plan a {@link DesignedSite} is drawn to: where its hall stands, which rooms lie on either side of it, how far each part comes
 * forward, and where the railway lies against it. It is settled from what the station has to do, before a {@link StationLook} gives
 * it walls and roofs. All lengths in blocks.
 *
 * @param shift where the middle of the platforms lies, to the right of the hall's middle
 * @param stand how far the hall stands out from the street wall, 0 for what its look gives it
 * @param tower the side of the hall its one tower goes to, 0 where the look decides
 */
record StationScheme(Kind kind, Wing left, Wing right, int shift, int stand, int tower) {

	/** The ways of planning a station that real ones share. */
	enum Kind {
		/** A hall in the middle, like rooms to either side: the main station of a town that was planned with it. */
		CENTRED,
		/** A hall at one end and one long range beside it, rooms on the street and on the platforms: Surbiton, Florence, most stations a town grew up beside. */
		END,
		/** The hall comes far out before a longer and a shorter range, so there is room to arrive before the gates: Norwich, Haarlem. */
		FORWARD,
		/** The hall stands back behind a court between two pavilions: Gare de l'Est, Mumbai. */
		COURT,
		/** The stationmaster's house, its gable to the street, and a low range with the hall in it beside it: the English country station. */
		HOUSE,
		/** Everything under one long roof behind a verandah: Japan, Siam and Malaya. */
		LONG,
		/** The arches of the train shed come forward over the hall and end on the street behind one screen, the rooms in a range on either side: King's Cross. */
		SCREEN,
		/** A hall on the street with moving stairs straight up to a concourse as wide as a square over the tracks, the gates at its head: Japan's and most rebuilt stations. */
		OVER;

		/** Whether the hall is a part of the range beside it, under the same roof. */
		boolean low() {
			return this == HOUSE || this == LONG;
		}
	}

	/** Blocks of a window bay along the front, and of the wall between two. */
	static final int BAY = 6;

	/** Which part of a building's depth a room takes. */
	enum Zone {
		FULL, STREET, PLATFORM
	}

	/** A room beside the hall: how many bays lie between it and the hall, and how many it takes. */
	record Lot(String name, Use use, int at, int bays, Zone zone) {
	}

	/**
	 * One side of the hall: bays of rooms, then a pavilion of a height of its own that comes forward to the row {@code front}.
	 *
	 * @param end how wide the pavilion is, 0 for none
	 */
	record Wing(int bays, List<Lot> lots, int end, int front, String room, Use use) {

		int wide() {
			return bays * BAY;
		}

		static Wing of(List<Lot> lots) {
			return new Wing(lots.stream().mapToInt(lot -> lot.at() + lot.bays()).max().orElse(0), lots, 0, 0, "", Use.PLAIN);
		}

		Wing with(int end, int front, String room, Use use) {
			return new Wing(bays, lots, end, front, room, use);
		}
	}

	/** One side of it, {@code s} -1 for the left. */
	Wing wing(int s) {
		return s < 0 ? left : right;
	}

	/**
	 * The plan a station gets: the ones its country and period built, less those this site or these trains have no room for. What is
	 * left is chosen between by the seed, or without one by the railway itself, so a line's stations differ and each stays as it is.
	 * The greater a station, the more formal its plan: a hall at one end belongs to a town that grew up beside its line, not to a
	 * capital, and a hall under a low roof to a village.
	 *
	 * @param high whether stairs go up to a footbridge in the hall, which then cannot lie under a low roof
	 * @param open whether a room away from the hall can have a door to the platforms
	 * @param room how long a building the platforms have room for
	 */
	static Kind kind(StationSpec spec, BuildingStyle building, StationScale scale, boolean high, boolean open, int room) {
		if (spec.hub()) {
			return Kind.CENTRED; // between the two tracks that run past it there is only room for one
		}
		final List<Kind> usual = new ArrayList<>(scale == StationScale.COMPACT ? country(building) : town(building));
		usual.removeIf(kind -> kind.low() && high || kind == Kind.COURT && room < (scale == StationScale.GRAND ? 126 : 98) || kind == Kind.LONG && scale != StationScale.COMPACT || kind == Kind.END && scale == StationScale.GRAND
				|| kind == Kind.END && scale == StationScale.COMPACT && !open
				|| kind == Kind.OVER && !(high && spec.trackCount() >= 3 && spec.roof() != RoofType.HALL && !spec.mezzanine() && room >= 90)
				|| kind == Kind.SCREEN && !(spec.terminus() && spec.roof() == RoofType.HALL && spec.shed().arched() && spec.trackCount() >= 4));
		return usual.get(Math.floorMod(pick(spec), usual.size()));
	}

	private static int pick(StationSpec spec) {
		return spec.seed() != 0 ? (int) (spec.seed() ^ spec.seed() >>> 32) >> 3 : spec.trackCount() * 3 + spec.platformLength() / 10 + (spec.terminus() ? 1 : 0);
	}

	/** Which side of its hall a lopsided station goes on to. */
	static int side(StationSpec spec) {
		return (pick(spec) >> 2 & 1) == 0 ? -1 : 1;
	}

	/** How far a station on a viaduct slides along its street: the middle, or either way by what it has room for. */
	static int slide(StationSpec spec, int most) {
		return (Math.floorMod(pick(spec), 3) - 1) * most;
	}

	private static List<Kind> country(BuildingStyle building) {
		return switch (building) {
			case VICTORIAN, GOTHIC_BRICK, CLINKER, AMSTERDAM -> List.of(Kind.HOUSE, Kind.CENTRED);
			case SANDSTONE, ZURICH -> List.of(Kind.HOUSE, Kind.LONG, Kind.CENTRED);
			case TOKYO, BANGKOK, KUALA_LUMPUR, MUMBAI -> List.of(Kind.LONG, Kind.CENTRED);
			case PARIS, BEAUX_ARTS, ANTWERP, MILAN -> List.of(Kind.CENTRED, Kind.END);
			default -> List.of(Kind.END, Kind.LONG);
		};
	}

	private static List<Kind> town(BuildingStyle building) {
		return switch (building) {
			case VICTORIAN -> List.of(Kind.END, Kind.FORWARD, Kind.SCREEN, Kind.COURT);
			case GOTHIC_BRICK, CLINKER, AMSTERDAM -> List.of(Kind.END, Kind.CENTRED, Kind.SCREEN, Kind.FORWARD);
			case SANDSTONE, ZURICH -> List.of(Kind.FORWARD, Kind.COURT, Kind.END);
			case TOKYO -> List.of(Kind.OVER, Kind.CENTRED, Kind.END, Kind.FORWARD);
			case BANGKOK, KUALA_LUMPUR -> List.of(Kind.COURT, Kind.OVER, Kind.CENTRED);
			case MUMBAI -> List.of(Kind.COURT, Kind.CENTRED);
			case PARIS, BEAUX_ARTS, ANTWERP -> List.of(Kind.COURT, Kind.SCREEN, Kind.CENTRED);
			case MILAN -> List.of(Kind.CENTRED, Kind.COURT, Kind.FORWARD);
			default -> List.of(Kind.END, Kind.SCREEN, Kind.FORWARD, Kind.OVER);
		};
	}

	/** Lots beyond these many bays are let one by one. */
	private static final String[] SHOPS = {"food shop", "bookshop", "chemist", "flower shop"};

	/**
	 * A hall at an end: the range goes to {@code side}. Its rooms by the platforms need a way from there where they are far from the hall.
	 *
	 * @param close how wide the pavilion is that ends a long range, 0 for none
	 */
	static StationScheme end(int side, int bays, StationScale scale, int close, int shift) {
		final List<Lot> lots = new ArrayList<>();
		if (scale == StationScale.COMPACT) {
			// tickets and somewhere to wait before anything else
			final int office = bays > 4 ? 2 : 1;
			final int waiting = bays > 3 ? 2 : 1;
			lots.addAll(row(Zone.FULL, 0, room("ticket office", Use.TICKETS, office), room("waiting room", Use.WAITING, waiting), room("toilets", Use.TOILETS, Math.min(1, bays - office - waiting)),
					room("coffee shop", Use.CAFE, bays - office - waiting - 1)));
		} else {
			final boolean grand = scale == StationScale.GRAND;
			final int first = grand ? 5 : 4;
			lots.addAll(row(Zone.STREET, 0, room(grand ? "travel centre" : "ticket office", Use.TICKETS, first - 2), room("newsagent", Use.SHOP, 2)));
			lots.addAll(row(Zone.PLATFORM, 0, room("waiting room", Use.WAITING, first - 1), room("toilets", Use.TOILETS, 1)));
			lots.addAll(row(Zone.FULL, first, room("coffee shop", Use.CAFE, Math.min(2, bays - first))));
			for (int at = first + 2, n = 0; at < bays; at += 2, n++) {
				final boolean staff = bays - at < 2;
				lots.addAll(row(Zone.FULL, at, staff ? room("staff room", Use.OFFICE, 1) : room(SHOPS[n % SHOPS.length], Use.SHOP, 2)));
			}
		}
		final Wing range = close == 0 ? Wing.of(lots) : Wing.of(lots).with(close, -2, "restaurant", Use.CAFE);
		final Wing none = Wing.of(List.of());
		return new StationScheme(Kind.END, side < 0 ? range : none, side < 0 ? none : range, shift, 0, -side);
	}

	/** A hall far out before its ranges, the longer one on {@code side}; each ends in a pavilion {@code close} wide, 0 for none. */
	static StationScheme forward(int side, int longer, int shorter, int close, int stand, int shift) {
		final List<Lot> lots = new ArrayList<>();
		if (longer >= 4) {
			lots.addAll(row(Zone.STREET, 0, room("newsagent", Use.SHOP, 2), room("coffee shop", Use.CAFE, 2)));
			lots.addAll(row(Zone.PLATFORM, 0, room("waiting room", Use.WAITING, 3), room("toilets", Use.TOILETS, 1)));
			final int staff = longer % 2;
			lots.addAll(row(Zone.FULL, 4, room("staff room", Use.OFFICE, staff)));
			for (int at = 4 + staff, n = 1; at < longer; at += 2, n++) {
				lots.addAll(row(Zone.FULL, at, room(SHOPS[n % SHOPS.length], Use.SHOP, 2)));
			}
		} else {
			lots.addAll(waiting(longer));
		}
		final Wing much = close == 0 ? Wing.of(lots) : Wing.of(lots).with(close, -1, "restaurant", Use.CAFE);
		final Wing little = close == 0 ? Wing.of(tickets(shorter)) : Wing.of(tickets(shorter)).with(close, -1, "bookshop", Use.SHOP);
		return new StationScheme(Kind.FORWARD, side < 0 ? much : little, side < 0 ? little : much, shift, stand, 0);
	}

	/** A hall behind a court, {@code out} deep between the pavilions. */
	static StationScheme court(int bays, int end, int out) {
		return new StationScheme(Kind.COURT, Wing.of(tickets(bays)).with(end, -out, "restaurant", Use.CAFE), Wing.of(waiting(bays)).with(end, -out, "bookshop", Use.SHOP), 0, 0, 0);
	}

	/** A hall whose passengers go up before the gates: tickets, a waiting room and what one buys on the way lie on the street. */
	static StationScheme over(int bays) {
		return new StationScheme(Kind.OVER, Wing.of(tickets(bays)), Wing.of(row(Zone.FULL, 0, room("waiting room", Use.WAITING, Math.max(1, bays - 3)), room("toilets", Use.TOILETS, 1), room("coffee shop", Use.CAFE, Math.min(2, bays - 1)))), 0, 0, 0);
	}

	/** A hall as wide as the railway between two ranges {@code wide} across; their rooms lie one behind the other, as {@link #range} has them. */
	static StationScheme screen(int wide, int shift) {
		return new StationScheme(Kind.SCREEN, Wing.of(List.of()).with(wide, 0, "", Use.TICKETS), Wing.of(List.of()).with(wide, 0, "", Use.WAITING), shift, 0, 0);
	}

	/** The rooms of one range beside a hall that ends on the street, from there to the platforms. */
	static List<Lot> range(int s, int bays) {
		return s < 0 ? tickets(bays) : waiting(bays);
	}

	/** The house on {@code side}, tickets sold in it, and the rooms to wait in on the other. */
	static StationScheme house(int side, int bays, int end, int out, int shift) {
		final Wing house = Wing.of(List.of()).with(end, -out, "ticket office", Use.TICKETS);
		final Wing range = Wing.of(waiting(bays));
		return new StationScheme(Kind.HOUSE, side < 0 ? house : range, side < 0 ? range : house, shift, 0, 0);
	}

	/** Everything in a row, the waiting room on {@code side}. */
	static StationScheme row(int side, int waiting, int tickets, int shift) {
		// where stairs leave no room on the other side, tickets are sold between the hall and the waiting room
		final Wing much = Wing.of(tickets > 0 ? waiting(waiting) : row(Zone.FULL, 0, room("ticket office", Use.TICKETS, 1), room("waiting room", Use.WAITING, Math.max(1, waiting - 1))));
		final Wing little = Wing.of(tickets(tickets));
		return new StationScheme(Kind.LONG, side < 0 ? much : little, side < 0 ? little : much, shift, 0, 0);
	}

	/** How far its foremost part comes out past the street wall. */
	int out() {
		return Math.max(stand, -Math.min(left.front(), right.front()));
	}

	/** A hall in the middle: tickets on one side, waiting on the other, then what a longer wing has room for. */
	static StationScheme centred(int left, int right, int end) {
		return new StationScheme(Kind.CENTRED, Wing.of(tickets(left)).with(end, -1, "restaurant", Use.CAFE), Wing.of(waiting(right)).with(end, -1, "bookshop", Use.SHOP), 0, 0, 0);
	}

	private static List<Lot> tickets(int bays) {
		return bays <= 2 ? row(Zone.FULL, 0, room("ticket office", Use.TICKETS, bays))
				: bays <= 3 ? row(Zone.FULL, 0, room("ticket office", Use.TICKETS, 2), room("staff room", Use.OFFICE, bays - 2))
				: bays <= 5 ? row(Zone.FULL, 0, room("ticket office", Use.TICKETS, 2), room("staff room", Use.OFFICE, 1), room("coffee shop", Use.CAFE, bays - 3))
				: row(Zone.FULL, 0, room("travel centre", Use.TICKETS, 3), room("staff room", Use.OFFICE, 1), room("coffee shop", Use.CAFE, 2), room("food shop", Use.SHOP, bays - 6));
	}

	private static List<Lot> waiting(int bays) {
		return bays <= 1 ? row(Zone.FULL, 0, room("waiting room", Use.WAITING, bays))
				: bays <= 3 ? row(Zone.FULL, 0, room("waiting room", Use.WAITING, bays - 1), room("toilets", Use.TOILETS, 1))
				: bays <= 5 ? row(Zone.FULL, 0, room("waiting room", Use.WAITING, 2), room("toilets", Use.TOILETS, 1), room("newsagent", Use.SHOP, bays - 3))
				: row(Zone.FULL, 0, room("waiting room", Use.WAITING, 3), room("toilets", Use.TOILETS, 1), room("newsagent", Use.SHOP, 2), room("chemist", Use.SHOP, bays - 6));
	}

	private static Lot room(String name, Use use, int bays) {
		return new Lot(name, use, 0, bays, Zone.FULL);
	}

	/** Rooms one after the other going out from the hall; one without a bay is left out. */
	private static List<Lot> row(Zone zone, int from, Lot... rooms) {
		final List<Lot> out = new ArrayList<>();
		int at = from;
		for (final Lot room : rooms) {
			if (room.bays() > 0) {
				out.add(new Lot(room.name(), room.use(), at, room.bays(), zone));
				at += room.bays();
			}
		}
		return out;
	}
}
