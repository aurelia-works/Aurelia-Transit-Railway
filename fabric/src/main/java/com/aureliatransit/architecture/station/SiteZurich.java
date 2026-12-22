package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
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
 * Zürich Hauptbahnhof (Wanner, 1871). Measured on OpenStreetMap: the great hall (42 by 132 m, 24 m high), the portico before it,
 * the ranges either side with their pavilions, the platform roofs' width and where platform 3 starts. Scaled off photographs with
 * the 18 m portal as the ruler: the triumphal arch on the Bahnhofplatz, its attic, the ranges' cornices. Estimated: the other
 * platforms, spaced evenly under the measured roof, and every room but the hall. Left out: the low-level stations and the shopping
 * street under the hall, and the roofs and platforms past 354 m.
 */
final class SiteZurich extends StationSite {

	private static final String STONE = "aurelia_transit_architecture:frankfurt_sandstone_ashlar";
	private static final String RUSTIC = "aurelia_transit_architecture:frankfurt_sandstone_rusticated";
	private static final String TRIM = "minecraft:smooth_sandstone";
	private static final String CORNICE = "minecraft:smooth_sandstone_stairs";
	private static final String STEEL = "aurelia_transit_architecture:steel_column_square";
	private static final Skin MOLASSE = new Skin(STONE, TRIM, RUSTIC, TRIM, "aurelia_transit_architecture:metro_granite_floor", "minecraft:polished_andesite", TRIM, "minecraft:deepslate_tiles",
			"minecraft:deepslate_tile_stairs", "minecraft:deepslate_tile_slab", "minecraft:glass");

	private static final double MID = 63.6;
	/** The hall's half width, its street end and where it meets the platforms. */
	private static final double HALL = 21.1;
	private static final double FRONT = 8;
	private static final double BACK = 140;
	private static final double HEADS = 160;
	private static final double END = 354;
	/** Along the tracks: the portal on the Bahnhofplatz. */
	private static final double GATE = 71;
	private static final int UP = 10;
	private static final int RANGE = 20;
	private static final int PORTAL = 28;
	private static final int ATTIC = 35;
	private static final int WALL = 28;

	SiteZurich() {
		super(-14, 138, -14, END + 2, 0, 58, HEADS, decks());
	}

