package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.arch;
import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.portal;
import static com.aureliatransit.architecture.station.RoomModel.ridge;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;
import static com.aureliatransit.architecture.station.RoomModel.window;

import com.aureliatransit.architecture.station.RoomModel.Curve;
import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Mumbai Chhatrapati Shivaji Maharaj Terminus (Stevens, 1888). Measured on OpenStreetMap: the plan, two legs 26 m wide either side of
 * a court with a range across its back (104.3 by 73.7 m) and a 13 m projection in its middle, and the count of 18 platform faces.
 * Scaled off a square-on photograph with those widths as the ruler: 5 m storeys, a parapet at 15 m, ridge at 21 m, the towers' at
 * 22 m, the 12 m dome's top at 45 m. Its tracks end at buffers 21 m short of the building's north flank and lead away along its
 * front: the first ten platforms from the street are the mapped ones, 1 to 11 by their numbers, each at its mapped place to within
 * a block, the tracks between the first seven with a platform on both sides. Shortened: the platforms, to 160 m of 184 to 700.
 * Estimated: the rooms and the roofs over the platforms.
 */
final class SiteMumbai extends StationSite {

	private static final String STONE = "aurelia_transit_architecture:uk_yellow_stock_brick";
	private static final String TRIM = "minecraft:smooth_sandstone";
	private static final String GREY = "minecraft:stone_bricks";
	private static final String CORNICE = "minecraft:smooth_sandstone_stairs";
	private static final String IRON = "aurelia_transit_architecture:steel_panel";
	private static final String STEPS = "minecraft:smooth_quartz_stairs";
	private static final String FLOOR = "aurelia_transit_architecture:antwerp_marble_floor_tile";
	private static final Skin TILED = new Skin(STONE, TRIM, "minecraft:cut_sandstone", TRIM, FLOOR, GREY, TRIM, "minecraft:bricks", "minecraft:brick_stairs", "minecraft:brick_slab", "minecraft:glass");
	private static final Skin DOMED = new Skin(STONE, TRIM, "minecraft:cut_sandstone", TRIM, FLOOR, GREY, TRIM, GREY, "minecraft:stone_brick_stairs", "minecraft:stone_brick_slab", "minecraft:glass");

	private static final double MID = 52.15;
	private static final double WIDE = 104.3;
	private static final double RANGE = 33.4;
	private static final double HALL = 48;
	private static final double BACK = 73.7;
	/** Where the platforms begin, where their floor meets the concourse, and the concourse's far side from the street. */
	private static final double END = -182;
	private static final double HEADS = -16.5;
	private static final double EAST = 206 / 1.5;
	/** The platforms' first and last row of blocks from the street, off their mapped edges, with three rows between two for the track they share. */
	private static final int[][] PLATFORMS = {{5, 14}, {18, 29}, {33, 44}, {48, 63}, {67, 81}, {85, 94}, {98, 110}, {122, 129}, {153, 164}, {191, 201}};
	/** The dome's middle, from the street, and its hall's half width. */
	private static final double DOME = 41;
	private static final double DRUM = 7.4;
	private static final int F1 = 8;
	private static final int F2 = 16;
	private static final int PARAPET = 23;
	private static final int TOWER = 33;
	private static final int DRUM_TOP = 55;

	SiteMumbai() {
		super(END - 1, WIDE + 17, -12, EAST + 1, 0, 78, 0, decks());
	}

	private static Deck[] decks() {
		final Deck[] decks = new Deck[PLATFORMS.length];
		for (int n = 0; n < decks.length; n++) {
			decks[n] = new Deck(END, HEADS, PLATFORMS[n][0] / 1.5, (PLATFORMS[n][1] + 1) / 1.5, n > 0, true);
		}
		return decks;
	}

	private static double centre(int n) {
		return (PLATFORMS[n][0] + PLATFORMS[n][1] + 1) / 3.0;
	}

	@Override
	boolean flank() {
		return true;
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.MUMBAI;
	}

	@Override
	StationStyle style() {
		return StationStyle.MODERN;
	}

