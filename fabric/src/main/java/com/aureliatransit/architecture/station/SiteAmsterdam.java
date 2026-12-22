package com.aureliatransit.architecture.station;

import static com.aureliatransit.architecture.station.RoomModel.door;
import static com.aureliatransit.architecture.station.RoomModel.gable;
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
 * Amsterdam Centraal (Cuypers and Van Gendt, 1889). Measured on OpenStreetMap: the outlines of the building's parts, the three
 * train sheds, platforms 1 to 11 and 15. Scaled off a square-on photograph with the 7.5 m towers as the ruler: eaves, cornices, the
 * towers and the central windows. Estimated: platform 13/14, how high the tracks lie over the street, the height of the sheds,
 * the tunnels' width and every room behind the front. Left out: the bus hall on the river side.
 */
final class SiteAmsterdam extends RealSite {

	private static final String BRICK = "aurelia_transit_architecture:amsterdam_red_brick";
	private static final String STONE = "minecraft:smooth_sandstone";
	private static final String CUT = "minecraft:cut_sandstone";
	private static final String CORNICE = "minecraft:smooth_sandstone_stairs";
	private static final String SLATE = "minecraft:deepslate_tiles";
	private static final String SLATE_STAIRS = "minecraft:deepslate_tile_stairs";
	private static final String STEPS = "aurelia_transit_architecture:station_stair";
	private static final String IRON = "aurelia_transit_architecture:steel_column_square";
	private static final Skin CUYPERS = new Skin(BRICK, STONE, CUT, "aurelia_transit_architecture:uk_yellow_stock_brick", "aurelia_transit_architecture:metro_terrazzo_floor",
			"minecraft:polished_andesite", "minecraft:smooth_sandstone", SLATE, "minecraft:deepslate_tile_stairs", "minecraft:deepslate_tile_slab", "minecraft:glass");
	private static final Skin TUNNEL = new Skin("aurelia_transit_architecture:metro_pale_concrete", STONE, "aurelia_transit_architecture:metro_pale_concrete", null,
			"aurelia_transit_architecture:metro_terrazzo_floor", "minecraft:polished_andesite", null, "aurelia_transit_architecture:metro_pale_concrete",
			"minecraft:smooth_stone_slab", "minecraft:smooth_stone_slab", "minecraft:glass");

	/** The street, the first floor over the platforms, the wings' eaves. */
	private static final int G = -8;
	private static final int UP = 8;
	private static final int EAVES = 16;
	/** The wings' windows: three blocks wide in bays of four metres. */
	private static final double BAY = 4;

	SiteAmsterdam() {
		super(-6, 312, -42, 111, G, 58, 0, new Deck(-1, 306, .7, 8.5, false, true), new Deck(-1, 306, 21, 28.8, true, true),
				new Deck(-1, 306, 40.2, 49.9, true, true), new Deck(-1, 306, 61.2, 69.2, true, true), new Deck(-1, 306, 80.4, 88.4, true, true),
				new Deck(-1, 306, 98, 101.7, true, false));
	}

	@Override
	BuildingStyle look() {
		return BuildingStyle.AMSTERDAM;
	}

	@Override
	StationStyle style() {
		return StationStyle.DUTCH;
	}

	@Override
	int rise() {
		return -G;
	}

	@Override
	double[] street() {
		return new double[]{153, -38, G};
	}

	@Override
	RoomModel.Kit kit() {
		return new RoomModel.Kit("aurelia_transit_architecture:wooden_bench", "aurelia_transit_architecture:hall_pendant_lamp",
				"aurelia_transit_architecture:metro_recessed_light", STONE, "aurelia_transit_architecture:ticket_vending_machine");
	}