	private static Deck[] decks() {
		final Deck[] decks = new Deck[9];
		decks[0] = new Deck(-7.2, -1.2, HEADS - 6, END, false, true);
		for (int n = 1; n < 8; n++) {
			final double c = -1.2 + n * 16.7 - 3.7;
			decks[n] = new Deck(c + 1.2, c + 8.6, HEADS - 6, END, true, true);
		}
		decks[8] = new Deck(125.1, 131.1, HEADS - 6, END, true, false);
		return decks;
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.ZURICH;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	double[] street() {
		return new double[]{MID, -9, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", TRIM, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] hall = m.rect(MID - HALL, MID + HALL, FRONT, BACK);
		final boolean[] portico = m.rect(MID - 31.2, MID + 31.2, .6, FRONT + .6);
		// a low curved roof, and over it at every bay a raised strip that lets the smoke out
		m.mass(hall, MOLASSE, WALL, pitched(false, (a, d, edge) -> {
			final double off = Math.abs(a - MID) / HALL;
			return 8 * Math.sqrt(Math.max(0, 1 - off * off * .96)) - 1 + (off < .78 && bay(d) ? 1.5 : 0);
		}), storey(0, room("great hall", Use.HALL, null)));
		m.mass(portico, MOLASSE, 13, flat(2), storey(0, room("portico", Use.PASSAGE, null)));
		for (final int s : new int[]{-1, 1}) {
			final String side = s < 0 ? "south " : "north ";
			if (s < 0) {
				m.mass(m.rect(-.6, 7, GATE - 9, GATE + 9), MOLASSE, ATTIC, flat(2), storey(0, room("south portal", Use.PASSAGE, null)));
			}
			m.mass(strip(m, s, 42.6, 63.4, GATE - 13, GATE + 13), MOLASSE, PORTAL, pitched(true, hip(.5, 5)), storey(0, room(side + "vestibule", Use.PASSAGE, null)));
			m.mass(strip(m, s, 41.6, 63, 17, 31), MOLASSE, RANGE + 3, pitched(true, hip(.5, 5)), storey(0, room(side + "restaurant", Use.CAFE, null)), storey(UP, room(side + "club room", Use.OFFICE, null)));
			m.mass(strip(m, s, 41.6, 63, 115, 129), MOLASSE, RANGE + 3, pitched(true, hip(.5, 5)), storey(0, room(side + "bookshop", Use.SHOP, null)), storey(UP, room(side + "archive", Use.OFFICE, null)));
			m.mass(strip(m, s, 42.6, 59.6, 30.4, GATE - 12.4), MOLASSE, RANGE, pitched(true, hip(.5, 5)), storey(0, room(side + "food hall", Use.SHOP, null)), storey(UP, room(side + "offices", Use.OFFICE, null)));
			m.mass(strip(m, s, 42.6, 59.6, GATE + 12.4, 115.6), MOLASSE, RANGE, pitched(true, hip(.5, 5)), storey(0, room(side + "travel centre", Use.TICKETS, null)), storey(UP, room(side + "station master", Use.OFFICE, null)));
			m.mass(strip(m, s, 42.6, 59.6, 128.4, BACK), MOLASSE, RANGE, pitched(true, hip(.5, 5)), storey(0, room(side + "left luggage", Use.SHOP, null)), storey(UP, room(side + "store", Use.OFFICE, null)));
			// between the ranges and the hall: single-storey rooms lit from above, and the way through from the portal
			m.mass(strip(m, s, HALL - .6, 43.2, GATE - 9, GATE + 9), MOLASSE, 14, flat(1), storey(0, room(side + "passage", Use.PASSAGE, null)));
			m.mass(strip(m, s, HALL - .6, 43.2, 26, GATE - 8.4), MOLASSE, UP, flat(1), storey(0, room(side + "market", Use.SHOP, null)));
			m.mass(strip(m, s, HALL - .6, 43.2, GATE + 8.4, BACK), MOLASSE, UP, flat(1), storey(0, room(side + "waiting room", Use.WAITING, strip(m, s, 20, 44, 70, 107)), room(side + "bakery", Use.CAFE, null)));
		}
		m.paving(m.rect(-12, 136, -12, 27), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(-12, 4.6, 26, BACK), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(122.6, 136, 26, BACK), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(-12, 136, BACK, HEADS), 0, "aurelia_transit_architecture:metro_granite_floor");
		platforms(m);
		hall(m, hall, portico);
		for (final int s : new int[]{-1, 1}) {
			range(m, s);
		}
		gate(m, name);
		final double[] feet = new double[9];
		feet[0] = -4.2;
		for (int n = 1; n < 8; n++) {
			feet[n] = n * 16.7;
		}
		feet[8] = 128.1;
		m.shed(feet[0], feet[8], BACK + .7, END, false, new RoomModel.Vault(feet, 9, 4, 0, new double[]{.3, .7}, RoomModel.Curve.ROUND), 10.6, STEEL, "minecraft:gray_concrete", "minecraft:glass", false, false);
	}

	/** Whether the raised strip of the hall's roof lies over a distance from the street: one to each of seven bays. */
	private static boolean bay(double d) {
		final double t = (d - FRONT) / (BACK - FRONT) * 7 % 1;
		return t > .33 && t < .67;
	}

	private static boolean[] strip(RoomModel m, int side, double from, double to, double d0, double d1) {
		return side < 0 ? m.rect(MID - to, MID - from, d0, d1) : m.rect(MID + from, MID + to, d0, d1);
	}

	/** Lunettes high in every wall of the hall, a buttress between each two, towers at its street corners and the portico below. */
	private static void hall(RoomModel m, boolean[] hall, boolean[] portico) {
		for (final int s : new int[]{-1, 1}) {
			final double wall = MID + s * HALL;
			m.rowAcross(wall, FRONT + 1, BACK - 1, 18.6, window(13, 16, 10, Head.ROUND).lights(3));
			m.facing(s < 0 ? Side.LEFT : Side.RIGHT);
			m.piers(FRONT + 1, BACK - 1, wall, 18.6, 13, 2, 14, WALL - 1, STONE, TRIM);
			for (final double d : new double[]{38, 104, 126}) {
				m.cutAcross(wall, d, door(5, 1, 5));
			}
			m.cutAcross(wall, GATE, arch(13, 1, 11, Head.ROUND));
			for (int n = -1; n <= 1; n += 2) {
				m.cutAcross(wall, GATE + n * 6.6, arch(3, 1, 7, Head.ROUND));
			}
		}
		m.facing(Side.STREET);
		for (final double off : new double[]{-13.4, 0, 13.4}) {
			m.cut(MID + off, FRONT, window(15, 15, 10, Head.ROUND).lights(3));
			m.archivolt(MID + off, FRONT, 18, 7.6, 9.4, 7, 1, TRIM);
			m.cut(MID + off, FRONT, portal(9, 1, 8, Head.ROUND).lights(2));
			m.cut(MID + off, BACK, arch(13, 1, 9, Head.FLAT));
		}
		for (final double off : new double[]{-6.7, 6.7}) {
			m.cut(MID + off, FRONT, window(3, 17, 7, Head.ROUND));
			m.lantern(MID + off, FRONT + 1.4, STONE, "minecraft:sandstone_wall", TRIM, CORNICE);
		}
		m.greatWindow(MID, BACK, 15, 47, 9, 4);
		for (final int s : new int[]{-1, 1}) {
			m.block(MID + s * 20.4, FRONT, 5, 14, WALL + 4, 1, STONE);
			m.lantern(MID + s * 19.2, FRONT + 1.6, STONE, "minecraft:sandstone_wall", TRIM, CORNICE);
			m.cutAcross(MID + s * 31.2, 4.6, arch(4, 1, 8, Head.ROUND));
		}
		m.band(hall, 14, 14, TRIM);
		m.cornice(hall, WALL - 1, CORNICE);
		m.row(MID - 30, MID + 30, .6, 5.4, arch(5, 1, 9, Head.ROUND));
		m.piers(MID - 30, MID + 30, .6, 5.4, 5, 2, 1, 11, RUSTIC, TRIM);
		m.cornice(portico, 12, CORNICE);
		m.panel(MID, .6, 7, 11, 19, TRIM);
		m.dial(MID, .6, 16, 2.4, TRIM, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
	}

	/** The ranges along the Bahnhofplatz and the Bahnhofquai: an arcade of shops, tall windows over it, a pavilion at each end. */
	private static void range(RoomModel m, int s) {
		final double wall = MID + s * 59.6;
		final double end = MID + s * 63;
		m.facing(s < 0 ? Side.LEFT : Side.RIGHT);
		for (final double[] run : new double[][]{{32, GATE - 13.4}, {GATE + 13.4, 114}, {130, BACK - .6}}) {
			m.rowAcross(wall, run[0], run[1], 4.4, portal(4, 1, 7, Head.ROUND));
			m.rowAcross(wall, run[0], run[1], 4.4, window(2, UP + 3, 5));
			m.piers(run[0], run[1], wall, 4.4, 4, 1, 1, RANGE - 2, RUSTIC, TRIM);
		}
		for (final double c : new double[]{24, 122}) {
			m.rowAcross(end, c - 6, c + 6, 4, portal(4, 1, 7, Head.ROUND));
			m.rowAcross(end, c - 6, c + 6, 4, window(2, UP + 3, 6));
		}
		m.facing(Side.STREET);
		m.row(MID + (s < 0 ? -62 : 43), MID + (s < 0 ? -43 : 62), 17, 4.6, window(4, 2, 6, Head.ROUND));
		m.row(MID + (s < 0 ? -62 : 43), MID + (s < 0 ? -43 : 62), 17, 4.6, window(2, UP + 3, 6));
		m.row(MID + (s < 0 ? -58 : 44), MID + (s < 0 ? -44 : 58), BACK, 4.6, window(2, UP + 3, 5));
		for (final double[] box : new double[][]{{41.6, 63, 17, 31, RANGE + 3}, {41.6, 63, 115, 129, RANGE + 3}, {42.6, 59.6, 30.4, GATE - 12.4, RANGE}, {42.6, 59.6, GATE + 12.4, 115.6, RANGE}, {42.6, 59.6, 128.4, BACK, RANGE}}) {
			final boolean[] outline = strip(m, s, box[0], box[1], box[2], box[3]);
			m.band(outline, UP, UP, TRIM);
			m.cornice(outline, (int) box[4] - 1, CORNICE);
		}
		// through the building: from the shops along the street to the rooms behind, and along both floors
		for (final double d : new double[]{44, 100, 134}) {
			m.cutAcross(MID + s * 42.9, d, door(5, 1, 5));
		}
		m.cutAcross(MID + s * 42.9, GATE, arch(13, 1, 11, Head.ROUND));
		for (final double d : new double[]{30.7, 115.3, 128.7}) {
			m.cut(MID + s * 47, d, door(3, 1, 4));
			m.cut(MID + s * 47, d, door(3, UP + 1, 4));
		}
		for (final double d : new double[]{GATE - 12.7, GATE + 12.7}) {
			m.cut(MID + s * 51, d, door(5, 1, 5));
		}
		m.cut(MID + s * 32, GATE - 8.7, door(5, 1, 5));
		m.cut(MID + s * 32, GATE + 8.7, door(5, 1, 5));
		m.cut(MID + s * 32, BACK, door(5, 1, 5));
		m.cut(MID + s * 32, 26, portal(5, 1, 7, Head.ROUND));
		m.cut(MID + s * 32, 107, door(5, 1, 5));
		m.stairs(MID + s * 53 - 1, 38, Side.TRACKS, 0, UP, 3, "minecraft:smooth_quartz_stairs");
		m.stairs(MID + s * 53 - 1, 92, Side.TRACKS, 0, UP, 3, "minecraft:smooth_quartz_stairs");
		for (final double[] light : new double[][]{{30, 58}, {84, 102}, {112, 136}}) {
			m.skylight(strip(m, s, 27, 38, light[0], light[1]), UP, "minecraft:glass");
		}
		m.skylight(strip(m, s, 27, 38, GATE - 6, GATE + 6), 14, "minecraft:glass");
		if (s > 0) {
			// the river side has no arch, only a pavilion with a plain way in
			m.facing(Side.RIGHT);
			for (final double d : new double[]{GATE - 7.4, GATE, GATE + 7.4}) {
				m.cutAcross(MID + 63.4, d, portal(7, 1, 11, Head.ROUND).lights(2));
				m.cutAcross(MID + 63.4, d, window(4, 17, 7).lights(1));
			}
			m.facing(Side.STREET);
		}
		final boolean[] pavilion = strip(m, s, 42.6, 63.4, GATE - 13, GATE + 13);
		m.band(pavilion, 14, 14, TRIM);
		m.cornice(pavilion, PORTAL - 1, CORNICE);
		m.quoins(pavilion, 2, PORTAL - 3, RUSTIC);
	}

	/** The triumphal arch on the Bahnhofplatz: a 10 m arch between paired columns, a clock in the attic, Helvetia on top. */
	private static void gate(RoomModel m, String name) {
		final double wall = -.6;
		final boolean[] outline = m.rect(wall, 7, GATE - 9, GATE + 9);
		m.facing(Side.LEFT);
		m.cutAcross(wall, GATE, arch(15, 1, 20, Head.ROUND));
		m.archivolt(wall, GATE, 13, 7.6, 9.4, 8, 1, TRIM);
		m.cutAcross(7, GATE, arch(15, 1, 20, Head.ROUND));
		for (final int n : new int[]{-1, 1}) {
			for (final double off : new double[]{6.6, 8.2}) {
				m.column(wall, GATE + n * off, 1, 23, 1, TRIM, STONE);
			}
			m.block(wall, GATE + n * 7.4, 5, 1, 3, 2, RUSTIC);
			m.block(wall, GATE + n * 7.4, 5, 24, 26, 2, STONE);
			m.figure(wall, GATE + n * 7.4, 28, TRIM);
			m.figure(wall, GATE + n * 7.8, ATTIC + 3, TRIM);
			// the smaller arch beside it, a window over that
			m.cutAcross(.2, GATE + n * 10.4, arch(3, 1, 9, Head.ROUND));
			m.cutAcross(.2, GATE + n * 10.4, window(3, 17, 6));
			m.cut(4, GATE + n * 9, arch(3, 1, 8, Head.ROUND));
		}
		m.band(outline, 24, 24, TRIM);
		m.cornice(outline, 26, CORNICE);
		m.cornice(outline, ATTIC - 1, CORNICE);
		m.dial(wall, GATE, 31, 2.4, TRIM, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
		m.lettering(name, wall, GATE, 25);
		for (int n = -1; n <= 1; n++) {
			m.figure(wall, GATE + n * 2.4, ATTIC + (n == 0 ? 5 : 3), TRIM);
		}
		m.block(wall, GATE, 9, ATTIC + 1, ATTIC + 2, 1, TRIM);
		m.facing(Side.STREET);
	}
}