	@Override
	double[] street() {
		return new double[]{MID, -7, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", TRIM, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[] drum = m.circle(MID, DOME, DRUM);
		m.mass(drum, DOMED, DRUM_TOP, pitched(false, RoomModel.dome(MID, DOME, DRUM - .6, 13)), storey(0, room("dome hall", Use.HALL, null)));
		final boolean[] porch = m.rect(MID - 6.55, MID + 6.55, 24.2, DOME);
		m.mass(porch, TILED, 25, pitched(true, RoomModel.gable(MID, 7, 24, DOME, .7)), storey(0, room("entrance hall", Use.HALL, null)), storey(F1, room("directors' room", Use.OFFICE, null)),
				storey(F2, room("clock room", Use.OFFICE, null)));
		for (final int s : new int[]{-1, 1}) {
			final String side = s < 0 ? "west " : "east ";
			final double turret = MID + s * 23.4;
			m.mass(m.circle(turret, 33.6, 4.6), DOMED, 28, pitched(true, RoomModel.dome(turret, 33.6, 4.2, 7)), storey(0, room(side + "lobby", Use.PASSAGE, null)), storey(F1, room(side + "upper lobby", Use.PASSAGE, null)),
					storey(F2, room(side + "top lobby", Use.PASSAGE, null)));
			final double tower = MID + s * 39.1;
			m.mass(strip(m, s, 31.6, 46.6, 0, 15), DOMED, TOWER, new RoomModel.Roof(0, java.util.List.of((a, d, edge) -> spires(a - tower, d - 7.5)), true),
					storey(0, room(side + "tower hall", Use.PASSAGE, null)), storey(F1, room(side + "tower office", Use.OFFICE, null)), storey(F2, room(side + "drawing office", Use.OFFICE, null)),
					storey(24, room(side + "tower study", Use.OFFICE, null)));
			m.mass(strip(m, s, 26.05, 52.15, 9, HALL), TILED, PARAPET, pitched(true, RoomModel.gable(MID + s * 39.1, 13.4, 9, HALL, .8), ridge(24, 5, Math.min(MID + s * 26, MID + s * 40), Math.max(MID + s * 26, MID + s * 40), 1.9)),
					storey(0, room(side + (s < 0 ? "ticket office" : "restaurant"), s < 0 ? Use.TICKETS : Use.CAFE, null)), storey(F1, room(side + "accounts office", Use.OFFICE, null)),
					storey(F2, room(side + "record office", Use.OFFICE, null)));
			m.mass(strip(m, s, 26.05, 52.15, HALL - .6, BACK), TILED, PARAPET, pitched(true, RoomModel.gable(MID + s * 39.1, 13.4, HALL, BACK, .8)),
					storey(0, s < 0 ? room("star chamber", Use.HALL, null) : room(side + "waiting room", Use.WAITING, null)), storey(F1, room(side + "traffic office", Use.OFFICE, null)), storey(F2, room(side + "engineers' office", Use.OFFICE, null)));
			// the range across the court: a verandah on every floor, rooms behind it
			m.mass(strip(m, s, 0, 26.6, RANGE, RANGE + 4), TILED, PARAPET, flat(1), storey(0, room(side + "verandah", Use.PASSAGE, null)), storey(F1, room(side + "first verandah", Use.PASSAGE, null)),
					storey(F2, room(side + "second verandah", Use.PASSAGE, null)));
			m.mass(strip(m, s, 0, 26.6, RANGE + 3.4, HALL), TILED, PARAPET, pitched(true, ridge(RANGE + 9, 5.8, 0, WIDE, .95)), storey(0, room(side + "stairs", Use.PASSAGE, null)),
					storey(F1, room(side + "library", Use.OFFICE, null)), storey(F2, room(side + "museum", Use.PLAIN, null)));
		}
		m.mass(m.rect(MID - 26.6, MID + 26.6, HALL - .6, BACK), TILED, 15, pitched(false, (a, d, edge) -> 9 * Math.max(0, 1 - Math.abs(d - (HALL + BACK) / 2) / 12.9)), storey(0, room("east hall", Use.HALL, null)));
		final boolean[] lodge = m.rect(HEADS, .6, 0, 7);
		m.mass(lodge, TILED, 8, flat(1), storey(0, room("suburban entrance", Use.PASSAGE, null)));
		m.paving(m.rect(END + 60, HEADS, -11, 2), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(HEADS, WIDE + 15, -11, BACK + .6), 0, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(HEADS, 0, 0, EAST), 0, "aurelia_transit_architecture:metro_granite_floor");
		platforms(m);
		dome(m, drum);
		centre(m, porch, name);
		for (final int s : new int[]{-1, 1}) {
			range(m, s);
			leg(m, s);
		}
		chamber(m);
		m.row(HEADS + 2.7, -1.3, 0, 5, portal(5, 1, 5, Head.POINTED));
		m.row(HEADS + 2.7, -1.3, 7, 5, arch(5, 1, 5, Head.POINTED));
		m.band(lodge, 7, 8, TRIM);
		m.flank(END + 10, HEADS, 2, 2.67, 7, Side.STREET, TILED);
		m.flank(END + 10, 0, EAST - .67, EAST, 7, Side.TRACKS, TILED);
		m.flank(-.67, 0, BACK, EAST, 7, Side.RIGHT, TILED);
		for (int n = 0; n < PLATFORMS.length; n++) {
			// a pitched roof over every track, from one platform's middle to the next one's
			final double from = n == 0 ? 2 : centre(n);
			final double to = n == PLATFORMS.length - 1 ? EAST : centre(n + 1);
			m.shed(END + 10, -.67, from, to, true, new RoomModel.Vault(new double[]{from, to}, 9, 5, 0, new double[]{0, .3}, Curve.STRAIGHT), 10.8, IRON, "minecraft:gray_concrete", "minecraft:glass", false, false);
		}
	}

	private static boolean[] strip(RoomModel m, int side, double from, double to, double d0, double d1) {
		return side < 0 ? m.rect(MID - to, MID - from, d0, d1) : m.rect(MID + from, MID + to, d0, d1);
	}

	/** A tower's roof: a spire in the middle, a turret with its own at each corner. */
	private static double spires(double a, double d) {
		final double corner = Math.max(Math.abs(Math.abs(a) - 6), Math.abs(Math.abs(d) - 6));
		if (corner < 1.5) {
			return corner < .7 ? 10 : 6;
		}
		final double off = Math.max(Math.abs(a), Math.abs(d));
		return Math.max(off > 6.8 ? 2 : 1, off < 3.6 ? 4 + 13 * (1 - off / 3.6) : 0);
	}

	/** Tall traceried windows round the drum between buttresses, a gallery on each floor, Progress on the crown. */
	private static void dome(RoomModel m, boolean[] drum) {
		for (final int y : new int[]{F1, F2}) {
			final boolean[] ring = m.circle(MID, DOME, DRUM);
			final boolean[] well = m.circle(MID, DOME, 4.4);
			for (int c = 0; c < ring.length; c++) {
				ring[c] &= !well[c];
			}
			m.gallery(ring, y, FLOOR);
		}
		m.cut(MID, DOME - DRUM, window(5, 38, 13, Head.POINTED).lights(2));
		m.cut(MID, DOME + DRUM, window(5, 38, 13, Head.POINTED).lights(2));
		m.cutAcross(MID - DRUM, DOME, window(5, 38, 13, Head.POINTED).lights(2));
		m.cutAcross(MID + DRUM, DOME, window(5, 38, 13, Head.POINTED).lights(2));
		for (final int s : new int[]{-1, 1}) {
			m.cut(MID + s * 4.7, DOME - 5.4, window(3, 38, 12, Head.POINTED));
			m.cut(MID + s * 4.4, DOME + 5.8, window(3, 38, 12, Head.POINTED));
		}
		m.band(drum, 36, 36, TRIM);
		m.band(drum, DRUM_TOP - 1, DRUM_TOP, TRIM);
		m.cornice(drum, 35, CORNICE);
		m.cornice(drum, DRUM_TOP, CORNICE);
		m.statue(MID, DOME, TRIM);
	}

	/** The projection under the dome: three doors, traceried windows on both floors over them, a clock in the gable. */
	private static void centre(RoomModel m, boolean[] porch, String name) {
		m.row(MID - 5, MID + 5, 24.2, 3.4, portal(4, 1, 6, Head.ROUND));
		m.row(MID - 5, MID + 5, 24.2, 3.4, window(3, F1 + 2, 5, Head.POINTED));
		m.row(MID - 5, MID + 5, 24.2, 5, window(5, F2 + 2, 6, Head.POINTED).lights(2));
		m.band(porch, F1, F1, TRIM);
		m.band(porch, F2, F2, TRIM);
		m.cornice(porch, 24, CORNICE);
		for (final int s : new int[]{-1, 1}) {
			m.block(MID + s * 6, 24.2, 3, 1, 28, 1, STONE);
			m.lantern(MID + s * 5.4, 25.4, STONE, "minecraft:sandstone_wall", GREY, "minecraft:stone_brick_stairs");
			for (final double d : new double[]{27.4, 30.6}) {
				m.cutAcross(MID + s * 6.55, d, window(3, 2, 5, Head.ROUND));
				m.cutAcross(MID + s * 6.55, d, window(3, F1 + 2, 5, Head.POINTED));
				m.cutAcross(MID + s * 6.55, d, window(3, F2 + 2, 6, Head.POINTED));
			}
		}
		m.dial(MID, 24.2, 28, 2.6, TRIM, "minecraft:white_concrete", "aurelia_transit_architecture:station_analog_clock");
		m.lettering(name, MID, 24.2, 7);
		m.cut(MID, DOME - DRUM, arch(5, 1, 6, Head.POINTED));
		m.cut(MID, DOME - DRUM, door(3, F1 + 1, 4));
		m.cut(MID, DOME - DRUM, door(3, F2 + 1, 4));
		m.cut(MID, DOME + DRUM, arch(5, 1, 6, Head.POINTED));
	}

	/** The range between the dome and a leg: open arcades to the court, a stair behind them up to every floor. */
	private static void range(RoomModel m, int s) {
		final double a0 = s < 0 ? 34 : MID + 8;
		final double a1 = s < 0 ? MID - 8 : WIDE - 34;
		m.row(a0, a1, RANGE, 3.4, arch(4, 1, 6, Head.POINTED));
		m.row(a0, a1, RANGE, 2.4, arch(2, F1 + 2, 4, Head.ROUND));
		m.row(a0, a1, RANGE, 2.4, arch(2, F2 + 2, 4, Head.ROUND));
		m.piers(a0, a1, RANGE, 3.4, 4, 1, 1, F1 - 1, TRIM, TRIM);
		for (final int y : new int[]{0, F1, F2}) {
			m.row(a0, a1, RANGE + 3.7, 6, door(3, y + 1, 4));
			// into the dome's gallery, and by the turret's lobby into the leg
			m.cutAcross(MID + s * DRUM, DOME, door(3, y + 1, 4));
			m.cutAcross(MID + s * 26.3, 44, door(3, y + 1, 4));
		}
		final double lobby = MID + s * 19;
		m.cutAcross(lobby, RANGE + 1.8, door(2, 1, 4));
		m.cutAcross(lobby, RANGE + 1.8, door(2, F1 + 1, 4));
		m.cutAcross(lobby, RANGE + 1.8, door(2, F2 + 1, 4));
		m.row(a0, a1, HALL - .3, 5, door(4, 1, 5));
		m.row(a0, a1, HALL - .3, 5, upper(F2));
		final double foot = MID + s * 11;
		m.stairs(foot, s < 0 ? 44.4 : 46.2, s < 0 ? Side.LEFT : Side.RIGHT, 0, F1, 3, STEPS);
		m.stairs(foot, s < 0 ? 40.6 : 42.4, s < 0 ? Side.LEFT : Side.RIGHT, F1, F2, 3, STEPS);
		final boolean[] verandah = strip(m, s, 0, 26.6, RANGE, RANGE + 4);
		m.band(verandah, F1, F1, TRIM);
		m.band(verandah, F2, F2, TRIM);
		m.cornice(verandah, PARAPET, CORNICE);
		m.dormers(a0, a1, RANGE + 4.8, 6, STONE, "minecraft:glass", "minecraft:brick_stairs", "minecraft:brick_slab");
		final double turret = MID + s * 23.4;
		final boolean[] round = m.circle(turret, 33.6, 4.6);
		m.cut(turret, 29, window(3, 2, 5, Head.POINTED));
		m.cut(turret, 29, window(3, F1 + 2, 5, Head.POINTED));
		m.cut(turret, 29, window(3, F2 + 2, 5, Head.POINTED));
		m.cornice(round, 27, CORNICE);
		m.band(round, F1, F1, TRIM);
		m.band(round, F2, F2, TRIM);
		m.band(round, 27, 28, TRIM);
	}

	/** An upper floor's window; the top floor's is lower, under its ceiling. */
	private static Cut upper(int floor) {
		return window(3, floor + 2, floor == F2 ? 4 : 5, Head.POINTED);
	}

	/** A leg of the plan: its tower on the street, three floors of paired windows, a gable to the court. */
	private static void leg(RoomModel m, int s) {
		final double outer = s < 0 ? 0 : WIDE;
		final double inner = MID + s * 26.05;
		final double tower = MID + s * 39.1;
		final Side out = s < 0 ? Side.LEFT : Side.RIGHT;
		final int[] floors = {0, F1, F2};
		for (final int y : floors) {
			final Cut light = y == 0 ? window(4, 2, 5, Head.POINTED).lights(1) : upper(y);
			// the ground floor of the north leg opens to the concourse
			m.rowAcross(outer, 10.4, HALL - 1.6, 4.4, s < 0 && y == 0 ? arch(4, 1, 6, Head.POINTED) : light);
			m.rowAcross(outer, HALL + 1, BACK - 1.6, 4.4, s < 0 && y == 0 ? arch(4, 1, 6, Head.POINTED) : light);
			m.rowAcross(inner, 11, 28, 4.2, upper(y));
			for (final double off : new double[]{-10.3, 10.3}) {
				m.cut(tower + off, 9, upper(y));
			}
			m.row(Math.min(outer, inner) + 2.4, Math.max(outer, inner) - 2.4, BACK, 5, light);
			m.cut(tower, 14.7, door(3, y + 1, 4));
			m.cut(tower, HALL - .3, door(4, y + 1, 5));
		}
		for (final int y : new int[]{0, F1, F2, 24}) {
			m.cut(tower, 0, y == 0 ? portal(5, 1, 6, Head.POINTED) : window(5, y + 2, 5, Head.POINTED).lights(2));
			for (final double side : new double[]{-7.5, 7.5}) {
				if (y == 24 || side * s < 0 || side * s > 0) {
					m.cutAcross(tower + side, 4.4, window(3, y + 2, 5, Head.POINTED));
				}
			}
		}
		m.cutAcross(inner, 33.6, door(2, 1, 4));
		final boolean[] square = strip(m, s, 31.6, 46.6, 0, 15);
		m.facing(Side.STREET);
		for (final double off : new double[]{-6.4, 6.4}) {
			m.block(tower + off, 0, 3, 1, TOWER, 1, TRIM);
		}
		for (final int y : new int[]{F1, F2, 24, TOWER - 1}) {
			m.band(square, y, y, TRIM);
		}
		m.cornice(square, TOWER, CORNICE);
		for (final boolean[] body : new boolean[][]{strip(m, s, 26.05, 52.15, 9, HALL), strip(m, s, 26.05, 52.15, HALL - .6, BACK)}) {
			m.band(body, F1, F1, TRIM);
			m.band(body, F2, F2, TRIM);
			m.cornice(body, PARAPET - 1, CORNICE);
		}
		m.facing(out);
		m.piers(10.4, HALL - 1.6, outer, 4.4, 4, 1, 1, PARAPET - 3, TRIM, TRIM);
		m.piers(HALL + 1, BACK - 1.6, outer, 4.4, 4, 1, 1, PARAPET - 3, TRIM, TRIM);
		m.facing(Side.STREET);
		m.stairs(MID + s * 35.6, 36, Side.STREET, 0, F1, 3, STEPS);
		m.stairs(MID + s * 42.6, 36, Side.STREET, F1, F2, 3, STEPS);
		m.stairs(MID + s * 36, 3.4, Side.TRACKS, F2, 24, 3, STEPS);
	}

	/** The hall across the back under an open roof, between the two legs. */
	private static void chamber(RoomModel m) {
		m.row(28, WIDE - 28, BACK, 6, window(6, 2, 9, Head.POINTED).lights(2));
		for (final int s : new int[]{-1, 1}) {
			m.cutAcross(MID + s * 26.3, 54, arch(5, 1, 6, Head.POINTED));
			m.cutAcross(MID + s * 26.3, 66, arch(5, 1, 6, Head.POINTED));
		}
		m.skylight(m.rect(30, WIDE - 30, 56, 66), 15, "minecraft:glass");
	}
}