	@Override
	void build(RoomModel m, String name) {
		final boolean[][] towers = {m.rect(130.2, 137.7, -30.2, -22.7), m.rect(168.2, 175.7, -30.2, -22.7)};
		final boolean[] front = m.rect(130.8, 175.1, -29.3, -14);
		final boolean[] back = m.rect(130.8, 175.1, -14.7, .1);
		final boolean[] west = m.rect(60.9, 131.4, -18.5, .1);
		final boolean[] east = m.rect(174.5, 230, -18.5, .1);
		final boolean[] royal = m.rect(229.4, 239.4, -30.2, .1);
		final boolean[] range = m.rect(0, 61.5, -12, .1);

		final boolean[] quarter = m.rect(239, 306, -15, .1);
		final double far = m.between(240, 305, BAY, 3, 272);
		// partitions stand between two windows of the front they meet
		final double[] w = {m.between(61.5, 130.2, BAY, 3, 79.5), m.between(61.5, 130.2, BAY, 3, 94.5), m.between(61.5, 130.2, BAY, 3, 114)};
		final double[] e = {m.between(175.7, 229.4, BAY, 3, 198.5), m.between(175.7, 229.4, BAY, 3, 215)};
		for (int t = 0; t < 2; t++) {
			final String tower = t == 0 ? "west tower" : "east tower";
			m.mass(towers[t], CUYPERS, 30, pitched(true, hip(2.4, 11)), storey(G, room(tower, Use.PLAIN, null)), storey(UP, room(tower + " clock room", Use.PLAIN, null)));
		}
		// the middle of the front stands under its own steep roof, the bays beside the towers under a low one
		m.mass(front, CUYPERS, 23, pitched(true, hip(1, 4), (a, d, edge) -> Math.min(14, 2.2 * StationGeometry.BLOCKS_PER_METRE * Math.min(Math.min(a - 143.4, 162.6 - a), Math.min(d + 29.6, -14 - d)))), storey(G, room("central hall", Use.HALL, null)), storey(UP, room("royal salon", Use.WAITING, null)));
		m.mass(back, CUYPERS, 21, pitched(true, hip(1, 8)), storey(G, room("ticket hall", Use.TICKETS, null)), storey(UP, room("long gallery", Use.OFFICE, null)));
		m.gallery(m.rect(130.8, 143.4, -15, 1), 0, CUYPERS.floor());
		m.gallery(m.rect(163, 175.1, -15, 1), 0, CUYPERS.floor());
		final double[] gablesWest = {m.bay(61.5, 130.2, BAY, 3, 65), m.bay(61.5, 130.2, BAY, 3, 96.7), m.bay(61.5, 130.2, BAY, 3, 116)};
		final double[] gablesEast = {m.bay(175.7, 229.4, BAY, 3, 186), m.bay(175.7, 229.4, BAY, 3, 209.2)};
		m.mass(west, CUYPERS, EAVES, pitched(true, hip(1, 7), gable(gablesWest[0], 3.4, -18.5, -9, 1.5), gable(gablesWest[1], 3.4, -18.5, -9, 1.5), gable(gablesWest[2], 3.4, -18.5, -9, 1.5)),
				storey(G, room("bicycle shop", Use.SHOP, m.rect(60, w[0], -19, 1)), room("west entrance", Use.HALL, m.rect(w[0], w[1], -19, 1)),
						room("bakery", Use.CAFE, m.rect(w[1], w[2], -19, 1)), room("bookshop", Use.SHOP, null)),
				storey(0, room("west waiting room", Use.WAITING, m.rect(60, w[0], -19, 1)), room("west landing", Use.WAITING, m.rect(w[0], w[1], -19, 1)),
						room("first class restaurant", Use.CAFE, null)),
				storey(UP, room("traffic control", Use.OFFICE, m.rect(60, w[0], -19, 1)), room("west upper landing", Use.WAITING, m.rect(w[0], w[1], -19, 1)),
						room("drawing office", Use.OFFICE, null)));
		m.mass(east, CUYPERS, EAVES, pitched(true, hip(1, 7), gable(gablesEast[0], 3.4, -18.5, -9, 1.5), gable(gablesEast[1], 3.4, -18.5, -9, 1.5)),
				storey(G, room("supermarket", Use.SHOP, m.rect(174, e[0], -19, 1)), room("east entrance", Use.HALL, m.rect(e[0], e[1], -19, 1)), room("chemist", Use.SHOP, null)),
				storey(0, room("east waiting room", Use.WAITING, m.rect(174, e[0], -19, 1)), room("east landing", Use.WAITING, m.rect(e[0], e[1], -19, 1)),
						room("second class buffet", Use.CAFE, null)),
				storey(UP, room("pay office", Use.OFFICE, m.rect(174, e[0], -19, 1)), room("east upper landing", Use.WAITING, m.rect(e[0], e[1], -19, 1)),
						room("telegraph office", Use.OFFICE, null)));
		m.mass(royal, CUYPERS, EAVES + 2, pitched(true, hip(1.8, 13)), storey(G, room("royal hall", Use.WAITING, null)), storey(0, room("royal waiting room", Use.WAITING, null)),
				storey(UP, room("royal gallery", Use.WAITING, null)));
		final double split = m.between(1, 60, BAY, 3, 30);
		m.mass(range, CUYPERS, UP, pitched(true, hip(1, 6)), storey(G, room("bicycle store", Use.PLAIN, m.rect(0, split, -13, 1)), room("left luggage", Use.SHOP, null)),
				storey(0, room("train crew room", Use.OFFICE, m.rect(0, split, -13, 1)), room("lost property", Use.SHOP, null)));

		m.mass(quarter, CUYPERS, EAVES - 3, pitched(true, hip(1, 7)), storey(G, room("east arcade", Use.SHOP, m.rect(238, far, -19, 1)), room("mess room", Use.CAFE, null)),
				storey(0, room("booking agency", Use.OFFICE, m.rect(238, far, -19, 1)), room("staff canteen", Use.CAFE, null)));

		// three tunnels under the tracks, with a stair up to every platform from each side of each
		final double[][] tunnels = {{80.7, 93.4}, {144, 162}, {200, 212.7}};
		final String[] names = {"west tunnel", "middle tunnel", "east tunnel"};
		final double[][] decks = {{21, 28.8}, {40.2, 49.9}, {61.2, 69.2}, {80.4, 88.4}, {98, 101.7}};
		for (int t = 0; t < 3; t++) {
			m.mass(m.rect(tunnels[t][0], tunnels[t][1], .1, 103.4), TUNNEL, -2, RoomModel.flat(0), storey(G, room(names[t], Use.PASSAGE, null)));
		}
		m.retain(m.rect(-1.4, 306.4, .1, 103.4), G, -2, "aurelia_transit_architecture:uk_blue_engineering_brick", STONE);
		m.retain(m.rect(-1.4, 306.4, 102.7, 103.4), -1, 0, STONE, STONE);
		m.retain(m.rect(-1.4, 306.4, .1, .7), -1, 0, STONE, STONE);
		m.paving(m.rect(-5, 311, -40, .1), G, "aurelia_transit_architecture:platform_paving_dark");
		m.paving(m.rect(-5, 311, 103.4, 110), G, "aurelia_transit_architecture:platform_paving_dark");
		platforms(m);
		for (int t = 0; t < 3; t++) {
			for (int p = 0; p < decks.length; p++) {
				final double c = (decks[p][0] + decks[p][1]) / 2;
				final int wide = decks[p][1] - decks[p][0] < 5 ? 3 : 5;
				m.shaft(names[t] + " stair " + p, tunnels[t][0], c, Side.LEFT, G, 0, wide, TUNNEL, STEPS);
				m.shaft(names[t] + " steps " + p, tunnels[t][1] - .6, c, Side.RIGHT, G, 0, wide, TUNNEL, STEPS);
			}
			m.cut((tunnels[t][0] + tunnels[t][1]) / 2, 103.4, door(9, G + 1, 4));
		}
		m.lift(151.6, 6.6, Side.LEFT, "aurelia_transit_architecture:clear_float_glass", IRON, IRON, G, 0);
		for (final double[] deck : decks) {
			m.lift(151.6, (deck[0] + deck[1]) / 2 + .7, Side.LEFT, "aurelia_transit_architecture:clear_float_glass", IRON, IRON, G, 0);
		}

		centre(m, name, towers, front, back);
		wings(m, west, east, w, e, gablesWest, gablesEast);
		rest(m, royal, range, split);
		quarter(m, quarter, far);

		// the three sheds of 1889, 1922 and 1996
		final String rib = "aurelia_transit_architecture:amsterdam_cast_iron_shed_leg";
		m.shed(-1, 306, .7, 44.8, true, new RoomModel.Vault(new double[]{.7, 44.8}, 9, 18, .16, new double[]{0, .15, .55, .7}, RoomModel.Curve.ROUND), 12, IRON, "minecraft:gray_concrete", "minecraft:glass", true, true);
		m.shed(-1, 295, 44.8, 63.8, true, new RoomModel.Vault(new double[]{44.8, 63.8}, 9, 9, .2, new double[]{0, .19}, RoomModel.Curve.ROUND), 12, IRON, "minecraft:gray_concrete", "minecraft:glass", true, true);
		m.shed(-1, 295, 63.8, 101.4, true, new RoomModel.Vault(new double[]{63.8, 101.4}, 9, 15, .16, new double[]{0, .15, .55, .7}, RoomModel.Curve.ROUND), 12, IRON, "minecraft:gray_concrete", "minecraft:glass", true, true);
	}

