package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.hip;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Hamburg Hauptbahnhof (Reinhardt and Süßenguth, 1906), seen from Kirchenallee. Measured on OpenStreetMap: the Wandelhalle's 50 by 135 m
 * and its 18 m over the street, the shed's nave of 73 m and its length, the platforms' widths and places across the shed. Published: the
 * nave's 37 m and the clock towers' 45 m. Scaled off photographs: the street building's storeys, the arched gable. Estimated: the
 * rooms of the street building.
 *
 * <p>Built otherwise than it stands: the tracks curve by about 12 degrees and are straight here; the station lies in a cutting, whose
 * streets are brought down to the platforms here, so the Wandelhalle is reached by stairs from its entrance hall; tracks 9 and 10,
 * which have no platform, are left out.
 *
 * <p>With another number of tracks or shorter platforms it is the same station with fewer or more islands of its usual width: an aisle
 * of the shed over the first and the last, naves of at most three between them.
 */
final class SiteHamburg extends StationSite {

	private static final String ATA = "aurelia_transit_architecture:";
	private static final String TRIM = ATA + "hamburg_stone_trim";
	private static final String SANDSTONE = "minecraft:smooth_sandstone";
	private static final String CORNICE = "minecraft:smooth_sandstone_stairs";
	private static final String STEEL = ATA + "roof_truss";
	private static final String GRANITE = ATA + "metro_granite_floor";
	private static final Skin STONE = new Skin(ATA + "frankfurt_sandstone_ashlar", SANDSTONE, ATA + "frankfurt_sandstone_rusticated", SANDSTONE,
			ATA + "munich_terrazzo_floor", null, SANDSTONE, "minecraft:oxidized_cut_copper", "minecraft:oxidized_cut_copper_stairs",
			"minecraft:oxidized_cut_copper_slab", "minecraft:glass");
	private static final Skin SHOP = new Skin(ATA + "hamburg_clinker_brick", SANDSTONE, ATA + "hamburg_clinker_brick", null, GRANITE, null, null,
			"minecraft:smooth_stone", CORNICE, "minecraft:smooth_stone_slab", "minecraft:glass");

	/** The Wandelhalle's floor over the platforms, and its front's middle. */
	private static final int UP = 10;
	private static final double MID = -3;
	/** The street building's back. */
	private static final double BACK = 12;
	private static final double[] FEET = {BACK + .7, 32.5, 107.3, 131.5};
	private static final double[][] ISLANDS = {{17, 26}, {39, 48}, {58, 68}, {91, 101}, {113, 121}};
	static final int REAL_ISLANDS = ISLANDS.length;
	static final double REAL_LONG = 275;
	/** The real shed's nave, from foot to foot. */
	private static final double NAVE = 74.8;

	private final double[][] islands;
	/** Where the shed's vaults come down between the tracks. */
	private final double[] feet;
	private final Plan p;

	/** Metres along the front: the platforms' ends, the Wandelhalle's sides, the shed's far end; and how far back it all goes. */
	private record Plan(double from, double west, double east, double south, double to, double deep) {

		/** The Wandelhalle and the shed first, the platforms out in the open from what is left. */
		static Plan of(int count, double along) {
			final double hall = Math.max(32, Math.min(50, along - 36));
			final double shed = Math.min(143, along - hall);
			final double open = along - hall - shed;
			final double west = MID - hall / 2;
			final double south = west + hall + shed;
			return new Plan(west - open * 42 / 82, west, west + hall, south, south + open * 40 / 82, feet(count)[feet(count).length - 1] + 3.5);
		}

		/** The Wandelhalle's size against the real one's. */
		double share() {
			return (east - west) / 50;
		}
	}

	/** The station over a number of islands whose platforms are {@code along} metres. */
	SiteHamburg(int count, double along) {
		this(count, along, Plan.of(count, along));
	}

	private SiteHamburg(int count, double along, Plan p) {
		super(Math.min(p.from(), p.west() - 28) - 5, Math.max(p.to(), p.south() + 12) + 5, -24, p.deep() + 15, 0, 78, 0, decks(count, p));
		this.p = p;
		islands = islands(count);
		feet = feet(count);
	}

	private static double[][] islands(int count) {
		if (count == REAL_ISLANDS) {
			return ISLANDS;
		}
		final double[][] islands = new double[count][];
		for (int n = 0; n < count; n++) {
			islands[n] = new double[]{17 + n * 20.6, 27 + n * 20.6};
		}
		return islands;
	}

