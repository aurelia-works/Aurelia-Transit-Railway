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
	private static final double WEST = -28;
	private static final double EAST = 22;
	private static final double DEEP = 135;
	private static final double SOUTH = 165;
	/** The street building's back, the nave's feet and the far wall. */
	private static final double BACK = 12;
	private static final double[] FEET = {BACK + .7, 32.5, 107.3, 131.5};
	private static final double[][] ISLANDS = {{17, 26}, {39, 48}, {58, 68}, {91, 101}, {113, 121}};

	SiteHamburg() {
		super(-75, 210, -24, 150, 0, 78, 0, decks());
	}

	private static Deck[] decks() {
		final Deck[] decks = new Deck[ISLANDS.length];
		for (int n = 0; n < decks.length; n++) {
			decks[n] = new Deck(n == 0 ? -26 : -70, 205, ISLANDS[n][0], ISLANDS[n][1], true, true);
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
		final boolean[] north = m.rect(WEST - 10.6, WEST + .7, -1.4, 9.3);
		final boolean[] south = m.rect(150, 160.7, -1.4, 9.3);
		for (final boolean[] tower : new boolean[][]{north, south}) {
			m.mass(tower, STONE, 50, pitched(true, hip(1.6, 8)), storey(0, room(tower == north ? "north tower" : "south tower", Use.PLAIN, null)));
		}
		// stalls along the north side of the Wandelhalle, under its windows
		final String[] stalls = {"bakery", "bookshop", "flower shop", "coffee bar", "news stand"};
		for (int n = 0; n < stalls.length; n++) {
			m.mass(m.rect(WEST + 1.4, WEST + 10, 19 + n * 21, 36 + n * 21), SHOP, UP + 5, flat(0), storey(UP, room(stalls[n], n % 3 == 0 ? Use.CAFE : Use.SHOP, null)));
			m.cutAcross(WEST + 10, 27.5 + n * 21, new RoomModel.Cut(13, UP + 1, 4, 5, Head.FLAT, false, 0));
		}
		m.mass(m.rect(WEST, EAST, 0, BACK), STONE, UP - 1, flat(0), storey(0, room("entrance hall", Use.HALL, null)));
		m.mass(m.rect(WEST, EAST, 125, DEEP), STONE, UP - 1, flat(0), storey(0, room("Steintorwall entrance", Use.HALL, null)));
		final boolean[] hall = m.rect(WEST, EAST, 0, DEEP);
		m.mass(hall, STONE, 24, pitched(false, RoomModel.barrel(WEST, EAST, 13)), storey(UP, room("Wandelhalle", Use.HALL, null)));
		final boolean[] wing = m.rect(EAST - .7, 150.7, 0, BACK);
		final double[] walls = {wall(m, 58), wall(m, 90), wall(m, 122)};
		m.mass(wing, STONE, 18, pitched(true, hip(1, 7)),
				storey(0, room("travel centre", Use.TICKETS, m.rect(0, walls[0], -1, 20)), room("food hall", Use.CAFE, m.rect(0, walls[1], -1, 20)),
						room("market", Use.SHOP, m.rect(0, walls[2], -1, 20)), room("waiting room", Use.WAITING, null)),
				storey(UP, room("lounge", Use.LOUNGE, m.rect(0, walls[0], -1, 20)), room("offices", Use.OFFICE, null)));
		m.paving(m.rect(-55, 175, -22, BACK), 0, ATA + "platform_paving_dark");
		m.paving(m.rect(WEST - 3, EAST + 3, 133, 147), 0, ATA + "platform_paving_dark");
		// the shed's feet between the tracks
		for (final double foot : FEET) {
			m.paving(m.rect(EAST, SOUTH, foot - .7, foot + .7), 0, GRANITE);
		}
		m.square(-55, 175, -22, -1.4, MID, 0);
		platforms(m);
		fronts(m, name, hall, wing, walls);
		for (final boolean[] tower : new boolean[][]{north, south}) {
			tower(m, tower, tower == north ? WEST - 5 : 155.4);
		}
		ways(m);
		m.flank(EAST, SOUTH, 131.5, 132.2, 10, Side.TRACKS, STONE);
		m.shed(EAST + .4, SOUTH, FEET[0], FEET[3], true, new RoomModel.Vault(FEET, 14, 38, .08, new double[]{0, .16, .42, .62}, RoomModel.Curve.ROUND), 9.5, STEEL,
				"minecraft:gray_concrete", "minecraft:glass", true, true);
		for (final Deck deck : decks()) {
			final double[] rows = {deck.d0() + 4.3};
			m.canopy(SOUTH + 2, 200, deck.d0(), deck.d1(), 6, 6, rows, ATA + "steel_column_round", STEEL, ATA + "canopy_flat", ATA + "canopy_edge");
			if (deck.a0() < WEST) {
				m.canopy(-66, WEST - 1, deck.d0(), deck.d1(), 6, 6, rows, ATA + "steel_column_round", STEEL, ATA + "canopy_flat", ATA + "canopy_edge");
			}
		}
	}

	private static double wall(RoomModel m, double a) {
		return m.between(EAST + 2, 148, 6, 5, a);
	}

	/** The arched gable of the Wandelhalle, the storeys of the street building, the glass porch before both. */
	private static void fronts(RoomModel m, String name, boolean[] hall, boolean[] wing, double[] walls) {
		for (final double d : new double[]{0, DEEP}) {
			m.row(WEST + 9, EAST - 9, d, 7.4, portal(6, 1, 6, Head.ROUND));
			m.greatWindow(MID, d, UP + 3, 49, 21, 5);
		}
		m.archivolt(MID, 0, UP + 3, 25, 27.5, 21, 1, TRIM);
		m.band(hall, UP, UP + 1, SANDSTONE);
		m.cornice(hall, UP, CORNICE);
		m.porch(WEST + 1, EAST - 1, -4.7, 0, 8, ATA + "canopy_skylight", SANDSTONE);
		m.colonnade(WEST + 1, EAST - 1, -4, 7.4, 8, 1, ATA + "steel_column_round", ATA + "steel_column_round");
		m.lettering(name, MID, -4.7, 8);
		final Cut6 bays = new Cut6(m);
		bays.row(0, portal(5, 1, 6, Head.ROUND).lights(1));
		bays.row(0, window(4, UP + 2, 5, Head.ROUND).lights(1));
		bays.row(BACK, window(4, 3, 4, Head.ROUND).lights(1));
		bays.row(BACK, window(4, UP + 2, 5, Head.ROUND).lights(1));
		m.piers(EAST + 2, 148, 0, 6, 5, 2, 1, 16, ATA + "frankfurt_sandstone_rusticated", SANDSTONE);
		m.band(wing, UP, UP, SANDSTONE);
		m.band(wing, 17, 18, SANDSTONE);
		m.cornice(wing, 17, CORNICE);
		m.dormers(EAST + 4, 146, 1.4, 12, ATA + "frankfurt_sandstone_ashlar", "minecraft:mangrove_planks", "minecraft:oxidized_cut_copper_stairs", "minecraft:oxidized_cut_copper_slab");
		m.cutAcross(EAST, 7, door(4, 1, 4));
		m.cutAcross(EAST, 7, door(4, UP + 1, 4));
		for (final double a : walls) {
			m.cutAcross(a, 7, door(4, 1, 4));
		}
		m.cutAcross(walls[0], 7, door(3, UP + 1, 4));
		m.cutAcross(150.3, 5, door(3, 1, 4));
		// daylight along both sides of the Wandelhalle, over the stalls and over the shed's own roof
		m.rowAcross(WEST, 12, 122, 7, window(5, UP + 8, 5, Head.ROUND).lights(2));
		for (final double[] island : ISLANDS) {
			m.cutAcross(EAST, (island[0] + island[1]) / 2, door(9, UP + 1, 4));
		}
	}

	/** Rows of openings in the street building's bays. */
	private record Cut6(RoomModel m) {
		void row(double d, RoomModel.Cut cut) {
			m.rowWhereWhole(EAST + 2, 148, d, 6, cut);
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
	private static void ways(RoomModel m) {
		m.cutAcross(WEST + .3, 5, door(4, 1, 5));
		final String steps = "minecraft:smooth_sandstone_stairs";
		m.stairs(MID + 4, 8.7, Side.RIGHT, 0, UP, 4, steps);
		m.stairs(MID - 4.7, 6.7, Side.LEFT, 0, UP, 4, steps);
		m.escalator(MID + 4, 6, Side.RIGHT, 0, UP, true);
		m.escalator(MID + 4, 4.6, Side.RIGHT, 0, UP, false);
		m.stairs(MID + 4, 131.6, Side.RIGHT, 0, UP, 4, steps);
		m.lift(MID, 8, Side.STREET, "minecraft:glass", SANDSTONE, "minecraft:smooth_stone", 0, UP);
		for (final double[] island : ISLANDS) {
			final double c = (island[0] + island[1]) / 2;
			m.gallery(m.rect(EAST, EAST + 3.8, c - 3.4, c + 3.4), UP, GRANITE);
			m.stairs(EAST + 11.4, c - 2.7, Side.LEFT, 0, UP, 4, steps);
			m.escalator(EAST + 10.7, c, Side.LEFT, 0, UP, true);
			m.escalator(EAST + 10.7, c + 1.4, Side.LEFT, 0, UP, false);
			m.lift(EAST - 7, c, Side.RIGHT, "minecraft:glass", SANDSTONE, "minecraft:smooth_stone", 0, UP);
			for (final double a : new double[]{WEST + 2, WEST + 14, WEST + 26, EAST - 1.4}) {
				m.pillar(a, c - .7, 2, 0, SANDSTONE, SANDSTONE);
			}
		}
	}
}