	/** The two clock towers, the great hall between them and the galleries behind it. */
	private static void centre(RoomModel m, String name, boolean[][] towers, boolean[] front, boolean[] back) {
		m.row(138.6, 167.4, -29.3, 5.8, portal(5, G + 1, 7, Head.FLAT));
		m.row(138.6, 167.4, -29.3, 5.8, window(4, 1, 6).lights(1));
		m.row(143.6, 162.4, -29.3, 5.8, window(5, UP + 2, 11, Head.ROUND).lights(2));
		m.cut(140.6, -29.3, window(3, UP + 2, 7).lights(1));
		m.cut(165.4, -29.3, window(3, UP + 2, 7).lights(1));
		m.row(145, 161, -14.4, 5.8, RoomModel.arch(6, G + 1, 10, Head.ROUND));
		for (final double a : new double[]{136, 170}) {
			m.cut(a, -14.4, RoomModel.arch(6, G + 1, 6, Head.ROUND));
		}
		m.row(136, 170, -14.4, 10, door(3, UP + 1, 4));
		for (final double a : new double[]{144, 149.7, 155.5, 161.3}) {
			m.pillar(a, -22, 2, G, CUT, STONE);
			m.pillar(a, -22, 2, UP, CUT, STONE);
		}
		m.cut(153, .1, RoomModel.arch(17, G + 1, 5, Head.FLAT));
		m.gates(144, 162, 3, G, 10);
		m.stairs(148, -5.5, Side.LEFT, G, 0, 4, STEPS);
		m.stairs(158, -2.9, Side.RIGHT, G, 0, 4, STEPS);
		m.stairs(134.6, -3, Side.STREET, 0, UP, 3, STEPS);
		m.stairs(173.2, -3, Side.STREET, 0, UP, 3, STEPS);
		for (final double a : new double[]{139.4, 166.6}) {
			m.gatedDoor(a, .1, 0);
		}
		m.row(144, 162, .1, 4, window(3, 1, 5));
		m.row(133, 173, .1, 4, window(2, UP + 2, 5));
		for (final double a : new double[]{131, 175}) {
			m.cutAcross(a, -12, door(3, G + 1, 4));
			m.cutAcross(a, -12, door(3, 1, 4));
			m.cutAcross(a, -10, door(2, UP + 1, 4));
		}
		for (int t = 0; t < 2; t++) {
			final double a = t == 0 ? 134 : 172;
			m.cut(a, -23, door(2, G + 1, 3));
			m.cut(a, -23, door(2, UP + 1, 3));
			m.cut(a, -30.2, window(3, 2, 5).lights(1));
			m.cut(a, -30.2, window(3, UP + 2, 6, Head.ROUND).lights(1));
			m.cut(a, -30.2, window(3, 18, 3, Head.ROUND));
			m.dial(a, -30.2, 25, 3.2, STONE, "minecraft:white_concrete", "aurelia_transit_architecture:amsterdam_clock_face_panel");
			m.cutAcross(t == 0 ? 130.2 : 175.7, -26.4, window(3, 18, 4, Head.ROUND));
			for (final int y : new int[]{-2, UP, 16, 22, 28}) {
				m.band(towers[t], y, y, STONE);
			}
			m.quoins(towers[t], G + 2, 30, STONE);
			m.cornice(towers[t], 29, CORNICE);
			m.lantern(a, -26.4, STONE, "minecraft:sandstone_wall", SLATE, "minecraft:deepslate_tile_stairs");
		}
		for (final int y : new int[]{-1, UP, 21}) {
			m.band(front, y, y, STONE);
		}
		m.piers(143.6, 162.4, -29.3, 5.8, 5, 2, G + 1, 23, BRICK, STONE);
		m.cornice(front, 22, CORNICE);
		m.cornice(back, 20, CORNICE);
		m.gablet(153, 3.4, -29.3, 23, 5, 7, 2, BRICK, STONE, "minecraft:chiseled_sandstone");
		m.dormers(144.5, 150, -28, 4, BRICK, "minecraft:mangrove_planks", SLATE_STAIRS, "minecraft:deepslate_tile_slab");
		m.dormers(156, 161.5, -28, 4, BRICK, "minecraft:mangrove_planks", SLATE_STAIRS, "minecraft:deepslate_tile_slab");
		m.porch(138.4, 167.6, -33, -29.3, G + 6, "minecraft:glass", "minecraft:polished_deepslate");
		m.lettering(name, 153, -33, G + 6);
	}

