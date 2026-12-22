package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.flat;
import static com.aureliatransit.architecture.station.RoomModel.pitched;
import static com.aureliatransit.architecture.station.RoomModel.room;
import static com.aureliatransit.architecture.station.RoomModel.storey;

import com.aureliatransit.architecture.station.RoomModel.Cut;
import com.aureliatransit.architecture.station.RoomModel.Head;
import com.aureliatransit.architecture.station.RoomModel.Side;
import com.aureliatransit.architecture.station.RoomModel.Skin;
import com.aureliatransit.architecture.station.RoomModel.Use;

/**
 * Utrecht Centraal (Benthem Crouwel, 2016), seen from Stationsplein. Measured on OpenStreetMap: the hall's 97 by 246 m, its floor 8 m
 * over the rails and its roof 26 m, the six islands under it and the tracks between them. Off photographs: the roof's three waves with
 * the highest over the trains, glass walls all round, white tree columns, free-standing shops, gate lines along the public passage.
 * Estimated: the shops' places and the rooms at street level.
 *
 * <p>Built otherwise than it stands: the platforms, 400 m long, keep the 300 m round the hall; the bays of tracks 1 to 4 north of the
 * hall are left out; Stationsplein lies at street level, its great stair inside the glass.
 *
 * <p>With another number of tracks or shorter platforms it is the same hall over fewer or more islands of its usual width, as narrow
 * along the tracks as its platforms ask for.
 */
final class SiteUtrecht extends StationSite {

	private static final String ATA = "aurelia_transit_architecture:";
	private static final String WHITE = "minecraft:white_concrete";
	private static final String QUARTZ = "minecraft:smooth_quartz";
	private static final String TILE = ATA + "utrecht_light_grey_floor_tile";
	private static final String GLASS = ATA + "curtain_wall_glass";
	private static final String TREE = ATA + "utrecht_tree_column_white";
	private static final Skin HALL = new Skin(WHITE, QUARTZ, WHITE, null, TILE, null, null, WHITE, "minecraft:smooth_quartz_stairs", "minecraft:smooth_quartz_slab", GLASS);
	private static final Skin BASE = new Skin(ATA + "metro_pale_concrete", QUARTZ, ATA + "metro_granite_floor", null, TILE, null, null, WHITE, "minecraft:smooth_quartz_stairs",
			"minecraft:smooth_quartz_slab", GLASS);
	private static final Skin SHOP = new Skin(ATA + "leidsche_rijn_timber_soffit_canopy", QUARTZ, ATA + "metro_granite_floor", null, TILE, null, null, "minecraft:gray_concrete",
			"minecraft:smooth_quartz_stairs", "minecraft:smooth_stone_slab", GLASS);

	private static final int UP = 12;
	/** Where the city's street buildings end and the tracks begin. */
	private static final double CITY = 46;
	private static final double[][] ISLANDS = {{51, 72}, {79.8, 94.2}, {102.7, 116.9}, {125.9, 140.9}, {149.5, 164}, {171.6, 184.9}};
	/** The real islands and the metres of platform kept of them. */
	static final int REAL_ISLANDS = ISLANDS.length;
	static final double REAL_LONG = 300;

	private final double[][] islands;
	/** Half the platforms' length, half the hall's along them, half the hall at street level. */
	private final double run;
	private final double half;
	private final double side;
	/** Where the tracks end and the Jaarbeurs' street buildings begin, and the hall's far wall. */
	private final double west;
	private final double deep;
	/** The line between the public passage and the paid hall. */
	private final double passage;

	/** The hall over a number of islands whose platforms are {@code along} metres. */
	SiteUtrecht(int count, double along) {
		super(-along / 2 - 2, along / 2 + 2, -22, west(count) + 72.6, 0, 44, 0, decks(count, along));
		islands = islands(count);
		run = along / 2;
		half = Math.min(48.7, run - 4);
		side = Math.min(19, half - 9);
		west = west(count);
		deep = west + 56.6;
		passage = -Math.max(15, Math.min(24, half / 2));
	}

	private static double[][] islands(int count) {
		if (count == REAL_ISLANDS) {
			return ISLANDS;
		}
		final double[][] islands = new double[count][];
		for (int n = 0; n < count; n++) {
			islands[n] = new double[]{51 + n * 23.2, 65.2 + n * 23.2};
		}
		return islands;
	}

	private static double west(int count) {
		return islands(count)[count - 1][1] + 4.5;
	}