	private static double[] feet(int count) {
		if (count == REAL_ISLANDS) {
			return FEET;
		}
		final double[][] islands = islands(count);
		final java.util.List<Double> feet = new java.util.ArrayList<>(java.util.List.of(FEET[0]));
		if (count > 3) {
			final int naves = count / 3;
			for (int n = 0; n <= naves; n++) {
				final int before = 1 + n * (count - 2) / naves;
				feet.add((islands[before - 1][1] + islands[before][0]) / 2);
			}
		}
		feet.add(islands[count - 1][1] + 10.5);
		return feet.stream().mapToDouble(x -> x).toArray();
	}

	private static Deck[] decks(int count, Plan p) {
		final double[][] islands = islands(count);
		final Deck[] decks = new Deck[count];
		for (int n = 0; n < count; n++) {
			// the first is shorter where the others run on past the hall
			decks[n] = new Deck(n == 0 && count > 1 ? Math.max(p.from(), p.west() + 2) : p.from(), p.to(), islands[n][0], islands[n][1], true, true);
		}
		return decks;
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.CLINKER;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	double[] street() {
		return new double[]{MID, -18, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit(ATA + "wooden_bench", ATA + "hall_pendant_lamp", ATA + "metro_recessed_light", SANDSTONE, ATA + "ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] north = m.rect(p.west() - 10.6, p.west() + .7, -1.4, 9.3);
		final boolean[] south = m.rect(p.south() - 15, p.south() - 4.3, -1.4, 9.3);
		for (final boolean[] tower : new boolean[][]{north, south}) {
			m.mass(tower, STONE, 50, pitched(true, hip(1.6, 8)), storey(0, room(tower == north ? "north tower" : "south tower", Use.PLAIN, null)));
		}
		// stalls along the north side of the Wandelhalle, under its windows
		final String[] stalls = {"bakery", "bookshop", "flower shop", "coffee bar", "news stand"};
		for (int n = 0; n < stalls.length && 36 + n * 21 < p.deep() - 13; n++) {
			m.mass(m.rect(p.west() + 1.4, p.west() + 10, 19 + n * 21, 36 + n * 21), SHOP, UP + 5, flat(0), storey(UP, room(stalls[n], n % 3 == 0 ? Use.CAFE : Use.SHOP, null)));
			m.cutAcross(p.west() + 10, 27.5 + n * 21, new RoomModel.Cut(13, UP + 1, 4, 5, Head.FLAT, false, 0));
		}
		m.mass(m.rect(p.west(), p.east(), 0, BACK), STONE, UP - 1, flat(0), storey(0, room("entrance hall", Use.HALL, null)));
		m.mass(m.rect(p.west(), p.east(), p.deep() - 10, p.deep()), STONE, UP - 1, flat(0), storey(0, room("Steintorwall entrance", Use.HALL, null)));
		final boolean[] hall = m.rect(p.west(), p.east(), 0, p.deep());
		m.mass(hall, STONE, 24, pitched(false, RoomModel.barrel(p.west(), p.east(), 13 * p.share())), storey(UP, room("Wandelhalle", Use.HALL, null)));
		final boolean[] wing = m.rect(p.east() - .7, p.south() - 14.3, 0, BACK);
		// a room to every 32 metres of the street building
		final double wide = p.south() - 15 - p.east();
		final int rooms = (int) Math.max(1, Math.min(4, Math.round(wide / 32)));
		final double[] walls = new double[rooms - 1];
		for (int n = 1; n < rooms; n++) {
			walls[n - 1] = m.between(p.east() + 2, p.south() - 17, 6, 5, p.east() + 4 + n * wide / rooms);
		}
		final RoomModel.Part[] ground = new RoomModel.Part[rooms];
		for (int n = 0; n < rooms; n++) {
			final boolean[] to = n == rooms - 1 ? null : m.rect(p.east() - 5, walls[n], -1, 20);
			ground[n] = n == 0 ? room("travel centre", Use.TICKETS, to) : n == rooms - 1 ? room("waiting room", Use.WAITING, to)
					: n == 1 ? room("food hall", Use.CAFE, to) : room("market", Use.SHOP, to);
		}
		m.mass(wing, STONE, 18, pitched(true, hip(1, 7)), storey(0, ground),
				rooms == 1 ? storey(UP, room("offices", Use.OFFICE, null))
						: storey(UP, room("lounge", Use.LOUNGE, m.rect(p.east() - 5, walls[0], -1, 20)), room("offices", Use.OFFICE, null)));
		m.paving(m.rect(p.west() - 27, p.south() + 10, -22, BACK), 0, ATA + "platform_paving_dark");
		m.paving(m.rect(p.west() - 3, p.east() + 3, p.deep() - 2, p.deep() + 12), 0, ATA + "platform_paving_dark");
		// the shed's feet between the tracks
		final double far = feet[feet.length - 1];
		for (final double foot : feet) {
			m.paving(m.rect(p.east(), p.south(), foot - .7, foot + .7), 0, GRANITE);
		}
		m.square(p.west() - 27, p.south() + 10, -22, -1.4, MID, 0);
		platforms(m);
		fronts(m, name, hall, wing, walls);
		for (final boolean[] tower : new boolean[][]{north, south}) {
			tower(m, tower, tower == north ? p.west() - 5 : p.south() - 9.6);
		}
		ways(m);
		m.flank(p.east(), p.south(), far, far + .7, 10, Side.TRACKS, STONE);
		double span = 0;
		for (int n = 1; n < feet.length; n++) {
			span = Math.max(span, feet[n] - feet[n - 1]);
		}
		m.shed(p.east() + .4, p.south(), feet[0], far, true, new RoomModel.Vault(feet, 14, 38 * Math.min(1, span / NAVE), .08, new double[]{0, .16, .42, .62}, RoomModel.Curve.ROUND), 9.5, STEEL,
				"minecraft:gray_concrete", "minecraft:glass", true, true);
		for (int n = 0; n < islands.length; n++) {
			final double near = islands[n][0];
			final double[] rows = {near + 4.3};
			if (p.to() > p.south() + 15) {
				m.canopy(p.south() + 2, p.to() - 5, near, islands[n][1], 6, 6, rows, ATA + "steel_column_round", STEEL, ATA + "canopy_flat", ATA + "canopy_edge");
			}
			if (n > 0 && p.from() < p.west() - 14) {
				m.canopy(p.from() + 4, p.west() - 1, near, islands[n][1], 6, 6, rows, ATA + "steel_column_round", STEEL, ATA + "canopy_flat", ATA + "canopy_edge");
			}
		}
	}

	/** The arched gable of the Wandelhalle, the storeys of the street building, the glass porch before both. */
	private void fronts(RoomModel m, String name, boolean[] hall, boolean[] wing, double[] walls) {
		final int wide = 2 * (int) Math.round(24.5 * p.share() - .5) + 1;
		final int high = (int) Math.round(8 + 13 * p.share());
		for (final double d : new double[]{0, p.deep()}) {
			m.row(p.west() + 9, p.east() - 9, d, 7.4, portal(6, 1, 6, Head.ROUND));
			m.greatWindow(MID, d, UP + 3, wide, high, 5);
		}
		m.archivolt(MID, 0, UP + 3, wide / 2.0 + .5, wide / 2.0 + 3, high, 1, TRIM);
		m.band(hall, UP, UP + 1, SANDSTONE);
		m.cornice(hall, UP, CORNICE);
		m.porch(p.west() + 1, p.east() - 1, -4.7, 0, 8, ATA + "canopy_skylight", SANDSTONE);
		m.colonnade(p.west() + 1, p.east() - 1, -4, 7.4, 8, 1, ATA + "steel_column_round", ATA + "steel_column_round");
		m.lettering(name, MID, -4.7, 8);
		final Cut6 bays = new Cut6(m, p.east() + 2, p.south() - 17);
		bays.row(0, portal(5, 1, 6, Head.ROUND).lights(1));
		bays.row(0, window(4, UP + 2, 5, Head.ROUND).lights(1));
		bays.row(BACK, window(4, 3, 4, Head.ROUND).lights(1));
		bays.row(BACK, window(4, UP + 2, 5, Head.ROUND).lights(1));
		m.piers(p.east() + 2, p.south() - 17, 0, 6, 5, 2, 1, 16, ATA + "frankfurt_sandstone_rusticated", SANDSTONE);
		m.band(wing, UP, UP, SANDSTONE);
		m.band(wing, 17, 18, SANDSTONE);
		m.cornice(wing, 17, CORNICE);
		m.dormers(p.east() + 4, p.south() - 19, 1.4, 12, ATA + "frankfurt_sandstone_ashlar", "minecraft:mangrove_planks", "minecraft:oxidized_cut_copper_stairs", "minecraft:oxidized_cut_copper_slab");
		m.cutAcross(p.east(), 7, door(4, 1, 4));
		m.cutAcross(p.east(), 7, door(4, UP + 1, 4));
		for (final double a : walls) {
			m.cutAcross(a, 7, door(4, 1, 4));
		}
		if (walls.length > 0) {
			m.cutAcross(walls[0], 7, door(3, UP + 1, 4));
		}
		m.cutAcross(p.south() - 14.7, 5, door(3, 1, 4));
		// daylight along both sides of the Wandelhalle, over the stalls and over the shed's own roof
		m.rowAcross(p.west(), 12, p.deep() - 13, 7, window(5, UP + 8, 5, Head.ROUND).lights(2));
		for (final double[] island : islands) {
			m.cutAcross(p.east(), (island[0] + island[1]) / 2, door(9, UP + 1, 4));
		}
	}

	/** Rows of openings in the street building's bays. */
	private record Cut6(RoomModel m, double a0, double a1) {
		void row(double d, RoomModel.Cut cut) {
			m.rowWhereWhole(a0, a1, d, 6, cut);
		}
	}

	/** A clock on each face, a belfry over it. */
	private static void tower(RoomModel m, boolean[] tower, double a) {
		m.cut(a, -1.4, portal(4, 1, 7, Head.ROUND).lights(1));
		for (final int y : new int[]{12, 20, 28}) {
			m.cut(a, -1.4, window(3, y, 5, Head.ROUND).lights(1));
		}
		for (final int y : new int[]{10, 34, 49}) {
			m.band(tower, y, y + 1, SANDSTONE);
			m.cornice(tower, y + 1, CORNICE);
		}
		m.dial(a, -1.4, 42, 4, SANDSTONE, "minecraft:white_concrete", ATA + "station_analog_clock");
		m.quoins(tower, 2, 48, SANDSTONE);
		m.lantern(a, 4, SANDSTONE, "minecraft:sandstone_wall", "minecraft:oxidized_cut_copper", "minecraft:oxidized_cut_copper_stairs");
	}

	/** Up from both streets to the Wandelhalle, and down from it into the shed at every platform. */
	private void ways(RoomModel m) {
		m.cutAcross(p.west() + .3, 5, door(4, 1, 5));
		final String steps = "minecraft:smooth_sandstone_stairs";
		m.stairs(MID + 4, 8.7, Side.RIGHT, 0, UP, 4, steps);
		m.stairs(MID - 4.7, 6.7, Side.LEFT, 0, UP, 4, steps);
		m.escalator(MID + 4, 6, Side.RIGHT, 0, UP, true);
		m.escalator(MID + 4, 4.6, Side.RIGHT, 0, UP, false);
		m.stairs(MID + 4, p.deep() - 3.4, Side.RIGHT, 0, UP, 4, steps);
		m.lift(MID, 8, Side.STREET, "minecraft:glass", SANDSTONE, "minecraft:smooth_stone", 0, UP);
		for (final double[] island : islands) {
			final double c = (island[0] + island[1]) / 2;
			m.gallery(m.rect(p.east(), p.east() + 3.8, c - 3.4, c + 3.4), UP, GRANITE);
			m.stairs(p.east() + 11.4, c - 2.7, Side.LEFT, 0, UP, 4, steps);
			m.escalator(p.east() + 10.7, c, Side.LEFT, 0, UP, true);
			m.escalator(p.east() + 10.7, c + 1.4, Side.LEFT, 0, UP, false);
			m.lift(p.east() - 7, c, Side.RIGHT, "minecraft:glass", SANDSTONE, "minecraft:smooth_stone", 0, UP);
			for (final double a : new double[]{p.west() + 2, p.west() + 14, p.west() + 26, p.east() - 1.4}) {
				if (a > p.east() - 9 && a < p.east() - 1.4) {
					continue; // the lift
				}
				m.pillar(a, c - .7, 2, 0, SANDSTONE, SANDSTONE);
			}
		}
	}
}