	private static void wings(RoomModel m, boolean[] west, boolean[] east, double[] w, double[] e, double[] gablesWest, double[] gablesEast) {
		final double[][] fronts = {{61.5, 130.2}, {175.7, 229.4}};
		for (final double[] f : fronts) {
			m.piers(f[0], f[1], -18.5, BAY, 3, 1, G + 1, EAVES - 2, BRICK, STONE);
			m.row(f[0], f[1], -18.5, BAY, window(3, 2, 4).lights(1));
			m.row(f[0], f[1], -18.5, BAY, window(3, UP + 2, 5).lights(1));
			m.dormers(f[0], f[1], -16.8, BAY * 2, BRICK, "minecraft:mangrove_planks", SLATE_STAIRS, "minecraft:deepslate_tile_slab");
		}
		for (final boolean[] wing : new boolean[][]{west, east}) {
			m.band(wing, 0, 0, STONE);
			m.band(wing, UP - 1, UP - 1, STONE);
			m.band(wing, EAVES, EAVES, STONE);
			m.cornice(wing, EAVES - 1, CORNICE);
		}
		for (final double[] gables : new double[][]{gablesWest, gablesEast}) {
			for (final double a : gables) {
				m.gablet(a, 3.4, -18.5, EAVES, 1, 8, 2, BRICK, STONE, null);
			}
		}
		final double[] entrance = {(w[0] + w[1]) / 2, (e[0] + e[1]) / 2};
		for (int t = 0; t < 2; t++) {
			final double[] f = fronts[t];
			m.row(f[0], f[1], -18.5, BAY, portal(3, G + 1, 5, Head.SEGMENT));
			m.cut(entrance[t], .1, door(9, G + 1, 4));
			m.gates(t == 0 ? 80.7 : 200, t == 0 ? 93.4 : 212.7, 3, G, 6);
			m.porch(entrance[t] - 7, entrance[t] + 7, -21.6, -18.5, -1, "minecraft:glass", "minecraft:polished_deepslate");
			// up to the platforms on one side of the entrance, on to the offices on the other
			final double left = t == 0 ? w[0] : e[0];
			final double right = t == 0 ? w[1] : e[1];
			m.stairs(left + 2.6, -7, Side.STREET, G, 0, 4, STEPS);
			m.stairs(right - 1.4, -7, Side.STREET, 0, UP, 3, STEPS);
			for (final double a : new double[]{left, right}) {
				for (final int y : new int[]{G + 1, 1, UP + 1}) {
					m.cutAcross(a, -3.4, door(3, y, 4));
				}
			}
			for (double a = f[0] + 6; a < f[1] - 4; a += 13.5) {
				if (Math.abs(a - left) > 2.4 && Math.abs(a - right) > 2.4) {
					m.gatedDoor(a, .1, 0);
				}
			}
			m.row(f[0], f[1], .1, BAY, window(3, UP + 2, 5).lights(1));
		}
		m.cutAcross(w[2], -9, door(3, G + 1, 4));
	}