	private static Deck[] decks(int count, double along) {
		return java.util.Arrays.stream(islands(count)).map(i -> new Deck(-along / 2, along / 2, i[0], i[1], true, true)).toArray(Deck[]::new);
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.MODERN;
	}

	@Override
	StationStyle style() {
		return StationStyle.DUTCH;
	}

	@Override
	double[] street() {
		return new double[]{0, -18, 0};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit(ATA + "steel_bench", ATA + "hall_pendant_lamp", ATA + "metro_recessed_light", QUARTZ, ATA + "ticket_vending_machine");
	}

	/** Three waves from the city to the Jaarbeurs, the middle one the highest. */
	private double wave(double a, double d, double edge) {
		final double at = d / deep * 3;
		final double high = at > 1 && at < 2 ? 11 : 7;
		return high * Math.pow(Math.sin(Math.PI * (at % 1)), 2);
	}

	@Override
	void build(RoomModel m, String name) {
		final String[][] shops = {{"service desk", "bookshop"}, {"supermarket", "coffee bar"}, {"flower shop", "bakery"}, {"snack bar", "gift shop"}};
		final double wide = Math.max(7.4, Math.min(14, half - 20)); // clear of the stairs in the middle
		final double off = Math.min(5.7, Math.max(0, half - 14.6 - wide));
		for (int n = 0; n < 4; n++) {
			final double d0 = n < 2 ? 8 : west + 6;
			final double a0 = n % 2 == 0 ? off - half : half - off - wide;
			for (int p = 0; p < 2; p++) {
				final double d = d0 + p * 18;
				final boolean[] shop = m.rect(a0, a0 + wide, d, d + 14);
				m.mass(shop, SHOP, UP + 5, flat(0), storey(UP, room(shops[n][p], n == 0 && p == 0 ? Use.TICKETS : (n + p) % 2 == 0 ? Use.CAFE : Use.SHOP, null)));
				m.cutAcross(n % 2 == 0 ? a0 + wide : a0, d + 7, new Cut(9, UP + 1, 4, 5, Head.FLAT, false, 0));
			}
		}
		street(m, 0, CITY, "bicycle park", "Stationsplein hall");
		street(m, west, deep, "taxi hall", "Jaarbeursplein hall");
		final boolean[] hall = m.rect(-half, half, 0, deep);
		m.mass(hall, HALL, 27, pitched(false, this::wave), storey(UP, room("station hall", Use.HALL, null)));
		m.paving(m.rect(-half - 6, half + 6, -20, CITY), 0, ATA + "platform_paving_dark");
		m.paving(m.rect(-half - 6, half + 6, west, deep + 14), 0, ATA + "platform_paving_dark");
		m.square(-half - 6, half + 6, -20, 0, 0, 0);
		platforms(m);
		glass(m, name, hall);
		ways(m);
		m.gatesAcross(passage, CITY, west, UP, 24);
		m.gates(passage, half, CITY, UP, 12);
		m.gates(passage, half, west, UP, 12);
		for (final double[] island : islands) {
			final double c = (island[0] + island[1]) / 2;
			final double[] rows = {c};
			final double end = Math.min(118, run * .9);
			for (final double[] part : new double[][]{{-end, -half - 2}, {half + 2, end}}) {
				if (end < half + 10) {
					break; // the hall is nearly as long as they are
				}
				m.canopy(part[0], part[1], c - 5, c + 5, 6, 8, rows, TREE, ATA + "roof_truss", ATA + "leidsche_rijn_timber_soffit_canopy", ATA + "canopy_edge");
			}
		}
	}

	/** The rooms at street level under one end of the hall: a hall with the way up in the middle, a store of bicycles or cabs beside it, shops. */
	private void street(RoomModel m, double d0, double d1, String store, String hall) {
		m.mass(m.rect(-half, half, d0, d1), BASE, UP - 1, flat(0), storey(0, room(store, Use.PLAIN, m.rect(-half, -side, d0, d1)), room(hall, Use.HALL, m.rect(-side, side, d0, d1)),
				room("market", Use.SHOP, null)));
		final double middle = (d0 + d1) / 2;
		m.cutAcross(-side, middle, door(5, 1, 5));
		m.cutAcross(side, middle, new Cut(11, 1, 6, 5, Head.FLAT, false, 0));
		final double front = d0 == 0 ? d0 : d1;
		m.row(1 - side, side - 1, front, 5.4, new Cut(7, 1, UP - 3, 3, Head.FLAT, false, 0));
		m.row(-half + 1, -side - 1, front, 5.4, new Cut(7, 1, UP - 3, 0, Head.FLAT, false, 0));
		m.row(side + 1, half - 1, front, 5.4, new Cut(7, 1, UP - 3, 3, Head.FLAT, false, 0));
		m.rowAcross(-half, d0 + 1, d1 - 1, 5.4, new Cut(7, 1, UP - 3, 0, Head.FLAT, false, 0));
		m.rowAcross(half, d0 + 1, d1 - 1, 5.4, new Cut(7, 1, UP - 3, 0, Head.FLAT, false, 0));
	}