	/** The later range beyond the pavilion: its outline is measured, its height on the map 20 m to the ridge, its front an estimate. */
	private static void quarter(RoomModel m, boolean[] quarter, double far) {
		m.row(240, 305, -15, BAY, portal(3, G + 1, 5, Head.SEGMENT));
		m.row(240, 305, -15, BAY, window(3, 3, 6).lights(1));
		m.piers(240, 305, -15, BAY, 3, 1, G + 1, EAVES - 5, BRICK, STONE);
		for (final double a : new double[]{248, 266, 296}) {
			m.gatedDoor(a, .1, 0);
		}
		m.cutAcross(239.2, -3.4, door(3, 1, 4));
		m.cutAcross(239.2, -3.4, door(3, G + 1, 4));
		m.cutAcross(far, -5, door(3, 1, 4));
		m.cutAcross(far, -5, door(3, G + 1, 4));
		m.rowAcross(306, -14, -1, BAY, window(3, 3, 6).lights(1));
		m.band(quarter, 0, 0, STONE);
		m.band(quarter, EAVES - 3, EAVES - 3, STONE);
		m.cornice(quarter, EAVES - 4, CORNICE);
		m.dormers(240, 305, -13.4, BAY * 2, BRICK, "minecraft:mangrove_planks", SLATE_STAIRS, "minecraft:deepslate_tile_slab");
	}

	/** The royal pavilion at the right-hand end and the low range at the left. */
	private static void rest(RoomModel m, boolean[] royal, boolean[] range, double split) {
		m.cut(234.4, -30.2, portal(3, G + 1, 6, Head.ROUND));
		m.row(231, 238, -30.2, 2.7, window(2, 2, 4));
		m.row(231, 238, -30.2, 2.7, window(2, UP + 2, 6, Head.ROUND));
		m.rowAcross(239.4, -29, -16, 4, window(3, 2, 4).lights(1));
		m.rowAcross(239.4, -29, -16, 4, window(3, UP + 2, 5).lights(1));
		m.rowAcross(239.4, -29, -16, 4, window(3, G + 2, 3).lights(1));
		m.rowAcross(229.4, -28, -20, 4, window(3, 2, 4).lights(1));
		m.rowAcross(229.4, -28, -20, 4, window(3, UP + 2, 5).lights(1));
		m.stairs(235.4, -17, Side.TRACKS, G, 0, 3, STEPS);
		m.stairs(233, -11, Side.STREET, 0, UP, 3, STEPS);
		m.cutAcross(229.7, -3.4, door(3, 1, 4));
		m.cutAcross(229.7, -3.4, door(3, G + 1, 4));
		m.cutAcross(229.7, -3.4, door(3, UP + 1, 4));
		m.gatedDoor(234.4, .1, 0);
		for (final int y : new int[]{0, UP - 1, EAVES}) {
			m.band(royal, y, y, STONE);
		}
		m.quoins(royal, G + 2, EAVES + 2, STONE);
		m.cornice(royal, EAVES + 1, CORNICE);
		m.gablet(234.4, 3.2, -30.2, EAVES + 2, 3, 8, 2, BRICK, STONE, "minecraft:chiseled_sandstone");

		m.row(1, 60, -12, BAY, window(3, 2, 4).lights(1));
		m.row(1, 60, -12, BAY, portal(3, G + 1, 5, Head.SEGMENT));
		m.piers(1, 60, -12, BAY, 3, 1, G + 1, UP - 2, BRICK, STONE);
		m.band(range, 0, 0, STONE);
		m.cornice(range, UP - 1, CORNICE);
		m.dormers(1, 60, -10.6, BAY * 2, BRICK, "minecraft:mangrove_planks", SLATE_STAIRS, "minecraft:deepslate_tile_slab");
		m.cutAcross(split, -6, door(3, 1, 4));
		m.cutAcross(61.2, -6, door(3, 1, 4));
		m.cutAcross(61.2, -6, door(3, G + 1, 4));
		for (final double a : new double[]{12, 24, 36, 48}) {
			m.gatedDoor(a, .1, 0);
		}
	}
}