	/** Bicycles in rows, and the stairs, escalators and lift from the street up through the hall's floor. */
	private void climb(RoomModel m, double d0, double d1) {
		for (double d = d0 + 4; d < d1 - 3; d += 4) {
			for (double a = 4.7 - half; a < -side - 6; a += 5.4) {
				for (int n = 0; n < 5; n++) {
					m.stand(a + n * .67, d, 0, ATA + "bicycle_rack", "bike=" + ((n + (int) d) % 4 != 0));
				}
			}
		}
		final double foot = d0 == 0 ? 10 : d1 - 10;
		final Side up = d0 == 0 ? Side.TRACKS : Side.STREET;
		final int s = d0 == 0 ? 1 : -1;
		m.stairs(-s * 2.7, foot, up, 0, UP, 8, "minecraft:smooth_quartz_stairs");
		for (int n = 0; n < 3; n++) {
			m.escalator(s * (3.4 + n * 1.4), foot, up, 0, UP, n != 1);
		}
		m.lift(-9 * s, (d0 + d1) / 2, up.opposite(), "minecraft:glass", QUARTZ, "minecraft:smooth_stone", 0, UP);
	}

	/** Glass all round between the floor and the roof's edge, white columns inside it, the name over the doors. */
	private void glass(RoomModel m, String name, boolean[] hall) {
		final Cut pane = new Cut(7, UP + 1, 13, 0, Head.FLAT, false, 0);
		m.row(-half + 1, half - 1, 0, 5.4, pane);
		m.row(-half + 1, half - 1, deep, 5.4, pane);
		m.rowAcross(-half, 1, deep - 1, 5.4, pane);
		m.rowAcross(half, 1, deep - 1, 5.4, pane);
		// rooflights along the crest of each wave
		for (int n = 0; n < 3; n++) {
			final double crest = (n + .5) * deep / 3;
			m.skylight(m.rect(-half + 6, half - 6, crest - 9, crest + 9), 28, "minecraft:glass");
		}
		m.band(hall, UP, UP, QUARTZ);
		m.band(hall, 27, 27, QUARTZ);
		m.porch(-Math.min(22, half - 4), Math.min(22, half - 4), -5, 0, UP - 1, WHITE, QUARTZ);
		m.lettering(name, 0, -5, UP - 1);
	}

	private void ways(RoomModel m) {
		climb(m, 0, CITY);
		climb(m, west, deep);
		final double foot = Math.min(31, half - 3);
		final double lift = Math.min(9, foot - 15);
		for (final double[] island : islands) {
			final double c = (island[0] + island[1]) / 2;
			m.stairs(foot, c - 2.7, Side.LEFT, 0, UP, 4, ATA + "station_stair");
			m.escalator(foot - .7, c, Side.LEFT, 0, UP, true);
			m.escalator(foot - .7, c + 1.4, Side.LEFT, 0, UP, false);
			m.stairs(-12, c + 2, Side.RIGHT, 0, UP, 4, ATA + "station_stair");
			m.escalator(-11.4, c - .7, Side.RIGHT, 0, UP, true);
			m.escalator(-11.4, c - 2, Side.RIGHT, 0, UP, false);
			m.lift(lift, c - .7, Side.LEFT, "minecraft:glass", QUARTZ, "minecraft:smooth_stone", 0, UP);
			for (final double a : new double[]{-44, -32, -20, 36, 45}) {
				if (Math.abs(a) > half - 3) {
					continue;
				}
				m.pillar(a, c - .7, 2, 0, TREE, QUARTZ);
				m.pillar(a, c - .7, 2, UP, TREE, QUARTZ);
			}
			m.pillar(Math.min(2, lift - 4), c - .7, 2, UP, TREE, QUARTZ);
		}
	}
}
